package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

/**
 * Read-only диагностика незавершённых операций восстановления.
 *
 * Сервис не изменяет проект, Recovery Journal или резервные версии.
 */
class ProjectRecoveryInspector(
    private val versionStore: ProjectVersionStore = ProjectVersionStore(),
    private val journalStore: ProjectRestoreJournalStore =
        ProjectRestoreJournalStore()
) {

    data class Inspection(
        val operationId: String,
        val state: ProjectRestoreJournalStore.State,
        val targetVersionId: String,
        val backupVersionId: String?,
        val backupAvailable: Boolean?,
        val workspacePath: String,
        val workspaceExists: Boolean,
        val workspaceIsDirectory: Boolean
    )

    /**
     * Возвращает диагностику незавершённой операции.
     *
     * null означает, что Recovery Journal отсутствует.
     *
     * IOException означает, что журнал или его пути
     * не прошли проверку безопасности.
     */
    fun inspect(projectRoot: File): Inspection? {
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

        val journal = journalStore.read(root)
            ?: return null

        val workspace = resolveWorkspace(
            root = root,
            journal = journal
        )

        val backupAvailable = journal.backupVersionId?.let { versionId ->
            versionStore.verifyVersion(
                projectRoot = root,
                versionId = versionId
            )
        }

        return Inspection(
            operationId = journal.operationId,
            state = journal.state,
            targetVersionId = journal.targetVersionId,
            backupVersionId = journal.backupVersionId,
            backupAvailable = backupAvailable,
            workspacePath = workspace.absolutePath,
            workspaceExists = workspace.exists(),
            workspaceIsDirectory = workspace.isDirectory
        )
    }

    /**
     * Проверяет Recovery Workspace до отображения его пути
     * в диагностике.
     *
     * Проверки повторяют основные ограничения восстановления:
     * - workspace находится рядом с проектом;
     * - имя соответствует формату ScriptFX;
     * - UUID корректен;
     * - путь не является символической ссылкой.
     */
    private fun resolveWorkspace(
        root: File,
        journal: ProjectRestoreJournalStore.Journal
    ): File {
        val storedPath = File(
            journal.workspacePath
        ).toPath()

        if (!storedPath.isAbsolute) {
            throw IOException(
                "Путь Recovery Workspace не является абсолютным."
            )
        }

        val normalizedPath = storedPath.normalize()

        if (
            normalizedPath.toString() !=
            journal.workspacePath
        ) {
            throw IOException(
                "Путь Recovery Workspace не нормализован."
            )
        }

        val projectParent = root.parentFile?.canonicalFile
            ?: throw IOException(
                "Не удалось определить родительский каталог проекта."
            )

        val workspaceParent = normalizedPath.parent
            ?.toFile()
            ?.canonicalFile
            ?: throw IOException(
                "Некорректный путь Recovery Workspace."
            )

        if (workspaceParent != projectParent) {
            throw IOException(
                "Recovery Workspace находится вне разрешённого каталога."
            )
        }

        val workspaceName = normalizedPath.fileName
            ?.toString()
            ?: throw IOException(
                "Некорректное имя Recovery Workspace."
            )

        val prefix = ".scriptfx-restore-"

        if (!workspaceName.startsWith(prefix)) {
            throw IOException(
                "Некорректное имя временной папки восстановления."
            )
        }

        val uuidText = workspaceName.removePrefix(prefix)

        val parsedUuid = try {
            UUID.fromString(uuidText)
        } catch (error: IllegalArgumentException) {
            throw IOException(
                "Некорректный идентификатор Recovery Workspace.",
                error
            )
        }

        if (
            !parsedUuid.toString().equals(
                uuidText,
                ignoreCase = true
            )
        ) {
            throw IOException(
                "Некорректный формат идентификатора Recovery Workspace."
            )
        }

        val workspace = normalizedPath.toFile()

        if (Files.isSymbolicLink(workspace.toPath())) {
            throw IOException(
                "Recovery Workspace является символической ссылкой."
            )
        }

        if (
            workspace.exists() &&
            workspace.canonicalFile.parentFile != projectParent
        ) {
            throw IOException(
                "Фактический путь Recovery Workspace не совпадает с ожидаемым."
            )
        }

        return workspace
    }
}