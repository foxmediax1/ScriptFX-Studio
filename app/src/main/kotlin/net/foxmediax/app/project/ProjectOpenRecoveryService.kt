package net.foxmediax.app.project

import java.io.File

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

    /**
     * Результат безопасного открытия проекта.
     *
     * recovery == null означает, что незавершённая операция
     * восстановления не обнаружена.
     */
    data class OpenResult(
        val project: ProjectService.OpenedProject,
        val recovery: ProjectVersionRestoreService.RecoveryResult?
    )

    /**
     * Проверяет состояние проекта и открывает его.
     *
     * Порядок действий:
     * 1. Проверяем существование директории проекта.
     * 2. Выполняем проверку Recovery Journal.
     * 3. При необходимости восстанавливаем проект.
     * 4. Открываем проект через ProjectService.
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
     * Получает read-only диагностику незавершённого восстановления.
     *
     * Метод не запускает восстановление и не изменяет проект.
     */
    fun inspectRecovery(
        root: File
    ): ProjectRecoveryInspector.Inspection? {
        return recoveryInspector.inspect(root)
    }
}