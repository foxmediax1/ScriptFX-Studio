package net.foxmediax.app.integration

import net.foxmediax.app.project.ProjectService
import net.foxmediax.app.project.ProjectTemplate
import net.foxmediax.app.ui.WorkspaceTab
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class StudioLaunchProjectResolverTest {

    @Test
    fun `prepare creates local Studio project for Minecraft project`() {
        withFixture { fixture ->

            val resolver = fixture.resolver()

            val result = resolver.prepare(
                fixture.context()
            )

            assertEquals(
                File(fixture.studioProjects, "village").canonicalFile,
                result.projectRoot
            )

            assertEquals(
                WorkspaceTab.NPC,
                result.initialWorkspace
            )

            assertTrue(result.created)

            assertTrue(
                File(
                    result.projectRoot,
                    "scriptfx.project.json"
                ).isFile
            )
        }
    }

    @Test
    fun `prepare reuses existing Studio project`() {
        withFixture { fixture ->

            val projectRoot = File(
                fixture.studioProjects,
                "village"
            )

            assertTrue(projectRoot.mkdirs())

            val marker = File(projectRoot, "keep-me.txt")
            marker.writeText("manual data")

            val result = fixture.resolver().prepare(
                fixture.context()
            )

            assertFalse(result.created)
            assertTrue(marker.isFile)
            assertEquals("manual data", marker.readText())
        }
    }

    @Test
    fun `prepare rejects missing Minecraft project`() {
        withFixture { fixture ->

            val missingContext = fixture.context(
                projectId = "missing"
            )

            val error = assertFailsWith<IOException> {
                fixture.resolver().prepare(missingContext)
            }

            assertTrue(
                error.message.orEmpty().contains("не найден")
            )
        }
    }

    @Test
    fun `prepare rejects unsafe project id`() {
        withFixture { fixture ->

            val error = assertFailsWith<IOException> {
                fixture.resolver().prepare(
                    fixture.context(projectId = "../outside")
                )
            }

            assertTrue(
                error.message.orEmpty().contains("идентификатор")
            )
        }
    }

    @Test
    fun `prepare rejects unknown workspace`() {
        withFixture { fixture ->

            val error = assertFailsWith<IOException> {
                fixture.resolver().prepare(
                    fixture.context(requestedWorkspace = "UNKNOWN")
                )
            }

            assertTrue(
                error.message.orEmpty().contains("рабочую область")
            )
        }
    }

    @Test
    fun `bindExportTarget saves current Minecraft path`() {
        withFixture { fixture ->

            val projectRoot = File(
                fixture.studioProjects,
                "village"
            )

            ProjectTemplate.createProjectSkeleton(
                projectRoot = projectRoot,
                name = "Village"
            )

            val service = ProjectService()

            val opened = service.openProject(projectRoot)

            val updated = fixture.resolver(service).bindExportTarget(
                openedProject = opened,
                context = fixture.context(
                    projectName = "Village World"
                )
            )

            assertEquals(
                fixture.minecraftRoot.canonicalPath,
                updated.manifest.exportPath
            )

            assertEquals(
                "Village World",
                updated.manifest.displayName
            )

            val reopened = service.openProject(projectRoot)

            assertEquals(
                fixture.minecraftRoot.canonicalPath,
                reopened.manifest.exportPath
            )
        }
    }

    @Test
    fun `bindExportTarget does not replace other manifest fields`() {
        withFixture { fixture ->

            val projectRoot = File(
                fixture.studioProjects,
                "village"
            )

            val originalManifest = ProjectTemplate.createProjectSkeleton(
                projectRoot = projectRoot,
                name = "Village"
            )

            val service = ProjectService()
            val opened = service.openProject(projectRoot)

            val updated = fixture.resolver(service).bindExportTarget(
                openedProject = opened,
                context = fixture.context()
            )

            assertEquals(
                originalManifest.entry,
                updated.manifest.entry
            )

            assertEquals(
                originalManifest.files,
                updated.manifest.files
            )

            assertEquals(
                originalManifest.schemaVersion,
                updated.manifest.schemaVersion
            )
        }
    }

    private data class Fixture(
        val root: File,
        val minecraftRoot: File,
        val minecraftProject: File,
        val studioProjects: File
    ) {

        fun context(
            projectId: String = "village",
            projectName: String? = "Village",
            requestedWorkspace: String = "NPC"
        ) = StudioLaunchContext(
            minecraftRoot = minecraftRoot.absolutePath,
            projectId = projectId,
            projectName = projectName,
            requestedWorkspace = requestedWorkspace
        )

        fun resolver(
            service: ProjectService = ProjectService()
        ) = StudioLaunchProjectResolver(
            projectService = service,
            studioProjectsRootProvider = { studioProjects }
        )
    }

    private fun withFixture(
        block: (Fixture) -> Unit
    ) {

        val root = Files.createTempDirectory(
            "scriptfx-launch-resolver-test-"
        ).toFile()

        try {
            val minecraftRoot = File(root, "minecraft")
            val minecraftProject = File(
                minecraftRoot,
                "config/scriptfx/projects/village"
            )
            val studioProjects = File(root, "studio/Projects")

            assertTrue(minecraftProject.mkdirs())
            assertTrue(studioProjects.mkdirs())

            block(
                Fixture(
                    root = root,
                    minecraftRoot = minecraftRoot,
                    minecraftProject = minecraftProject,
                    studioProjects = studioProjects
                )
            )
        } finally {
            root.deleteRecursively()
        }
    }
}