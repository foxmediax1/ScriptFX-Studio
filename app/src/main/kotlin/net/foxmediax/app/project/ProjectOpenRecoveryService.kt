package net.foxmediax.app.project

import java.io.File
import java.io.IOException

/**
 * Безопасное открытие проекта Studio.
 *
 * Перед открытием проекта проверяет Recovery Journal.
 * Если обнаружена незавершённая операция восстановления,
 * сначала выполняет recovery и только после этого
 * передаёт проект в ProjectService.
 */
class ProjectOpenRecoveryService(
    private val projectService: ProjectService = ProjectService(),
    private val restoreService: ProjectVersionRestoreService =
        ProjectVersionRestoreService(),
    private val recoveryInspector: ProjectRecoveryInspector =
        ProjectRecoveryInspector()
) {

    data class OpenResult(
        val project: ProjectService.OpenedProject,
        val recovery: ProjectVersionRestoreService.RecoveryResult?
    )

    /**
     * Обычное безопасное открытие проекта.
     */
    fun openProject(root: File): OpenResult {
        require(root.exists()) {
            "Папка проекта не существует: ${root.absolutePath}"
        }

        require(root.isDirectory) {
            "Указанный путь не является папкой проекта: ${root.absolutePath}"
        }

        val recovery = restoreService.recoverInterruptedRestore(root)

        val openedProject = projectService.openProject(root)

        return OpenResult(
            project = openedProject,
            recovery = recovery
        )
    }

    /**
     * Повторное аварийное восстановление из автоматической
     * резервной версии.
     *
     * Разрешено только для состояний:
     * REPLACING, ROLLBACK_REQUIRED, ROLLBACK_FAILED.
     *
     * Перед началом повторной попытки проверяется:
     * - наличие журнала;
     * - допустимое состояние операции;
     * - наличие резервной версии;
     * - целостность резервного архива;
     * - безопасность Recovery Workspace.
     *
     * После успешного восстановления проект открывается.
     */
    fun retryEmergencyRecovery(root: File): OpenResult {
        val inspection = recoveryInspector.inspect(root)
            ?: throw IOException(
                "Журнал аварийного восстановления отсутствует. " +
                        "Повторная операция не требуется."
            )

        val recoverableStates = setOf(
            ProjectRestoreJournalStore.State.REPLACING,
            ProjectRestoreJournalStore.State.ROLLBACK_REQUIRED,
            ProjectRestoreJournalStore.State.ROLLBACK_FAILED
        )

        if (inspection.state !in recoverableStates) {
            throw IOException(
                "Повторное аварийное восстановление недоступно " +
                        "для состояния ${inspection.state}."
            )
        }

        if (inspection.backupVersionId == null) {
            throw IOException(
                "В журнале отсутствует ID автоматической резервной версии. " +
                        "Повторное восстановление невозможно."
            )
        }

        if (inspection.backupAvailable != true) {
            throw IOException(
                "Автоматическая резервная версия " +
                        "${inspection.backupVersionId} " +
                        "не найдена или повреждена. " +
                        "Журнал и временные данные сохранены."
            )
        }

        if (
            inspection.workspaceExists &&
            !inspection.workspaceIsDirectory
        ) {
            throw IOException(
                "Recovery Workspace существует, но не является директорией. " +
                        "Временные данные не изменены."
            )
        }

        val recovery = restoreService.recoverInterruptedRestore(root)
            ?: throw IOException(
                "Журнал восстановления исчез до начала повторной операции."
            )

        val openedProject = projectService.openProject(root)

        return OpenResult(
            project = openedProject,
            recovery = recovery
        )
    }

    /**
     * Получает read-only диагностику незавершённого восстановления.
     */
    fun inspectRecovery(
        root: File
    ): ProjectRecoveryInspector.Inspection? {
        return recoveryInspector.inspect(root)
    }
}