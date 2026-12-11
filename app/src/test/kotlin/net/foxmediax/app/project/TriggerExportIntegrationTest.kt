
package net.foxmediax.app.project

import net.foxmediax.utils.nodes.NodeGraph
import net.foxmediax.utils.nodes.ScriptNodeSync
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TriggerExportIntegrationTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTempDirectory(): File {
        val directory = Files
            .createTempDirectory("scriptfx-trigger-export-")
            .toFile()

        temporaryDirectories.add(directory)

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
    fun `trigger definition is exported unchanged into runtime project`() {
        val project = createTempDirectory()
        val minecraft = createTempDirectory()

        File(
            project,
            "scriptfx.project.json"
        ).writeText(
            """{"name":"Trigger Export Test"}"""
        )

        val scenario = File(
            project,
            "scenarios/main.sfxs"
        )

        scenario.parentFile.mkdirs()

        scenario.writeText(
            ScriptNodeSync.graphToText(
                graph = NodeGraph.defaultTemplate(),
                includeMeta = true
            )
        )

        val triggerContent = """
            {
              "id": "forest_enter",
              "title": "Вход в лес",
              "kind": "ZONE",
              "x": 100.0,
              "y": 64.0,
              "z": 200.0,
              "dimension": "overworld",
              "radius": 10.0,
              "actionScript": "startscript forest_intro",
              "once": true,
              "active": true,
              "onExit": false
            }
        """.trimIndent()

        val sourceTrigger = File(
            project,
            "triggers/forest_enter.json"
        )

        sourceTrigger.parentFile.mkdirs()
        sourceTrigger.writeText(triggerContent)

        File(
            minecraft,
            "config"
        ).mkdirs()

        val result = ExportService.export(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(
            result.success,
            result.message
        )

        val exportedTrigger = File(
            minecraft,
            "config/scriptfx/projects/${project.name}/triggers/forest_enter.json"
        )

        assertTrue(
            exportedTrigger.isFile,
            "Файл триггера не найден в runtime-проекте."
        )

        assertEquals(
            triggerContent,
            exportedTrigger.readText(),
            "Содержимое триггера изменилось при экспорте."
        )
    }
}
