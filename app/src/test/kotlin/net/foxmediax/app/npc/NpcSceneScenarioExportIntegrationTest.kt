package net.foxmediax.app.npc

import net.foxmediax.app.project.ExportPreviewService
import net.foxmediax.app.project.ExportService

import java.io.File
import java.nio.file.Files

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NpcSceneScenarioExportIntegrationTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTemporaryDirectory(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-export-test-")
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
        val root = createTemporaryDirectory()

        File(root, "scriptfx.project.json").writeText(
            """{"name":"NPC Export Integration Test"}"""
        )

        return root
    }

    private fun createMinecraftDirectory(): File {
        val root = createTemporaryDirectory()

        File(root, "config").mkdirs()

        return root
    }

    private fun createScene(): NpcScene {
        return NpcScene(
            id = "village",
            name = "Village",
            placements = listOf(
                NpcScenePlacement(
                    npcId = "merchant",
                    x = 10.5,
                    y = 64.0,
                    z = -20.25,
                    yaw = 90f,
                    pitch = 0f,
                    dimension = "overworld",
                    animation = "idle",
                    mode = NpcMode.DIALOG.id
                )
            )
        )
    }

    @Test
    fun `generated npc scene passes preview and exports with ownership protection`() {
        val project = createProject()
        val minecraft = createMinecraftDirectory()
        val scene = createScene()

        val generatedFile = NpcSceneScenarioGenerator.generate(
            projectRoot = project,
            scene = scene,
            knownNpcIds = setOf("merchant")
        )

        assertTrue(
            generatedFile.isFile,
            "Генератор должен создать исходный .sfxs файл."
        )

        val generatedContent = generatedFile.readText()

        assertTrue(
            generatedContent.contains("npc_spawn"),
            "Сгенерированный сценарий должен содержать npc_spawn."
        )

        // Проверяем стандартную проверку проекта.
        val validation = ExportService.validateProject(project)

        assertFalse(
            validation.hasErrors,
            validation.issues.joinToString("\n") {
                "${it.scenarioFile}: ${it.issue.message}"
            }
        )

        // Новый сценарий должен появиться в предпросмотре как ADD.
        val firstPlan = ExportPreviewService.createPlan(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(
            firstPlan.canExport,
            "Предпросмотр должен разрешать экспорт: ${firstPlan.entries}"
        )

        assertEquals(
            ExportPreviewService.Action.ADD,
            firstPlan.entries.single {
                it.path == "scripts/npc_scene_village.sfxs"
            }.action
        )

        // Выполняем обычный экспорт через существующий сервис.
        val exportResult = ExportService.export(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(
            exportResult.success,
            exportResult.message
        )

        val destination = File(
            minecraft,
            "config/scriptfx/projects/${project.name}/scripts/npc_scene_village.sfxs"
        )

        assertTrue(
            destination.isFile,
            "Сценарий должен оказаться в runtime-папке scripts/."
        )

        assertEquals(
            generatedContent,
            destination.readText(),
            "Экспорт должен сохранить исходный текст сценария без изменений."
        )

        assertTrue(
            destination.readText().contains("npc_spawn"),
            "Команда npc_spawn не должна исчезнуть после экспорта."
        )

        // Повторный предпросмотр должен определить файл как UNCHANGED.
        val secondPlan = ExportPreviewService.createPlan(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(secondPlan.canExport)

        assertEquals(
            ExportPreviewService.Action.UNCHANGED,
            secondPlan.entries.single {
                it.path == "scripts/npc_scene_village.sfxs"
            }.action
        )

        // Ручное изменение экспортированного файла должно блокировать перезапись.
        val manualContent = """
            # User modification
            print "Do not overwrite"
        """.trimIndent()

        destination.writeText(manualContent)

        val conflictPlan = ExportPreviewService.createPlan(
            projectRoot = project,
            targetDir = minecraft
        )

        assertFalse(
            conflictPlan.canExport,
            "Ручное изменение должно блокировать экспорт."
        )

        assertEquals(
            ExportPreviewService.Action.CONFLICT,
            conflictPlan.entries.single {
                it.path == "scripts/npc_scene_village.sfxs"
            }.action
        )

        val blockedExport = ExportService.export(
            projectRoot = project,
            targetDir = minecraft
        )

        assertFalse(
            blockedExport.success,
            "Экспорт не должен перезаписывать вручную изменённый файл."
        )

        assertEquals(
            manualContent,
            destination.readText(),
            "Ручное содержимое должно остаться нетронутым."
        )
    }
}