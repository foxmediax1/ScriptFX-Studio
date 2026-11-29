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

class ProjectEmergencyRecoveryTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val versionStore: ProjectVersionStore,
        val journalStore: ProjectRestoreJournalStore,
        val service: ProjectOpenRecoveryService
    )

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory(
            "scriptfx-emergency-project"
        )

        ProjectTemplate.createProjectSkeleton(
            root,
            root.name
        )

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-emergency-data"
        )

        val versionStore = ProjectVersionStore(dataRoot)

        val journalStore = ProjectRestoreJournalStore(
            dataRoot
        )

        val restoreService = ProjectVersionRestoreService(
            versionStore = versionStore,
            journalStore = journalStore
        )

        val inspector = ProjectRecoveryInspector(
            versionStore = versionStore,
            journalStore = journalStore
        )

        val service = ProjectOpenRecoveryService(
            projectService = ProjectService(),
            restoreService = restoreService,
            recoveryInspector = inspector
        )

        return TestContext(
            versionStore = versionStore,
            journalStore = journalStore,
            service = service
        )
    }

    private fun createWorkspace(project: File): File {
        return File(
            project.parentFile,
            ".scriptfx-restore-${UUID.randomUUID()}"
        )
    }

    /**
     * Создаёт незавершённую операцию восстановления
     * с указанным конечным аварийным состоянием.
     *
     * Важно: BACKUP_CREATED является самостоятельным
     * состоянием до начала замены файлов.
     *
     * Поэтому для него нельзя сначала переходить
     * в REPLACING, а затем пытаться вернуться назад.
     */
    private fun createFailedOperation(
        project: File,
        context: TestContext,
        backupVersionId: String,
        finalState: ProjectRestoreJournalStore.State =
            ProjectRestoreJournalStore.State.ROLLBACK_FAILED
    ): File {

        val targetVersion = context.versionStore.createVersion(
            project,
            "Target version"
        )

        val workspace = createWorkspace(project)

        assertTrue(workspace.mkdirs())

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersion.id,
            workspace = workspace
        )

        // PREPARING -> STAGED
        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        // STAGED -> BACKUP_CREATED
        journal = context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = backupVersionId
        )

        // Если нужен сценарий BACKUP_CREATED,
        // оставляем журнал в этом состоянии.
        if (
            finalState !=
            ProjectRestoreJournalStore.State.BACKUP_CREATED
        ) {

            // BACKUP_CREATED -> REPLACING
            journal = context.journalStore.update(
                journal,
                ProjectRestoreJournalStore.State.REPLACING
            )

            // При необходимости переводим журнал
            // в одно из аварийных состояний.
            if (
                finalState !=
                ProjectRestoreJournalStore.State.REPLACING
            ) {
                journal = context.journalStore.update(
                    journal,
                    finalState
                )
            }
        }

        return workspace
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    // =====================================================
    // SUCCESSFUL EMERGENCY RECOVERY
    // =====================================================

    @Test
    fun `retry emergency recovery restores project from automatic backup`() {
        val project = createProject()
        val context = createContext()

        val stateFile = File(
            project,
            "recovery-state.txt"
        )

        stateFile.writeText("initial state")

        context.versionStore.createVersion(
            project,
            "Target version"
        )

        stateFile.writeText("state before interrupted restore")

        val backupVersion = context.versionStore.createVersion(
            project,
            "Automatic backup"
        )

        val workspace = createFailedOperation(
            project = project,
            context = context,
            backupVersionId = backupVersion.id
        )

        stateFile.writeText("partially restored state")

        File(
            project,
            "partial-file.txt"
        ).writeText("temporary data")

        val result = context.service.retryEmergencyRecovery(
            project
        )

        assertEquals(
            project.canonicalFile,
            result.project.root.canonicalFile
        )

        assertNotNull(result.recovery)

        assertEquals(
            ProjectVersionRestoreService.RecoveryAction
                .RESTORED_PREVIOUS_STATE,
            result.recovery.action
        )

        assertEquals(
            backupVersion.id,
            result.recovery.backupVersionId
        )

        assertEquals(
            "state before interrupted restore",
            stateFile.readText()
        )

        assertFalse(
            File(
                project,
                "partial-file.txt"
            ).exists()
        )

        assertFalse(workspace.exists())

        assertNull(
            context.journalStore.read(project)
        )
    }

    // =====================================================
    // RETRY FROM ROLLBACK REQUIRED
    // =====================================================

    @Test
    fun `retry emergency recovery works from rollback required state`() {
        val project = createProject()
        val context = createContext()

        val stateFile = File(
            project,
            "recovery-state.txt"
        )

        stateFile.writeText("before crash")

        val backupVersion = context.versionStore.createVersion(
            project,
            "Automatic backup"
        )

        val workspace = createFailedOperation(
            project = project,
            context = context,
            backupVersionId = backupVersion.id,
            finalState =
                ProjectRestoreJournalStore.State.ROLLBACK_REQUIRED
        )

        stateFile.writeText("partial state")

        val result = context.service.retryEmergencyRecovery(
            project
        )

        assertEquals(
            "before crash",
            stateFile.readText()
        )

        assertEquals(
            ProjectVersionRestoreService.RecoveryAction
                .RESTORED_PREVIOUS_STATE,
            result.recovery?.action
        )

        assertFalse(workspace.exists())

        assertNull(
            context.journalStore.read(project)
        )
    }

    // =====================================================
    // MISSING JOURNAL
    // =====================================================

    @Test
    fun `retry emergency recovery rejects missing journal`() {
        val project = createProject()
        val context = createContext()

        val error = assertFailsWith<IOException> {
            context.service.retryEmergencyRecovery(project)
        }

        assertTrue(
            error.message.orEmpty().contains("отсутствует")
        )

        assertTrue(project.isDirectory)
    }

    // =====================================================
    // INVALID BACKUP
    // =====================================================

    @Test
    fun `retry emergency recovery rejects missing backup and preserves data`() {
        val project = createProject()
        val context = createContext()

        val stateFile = File(
            project,
            "recovery-state.txt"
        )

        stateFile.writeText("partial project state")

        val missingBackupId =
            "${System.currentTimeMillis()}-${UUID.randomUUID()}"

        val workspace = createFailedOperation(
            project = project,
            context = context,
            backupVersionId = missingBackupId
        )

        val error = assertFailsWith<IOException> {
            context.service.retryEmergencyRecovery(project)
        }

        assertTrue(
            error.message.orEmpty().contains("не найдена или повреждена")
        )

        assertEquals(
            "partial project state",
            stateFile.readText()
        )

        assertNotNull(
            context.journalStore.read(project)
        )

        assertTrue(workspace.exists())
    }

    // =====================================================
    // UNSUPPORTED JOURNAL STATE
    // =====================================================

    @Test
    fun `retry emergency recovery rejects backup created state`() {
        val project = createProject()
        val context = createContext()

        val stateFile = File(
            project,
            "recovery-state.txt"
        )

        stateFile.writeText("project state")

        val backupVersion = context.versionStore.createVersion(
            project,
            "Automatic backup"
        )

        val workspace = createFailedOperation(
            project = project,
            context = context,
            backupVersionId = backupVersion.id,
            finalState =
                ProjectRestoreJournalStore.State.BACKUP_CREATED
        )

        val error = assertFailsWith<IOException> {
            context.service.retryEmergencyRecovery(project)
        }

        assertTrue(
            error.message.orEmpty().contains("недоступно")
        )

        assertEquals(
            "project state",
            stateFile.readText()
        )

        assertNotNull(
            context.journalStore.read(project)
        )

        assertTrue(workspace.exists())
    }
}