
package net.foxmediax.app.project

import net.foxmediax.app.npc.NpcExportRecoveryService
import java.io.File
import java.io.IOException

/**
 * Безопасное открытие проекта Studio.
 *
 * Перед передачей проекта в интерфейс:
 * 1. Восстанавливает незавершённое восстановление версии проекта.
 * 2. Загружает манифест проекта.
 * 3. Проверяет и восстанавливает незавершённый экспорт NPC.
 * 4. Только после успешных проверок возвращает открытый проект.
 */
class ProjectOpenRecoveryService(
    private val projectService: ProjectService = ProjectService(),
    private val restoreService: ProjectVersionRestoreService =
        ProjectVersionRestoreService(),
    private val recoveryInspector: ProjectRecoveryInspector =
        ProjectRecoveryInspector(),
    private val npcExportRecovery: (File) -> NpcExportRecoveryService.RecoveryResult =
        { destinationRoot ->
            NpcExportRecoveryService.recover(destinationRoot)
        }
) {

    data class RecoveryNotice(
        val message: String
    )

    data class OpenResult(
        val project: ProjectService.OpenedProject,
        val recovery: RecoveryNotice?
    )

    /**
     * Обычное безопасное открытие проекта.
     */
    fun openProject(root: File): OpenResult {
        validateProjectDirectory(root)

        val versionRecovery = restoreService.recoverInterruptedRestore(root)

        return openProjectAfterRecovery(
            root = root,
            previousRecoveryMessage = versionRecovery?.message
        )
    }

    /**
     * Повторное аварийное восстановление из автоматической
     * резервной версии.
     *
     * Разрешено только для состояний:
     * REPLACING, ROLLBACK_REQUIRED, ROLLBACK_FAILED.
     */
    fun retryEmergencyRecovery(root: File): OpenResult {
        validateProjectDirectory(root)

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

        return openProjectAfterRecovery(
            root = root,
            previousRecoveryMessage = recovery.message
        )
    }

    /**
     * Получает read-only диагностику незавершённого восстановления версии.
     */
    fun inspectRecovery(
        root: File
    ): ProjectRecoveryInspector.Inspection? {
        return recoveryInspector.inspect(root)
    }

    private fun openProjectAfterRecovery(
        root: File,
        previousRecoveryMessage: String?
    ): OpenResult {
        val openedProject = projectService.openProject(root)

        val npcRecoveryMessage = recoverNpcExport(
            projectRoot = openedProject.root,
            exportPath = openedProject.manifest.exportPath
        )

        val messages = listOfNotNull(
            previousRecoveryMessage,
            npcRecoveryMessage
        ).filter { it.isNotBlank() }

        return OpenResult(
            project = openedProject,
            recovery = messages
                .takeIf { it.isNotEmpty() }
                ?.joinToString("\n\n")
                ?.let(::RecoveryNotice)
        )
    }

    /**
     * Проверяет журнал экспорта NPC в папке Minecraft,
     * указанной в манифесте проекта.
     *
     * При пустом exportPath восстановление пропускается.
     * При ошибке восстановления открытие проекта блокируется.
     */
    private fun recoverNpcExport(
        projectRoot: File,
        exportPath: String
    ): String? {
        val configuredPath = exportPath.trim()

        if (configuredPath.isEmpty()) {
            return null
        }

        val minecraftRoot = File(configuredPath)

        if (!minecraftRoot.isAbsolute) {
            throw IOException(
                "Путь Minecraft в настройках проекта должен быть абсолютным: " +
                        configuredPath
            )
        }

        val canonicalMinecraftRoot = try {
            minecraftRoot.canonicalFile
        } catch (error: Exception) {
            throw IOException(
                "Не удалось определить папку Minecraft: " +
                        (error.message ?: "неизвестная ошибка"),
                error
            )
        }

        val destinationRoot = File(
            canonicalMinecraftRoot,
            "config/scriptfx/projects/${projectRoot.name}/npc"
        )

        val result = try {
            npcExportRecovery(destinationRoot)
        } catch (error: Exception) {
            throw IOException(
                "Не удалось проверить журнал экспорта NPC: " +
                        (error.message ?: "неизвестная ошибка"),
                error
            )
        }

        if (!result.success) {
            throw IOException(
                "Открытие проекта остановлено: восстановление экспорта NPC " +
                        "не завершено.\n\n${result.message}\n\n" +
                        "Журнал и резервные копии сохранены. " +
                        "Устрани причину ошибки и повтори открытие проекта."
            )
        }

        return if (result.recovered) {
            result.message
        } else {
            null
        }
    }

    private fun validateProjectDirectory(root: File) {
        require(root.exists()) {
            "Папка проекта не существует: ${root.absolutePath}"
        }

        require(root.isDirectory) {
            "Указанный путь не является папкой проекта: ${root.absolutePath}"
        }
    }
}
