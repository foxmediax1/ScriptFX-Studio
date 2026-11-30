
package net.foxmediax.app.npc

import java.io.File
import java.nio.file.Files

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NpcExportRollbackTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun tempDir(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-rollback-")
            .toFile()

        temporaryDirectories += directory
        return directory
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }
        temporaryDirectories.clear()
    }

    private fun createProject(): File {
        val root = tempDir()

        File(root, "scriptfx.project.json").writeText(
            """{"name":"NPC Rollback Test"}"""
        )

        File(root, "scenarios").mkdirs()

        return root
    }

    private fun createMinecraft(): File {
        val root = tempDir()

        File(root, "config").mkdirs()
        File(root, "mods").mkdirs()

        return root
    }

    private fun exportedFile(
        minecraft: File,
        project: File,
        npcId: String
    ): File {
        return File(
            minecraft,
            "config/scriptfx/projects/${project.name}/npc/$npcId/$npcId.fxnpc"
        )
    }

    @Test
    fun `failed second update restores first file and manifest`() {
        val project = createProject()
        val minecraft = createMinecraft()
        val store = NpcStore(project)

        val merchant = NpcDefinition.create(
            id = "merchant",
            preset = NpcModelPreset.MALE
        )

        val villager = NpcDefinition.create(
            id = "villager",
            preset = NpcModelPreset.FEMALE
        )

        store.save(merchant)
        store.save(villager)

        val initialExport = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(initialExport.success, initialExport.message)

        val merchantFile = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        val villagerFile = exportedFile(
            minecraft,
            project,
            "villager"
        )

        val manifest = File(
            merchantFile.parentFile.parentFile,
            ".scriptfx-studio-npc-export-manifest.json"
        )

        assertTrue(merchantFile.isFile)
        assertTrue(villagerFile.isFile)
        assertTrue(manifest.isFile)

        val originalMerchant = merchantFile.readBytes()
        val originalVillager = villagerFile.readBytes()
        val originalManifest = manifest.readBytes()

        store.save(
            merchant.copy(
                displayName = "Updated merchant"
            )
        )

        store.save(
            villager.copy(
                displayName = "Updated villager"
            )
        )

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertTrue(plan.canExport, plan.error ?: "Plan contains conflicts.")

        val result = NpcExportService.export(
            project,
            minecraft
        ) { index, _ ->
            if (index == 1) {
                throw IllegalStateException(
                    "Simulated failure during second file application"
                )
            }
        }

        assertFalse(result.success)

        assertTrue(
            result.message.contains("восстановлены"),
            result.message
        )

        assertTrue(merchantFile.isFile)
        assertTrue(villagerFile.isFile)
        assertTrue(manifest.isFile)

        assertTrue(
            originalMerchant.contentEquals(merchantFile.readBytes()),
            "Первый NPC должен быть восстановлен."
        )

        assertTrue(
            originalVillager.contentEquals(villagerFile.readBytes()),
            "Второй NPC должен сохранить исходное содержимое."
        )

        assertTrue(
            originalManifest.contentEquals(manifest.readBytes()),
            "Манифест должен быть восстановлен."
        )
    }
}
