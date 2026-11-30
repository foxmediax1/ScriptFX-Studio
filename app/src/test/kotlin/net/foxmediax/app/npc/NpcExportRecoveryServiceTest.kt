
package net.foxmediax.app.npc

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NpcExportRecoveryServiceTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun tempDir(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-recovery-")
            .toFile()

        temporaryDirectories += directory
        return directory
    }

    private fun createRoot(): File {
        return File(tempDir(), "npc").apply {
            mkdirs()
        }
    }

    private fun hash(text: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun write(
        root: File,
        relativePath: String,
        content: String
    ): File {
        return File(root, relativePath).apply {
            parentFile.mkdirs()
            writeText(content)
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

    private fun createApplyingJournal(
        root: File,
        workspace: File,
        entries: List<NpcExportJournalStore.Entry>,
        manifestExisted: Boolean,
        manifestBackupHash: String?,
        manifestNewHash: String
    ) {
        val store = NpcExportJournalStore()

        var journal = store.create(
            destinationRoot = root,
            workspace = workspace,
            entries = entries,
            manifestExisted = manifestExisted,
            manifestNewHash = manifestNewHash,
            manifestBackupPath = if (manifestExisted) {
                "backup/manifest.backup"
            } else {
                null
            },
            manifestBackupHash = manifestBackupHash
        )

        journal = store.update(
            journal,
            NpcExportJournalStore.State.STAGED
        )

        store.update(
            journal,
            NpcExportJournalStore.State.APPLYING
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
    fun `update transaction restores original file and manifest`() {
        val root = createRoot()
        val workspace = createWorkspace(root)

        val targetPath = "npc/merchant/merchant.fxnpc"
        val backupPath = "backup/$targetPath"

        val originalNpc = """{"id":"merchant","displayName":"Old"}"""
        val updatedNpc = """{"id":"merchant","displayName":"New"}"""

        val originalManifest = """{"version":1,"managedFiles":{}}"""
        val updatedManifest = """{"version":1,"managedFiles":{"npc/merchant/merchant.fxnpc":"${hash(updatedNpc)}"}}"""

        val target = write(
            root,
            "merchant/merchant.fxnpc",
            updatedNpc
        )

        val backup = write(
            workspace,
            backupPath,
            originalNpc
        )

        val manifest = write(
            root,
            ".scriptfx-studio-npc-export-manifest.json",
            updatedManifest
        )

        write(
            workspace,
            "backup/manifest.backup",
            originalManifest
        )

        createApplyingJournal(
            root = root,
            workspace = workspace,
            entries = listOf(
                NpcExportJournalStore.Entry(
                    targetPath = targetPath,
                    action = "UPDATE",
                    stagedPath = "staged/$targetPath",
                    backupPath = backupPath,
                    targetExisted = true,
                    sourceHash = hash(updatedNpc),
                    backupHash = hash(originalNpc)
                )
            ),
            manifestExisted = true,
            manifestBackupHash = hash(originalManifest),
            manifestNewHash = hash(updatedManifest)
        )

        assertTrue(backup.isFile)

        val result = NpcExportRecoveryService.recover(root)

        assertTrue(result.success, result.message)
        assertTrue(result.recovered)
        assertEquals(originalNpc, target.readText())
        assertEquals(originalManifest, manifest.readText())
        assertNull(NpcExportJournalStore().read(root))
        assertFalse(workspace.exists())
    }

    @Test
    fun `add transaction removes newly exported file and new manifest`() {
        val root = createRoot()
        val workspace = createWorkspace(root)

        val targetPath = "npc/villager/villager.fxnpc"
        val newNpc = """{"id":"villager","displayName":"Villager"}"""
        val newManifest = """{"version":1,"managedFiles":{"npc/villager/villager.fxnpc":"${hash(newNpc)}"}}"""

        val target = write(
            root,
            "villager/villager.fxnpc",
            newNpc
        )

        write(
            root,
            ".scriptfx-studio-npc-export-manifest.json",
            newManifest
        )

        createApplyingJournal(
            root = root,
            workspace = workspace,
            entries = listOf(
                NpcExportJournalStore.Entry(
                    targetPath = targetPath,
                    action = "ADD",
                    stagedPath = "staged/$targetPath",
                    backupPath = null,
                    targetExisted = false,
                    sourceHash = hash(newNpc),
                    backupHash = null
                )
            ),
            manifestExisted = false,
            manifestBackupHash = null,
            manifestNewHash = hash(newManifest)
        )

        val result = NpcExportRecoveryService.recover(root)

        assertTrue(result.success, result.message)
        assertTrue(result.recovered)
        assertFalse(target.exists())
        assertFalse(
            File(
                root,
                ".scriptfx-studio-npc-export-manifest.json"
            ).exists()
        )
        assertNull(NpcExportJournalStore().read(root))
    }

    @Test
    fun `manual modification is preserved and journal remains for retry`() {
        val root = createRoot()
        val workspace = createWorkspace(root)

        val targetPath = "npc/merchant/merchant.fxnpc"
        val originalNpc = """{"id":"merchant","displayName":"Old"}"""
        val updatedNpc = """{"id":"merchant","displayName":"New"}"""
        val manualNpc = """{"id":"merchant","displayName":"Manual edit"}"""

        val originalManifest = """{"version":1,"managedFiles":{}}"""
        val updatedManifest = """{"version":1,"managedFiles":{"npc/merchant/merchant.fxnpc":"${hash(updatedNpc)}"}}"""

        val target = write(
            root,
            "merchant/merchant.fxnpc",
            manualNpc
        )

        write(
            workspace,
            "backup/$targetPath",
            originalNpc
        )

        write(
            workspace,
            "backup/manifest.backup",
            originalManifest
        )

        write(
            root,
            ".scriptfx-studio-npc-export-manifest.json",
            updatedManifest
        )

        createApplyingJournal(
            root = root,
            workspace = workspace,
            entries = listOf(
                NpcExportJournalStore.Entry(
                    targetPath = targetPath,
                    action = "UPDATE",
                    stagedPath = "staged/$targetPath",
                    backupPath = "backup/$targetPath",
                    targetExisted = true,
                    sourceHash = hash(updatedNpc),
                    backupHash = hash(originalNpc)
                )
            ),
            manifestExisted = true,
            manifestBackupHash = hash(originalManifest),
            manifestNewHash = hash(updatedManifest)
        )

        val result = NpcExportRecoveryService.recover(root)

        assertFalse(result.success)
        assertFalse(result.recovered)
        assertTrue(result.message.contains("не удалось", ignoreCase = true))
        assertEquals(manualNpc, target.readText())

        val journal = NpcExportJournalStore().read(root)

        assertNotNull(journal)
        assertEquals(
            NpcExportJournalStore.State.ROLLBACK_FAILED,
            journal.state
        )

        assertTrue(workspace.exists())
    }

    @Test
    fun `preparing transaction is cleaned without changing game files`() {
        val root = createRoot()
        val workspace = createWorkspace(root)
        val target = write(
            root,
            "merchant/merchant.fxnpc",
            "untouched"
        )

        val store = NpcExportJournalStore()

        store.create(
            destinationRoot = root,
            workspace = workspace,
            entries = emptyList(),
            manifestExisted = false,
            manifestNewHash = hash("new manifest")
        )

        val result = NpcExportRecoveryService.recover(root)

        assertTrue(result.success, result.message)
        assertTrue(result.recovered)
        assertEquals("untouched", target.readText())
        assertFalse(workspace.exists())
        assertNull(store.read(root))
    }
}
