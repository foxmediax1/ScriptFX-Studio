package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectRecoveryInspectorTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val versionStore: ProjectVersionStore,
        val journalStore: ProjectRestoreJournalStore,
        val inspector: ProjectRecoveryInspector
    )

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory("scriptfx-inspector-project")

        ProjectTemplate.createProjectSkeleton(
            root,
            root.name
        )

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-inspector-data"
        )

        val versionStore = ProjectVersionStore(dataRoot)

        val journalStore = ProjectRestoreJournalStore(
            dataRoot
        )

        val inspector = ProjectRecoveryInspector(
            versionStore = versionStore,
            journalStore = journalStore
        )

        return TestContext(
            versionStore = versionStore,
            journalStore = journalStore,
            inspector = inspector
        )
    }

    private fun createWorkspace(project: File): File {
        return File(
            project.parentFile,
            ".scriptfx-restore-${UUID.randomUUID()}"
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
    fun `returns null when recovery journal does not exist`() {
        val project = createProject()
        val context = createContext()

        val result = context.inspector.inspect(project)

        assertNull(result)
    }

    @Test
    fun `inspects journal and verifies automatic backup`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.versionStore.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.versionStore.createVersion(
            project,
            "Automatic backup"
        )

        val workspace = createWorkspace(project)

        assertTrue(workspace.mkdirs())

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersion.id,
            workspace = workspace
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = backupVersion.id
        )

        val inspection = context.inspector.inspect(project)

        assertNotNull(inspection)

        assertEquals(
            ProjectRestoreJournalStore.State.BACKUP_CREATED,
            inspection.state
        )

        assertEquals(
            targetVersion.id,
            inspection.targetVersionId
        )

        assertEquals(
            backupVersion.id,
            inspection.backupVersionId
        )

        assertEquals(
            true,
            inspection.backupAvailable
        )

        assertEquals(
            workspace.absolutePath,
            inspection.workspacePath
        )

        assertTrue(inspection.workspaceExists)
        assertTrue(inspection.workspaceIsDirectory)

        // Диагностика не должна удалять журнал или workspace.
        assertNotNull(
            context.journalStore.read(project)
        )

        assertTrue(workspace.exists())
    }

    @Test
    fun `reports unavailable automatic backup`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.versionStore.createVersion(
            project,
            "Target version"
        )

        val missingBackupId =
            "${System.currentTimeMillis()}-${UUID.randomUUID()}"

        val workspace = createWorkspace(project)

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersion.id,
            workspace = workspace
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = missingBackupId
        )

        val inspection = context.inspector.inspect(project)

        assertNotNull(inspection)

        assertEquals(
            missingBackupId,
            inspection.backupVersionId
        )

        assertEquals(
            false,
            inspection.backupAvailable
        )

        assertFalse(inspection.workspaceExists)
        assertFalse(inspection.workspaceIsDirectory)
    }

    @Test
    fun `rejects workspace outside project parent`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.versionStore.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.versionStore.createVersion(
            project,
            "Automatic backup"
        )

        val outsideParent = createTempDirectory(
            "scriptfx-inspector-outside"
        )

        val outsideWorkspace = File(
            outsideParent,
            ".scriptfx-restore-${UUID.randomUUID()}"
        )

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersion.id,
            workspace = outsideWorkspace
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = backupVersion.id
        )

        assertFailsWith<IOException> {
            context.inspector.inspect(project)
        }

        // Ошибка диагностики не должна удалять Recovery Journal.
        assertNotNull(
            context.journalStore.read(project)
        )

        // Инспектор не должен создавать внешнюю временную папку.
        assertFalse(outsideWorkspace.exists())
    }
}