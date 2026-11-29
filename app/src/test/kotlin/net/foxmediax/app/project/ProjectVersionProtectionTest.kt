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
import kotlin.test.assertTrue

class ProjectVersionProtectionTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val dataRoot: File,
        val store: ProjectVersionStore,
        val journalStore: ProjectRestoreJournalStore
    )

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory(
            "scriptfx-version-protection-project"
        )

        File(
            root,
            "project.txt"
        ).writeText("project data")

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-version-protection-data"
        )

        val store = ProjectVersionStore(dataRoot)

        val journalStore = ProjectRestoreJournalStore(
            dataRoot
        )

        return TestContext(
            dataRoot = dataRoot,
            store = store,
            journalStore = journalStore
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
     * в указанном состоянии журнала.
     */
    private fun createJournal(
        project: File,
        context: TestContext,
        targetVersionId: String,
        backupVersionId: String,
        finalState: ProjectRestoreJournalStore.State =
            ProjectRestoreJournalStore.State.ROLLBACK_FAILED
    ): File {

        val workspace = createWorkspace(project)

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersionId,
            workspace = workspace
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        journal = context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = backupVersionId
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.REPLACING
        )

        when (finalState) {
            ProjectRestoreJournalStore.State.REPLACING -> Unit

            ProjectRestoreJournalStore.State.COMPLETED -> {
                journal = context.journalStore.update(
                    journal,
                    ProjectRestoreJournalStore.State.COMPLETED
                )
            }

            ProjectRestoreJournalStore.State.ROLLBACK_REQUIRED,
            ProjectRestoreJournalStore.State.ROLLBACK_FAILED -> {
                journal = context.journalStore.update(
                    journal,
                    finalState
                )
            }

            else -> error(
                "Неподдерживаемое состояние тестового журнала: $finalState"
            )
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
    // PROTECT AUTOMATIC BACKUP
    // =====================================================

    @Test
    fun `deleting automatic backup is blocked during recovery`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.store.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.store.createVersion(
            project,
            "Automatic backup"
        )

        createJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id
        )

        assertFailsWith<IOException> {
            context.store.deleteVersion(
                project,
                backupVersion.id
            )
        }

        assertTrue(
            context.store.verifyVersion(
                project,
                backupVersion.id
            )
        )

        assertTrue(
            backupVersion.id in
                    context.store.getRecoveryProtectedVersionIds(project)
        )
    }

    // =====================================================
    // PROTECT TARGET VERSION
    // =====================================================

    @Test
    fun `deleting target version is blocked during recovery`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.store.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.store.createVersion(
            project,
            "Automatic backup"
        )

        createJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id
        )

        assertFailsWith<IOException> {
            context.store.deleteVersion(
                project,
                targetVersion.id
            )
        }

        assertTrue(
            context.store.verifyVersion(
                project,
                targetVersion.id
            )
        )
    }

    // =====================================================
    // UNRELATED VERSION
    // =====================================================

    @Test
    fun `unrelated version can be deleted during recovery`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.store.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.store.createVersion(
            project,
            "Automatic backup"
        )

        val unrelatedVersion = context.store.createVersion(
            project,
            "Unrelated version"
        )

        createJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id
        )

        assertTrue(
            context.store.deleteVersion(
                project,
                unrelatedVersion.id
            )
        )

        assertFalse(
            context.store.listVersions(project)
                .any { it.id == unrelatedVersion.id }
        )

        assertTrue(
            context.store.verifyVersion(
                project,
                backupVersion.id
            )
        )

        assertTrue(
            context.store.verifyVersion(
                project,
                targetVersion.id
            )
        )
    }

    // =====================================================
    // COMPLETED OPERATION
    // =====================================================

    @Test
    fun `backup can be deleted after operation is completed`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.store.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.store.createVersion(
            project,
            "Automatic backup"
        )

        createJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id,
            finalState = ProjectRestoreJournalStore.State.COMPLETED
        )

        assertTrue(
            context.store.getRecoveryProtectedVersionIds(project).isEmpty()
        )

        assertTrue(
            context.store.deleteVersion(
                project,
                backupVersion.id
            )
        )
    }

    // =====================================================
    // CORRUPTED JOURNAL
    // =====================================================

    @Test
    fun `deletion is blocked when recovery journal is corrupted`() {
        val project = createProject()
        val context = createContext()

        val targetVersion = context.store.createVersion(
            project,
            "Target version"
        )

        val backupVersion = context.store.createVersion(
            project,
            "Automatic backup"
        )

        createJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id
        )

        val projectKey = java.security.MessageDigest
            .getInstance("SHA-256")
            .digest(
                project.canonicalPath.toByteArray(Charsets.UTF_8)
            )
            .joinToString("") {
                "%02x".format(it.toInt() and 0xFF)
            }

        val journalFile = File(
            File(
                File(
                    context.dataRoot,
                    "RestoreJournals"
                ),
                projectKey
            ),
            "journal.properties"
        )

        assertTrue(journalFile.isFile)

        journalFile.writeText(
            "this is not a valid recovery journal"
        )

        assertFailsWith<IOException> {
            context.store.deleteVersion(
                project,
                backupVersion.id
            )
        }

        // Повреждённый журнал не должен приводить к удалению архива.
        assertTrue(
            context.store.verifyVersion(
                project,
                backupVersion.id
            )
        )
    }
}