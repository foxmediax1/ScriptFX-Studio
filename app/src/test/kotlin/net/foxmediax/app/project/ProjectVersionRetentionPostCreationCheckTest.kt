package net.foxmediax.app.project

import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectVersionRetentionPostCreationCheckTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val store: ProjectVersionStore,
        val journalStore: ProjectRestoreJournalStore,
        val retentionService: ProjectVersionRetentionService
    )

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory(
            "scriptfx-post-retention-project"
        )

        File(root, "state.txt").writeText("Initial state")

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-post-retention-data"
        )

        val journalStore = ProjectRestoreJournalStore(dataRoot)

        val store = ProjectVersionStore(
            dataRoot = dataRoot,
            journalStore = journalStore
        )

        return TestContext(
            store = store,
            journalStore = journalStore,
            retentionService = ProjectVersionRetentionService(store)
        )
    }

    private fun createVersions(
        project: File,
        context: TestContext,
        count: Int
    ): List<ProjectVersionStore.VersionInfo> {

        val versions = mutableListOf<ProjectVersionStore.VersionInfo>()

        repeat(count) { index ->

            File(project, "state.txt").writeText(
                "Project state $index\n" +
                        "Content ${"x".repeat(300 + index * 100)}"
            )

            versions += context.store.createVersion(
                projectRoot = project,
                name = "Version $index"
            )

            Thread.sleep(5)
        }

        return versions
    }

    private fun createRecoveryJournal(
        project: File,
        context: TestContext,
        targetVersionId: String,
        backupVersionId: String
    ) {
        val workspace = File(
            project.parentFile,
            ".scriptfx-restore-${UUID.randomUUID()}"
        )

        var journal = context.journalStore.create(
            projectRoot = project,
            targetVersionId = targetVersionId,
            workspace = workspace
        )

        journal = context.journalStore.update(
            journal,
            ProjectRestoreJournalStore.State.STAGED
        )

        context.journalStore.update(
            journal,
            state = ProjectRestoreJournalStore.State.BACKUP_CREATED,
            backupVersionId = backupVersionId
        )
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    // =====================================================
    // CLEANUP IS RECOMMENDED
    // =====================================================

    @Test
    fun `post creation check requests review when old versions should be deleted`() {
        val project = createProject()
        val context = createContext()

        val versions = createVersions(
            project = project,
            context = context,
            count = 3
        )

        val policy = ProjectVersionRetentionService.Policy(
            keepLatestCount = 2,
            maxTotalArchiveBytes = 1L
        )

        val result = context.retentionService.checkAfterVersionCreated(
            projectRoot = project,
            policy = policy
        )

        assertTrue(result.requiresUserReview)

        assertEquals(
            3,
            result.plan.totalVersionCount
        )

        assertTrue(
            result.plan.versionsToDelete.any {
                it.id == versions.first().id
            }
        )

        // Проверка политики не удаляет файлы самостоятельно.
        assertEquals(
            3,
            context.store.listVersions(project).size
        )

        versions.forEach { version ->
            assertTrue(
                context.store.verifyVersion(
                    project,
                    version.id
                )
            )
        }
    }

    // =====================================================
    // POLICY IS SATISFIED
    // =====================================================

    @Test
    fun `post creation check does not request review when policy is satisfied`() {
        val project = createProject()
        val context = createContext()

        createVersions(
            project = project,
            context = context,
            count = 2
        )

        val result = context.retentionService.checkAfterVersionCreated(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 10,
                maxTotalArchiveBytes = Long.MAX_VALUE
            )
        )

        assertFalse(result.requiresUserReview)

        assertTrue(
            result.plan.versionsToDelete.isEmpty()
        )

        assertFalse(
            result.plan.exceedsBudgetAfterCleanup
        )

        assertEquals(
            2,
            context.store.listVersions(project).size
        )
    }

    // =====================================================
    // RECOVERY PROTECTION
    // =====================================================

    @Test
    fun `post creation check warns when protected versions exceed budget`() {
        val project = createProject()
        val context = createContext()

        val versions = createVersions(
            project = project,
            context = context,
            count = 2
        )

        createRecoveryJournal(
            project = project,
            context = context,
            targetVersionId = versions.first().id,
            backupVersionId = versions.last().id
        )

        val result = context.retentionService.checkAfterVersionCreated(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 1,
                maxTotalArchiveBytes = 1L
            )
        )

        assertTrue(result.requiresUserReview)

        assertTrue(
            result.plan.versionsToDelete.isEmpty()
        )

        assertTrue(
            result.plan.exceedsBudgetAfterCleanup
        )

        assertEquals(
            2,
            result.plan.protectedVersionCount
        )

        // Защищённые версии остаются на месте.
        assertEquals(
            2,
            context.store.listVersions(project).size
        )

        versions.forEach { version ->
            assertTrue(
                context.store.verifyVersion(
                    project,
                    version.id
                )
            )
        }
    }
}