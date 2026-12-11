
package net.foxmediax.app.project

import net.foxmediax.app.cutscene.CutsceneDefinition
import net.foxmediax.app.cutscene.CutsceneScriptGenerator
import net.foxmediax.app.cutscene.CutsceneStep
import net.foxmediax.app.cutscene.CutsceneStepKind
import net.foxmediax.app.cutscene.CutsceneStore
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CutsceneExportIntegrationTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTempDirectory(): File {
        val directory = Files
            .createTempDirectory("scriptfx-cutscene-export-")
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

    @Test
    fun `generated cutscene script exports without studio metadata`() {
        val project = createTempDirectory()
        val minecraft = createTempDirectory()

        File(
            project,
            "scriptfx.project.json"
        ).writeText(
            """{"name":"Cutscene Export Test"}"""
        )

        File(
            minecraft,
            "config"
        ).mkdirs()

        val definition = CutsceneDefinition.create(
            id = "intro",
            title = "Вступление"
        ).copy(
            steps = listOf(
                CutsceneStep.create(
                    "move_1",
                    CutsceneStepKind.CAMERA_MOVE
                ).copy(
                    x = 120.0,
                    y = 75.0,
                    z = 220.0,
                    yaw = 90f,
                    pitch = 5f,
                    durationTicks = 40
                )
            )
        )

        val store = CutsceneStore(project)

        val sourceScript = store.save(definition)

        val result = ExportService.export(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(
            result.success,
            result.message
        )

        val runtimeProject = File(
            minecraft,
            "config/scriptfx/projects/${project.name}"
        )

        val exportedScript = File(
            runtimeProject,
            "scripts/cutscenes/cutscene_intro.sfxs"
        )

        assertTrue(
            exportedScript.isFile,
            "Runtime-сценарий катсцены не экспортирован."
        )

        assertEquals(
            CutsceneScriptGenerator.generate(definition),
            exportedScript.readText(Charsets.UTF_8)
        )

        assertEquals(
            sourceScript.readText(Charsets.UTF_8),
            exportedScript.readText(Charsets.UTF_8)
        )

        assertFalse(
            File(
                runtimeProject,
                ".studio/cutscenes/intro.json"
            ).exists(),
            "Внутренние данные редактора не должны экспортироваться в Minecraft."
        )

        assertTrue(
            result.filesCopied > 0
        )
    }
}
