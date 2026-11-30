
package net.foxmediax.app.project

import net.foxmediax.app.npc.NpcExportRecoveryService
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectOpenRecoveryServiceTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory("scriptfx-open-project")

        ProjectTemplate.createProjectSkeleton(
            root,
            root.name
        )

        return root
    }

    private fun createService(
        npcExportRecovery: (File) -> NpcExportRecoveryService.RecoveryResult =
            {
                NpcExportRecoveryService.RecoveryResult(
                    success = true,
                    recovered = false,
                    message = "Незавершённых операций экспорта NPC нет."
                )
            }
    ): ProjectOpenRecoveryService {
        val dataRoot = createTempDirectory("scriptfx-open-data")

        val versionStore = ProjectVersionStore(dataRoot)

        val journalStore = ProjectRestoreJournalStore(
            dataRoot
        )

        val restoreService = ProjectVersionRestoreService(
            versionStore = versionStore,
            journalStore = journalStore
        )

        return ProjectOpenRecoveryService(
            projectService = ProjectService(),
            restoreService = restoreService,
            npcExportRecovery = npcExportRecovery
        )
    }

    private fun configureMinecraftPath(
        projectRoot: File,
        minecraftRoot: File
    ) {
        ProjectService().writeManifest(
            projectRoot,
            ProjectManifest(
                name = projectRoot.name,
                exportPath = minecraftRoot.absolutePath
            )
        )
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    @Test
    fun `opens project without recovery journal`() {
        val root = createProject()
        val service = createService()

        val result = service.openProject(root)

        assertEquals(
            root.canonicalFile,
            result.project.root.canonicalFile
        )

        assertNull(result.recovery)
    }

    @Test
    fun `rejects nonexistent project directory`() {
        val root = File(
            createTempDirectory("scriptfx-open-missing"),
            "missing-project"
        )

        val service = createService()

        assertFailsWith<IllegalArgumentException> {
            service.openProject(root)
        }
    }

    @Test
    fun `rejects file instead of project directory`() {
        val root = createTempDirectory("scriptfx-open-file")
        val file = File(root, "project.txt")

        file.writeText("not a project directory")

        val service = createService()

        assertFailsWith<IllegalArgumentException> {
            service.openProject(file)
        }

        assertTrue(file.isFile)
    }

    @Test
    fun `npc recovery uses configured minecraft project directory`() {
        val root = createProject()
        val minecraftRoot = createTempDirectory("scriptfx-minecraft")
        configureMinecraftPath(root, minecraftRoot)

        var receivedDestination: File? = null

        val service = createService { destination ->
            receivedDestination = destination

            NpcExportRecoveryService.RecoveryResult(
                success = true,
                recovered = true,
                message = "Экспорт NPC восстановлен."
            )
        }

        val result = service.openProject(root)

        val expectedDestination = File(
            minecraftRoot,
            "config/scriptfx/projects/${root.name}/npc"
        )

        assertEquals(
            expectedDestination.canonicalFile,
            receivedDestination?.canonicalFile
        )

        assertNotNull(result.recovery)
        assertEquals(
            "Экспорт NPC восстановлен.",
            result.recovery.message
        )
    }

    @Test
    fun `blocks project opening when npc recovery fails`() {
        val root = createProject()
        val minecraftRoot = createTempDirectory("scriptfx-minecraft-failed")
        configureMinecraftPath(root, minecraftRoot)

        val service = createService {
            NpcExportRecoveryService.RecoveryResult(
                success = false,
                recovered = false,
                message = "Резервная копия NPC повреждена."
            )
        }

        val error = assertFailsWith<IOException> {
            service.openProject(root)
        }

        assertTrue(
            error.message.orEmpty().contains(
                "Резервная копия NPC повреждена."
            )
        )
    }

    @Test
    fun `skips npc recovery when minecraft path is empty`() {
        val root = createProject()

        var recoveryCalled = false

        val service = createService {
            recoveryCalled = true

            NpcExportRecoveryService.RecoveryResult(
                success = true,
                recovered = false,
                message = "Нет операций."
            )
        }

        val result = service.openProject(root)

        assertNull(result.recovery)
        assertTrue(!recoveryCalled)
    }

    @Test
    fun `rejects relative minecraft path`() {
        val root = createProject()

        ProjectService().writeManifest(
            root,
            ProjectManifest(
                name = root.name,
                exportPath = "relative/minecraft"
            )
        )

        val service = createService()

        assertFailsWith<IOException> {
            service.openProject(root)
        }
    }
}
