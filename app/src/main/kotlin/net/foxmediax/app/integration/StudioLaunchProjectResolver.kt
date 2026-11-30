package net.foxmediax.app.integration

import net.foxmediax.app.project.ProjectService
import net.foxmediax.app.project.ProjectTemplate
import net.foxmediax.app.ui.WorkspaceTab
import java.io.File
import java.io.IOException
import java.nio.file.Files

class StudioLaunchProjectResolver(
    private val projectService: ProjectService = ProjectService(),
    private val studioProjectsRootProvider: () -> File = {
        projectService.defaultProjectsRoot()
    }
) {

    data class PreparedProject(
        val projectRoot: File,
        val initialWorkspace: WorkspaceTab,
        val created: Boolean
    )

    /**
     * Находит или создаёт локальный проект Studio,
     * соответствующий проекту из текущего экземпляра Minecraft.
     *
     * Игровые файлы не изменяются.
     */
    fun prepare(
        context: StudioLaunchContext
    ): PreparedProject {

        val projectId = context.projectId
            ?: throw IOException(
                "Minecraft не передал идентификатор проекта."
            )

        validateProjectId(projectId)

        val workspace = WorkspaceTab.entries.firstOrNull {
            it.name == context.requestedWorkspace
        } ?: throw IOException(
            "Неизвестная рабочая область Studio: ${context.requestedWorkspace}"
        )

        val minecraftRoot = File(context.minecraftRoot).canonicalFile

        if (!minecraftRoot.isDirectory) {
            throw IOException(
                "Папка Minecraft недоступна: ${minecraftRoot.absolutePath}"
            )
        }

        val minecraftProjectsRoot = File(
            minecraftRoot,
            "config/scriptfx/projects"
        ).canonicalFile

        val minecraftProjectRoot = File(
            minecraftProjectsRoot,
            projectId
        )

        if (Files.isSymbolicLink(minecraftProjectRoot.toPath())) {
            throw IOException(
                "Папка игрового проекта не может быть символической ссылкой."
            )
        }

        val canonicalMinecraftProject = minecraftProjectRoot.canonicalFile

        if (canonicalMinecraftProject.parentFile != minecraftProjectsRoot) {
            throw IOException(
                "Папка игрового проекта выходит за пределы projects."
            )
        }

        if (!canonicalMinecraftProject.isDirectory) {
            throw IOException(
                "Игровой проект '$projectId' не найден в Minecraft:\n" +
                        canonicalMinecraftProject.absolutePath
            )
        }

        val studioProjectsRoot = studioProjectsRootProvider()

        if (Files.isSymbolicLink(studioProjectsRoot.toPath())) {
            throw IOException(
                "Папка проектов Studio не может быть символической ссылкой."
            )
        }

        if (!studioProjectsRoot.exists() &&
            !studioProjectsRoot.mkdirs() &&
            !studioProjectsRoot.isDirectory
        ) {
            throw IOException(
                "Не удалось создать папку проектов Studio:\n" +
                        studioProjectsRoot.absolutePath
            )
        }

        if (!studioProjectsRoot.isDirectory) {
            throw IOException(
                "Путь проектов Studio не является директорией:\n" +
                        studioProjectsRoot.absolutePath
            )
        }

        val canonicalStudioRoot = studioProjectsRoot.canonicalFile

        val studioProjectRoot = File(
            canonicalStudioRoot,
            projectId
        )

        if (Files.isSymbolicLink(studioProjectRoot.toPath())) {
            throw IOException(
                "Локальный проект Studio не может быть символической ссылкой."
            )
        }

        val canonicalStudioProject = studioProjectRoot.canonicalFile

        if (canonicalStudioProject.parentFile != canonicalStudioRoot) {
            throw IOException(
                "Локальный проект выходит за пределы папки проектов Studio."
            )
        }

        if (studioProjectRoot.exists() && !studioProjectRoot.isDirectory) {
            throw IOException(
                "Путь локального проекта Studio занят файлом:\n" +
                        studioProjectRoot.absolutePath
            )
        }

        val created = !studioProjectRoot.exists()

        if (created) {
            try {
                ProjectTemplate.createProjectSkeleton(
                    projectRoot = studioProjectRoot,
                    name = context.projectName
                        ?.takeIf { it.isNotBlank() }
                        ?: projectId
                )
            } catch (error: Exception) {
                throw IOException(
                    "Не удалось создать локальный проект Studio '$projectId'.",
                    error
                )
            }
        }

        return PreparedProject(
            projectRoot = canonicalStudioProject,
            initialWorkspace = workspace,
            created = created
        )
    }

    /**
     * Привязывает открытый проект Studio к текущей папке Minecraft.
     *
     * Вызывается после ProjectOpenRecoveryService, чтобы сначала
     * завершить восстановление версии проекта и экспортного журнала.
     */
    fun bindExportTarget(
        openedProject: ProjectService.OpenedProject,
        context: StudioLaunchContext
    ): ProjectService.OpenedProject {

        val minecraftRoot = File(context.minecraftRoot).canonicalFile

        if (!minecraftRoot.isDirectory) {
            throw IOException(
                "Папка Minecraft недоступна:\n${minecraftRoot.absolutePath}"
            )
        }

        val displayName = context.projectName
            ?.takeIf { it.isNotBlank() }
            ?: openedProject.manifest.displayName

        val updatedManifest = openedProject.manifest.copy(
            displayName = displayName,
            exportPath = minecraftRoot.absolutePath
        )

        if (updatedManifest != openedProject.manifest) {
            try {
                projectService.writeManifest(
                    openedProject.root,
                    updatedManifest
                )
            } catch (error: Exception) {
                throw IOException(
                    "Не удалось сохранить привязку проекта к Minecraft.",
                    error
                )
            }
        }

        return openedProject.copy(
            manifest = updatedManifest
        )
    }

    private fun validateProjectId(
        projectId: String
    ) {

        if (
            projectId.isBlank() ||
            projectId.length > 128 ||
            projectId != projectId.trim() ||
            projectId == "." ||
            projectId == ".." ||
            projectId.any {
                it == '/' ||
                        it == '\\' ||
                        it == ':' ||
                        it.isISOControl()
            }
        ) {
            throw IOException(
                "Некорректный идентификатор игрового проекта: $projectId"
            )
        }
    }
}