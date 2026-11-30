package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectVersionMaintenanceHistoryStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private data class TestContext(
        val dataRoot: File,
        val versionStore: ProjectVersionStore,
        val journalStore: ProjectRestoreJournalStore,
        val retentionService: ProjectVersionRetentionService,
        val historyStore: ProjectVersionMaintenanceHistoryStore
    )

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createProject(): File {
        val root = createTempDirectory(
            "scriptfx-maintenance-history-project"
        )

        File(root, "state.txt").writeText("Initial state")

        return root
    }

    private fun createContext(): TestContext {
        val dataRoot = createTempDirectory(
            "scriptfx-maintenance-history-data"
        )

        val journalStore = ProjectRestoreJournalStore(dataRoot)

        val versionStore = ProjectVersionStore(
            dataRoot = dataRoot,
            journalStore = journalStore
        )

        return TestContext(
            dataRoot = dataRoot,
            versionStore = versionStore,
            journalStore = journalStore,
            retentionService = ProjectVersionRetentionService(versionStore),
            historyStore = ProjectVersionMaintenanceHistoryStore(dataRoot)
        )
    }

    private fun createVersions(
        project: File,
        context: TestContext,
        count: Int
    ): List<ProjectVersionStore.VersionInfo> {
        val result = mutableListOf<ProjectVersionStore.VersionInfo>()

        repeat(count) { index ->
            File(project, "state.txt").writeText(
                "Project state $index\n${"x".repeat(300 + index * 100)}"
            )

            result += context.versionStore.createVersion(
                projectRoot = project,
                name = "Version $index"
            )

            Thread.sleep(5)
        }

        return result
    }

    private fun historyFile(
        dataRoot: File,
        project: File
    ): File {
        val digest = MessageDigest
            .getInstance("SHA-256")
            .digest(
                project.canonicalPath.toByteArray(StandardCharsets.UTF_8)
            )

        val projectKey = digest.joinToString("") {
            "%02x".format(it.toInt() and 0xFF)
        }

        return File(
            File(
                File(dataRoot, "ProjectVersionMaintenanceHistory"),
                projectKey
            ),
            "history.json"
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
    // EMPTY HISTORY
    // =====================================================

    @Test
    fun `missing history returns empty list without creating files`() {
        val project = createProject()
        val context = createContext()

        val entries = context.historyStore.load(project)

        assertTrue(entries.isEmpty())

        assertFalse(
            historyFile(
                context.dataRoot,
                project
            ).exists()
        )
    }

    // =====================================================
    // POLICY CHECK
    // =====================================================

    @Test
    fun `policy check is recorded without deleting versions`() {
        val project = createProject()
        val context = createContext()

        val versions = createVersions(
            project,
            context,
            count = 3
        )

        val check = context.retentionService.checkAfterVersionCreated(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 1,
                maxTotalArchiveBytes = 1L
            )
        )

        val entry = context.historyStore.recordPolicyCheck(
            projectRoot = project,
            check = check,
            trigger =
                ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Operation.POLICY_CHECK,
            entry.operation
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED,
            entry.trigger
        )

        assertEquals(3, entry.versionCountBefore)
        assertEquals(3, entry.versionCountAfter)

        assertEquals(
            check.plan.versionsToDeleteCount,
            entry.candidateVersionCount
        )

        assertEquals(0, entry.deletedVersionCount)
        assertEquals(0, entry.skippedVersionCount)
        assertEquals(0L, entry.bytesReleased)

        assertTrue(entry.reason.isNotBlank())

        assertEquals(
            3,
            context.versionStore.listVersions(project).size
        )

        versions.forEach { version ->
            assertTrue(
                context.versionStore.verifyVersion(
                    project,
                    version.id
                )
            )
        }
    }

    // =====================================================
    // CLEANUP
    // =====================================================

    @Test
    fun `cleanup records actual deleted versions and released bytes`() {
        val project = createProject()
        val context = createContext()

        createVersions(
            project,
            context,
            count = 4
        )

        val plan = context.retentionService.createPlan(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 1,
                maxTotalArchiveBytes = 1L
            )
        )

        val result = context.retentionService.cleanup(
            projectRoot = project,
            approvedPlan = plan
        )

        val entry = context.historyStore.recordCleanup(
            projectRoot = project,
            approvedPlan = plan,
            result = result
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Operation.CLEANUP,
            entry.operation
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Trigger.USER_CONFIRMED_CLEANUP,
            entry.trigger
        )

        assertEquals(
            result.deletedCount,
            entry.deletedVersionCount
        )

        assertEquals(
            result.skippedVersions.size,
            entry.skippedVersionCount
        )

        assertEquals(
            result.releasedBytes,
            entry.bytesReleased
        )

        assertEquals(
            plan.totalVersionCount,
            entry.versionCountBefore
        )

        assertEquals(
            result.remainingPlan.totalVersionCount,
            entry.versionCountAfter
        )

        assertTrue(
            entry.archiveBytesAfter <= entry.archiveBytesBefore
        )
    }

    // =====================================================
    // MANUAL DELETION
    // =====================================================

    @Test
    fun `manual deletion is recorded with released archive size`() {
        val project = createProject()
        val context = createContext()

        val versions = createVersions(
            project,
            context,
            count = 2
        )

        val versionToDelete = versions.first()

        val beforeBytes = versions.sumOf {
            it.archiveSize
        }

        assertTrue(
            context.versionStore.deleteVersion(
                project,
                versionToDelete.id
            )
        )

        val remaining = context.versionStore.listVersions(project)

        val afterBytes = remaining.sumOf {
            it.archiveSize
        }

        val entry = context.historyStore.recordManualDeletion(
            projectRoot = project,
            version = versionToDelete,
            versionCountBefore = versions.size,
            archiveBytesBefore = beforeBytes,
            versionCountAfter = remaining.size,
            archiveBytesAfter = afterBytes
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Operation.MANUAL_DELETE,
            entry.operation
        )

        assertEquals(1, entry.candidateVersionCount)
        assertEquals(1, entry.deletedVersionCount)
        assertEquals(0, entry.skippedVersionCount)

        assertEquals(
            (beforeBytes - afterBytes).coerceAtLeast(0L),
            entry.bytesReleased
        )
    }

    // =====================================================
    // PERSISTENCE
    // =====================================================

    @Test
    fun `history survives store recreation`() {
        val project = createProject()
        val context = createContext()

        createVersions(
            project,
            context,
            count = 2
        )

        val check = context.retentionService.checkAfterVersionCreated(
            projectRoot = project,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 10,
                maxTotalArchiveBytes = Long.MAX_VALUE
            )
        )

        context.historyStore.recordPolicyCheck(
            projectRoot = project,
            check = check,
            trigger =
                ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED
        )

        val secondStore = ProjectVersionMaintenanceHistoryStore(
            context.dataRoot
        )

        val entries = secondStore.load(project)

        assertEquals(1, entries.size)

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED,
            entries.first().trigger
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Operation.POLICY_CHECK,
            entries.first().operation
        )
    }

    // =====================================================
    // PROJECT ISOLATION
    // =====================================================

    @Test
    fun `histories of different projects are isolated`() {
        val projectA = createProject()
        val projectB = createProject()
        val context = createContext()

        createVersions(projectA, context, 1)
        createVersions(projectB, context, 2)

        val checkA = context.retentionService.checkAfterVersionCreated(
            projectRoot = projectA,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 10,
                maxTotalArchiveBytes = Long.MAX_VALUE
            )
        )

        val checkB = context.retentionService.checkAfterVersionCreated(
            projectRoot = projectB,
            policy = ProjectVersionRetentionService.Policy(
                keepLatestCount = 10,
                maxTotalArchiveBytes = Long.MAX_VALUE
            )
        )

        context.historyStore.recordPolicyCheck(
            projectRoot = projectA,
            check = checkA,
            trigger =
                ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED
        )

        context.historyStore.recordPolicyCheck(
            projectRoot = projectB,
            check = checkB,
            trigger =
                ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED
        )

        val entriesA = context.historyStore.load(projectA)
        val entriesB = context.historyStore.load(projectB)

        assertEquals(1, entriesA.size)
        assertEquals(1, entriesB.size)

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED,
            entriesA.single().trigger
        )

        assertEquals(
            ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED,
            entriesB.single().trigger
        )
    }

    // =====================================================
    // CORRUPTED HISTORY
    // =====================================================

    @Test
    fun `corrupted history is rejected and preserved`() {
        val project = createProject()
        val context = createContext()

        createVersions(project, context, 1)

        val check = context.retentionService.checkAfterVersionCreated(
            projectRoot = project
        )

        context.historyStore.recordPolicyCheck(
            projectRoot = project,
            check = check,
            trigger =
                ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED
        )

        val file = historyFile(
            context.dataRoot,
            project
        )

        assertTrue(file.isFile)

        val corruptedContent = "not a valid history document"
        file.writeText(corruptedContent)

        assertFailsWith<IOException> {
            context.historyStore.load(project)
        }

        assertEquals(
            corruptedContent,
            file.readText()
        )

        assertFailsWith<IOException> {
            context.historyStore.recordPolicyCheck(
                projectRoot = project,
                check = check,
                trigger =
                    ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED
            )
        }

        assertEquals(
            corruptedContent,
            file.readText()
        )
    }
}