
package net.foxmediax.app.project

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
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

    private fun createService(): ProjectOpenRecoveryService {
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
            restoreService = restoreService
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
}
