package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class NpcGeometryHistoryTest {

    @Test
    fun `undo restores previous geometry`() {
        val original = createGeometry()
        val modified = updateOrigin(original, 5f)

        val history = NpcGeometryHistory()

        history.record(
            before = original,
            after = modified
        )

        assertTrue(history.canUndo)

        val restored = history.undo(modified)

        assertEquals(original, restored)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
    }

    @Test
    fun `redo restores modified geometry`() {
        val original = createGeometry()
        val modified = updateOrigin(original, 5f)

        val history = NpcGeometryHistory()

        history.record(original, modified)

        val undone = history.undo(modified)
        assertEquals(original, undone)

        val redone = history.redo(original)

        assertEquals(modified, redone)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun `new operation clears redo history`() {
        val original = createGeometry()
        val first = updateOrigin(original, 5f)
        val second = updateOrigin(original, 10f)

        val history = NpcGeometryHistory()

        history.record(original, first)
        history.undo(first)

        assertTrue(history.canRedo)

        history.record(
            before = original,
            after = second
        )

        assertFalse(history.canRedo)
        assertTrue(history.canUndo)
    }

    @Test
    fun `consecutive gizmo updates are merged`() {
        val original = createGeometry()
        val first = updateOrigin(original, 2f)
        val second = updateOrigin(original, 4f)
        val third = updateOrigin(original, 8f)

        val history = NpcGeometryHistory(
            mergeWindowNanos = 500_000_000L
        )

        history.record(
            before = original,
            after = first,
            mergeKey = "gizmo:body:0",
            nowNanos = 100L
        )

        history.record(
            before = first,
            after = second,
            mergeKey = "gizmo:body:0",
            nowNanos = 200L
        )

        history.record(
            before = second,
            after = third,
            mergeKey = "gizmo:body:0",
            nowNanos = 300L
        )

        assertEquals(1, history.undoCount)

        val restored = history.undo(third)

        assertEquals(original, restored)
        assertFalse(history.canUndo)
    }

    @Test
    fun `different gizmo operations are separate`() {
        val original = createGeometry()
        val first = updateOrigin(original, 2f)
        val second = updateOrigin(first, 4f)

        val history = NpcGeometryHistory()

        history.record(
            before = original,
            after = first,
            mergeKey = "gizmo:body:0",
            nowNanos = 100L
        )

        history.record(
            before = first,
            after = second,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_000_000_000L
        )

        assertEquals(2, history.undoCount)

        assertEquals(
            first,
            history.undo(second)
        )

        assertEquals(
            original,
            history.undo(first)
        )
    }

    @Test
    fun `different merge keys are not combined`() {
        val original = createGeometry()
        val first = updateOrigin(original, 2f)
        val second = updateOrigin(first, 4f)

        val history = NpcGeometryHistory()

        history.record(
            original,
            first,
            mergeKey = "gizmo:body:0",
            nowNanos = 100L
        )

        history.record(
            first,
            second,
            mergeKey = "gizmo:body:1",
            nowNanos = 200L
        )

        assertEquals(2, history.undoCount)
    }

    @Test
    fun `no operation is recorded for unchanged geometry`() {
        val original = createGeometry()
        val history = NpcGeometryHistory()

        history.record(
            before = original,
            after = original
        )

        assertFalse(history.canUndo)
        assertEquals(0, history.undoCount)
    }

    @Test
    fun `history respects maximum entry count`() {
        val original = createGeometry()
        val history = NpcGeometryHistory(
            maxEntries = 3
        )

        var current = original

        repeat(5) { index ->
            val next = updateOrigin(
                current,
                (index + 1).toFloat()
            )

            history.record(
                before = current,
                after = next
            )

            current = next
        }

        assertEquals(3, history.undoCount)
    }

    @Test
    fun `invalid undo state clears inconsistent history`() {
        val original = createGeometry()
        val modified = updateOrigin(original, 5f)
        val unexpected = updateOrigin(original, 15f)

        val history = NpcGeometryHistory()

        history.record(original, modified)

        assertNull(history.undo(unexpected))

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun `undo and redo preserve cube uv data`() {
        val original = createGeometry()
        val modified = updateOrigin(original, 20f)

        val history = NpcGeometryHistory()

        history.record(original, modified)

        val restored = history.undo(modified)
        val restoredCube = restored!!
            .bones
            .first { it.name == "body" }
            .cubes
            .single()

        val originalCube = original.bones
            .first { it.name == "body" }
            .cubes
            .single()

        assertEquals(originalCube.uv, restoredCube.uv)

        val redone = history.redo(original)
        assertEquals(modified, redone)
    }

    private fun updateOrigin(
        geometry: Geometry,
        x: Float
    ): Geometry {
        return GeckoGeometryEditor.updateCube(
            geometry = geometry,
            boneName = "body",
            cubeIndex = 0,
            origin = Vec3(x, 0f, 0f),
            size = Vec3(2f, 2f, 2f),
            pivot = null,
            rotation = null,
            inflate = null
        )
    }

    private fun createGeometry(): Geometry {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.history_test"
                  },
                  "bones": [
                    {
                      "name": "body",
                      "pivot": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        return GeckoGeometryLoader.parse(source)
            .geometries
            .single()
    }
}