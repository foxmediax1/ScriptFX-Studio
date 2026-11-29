package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProjectVersionRetentionServiceTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val dataRoot: File,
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
            "scriptfx-retention-project"
        )

        File(
            root,
            "state.txt"
        ).writeText("initial state")

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-retention-data"
        )

        val journalStore = ProjectRestoreJournalStore(
            dataRoot
        )

        val store = ProjectVersionStore(
            dataRoot = dataRoot,
            journalStore = journalStore
        )

        val retentionService = ProjectVersionRetentionService(
            versionStore = store
        )

        return TestContext(
            dataRoot = dataRoot,
            store = store,
            journalStore = journalStore,
            retentionService = retentionService
        )
    }

    private fun createVersions(
        project: File,
        context: TestContext,
        count: Int
    ): List<ProjectVersionStore.VersionInfo> {

        val result = mutableListOf<ProjectVersionStore.VersionInfo>()

        repeat(count) { index ->

            File(
                project,
                "state.txt"
            ).writeText(
                "Project state $index\n" +
                        "x".repeat(100 + index * 30)
            )

            result += context.store.createVersion(
                projectRoot = project,
                name = "Version $index"
            )

            // Разделяем временные метки создания версий.
            Thread.sleep(3)
        }

        return result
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

    private fun newestFirst(
        versions: List<ProjectVersionStore.VersionInfo>
    ): List<ProjectVersionStore.VersionInfo> {
        return versions.sortedWith(
            compareByDescending<ProjectVersionStore.VersionInfo> {
                it.createdAtMillis
            }.thenByDescending {
                it.id
            }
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
    // KEEP LATEST VERSIONS
    // =====================================================

    @Test
    fun `plan keeps latest versions and selects oldest versions`() {
        val project = createProject()
        val context = createContext()

        val created = createVersions(
            project,
            context,
            count = 5
        )

        val ordered = newestFirst(created)
        val latest = ordered.take(2)

        val latestBytes = latest.sumOf {
            it.archiveSize
        }

        val plan = context.retentionService.createPlan(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 2,
                maxTotalArchiveBytes = latestBytes
            )
        )

        val latestIds = latest.map {
            it.id
        }.toSet()

        assertEquals(
            3,
            plan.versionsToDeleteCount
        )

        assertTrue(
            plan.versionsToDelete.all {
                it.id !in latestIds
            }
        )

        assertTrue(
            plan.versionsToDelete.all {
                it.createdAtMillis <= latest.last().createdAtMillis
            }
        )

        assertEquals(
            2,
            plan.projectedVersionCount
        )

        assertEquals(
            latestBytes,
            plan.projectedArchiveBytes
        )

        assertFalse(
            plan.exceedsBudgetAfterCleanup
        )

        // Создание плана не должно ничего удалять.
        assertEquals(
            5,
            context.store.listVersions(project).size
        )
    }

    // =====================================================
    // PROTECTED VERSIONS
    // =====================================================

    @Test
    fun `plan preserves versions protected by recovery journal`() {
        val project = createProject()
        val context = createContext()

        val created = createVersions(
            project,
            context,
            count = 5
        )

        val ordered = newestFirst(created)

        val targetVersion = ordered.last()
        val backupVersion = ordered[ordered.lastIndex - 1]

        createRecoveryJournal(
            project = project,
            context = context,
            targetVersionId = targetVersion.id,
            backupVersionId = backupVersion.id
        )

        val protectedIds = setOf(
            targetVersion.id,
            backupVersion.id
        )

        val plan = context.retentionService.createPlan(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 1,
                maxTotalArchiveBytes = 1L
            )
        )

        assertTrue(
            plan.versionsToDelete.none {
                it.id in protectedIds
            }
        )

        assertEquals(
            2,
            plan.protectedVersionCount
        )

        assertTrue(
            plan.exceedsBudgetAfterCleanup
        )

        // План не изменяет версии.
        assertEquals(
            5,
            context.store.listVersions(project).size
        )
    }

    // =====================================================
    // CLEANUP
    // =====================================================

    @Test
    fun `cleanup deletes only versions from approved plan`() {
        val project = createProject()
        val context = createContext()

        val created = createVersions(
            project,
            context,
            count = 5
        )

        val ordered = newestFirst(created)
        val latest = ordered.take(2)

        val latestBytes = latest.sumOf {
            it.archiveSize
        }

        val plan = context.retentionService.createPlan(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 2,
                maxTotalArchiveBytes = latestBytes
            )
        )

        val approvedIds = plan.versionsToDelete
            .map {
                it.id
            }
            .toSet()

        val result = context.retentionService.cleanup(
            projectRoot = project,
            approvedPlan = plan
        )

        assertEquals(
            approvedIds,
            result.deletedVersions.map {
                it.id
            }.toSet()
        )

        assertEquals(
            3,
            result.deletedCount
        )

        assertTrue(
            result.skippedVersions.isEmpty()
        )

        assertEquals(
            2,
            context.store.listVersions(project).size
        )

        assertTrue(
            latest.all { version ->
                context.store.verifyVersion(
                    project,
                    version.id
                )
            }
        )

        assertEquals(
            2,
            result.remainingPlan.totalVersionCount
        )

        assertFalse(
            result.remainingPlan.exceedsBudgetAfterCleanup
        )
    }

    // =====================================================
    // STALE APPROVAL
    // =====================================================

    @Test
    fun `cleanup does not delete version protected after preview`() {
        val project = createProject()
        val context = createContext()

        val created = createVersions(
            project,
            context,
            count = 5
        )

        val ordered = newestFirst(created)
        val latest = ordered.take(2)

        val latestBytes = latest.sumOf {
            it.archiveSize
        }

        val approvedPlan = context.retentionService.createPlan(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 2,
                maxTotalArchiveBytes = latestBytes
            )
        )

        val newlyProtected = approvedPlan.versionsToDelete.first()

        val anotherBackup = created.first {
            it.id != newlyProtected.id
        }

        /*
         * Имитируем ситуацию, когда после показа окна
         * подтверждения появилась незавершённая операция,
         * использующая одну из запланированных версий.
         */
        createRecoveryJournal(
            project = project,
            context = context,
            targetVersionId = newlyProtected.id,
            backupVersionId = anotherBackup.id
        )

        val result = context.retentionService.cleanup(
            projectRoot = project,
            approvedPlan = approvedPlan
        )

        assertTrue(
            result.skippedVersions.any {
                it.version.id == newlyProtected.id
            }
        )

        assertTrue(
            context.store.verifyVersion(
                project,
                newlyProtected.id
            )
        )

        assertTrue(
            context.store.verifyVersion(
                project,
                anotherBackup.id
            )
        )

        assertNotNull(
            context.journalStore.read(project)
        )
    }

    // =====================================================
    // CORRUPTED JOURNAL
    // =====================================================

    @Test
    fun `plan refuses cleanup when recovery journal is corrupted`() {
        val project = createProject()
        val context = createContext()

        val created = createVersions(
            project,
            context,
            count = 3
        )

        createRecoveryJournal(
            project = project,
            context = context,
            targetVersionId = created[0].id,
            backupVersionId = created[1].id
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
            "corrupted recovery journal"
        )

        assertFailsWith<IOException> {
            context.retentionService.createPlan(project)
        }

        // Все архивы должны остаться нетронутыми.
        assertEquals(
            3,
            context.store.listVersions(project).size
        )

        created.forEach { version ->
            assertTrue(
                context.store.verifyVersion(
                    project,
                    version.id
                )
            )
        }
    }

    // =====================================================
    // PROJECT VALIDATION
    // =====================================================

    @Test
    fun `cleanup rejects plan from another project`() {
        val projectA = createProject()
        val projectB = createProject()
        val context = createContext()

        createVersions(
            projectA,
            context,
            count = 3
        )

        val plan = context.retentionService.createPlan(
            projectRoot = projectA,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 1,
                maxTotalArchiveBytes = 1L
            )
        )

        assertFailsWith<IOException> {
            context.retentionService.cleanup(
                projectRoot = projectB,
                approvedPlan = plan
            )
        }

        assertEquals(
            3,
            context.store.listVersions(projectA).size
        )

        assertTrue(
            context.store.listVersions(projectB).isEmpty()
        )
    }
}