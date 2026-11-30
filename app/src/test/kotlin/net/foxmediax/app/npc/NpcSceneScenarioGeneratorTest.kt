
package net.foxmediax.app.npc

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NpcSceneScenarioGeneratorTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createProject(): File {
        val root = Files
            .createTempDirectory("scriptfx-npc-scene-generator-")
            .toFile()

        temporaryDirectories += root

        File(root, "scriptfx.project.json")
            .writeText("""{"name":"Test Project"}""")

        return root
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    private fun sampleScene() = NpcScene(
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

    @Test
    fun `generates scenario in scenarios directory`() {
        val project = createProject()

        val generated = NpcSceneScenarioGenerator.generate(
            projectRoot = project,
            scene = sampleScene(),
            knownNpcIds = setOf("merchant")
        )

        assertEquals(
            "npc_scene_village.sfxs",
            generated.name
        )

        assertEquals(
            File(project, "scenarios/npc_scene_village.sfxs").canonicalFile,
            generated.canonicalFile
        )

        assertTrue(generated.isFile)
    }

    @Test
    fun `generated scenario contains compatible npc spawn command`() {
        val project = createProject()

        val generated = NpcSceneScenarioGenerator.generate(
            projectRoot = project,
            scene = sampleScene(),
            knownNpcIds = setOf("merchant")
        )

        val content = generated.readText()

        assertTrue(
            content.contains(
                """npc_spawn "merchant" 10.5 64 -20.25 90 0 overworld "idle" "dialog""""
            ),
            content
        )
    }

    @Test
    fun `existing scenario is never overwritten`() {
        val project = createProject()
        val scenarios = File(project, "scenarios").apply {
            mkdirs()
        }

        val existing = File(
            scenarios,
            "npc_scene_village.sfxs"
        )

        existing.writeText("manually edited script")

        assertFailsWith<Exception> {
            NpcSceneScenarioGenerator.generate(
                projectRoot = project,
                scene = sampleScene(),
                knownNpcIds = setOf("merchant")
            )
        }

        assertEquals(
            "manually edited script",
            existing.readText()
        )
    }

    @Test
    fun `unknown npc blocks generation`() {
        val project = createProject()

        assertFailsWith<IllegalArgumentException> {
            NpcSceneScenarioGenerator.generate(
                projectRoot = project,
                scene = sampleScene(),
                knownNpcIds = emptySet()
            )
        }

        assertFalse(
            File(
                project,
                "scenarios/npc_scene_village.sfxs"
            ).exists()
        )
    }

    @Test
    fun `invalid scene id blocks generation`() {
        val project = createProject()

        assertFailsWith<IllegalArgumentException> {
            NpcSceneScenarioGenerator.generate(
                projectRoot = project,
                scene = sampleScene().copy(
                    id = "../outside"
                ),
                knownNpcIds = setOf("merchant")
            )
        }

        assertFalse(
            File(
                project,
                "scenarios/npc_scene_village.sfxs"
            ).exists()
        )
    }

    @Test
    fun `missing project directory is rejected`() {
        val parent = createProject()
        val missing = File(parent, "missing-project")

        assertFailsWith<Exception> {
            NpcSceneScenarioGenerator.generate(
                projectRoot = missing,
                scene = sampleScene(),
                knownNpcIds = setOf("merchant")
            )
        }
    }
}
