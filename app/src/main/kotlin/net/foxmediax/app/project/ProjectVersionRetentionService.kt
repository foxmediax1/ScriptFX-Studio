package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Управляет политикой хранения сохранённых версий проекта.
 *
 * Сначала формирует план очистки.
 * Удаление выполняется только после явного подтверждения.
 *
 * Версии, защищённые Recovery Journal, не удаляются.
 */
class ProjectVersionRetentionService(
    private val versionStore: ProjectVersionStore
) {

    data class Policy(
        val keepLatestCount: Int = 10,
        val maxTotalArchiveBytes: Long =
            5L * 1024L * 1024L * 1024L
    ) {
        init {
            require(keepLatestCount >= 1) {
                "Необходимо сохранять хотя бы одну последнюю версию."
            }

            require(maxTotalArchiveBytes > 0L) {
                "Лимит объёма архивов должен быть больше нуля."
            }
        }
    }

    data class RetentionPlan(
        val projectPath: String,
        val policy: Policy,
        val totalVersionCount: Int,
        val totalArchiveBytes: Long,
        val protectedVersionCount: Int,
        val versionsToDelete: List<ProjectVersionStore.VersionInfo>,
        val projectedVersionCount: Int,
        val projectedArchiveBytes: Long,
        val exceedsBudgetAfterCleanup: Boolean
    ) {
        val versionsToDeleteCount: Int
            get() = versionsToDelete.size

        val bytesToRelease: Long
            get() = (totalArchiveBytes - projectedArchiveBytes)
                .coerceAtLeast(0L)
    }

    /**
     * Результат проверки политики после создания версии.
     *
     * requiresUserReview означает, что нужно показать
     * пользователю план очистки или предупреждение.
     *
     * Само удаление здесь не выполняется.
     */
    data class PostCreationCheck(
        val plan: RetentionPlan
    ) {
        val requiresUserReview: Boolean
            get() = plan.versionsToDelete.isNotEmpty() ||
                    plan.exceedsBudgetAfterCleanup
    }

    data class SkippedVersion(
        val version: ProjectVersionStore.VersionInfo,
        val reason: String
    )

    data class CleanupResult(
        val deletedVersions: List<ProjectVersionStore.VersionInfo>,
        val skippedVersions: List<SkippedVersion>,
        val remainingPlan: RetentionPlan
    ) {
        val deletedCount: Int
            get() = deletedVersions.size

        val releasedBytes: Long
            get() = deletedVersions.fold(0L) { total, version ->

                val size = version.archiveSize.coerceAtLeast(0L)

                if (Long.MAX_VALUE - total < size) {
                    Long.MAX_VALUE
                } else {
                    total + size
                }
            }
    }

    companion object {
        val DEFAULT_POLICY = Policy(
            keepLatestCount = 10,
            maxTotalArchiveBytes = 5L * 1024L * 1024L * 1024L
        )
    }

    // =====================================================
    // CREATE PLAN
    // =====================================================

    /**
     * Рассчитывает план очистки.
     *
     * Ничего не удаляет.
     *
     * Правила:
     * 1. Всегда сохраняет последние keepLatestCount версий.
     * 2. Всегда сохраняет версии, защищённые Recovery Journal.
     * 3. Удаляет самые старые оставшиеся версии, пока
     *    суммарный объём не достигнет заданного лимита.
     * 4. Если лимит недостижим без удаления защищённых
     *    или последних версий, сообщает об этом в плане.
     */
    fun createPlan(
        projectRoot: File,
        policy: Policy = DEFAULT_POLICY
    ): RetentionPlan {

        val root = validateProjectRoot(projectRoot)

        val versions = versionStore.listVersions(root)
            .sortedWith(
                compareByDescending<ProjectVersionStore.VersionInfo> {
                    it.createdAtMillis
                }.thenByDescending {
                    it.id
                }
            )

        /*
         * При повреждённом журнале метод выбросит IOException.
         * Очистка в таком случае не начинается.
         */
        val protectedIds = versionStore
            .getRecoveryProtectedVersionIds(root)

        val latestIds = versions
            .take(policy.keepLatestCount)
            .map {
                it.id
            }
            .toSet()

        val mandatoryIds = protectedIds + latestIds

        val totalBytes = sumArchiveSizes(versions)

        var projectedBytes = totalBytes
        var projectedCount = versions.size

        val candidates = versions
            .filter { version ->
                version.id !in mandatoryIds
            }
            .sortedWith(
                compareBy<ProjectVersionStore.VersionInfo> {
                    it.createdAtMillis
                }.thenBy {
                    it.id
                }
            )

        val selectedForDeletion = mutableListOf<
                ProjectVersionStore.VersionInfo
                >()

        for (version in candidates) {

            if (projectedBytes <= policy.maxTotalArchiveBytes) {
                break
            }

            selectedForDeletion += version

            projectedBytes = (
                    projectedBytes -
                            version.archiveSize.coerceAtLeast(0L)
                    ).coerceAtLeast(0L)

            projectedCount--
        }

        return RetentionPlan(
            projectPath = root.path,
            policy = policy,
            totalVersionCount = versions.size,
            totalArchiveBytes = totalBytes,
            protectedVersionCount = versions.count {
                it.id in protectedIds
            },
            versionsToDelete = selectedForDeletion,
            projectedVersionCount = projectedCount,
            projectedArchiveBytes = projectedBytes,
            exceedsBudgetAfterCleanup =
                projectedBytes > policy.maxTotalArchiveBytes
        )
    }

    // =====================================================
    // POST-CREATION POLICY CHECK
    // =====================================================

    /**
     * Проверяет политику хранения после создания новой версии.
     *
     * Возвращает план, если:
     * - есть старые версии, подходящие для очистки;
     * - либо лимит всё ещё превышен даже после возможной очистки.
     *
     * Метод никогда не удаляет архивы.
     */
    fun checkAfterVersionCreated(
        projectRoot: File,
        policy: Policy = DEFAULT_POLICY
    ): PostCreationCheck {

        val plan = createPlan(
            projectRoot = projectRoot,
            policy = policy
        )

        return PostCreationCheck(
            plan = plan
        )
    }

    // =====================================================
    // CLEANUP
    // =====================================================

    /**
     * Выполняет ранее показанный пользователю план очистки.
     *
     * Перед удалением план рассчитывается повторно.
     *
     * Удаляются только версии, которые:
     * - были в подтверждённом плане;
     * - всё ещё подходят под текущую политику;
     * - не защищены Recovery Journal.
     */
    fun cleanup(
        projectRoot: File,
        approvedPlan: RetentionPlan
    ): CleanupResult {

        val root = validateProjectRoot(projectRoot)

        if (root.path != approvedPlan.projectPath) {
            throw IOException(
                "План очистки относится к другому проекту."
            )
        }

        val currentPlan = createPlan(
            projectRoot = root,
            policy = approvedPlan.policy
        )

        val approvedIds = approvedPlan.versionsToDelete
            .map {
                it.id
            }
            .toSet()

        val currentlyEligibleIds = currentPlan.versionsToDelete
            .map {
                it.id
            }
            .toSet()

        val safeIds = approvedIds intersect currentlyEligibleIds

        val deleted = mutableListOf<
                ProjectVersionStore.VersionInfo
                >()

        val skipped = mutableListOf<SkippedVersion>()

        approvedPlan.versionsToDelete.forEach { version ->

            if (version.id !in safeIds) {
                skipped += SkippedVersion(
                    version = version,
                    reason =
                        "Версия больше не соответствует текущей политике хранения."
                )
                return@forEach
            }

            try {
                val removed = versionStore.deleteVersion(
                    projectRoot = root,
                    versionId = version.id
                )

                if (removed) {
                    deleted += version
                } else {
                    skipped += SkippedVersion(
                        version = version,
                        reason = "Версия больше не существует."
                    )
                }

            } catch (error: Exception) {
                skipped += SkippedVersion(
                    version = version,
                    reason = error.message
                        ?: "Удаление версии заблокировано."
                )
            }
        }

        val remainingPlan = createPlan(
            projectRoot = root,
            policy = approvedPlan.policy
        )

        return CleanupResult(
            deletedVersions = deleted,
            skippedVersions = skipped,
            remainingPlan = remainingPlan
        )
    }

    // =====================================================
    // VALIDATION
    // =====================================================

    private fun validateProjectRoot(
        projectRoot: File
    ): File {

        val originalPath = projectRoot.absoluteFile
            .toPath()
            .normalize()

        if (Files.isSymbolicLink(originalPath)) {
            throw IOException(
                "Папка проекта является символической ссылкой."
            )
        }

        val root = projectRoot.canonicalFile

        if (!root.isDirectory) {
            throw IOException(
                "Папка проекта не существует."
            )
        }

        return root
    }

    // =====================================================
    // ARCHIVE SIZE
    // =====================================================

    private fun sumArchiveSizes(
        versions: List<ProjectVersionStore.VersionInfo>
    ): Long {
        return versions.fold(0L) { total, version ->

            val size = version.archiveSize.coerceAtLeast(0L)

            if (Long.MAX_VALUE - total < size) {
                Long.MAX_VALUE
            } else {
                total + size
            }
        }
    }
}