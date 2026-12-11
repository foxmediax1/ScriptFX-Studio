package net.foxmediax.app.project

import net.foxmediax.app.particles.ParticleDefinition
import net.foxmediax.app.particles.ParticleJsonCodec
import net.foxmediax.utils.nodes.NodeGraph
import net.foxmediax.utils.nodes.ScriptNodeSync
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParticleExportIntegrationTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTempDirectory(): File {
        val directory = Files
            .createTempDirectory("scriptfx-particle-export-")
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
    fun `particle definition exports into runtime project`() {
        val project = createTempDirectory()
        val minecraft = createTempDirectory()

        File(
            project,
            "scriptfx.project.json"
        ).writeText(
            """{"name":"Particle Test"}"""
        )

        File(
            minecraft,
            "config"
        ).mkdirs()

        val graph = NodeGraph.defaultTemplate()

        val scenario = File(
            project,
            "scenarios/main.sfxs"
        )

        scenario.parentFile.mkdirs()

        scenario.writeText(
            ScriptNodeSync.graphToText(
                graph = graph,
                includeMeta = true
            )
        )

        File(
            scenario.parentFile,
            "main.graph.json"
        ).writeText(
            graph.toJson()
        )

        val particleDefinition =
            ParticleDefinition.create("smoke")

        val particleContent =
            ParticleJsonCodec.encode(particleDefinition)

        val particleFile = File(
            project,
            "particles/smoke.particle.json"
        )

        particleFile.parentFile.mkdirs()
        particleFile.writeText(particleContent)

        val result = ExportService.export(
            projectRoot = project,
            targetDir = minecraft
        )

        assertTrue(
            result.success,
            result.message
        )

        val runtimeParticleFile = File(
            minecraft,
            "config/scriptfx/projects/${project.name}/particles/smoke.particle.json"
        )

        assertTrue(
            runtimeParticleFile.isFile
        )

        assertEquals(
            particleContent,
            runtimeParticleFile.readText()
        )
    }
}