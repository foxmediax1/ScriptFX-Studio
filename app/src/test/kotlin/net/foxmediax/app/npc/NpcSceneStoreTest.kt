
package net.foxmediax.app.npc

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NpcSceneStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createProject(): File {
        return Files.createTempDirectory("scriptfx-scene-test-")
            .toFile()
            .also { temporaryDirectories += it }
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }
        temporaryDirectories.clear()
    }

    @Test
    fun `scene is saved and loaded after store recreation`() {
        val project = createProject()
        val scene = NpcScene(
            id = "village",
            name = "Деревня",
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
                    mode = NpcMode.INTERACT.id
                )
            )
        )

        val file = NpcSceneStore(project).save(scene)

        assertTrue(file.isFile)
        assertEquals(
            File(project, "scenes/village.fxscene").canonicalFile,
            file.canonicalFile
        )

        assertEquals(
            scene,
            NpcSceneStore(project).get("village")
        )
    }

    @Test
    fun `list returns scenes sorted by id`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        store.save(NpcScene(id = "zombie_village", name = "Z"))
        store.save(NpcScene(id = "market", name = "Market"))
        store.save(NpcScene(id = "castle", name = "Castle"))

        assertEquals(
            listOf("castle", "market", "zombie_village"),
            store.list().map { it.id }
        )
    }

    @Test
    fun `missing scenes directory is not created by list`() {
        val project = createProject()

        assertTrue(NpcSceneStore(project).list().isEmpty())
        assertFalse(File(project, "scenes").exists())
    }

    @Test
    fun `delete removes only selected scene`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        store.save(NpcScene(id = "market"))
        store.save(NpcScene(id = "castle"))

        assertTrue(store.delete("market"))
        assertFalse(store.delete("market"))

        assertEquals(
            listOf("castle"),
            store.list().map { it.id }
        )
    }

    @Test
    fun `duplicate NPC placement is rejected`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        val scene = NpcScene(
            id = "market",
            placements = listOf(
                NpcScenePlacement(npcId = "merchant"),
                NpcScenePlacement(npcId = "merchant", x = 10.0)
            )
        )

        assertTrue(
            store.validate(scene).any {
                it.contains("уже размещён")
            }
        )

        assertFailsWith<IllegalArgumentException> {
            store.save(scene)
        }
    }

    @Test
    fun `unknown NPC references are reported`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        val scene = NpcScene(
            id = "market",
            placements = listOf(
                NpcScenePlacement(npcId = "missing_npc")
            )
        )

        val issues = store.validate(
            scene,
            knownNpcIds = setOf("merchant", "guard")
        )

        assertTrue(
            issues.any {
                it.contains("missing_npc")
            }
        )
    }

    @Test
    fun `invalid coordinates and pitch are rejected`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        val scene = NpcScene(
            id = "market",
            placements = listOf(
                NpcScenePlacement(
                    npcId = "merchant",
                    x = Double.NaN,
                    pitch = 120f
                )
            )
        )

        val issues = store.validate(scene)

        assertTrue(issues.any { it.contains("координаты") })
        assertTrue(issues.any { it.contains("наклон") })
    }

    @Test
    fun `script uses current npc spawn command format`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        val scene = NpcScene(
            id = "market",
            name = "Рынок",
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

        val script = store.toScript(scene)

        assertTrue(
            script.contains(
                """npc_spawn "merchant" 10.5 64 -20.25 90 0 overworld "idle" "dialog""""
            )
        )
    }

    @Test
    fun `invalid scene id is rejected`() {
        val project = createProject()
        val store = NpcSceneStore(project)

        assertFailsWith<IllegalArgumentException> {
            store.save(
                NpcScene(id = "../outside")
            )
        }
    }

    @Test
    fun `missing scene returns null`() {
        val project = createProject()

        assertEquals(
            null,
            NpcSceneStore(project).get("unknown")
        )
    }
}
