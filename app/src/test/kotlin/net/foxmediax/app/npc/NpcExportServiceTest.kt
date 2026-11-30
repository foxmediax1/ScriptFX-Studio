
package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

import java.io.File
import java.nio.file.Files

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NpcExportServiceTest {

    private val temporaryDirectories = mutableListOf<File>()

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private fun tempDir(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-export-")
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
            """{"name":"NPC Export Test"}"""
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

    private fun createNpc(
        project: File,
        id: String = "merchant"
    ): NpcDefinition {
        val definition = NpcDefinition.create(
            id = id,
            preset = NpcModelPreset.MALE
        )

        NpcStore(project).save(definition)
        return definition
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
    fun `new npc is added and exported`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertTrue(plan.canExport)

        assertEquals(
            NpcExportService.Action.ADD,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )

        val result = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(result.success, result.message)

        val target = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        assertTrue(target.isFile)

        val exportedJson = json.parseToJsonElement(
            target.readText()
        ).jsonObject

        assertEquals(
            "merchant",
            exportedJson["id"]?.jsonPrimitive?.content
        )
    }

    @Test
    fun `second export is unchanged`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val first = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(first.success, first.message)

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertTrue(plan.canExport)

        assertEquals(
            NpcExportService.Action.UNCHANGED,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )

        val second = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(second.success, second.message)
    }

    @Test
    fun `manual modification creates conflict and is preserved`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val first = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(first.success, first.message)

        val target = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        val manualContent = """
            {
              "id": "merchant",
              "displayName": "Manually edited NPC"
            }
        """.trimIndent()

        target.writeText(manualContent)

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertFalse(plan.canExport)

        assertEquals(
            NpcExportService.Action.CONFLICT,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )

        val result = NpcExportService.export(
            project,
            minecraft
        )

        assertFalse(result.success)

        assertEquals(
            manualContent,
            target.readText()
        )
    }

    @Test
    fun `removed npc file is removed only if unchanged`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val first = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(first.success, first.message)

        val target = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        assertTrue(target.isFile)

        NpcStore(project).delete("merchant")

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertTrue(plan.canExport)

        assertEquals(
            NpcExportService.Action.REMOVE,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )

        val result = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(result.success, result.message)
        assertFalse(target.exists())
    }

    @Test
    fun `removed manually modified npc file is preserved`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val first = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(first.success, first.message)

        val target = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        val manualContent = "MANUALLY MODIFIED NPC"
        target.writeText(manualContent)

        NpcStore(project).delete("merchant")

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertTrue(plan.canExport)

        assertEquals(
            NpcExportService.Action.PRESERVE,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )

        val result = NpcExportService.export(
            project,
            minecraft
        )

        assertTrue(result.success, result.message)
        assertTrue(target.exists())

        assertEquals(
            manualContent,
            target.readText()
        )
    }

    @Test
    fun `existing npc without ownership manifest is conflict`() {
        val project = createProject()
        val minecraft = createMinecraft()

        createNpc(project)

        val target = exportedFile(
            minecraft,
            project,
            "merchant"
        )

        target.parentFile.mkdirs()
        target.writeText("existing NPC")

        val plan = NpcExportService.createPlan(
            project,
            minecraft
        )

        assertFalse(plan.canExport)

        assertEquals(
            NpcExportService.Action.CONFLICT,
            plan.entries.single {
                it.path == "npc/merchant/merchant.fxnpc"
            }.action
        )
    }
}
