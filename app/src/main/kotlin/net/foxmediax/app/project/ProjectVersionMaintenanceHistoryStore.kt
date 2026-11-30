package net.foxmediax.app.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/**
 * Хранит историю обслуживания версий отдельно для каждого проекта.
 *
 * Каталог:
 * %APPDATA%\ScriptFX Studio\ProjectVersionMaintenanceHistory\<projectHash>
 *
 * История включает:
 * - проверки политики после создания версии;
 * - проверки после восстановления версии;
 * - подтверждённые операции очистки;
 * - ручное удаление отдельных версий.
 */
class ProjectVersionMaintenanceHistoryStore(
    private val dataRoot: File = ProjectService().studioDataRoot()
) {

    @Serializable
    enum class Operation {
        POLICY_CHECK,
        CLEANUP,
        MANUAL_DELETE
    }

    @Serializable
    enum class Trigger {
        VERSION_CREATED,
        VERSION_RESTORED,
        USER_CONFIRMED_CLEANUP,
        MANUAL_DELETE
    }

    @Serializable
    data class Entry(
        val id: String,
        val timestampMillis: Long,
        val operation: Operation,
        val trigger: Trigger,
        val versionCountBefore: Int,
        val versionCountAfter: Int,
        val candidateVersionCount: Int,
        val deletedVersionCount: Int,
        val skippedVersionCount: Int,
        val archiveBytesBefore: Long,
        val archiveBytesAfter: Long,
        val bytesReleased: Long,
        val protectedVersionCount: Int,
        val reason: String
    )

    @Serializable
    private data class PersistedHistory(
        val format: String,
        val version: Int,
        val projectPath: String,
        val entries: List<Entry>
    )

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    private companion object {
        const val FORMAT =
            "scriptfx-project-version-maintenance-history"

        const val FORMAT_VERSION = 1

        const val MAX_ENTRIES = 200

        const val MAX_HISTORY_FILE_SIZE =
            2L * 1024L * 1024L

        const val MAX_REASON_LENGTH = 2_048

        const val HISTORY_DIRECTORY =
            "ProjectVersionMaintenanceHistory"

        const val HISTORY_FILE =
            "history.json"

        const val TEMP_FILE =
            "history.json.tmp"
    }

    // =====================================================
    // LOAD
    // =====================================================

    @Synchronized
    fun load(projectRoot: File): List<Entry> {
        val root = validateProjectRoot(projectRoot)

        val historyFile = resolveHistoryFile(
            root = root,
            createDirectories = false
        )

        if (!historyFile.exists()) {
            return emptyList()
        }

        if (
            Files.isSymbolicLink(historyFile.toPath()) ||
            !historyFile.isFile
        ) {
            throw IOException(
                "Файл истории обслуживания не является обычным файлом."
            )
        }

        if (
            historyFile.length() <= 0L ||
            historyFile.length() > MAX_HISTORY_FILE_SIZE
        ) {
            throw IOException(
                "Некорректный размер файла истории обслуживания."
            )
        }

        val persisted = try {
            json.decodeFromString<PersistedHistory>(
                historyFile.readText(StandardCharsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "История обслуживания повреждена или имеет неверный формат.",
                error
            )
        }

        if (persisted.format != FORMAT) {
            throw IOException(
                "Неизвестный формат истории обслуживания."
            )
        }

        if (persisted.version != FORMAT_VERSION) {
            throw IOException(
                "Неподдерживаемая версия истории обслуживания."
            )
        }

        if (persisted.projectPath != root.path) {
            throw IOException(
                "История обслуживания принадлежит другому проекту."
            )
        }

        if (persisted.entries.size > MAX_ENTRIES) {
            throw IOException(
                "История обслуживания превышает допустимое количество записей."
            )
        }

        persisted.entries.forEach(::validateEntry)

        return persisted.entries.sortedByDescending {
            it.timestampMillis
        }
    }

    // =====================================================
    // RECORD POLICY CHECK
    // =====================================================

    @Synchronized
    fun recordPolicyCheck(
        projectRoot: File,
        check: ProjectVersionRetentionService.PostCreationCheck,
        trigger: Trigger
    ): Entry {

        require(
            trigger == Trigger.VERSION_CREATED ||
                    trigger == Trigger.VERSION_RESTORED
        ) {
            "Для проверки политики указан неподходящий источник операции."
        }

        val plan = check.plan

        val reason = when {
            plan.versionsToDelete.isNotEmpty() &&
                    plan.exceedsBudgetAfterCleanup -> {
                "Политика требует очистки старых версий, " +
                        "но даже после неё лимит объёма останется превышен. " +
                        "Последние и защищённые версии сохранены."
            }

            plan.versionsToDelete.isNotEmpty() -> {
                "Обнаружено ${plan.versionsToDeleteCount} старых версий-кандидатов. " +
                        "Для удаления требуется подтверждение пользователя."
            }

            plan.exceedsBudgetAfterCleanup -> {
                "Лимит объёма превышен. Доступных для удаления версий нет: " +
                        "оставшиеся снимки защищены политикой хранения " +
                        "или Recovery Journal."
            }

            else -> {
                "Политика хранения соблюдена. Очистка не требуется."
            }
        }

        val entry = Entry(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            operation = Operation.POLICY_CHECK,
            trigger = trigger,
            versionCountBefore = plan.totalVersionCount,
            versionCountAfter = plan.totalVersionCount,
            candidateVersionCount = plan.versionsToDeleteCount,
            deletedVersionCount = 0,
            skippedVersionCount = 0,
            archiveBytesBefore = plan.totalArchiveBytes,
            archiveBytesAfter = plan.totalArchiveBytes,
            bytesReleased = 0L,
            protectedVersionCount = plan.protectedVersionCount,
            reason = reason
        )

        append(projectRoot, entry)

        return entry
    }

    // =====================================================
    // RECORD CLEANUP
    // =====================================================

    @Synchronized
    fun recordCleanup(
        projectRoot: File,
        approvedPlan: ProjectVersionRetentionService.RetentionPlan,
        result: ProjectVersionRetentionService.CleanupResult
    ): Entry {

        val reason = when {
            result.deletedCount > 0 &&
                    result.skippedVersions.isEmpty() -> {
                "Очистка подтверждена пользователем и завершена успешно."
            }

            result.deletedCount > 0 -> {
                "Очистка подтверждена пользователем. " +
                        "Часть версий пропущена: " +
                        "${result.skippedVersions.size}."
            }

            result.skippedVersions.isNotEmpty() -> {
                "Очистка подтверждена, но версии не были удалены. " +
                        "Причины указаны в результатах операции."
            }

            else -> {
                "Очистка подтверждена, но удаление не потребовалось."
            }
        }

        val remaining = result.remainingPlan

        val entry = Entry(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            operation = Operation.CLEANUP,
            trigger = Trigger.USER_CONFIRMED_CLEANUP,
            versionCountBefore = approvedPlan.totalVersionCount,
            versionCountAfter = remaining.totalVersionCount,
            candidateVersionCount = approvedPlan.versionsToDeleteCount,
            deletedVersionCount = result.deletedCount,
            skippedVersionCount = result.skippedVersions.size,
            archiveBytesBefore = approvedPlan.totalArchiveBytes,
            archiveBytesAfter = remaining.totalArchiveBytes,
            bytesReleased = result.releasedBytes,
            protectedVersionCount = remaining.protectedVersionCount,
            reason = reason
        )

        append(projectRoot, entry)

        return entry
    }

    // =====================================================
    // RECORD MANUAL DELETION
    // =====================================================

    @Synchronized
    fun recordManualDeletion(
        projectRoot: File,
        version: ProjectVersionStore.VersionInfo,
        versionCountBefore: Int,
        archiveBytesBefore: Long,
        versionCountAfter: Int,
        archiveBytesAfter: Long
    ): Entry {

        val releasedBytes = (
                archiveBytesBefore - archiveBytesAfter
                ).coerceAtLeast(0L)

        val entry = Entry(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            operation = Operation.MANUAL_DELETE,
            trigger = Trigger.MANUAL_DELETE,
            versionCountBefore = versionCountBefore,
            versionCountAfter = versionCountAfter,
            candidateVersionCount = 1,
            deletedVersionCount = 1,
            skippedVersionCount = 0,
            archiveBytesBefore = archiveBytesBefore,
            archiveBytesAfter = archiveBytesAfter,
            bytesReleased = releasedBytes,
            protectedVersionCount = 0,
            reason = "Пользователь вручную удалил версию «${version.name}»."
        )

        append(projectRoot, entry)

        return entry
    }

    // =====================================================
    // APPEND
    // =====================================================

    @Synchronized
    private fun append(
        projectRoot: File,
        entry: Entry
    ) {
        val root = validateProjectRoot(projectRoot)

        validateEntry(entry)

        val historyFile = resolveHistoryFile(
            root = root,
            createDirectories = true
        )

        val currentEntries = load(root)

        val updatedEntries = (
                currentEntries + entry
                )
            .sortedByDescending {
                it.timestampMillis
            }
            .take(MAX_ENTRIES)

        val persisted = PersistedHistory(
            format = FORMAT,
            version = FORMAT_VERSION,
            projectPath = root.path,
            entries = updatedEntries
        )

        writeAtomically(
            historyFile,
            json.encodeToString(persisted)
        )
    }

    // =====================================================
    // ATOMIC WRITE
    // =====================================================

    private fun writeAtomically(
        target: File,
        content: String
    ) {
        val targetPath = target.toPath()

        if (Files.isSymbolicLink(targetPath)) {
            throw IOException(
                "Файл истории обслуживания является символической ссылкой."
            )
        }

        if (target.exists() && !target.isFile) {
            throw IOException(
                "Путь истории обслуживания занят директорией."
            )
        }

        val temporary = File(
            target.parentFile,
            TEMP_FILE
        )

        if (Files.isSymbolicLink(temporary.toPath())) {
            throw IOException(
                "Временный файл истории является символической ссылкой."
            )
        }

        if (temporary.exists() && !temporary.isFile) {
            throw IOException(
                "Временный путь истории не является обычным файлом."
            )
        }

        try {
            temporary.writeText(
                content,
                StandardCharsets.UTF_8
            )

            if (temporary.length() > MAX_HISTORY_FILE_SIZE) {
                throw IOException(
                    "История обслуживания превышает допустимый размер."
                )
            }

            try {
                Files.move(
                    temporary.toPath(),
                    targetPath,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    targetPath,
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

        } catch (error: Exception) {
            throw IOException(
                "Не удалось записать историю обслуживания версий.",
                error
            )
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }

    // =====================================================
    // PATH RESOLUTION
    // =====================================================

    private fun resolveHistoryFile(
        root: File,
        createDirectories: Boolean
    ): File {

        val normalizedDataRoot = dataRoot.absoluteFile
            .toPath()
            .normalize()

        if (Files.isSymbolicLink(normalizedDataRoot)) {
            throw IOException(
                "Каталог данных Studio является символической ссылкой."
            )
        }

        val storageRoot = File(
            normalizedDataRoot.toFile(),
            HISTORY_DIRECTORY
        )

        if (Files.isSymbolicLink(storageRoot.toPath())) {
            throw IOException(
                "Каталог истории обслуживания является символической ссылкой."
            )
        }

        if (!storageRoot.exists()) {
            if (!createDirectories) {
                return File(
                    File(storageRoot, projectKey(root)),
                    HISTORY_FILE
                )
            }

            if (!storageRoot.mkdirs() && !storageRoot.isDirectory) {
                throw IOException(
                    "Не удалось создать каталог истории обслуживания."
                )
            }
        }

        if (!storageRoot.isDirectory) {
            throw IOException(
                "Каталог истории обслуживания не является директорией."
            )
        }

        val projectDirectory = File(
            storageRoot,
            projectKey(root)
        )

        if (Files.isSymbolicLink(projectDirectory.toPath())) {
            throw IOException(
                "Каталог истории проекта является символической ссылкой."
            )
        }

        if (!projectDirectory.exists()) {
            if (!createDirectories) {
                return File(
                    projectDirectory,
                    HISTORY_FILE
                )
            }

            if (
                !projectDirectory.mkdirs() &&
                !projectDirectory.isDirectory
            ) {
                throw IOException(
                    "Не удалось создать каталог истории проекта."
                )
            }
        }

        if (!projectDirectory.isDirectory) {
            throw IOException(
                "Каталог истории проекта не является директорией."
            )
        }

        val canonicalStorageRoot = storageRoot.canonicalFile
        val canonicalProjectDirectory = projectDirectory.canonicalFile

        if (
            canonicalProjectDirectory.parentFile != canonicalStorageRoot
        ) {
            throw IOException(
                "Каталог истории проекта находится вне разрешённой директории."
            )
        }

        return File(
            canonicalProjectDirectory,
            HISTORY_FILE
        )
    }

    private fun projectKey(root: File): String {
        val digest = MessageDigest
            .getInstance("SHA-256")
            .digest(root.path.toByteArray(StandardCharsets.UTF_8))

        return digest.joinToString("") {
            "%02x".format(it.toInt() and 0xFF)
        }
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

    private fun validateEntry(entry: Entry) {
        try {
            UUID.fromString(entry.id)
        } catch (error: IllegalArgumentException) {
            throw IOException(
                "История содержит некорректный ID записи.",
                error
            )
        }

        if (entry.timestampMillis < 0L) {
            throw IOException(
                "История содержит некорректную дату операции."
            )
        }

        if (
            entry.versionCountBefore < 0 ||
            entry.versionCountAfter < 0 ||
            entry.candidateVersionCount < 0 ||
            entry.deletedVersionCount < 0 ||
            entry.skippedVersionCount < 0 ||
            entry.protectedVersionCount < 0
        ) {
            throw IOException(
                "История содержит отрицательное количество версий."
            )
        }

        if (
            entry.archiveBytesBefore < 0L ||
            entry.archiveBytesAfter < 0L ||
            entry.bytesReleased < 0L
        ) {
            throw IOException(
                "История содержит некорректный размер архивов."
            )
        }

        if (entry.reason.length > MAX_REASON_LENGTH) {
            throw IOException(
                "Описание операции в истории слишком длинное."
            )
        }
    }
}