
package net.foxmediax.app.npc

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Properties
import java.util.UUID

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NpcExportJournalStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private val sourceHash = "a".repeat(64)
    private val backupHash = "b".repeat(64)
    private val manifestNewHash = "c".repeat(64)

    private fun tempDir(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-journal-")
            .toFile()

        temporaryDirectories += directory
        return directory
    }

    private fun createRoot(): File {
        return File(tempDir(), "npc").apply {
            mkdirs()
        }
    }

    private fun createWorkspace(root: File): File {
        return File(
            root,
            ".scriptfx-npc-transaction-${UUID.randomUUID()}"
        ).apply {
            mkdirs()
        }
    }

    private fun createEntry(
        action: String = "UPDATE",
        targetPath: String = "npc/merchant/merchant.fxnpc"
    ): NpcExportJournalStore.Entry {
        return NpcExportJournalStore.Entry(
            targetPath = targetPath,
            action = action,
            stagedPath = if (action == "REMOVE") {
                null
            } else {
                "staged/$targetPath"
            },
            backupPath = if (action == "ADD") {
                null
            } else {
                "backup/$targetPath"
            },
            targetExisted = action != "ADD",
            sourceHash = if (action == "REMOVE") null else sourceHash,
            backupHash = if (action == "ADD") null else backupHash
        )
    }

    private fun createJournal(
        root: File,
        store: NpcExportJournalStore,
        entry: NpcExportJournalStore.Entry = createEntry()
    ): NpcExportJournalStore.Journal {
        val workspace = createWorkspace(root)

        return store.create(
            destinationRoot = root,
            workspace = workspace,
            entries = listOf(entry),
            manifestExisted = true,
            manifestNewHash = manifestNewHash,
            manifestBackupPath = "backup/manifest.backup",
            manifestBackupHash = backupHash
        )
    }

    private fun moveToApplying(
        root: File,
        store: NpcExportJournalStore
    ): NpcExportJournalStore.Journal {
        var journal = createJournal(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.STAGED
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.APPLYING
        )

        return journal
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }
        temporaryDirectories.clear()
    }

    @Test
    fun `journal survives store recreation`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        val created = createJournal(root, store)
        val loaded = NpcExportJournalStore().read(root)

        assertNotNull(loaded)
        assertEquals(created.operationId, loaded.operationId)
        assertEquals(created.destinationRoot, loaded.destinationRoot)
        assertEquals(created.workspacePath, loaded.workspacePath)
        assertEquals(created.state, loaded.state)
        assertEquals(created.entries, loaded.entries)
        assertEquals(created.manifestBackupHash, loaded.manifestBackupHash)
        assertEquals(created.manifestNewHash, loaded.manifestNewHash)
    }

    @Test
    fun `journal starts in preparing state`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        val journal = createJournal(root, store)

        assertEquals(
            NpcExportJournalStore.State.PREPARING,
            journal.state
        )

        assertEquals(
            NpcExportJournalStore.State.PREPARING,
            store.read(root)?.state
        )
    }

    @Test
    fun `journal state transitions are persisted`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = createJournal(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.STAGED
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.APPLYING
        )

        val loaded = store.read(root)

        assertNotNull(loaded)
        assertEquals(journal.operationId, loaded.operationId)
        assertEquals(
            NpcExportJournalStore.State.APPLYING,
            loaded.state
        )
    }

    @Test
    fun `rollback failure can be retried`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = moveToApplying(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLBACK_REQUIRED
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLBACK_FAILED
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLBACK_REQUIRED
        )

        assertEquals(
            NpcExportJournalStore.State.ROLLBACK_REQUIRED,
            journal.state
        )
    }

    @Test
    fun `completed state is terminal`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = moveToApplying(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.COMPLETED
        )

        assertFailsWith<IOException> {
            store.update(
                journal,
                NpcExportJournalStore.State.ROLLBACK_REQUIRED
            )
        }
    }

    @Test
    fun `rolled back state is terminal`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = moveToApplying(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLBACK_REQUIRED
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLED_BACK
        )

        assertEquals(
            NpcExportJournalStore.State.ROLLED_BACK,
            journal.state
        )

        assertFailsWith<IOException> {
            store.update(
                journal,
                NpcExportJournalStore.State.ROLLBACK_REQUIRED
            )
        }
    }

    @Test
    fun `invalid state transition is rejected`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        val journal = createJournal(root, store)

        assertFailsWith<IOException> {
            store.update(
                journal,
                NpcExportJournalStore.State.APPLYING
            )
        }

        assertEquals(
            NpcExportJournalStore.State.PREPARING,
            store.read(root)?.state
        )
    }

    @Test
    fun `existing journal cannot be overwritten`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        val original = createJournal(root, store)

        assertFailsWith<IOException> {
            store.create(
                destinationRoot = root,
                workspace = createWorkspace(root),
                entries = listOf(createEntry()),
                manifestExisted = true,
                manifestNewHash = manifestNewHash,
                manifestBackupPath = "backup/manifest.backup",
                manifestBackupHash = backupHash
            )
        }

        assertEquals(
            original.operationId,
            store.read(root)?.operationId
        )
    }

    @Test
    fun `stale journal snapshot cannot update current journal`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        val original = createJournal(root, store)

        store.update(
            original,
            NpcExportJournalStore.State.STAGED
        )

        assertFailsWith<IOException> {
            store.update(
                original,
                NpcExportJournalStore.State.STAGED
            )
        }

        assertEquals(
            NpcExportJournalStore.State.STAGED,
            store.read(root)?.state
        )
    }

    @Test
    fun `journal rejects path traversal`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        assertFailsWith<IOException> {
            store.create(
                destinationRoot = root,
                workspace = createWorkspace(root),
                entries = listOf(
                    createEntry(
                        targetPath = "npc/../../outside.fxnpc"
                    )
                ),
                manifestExisted = true,
                manifestNewHash = manifestNewHash,
                manifestBackupPath = "backup/manifest.backup",
                manifestBackupHash = backupHash
            )
        }

        assertNull(store.read(root))
    }

    @Test
    fun `journal rejects workspace outside destination root`() {
        val root = createRoot()
        val store = NpcExportJournalStore()
        val outside = File(tempDir(), "outside").apply {
            mkdirs()
        }

        assertFailsWith<IOException> {
            store.create(
                destinationRoot = root,
                workspace = File(
                    outside,
                    ".scriptfx-npc-transaction-${UUID.randomUUID()}"
                ),
                entries = emptyList(),
                manifestExisted = false,
                manifestNewHash = manifestNewHash
            )
        }
    }

    @Test
    fun `add entry cannot claim existing target`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        assertFailsWith<IOException> {
            store.create(
                destinationRoot = root,
                workspace = createWorkspace(root),
                entries = listOf(
                    NpcExportJournalStore.Entry(
                        targetPath = "npc/merchant/merchant.fxnpc",
                        action = "ADD",
                        stagedPath = "staged/npc/merchant/merchant.fxnpc",
                        backupPath = null,
                        targetExisted = true,
                        sourceHash = sourceHash,
                        backupHash = null
                    )
                ),
                manifestExisted = false,
                manifestNewHash = manifestNewHash
            )
        }
    }

    @Test
    fun `corrupted journal is rejected`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        createJournal(root, store)

        val journalFile = File(
            root,
            NpcExportJournalStore.JOURNAL_FILE
        )

        val properties = Properties()

        journalFile.inputStream().use {
            properties.load(it)
        }

        properties.setProperty("state", "UNKNOWN_STATE")

        journalFile.outputStream().use {
            properties.store(it, "corrupted test")
        }

        assertFailsWith<IOException> {
            store.read(root)
        }
    }

    @Test
    fun `delete refuses unfinished transaction`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        createJournal(root, store)

        assertFailsWith<IOException> {
            store.delete(root)
        }

        assertTrue(
            File(root, NpcExportJournalStore.JOURNAL_FILE).isFile
        )
    }

    @Test
    fun `completed journal can be deleted`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = moveToApplying(root, store)

        store.update(
            journal,
            NpcExportJournalStore.State.COMPLETED
        )

        assertTrue(store.delete(root))
        assertNull(store.read(root))
        assertFalse(
            File(root, NpcExportJournalStore.JOURNAL_FILE).exists()
        )
    }

    @Test
    fun `rolled back journal can be deleted`() {
        val root = createRoot()
        val store = NpcExportJournalStore()

        var journal = moveToApplying(root, store)

        journal = store.update(
            journal,
            NpcExportJournalStore.State.ROLLBACK_REQUIRED
        )

        store.update(
            journal,
            NpcExportJournalStore.State.ROLLED_BACK
        )

        assertTrue(store.delete(root))
        assertNull(store.read(root))
        assertFalse(
            File(root, NpcExportJournalStore.JOURNAL_FILE).exists()
        )
    }

    @Test
    fun `missing journal returns null`() {
        val root = createRoot()

        assertNull(
            NpcExportJournalStore().read(root)
        )
    }
}
