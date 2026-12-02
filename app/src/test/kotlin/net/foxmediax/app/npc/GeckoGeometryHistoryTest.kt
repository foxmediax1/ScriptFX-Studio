package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.GeometryDescription
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryHistoryTest {

    @Test
    fun `undo restores previous geometry`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 5f)

        history.record(original, modified)

        val restored = history.undo(modified)

        assertEquals(original, restored)
        assertTrue(history.canRedo)
        assertFalse(history.canUndo)
    }

    @Test
    fun `redo restores modified geometry`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 5f)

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
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstChange = createGeometry(originX = 5f)
        val secondChange = createGeometry(originX = 10f)

        history.record(original, firstChange)

        history.undo(firstChange)

        assertTrue(history.canRedo)

        history.record(
            before = original,
            after = secondChange
        )

        assertFalse(history.canRedo)
        assertTrue(history.canUndo)
    }

    @Test
    fun `consecutive gizmo updates are merged`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstChange = createGeometry(originX = 2f)
        val secondChange = createGeometry(originX = 4f)

        history.record(
            before = original,
            after = firstChange,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = firstChange,
            after = secondChange,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_100_000_000L
        )

        assertEquals(1, history.undoCount)

        val restored = history.undo(secondChange)

        assertEquals(original, restored)
    }

    @Test
    fun `updates outside merge window create separate entries`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstChange = createGeometry(originX = 2f)
        val secondChange = createGeometry(originX = 4f)

        history.record(
            before = original,
            after = firstChange,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = firstChange,
            after = secondChange,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_600_000_001L
        )

        assertEquals(2, history.undoCount)

        val firstUndo = history.undo(secondChange)
        assertEquals(firstChange, firstUndo)

        val secondUndo = history.undo(firstChange)
        assertEquals(original, secondUndo)
    }

    @Test
    fun `different merge keys create separate entries`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstChange = createGeometry(originX = 2f)
        val secondChange = createGeometry(originX = 4f)

        history.record(
            before = original,
            after = firstChange,
            mergeKey = "gizmo:body:0",
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = firstChange,
            after = secondChange,
            mergeKey = "gizmo:body:1",
            nowNanos = 1_100_000_000L
        )

        assertEquals(2, history.undoCount)
    }

    @Test
    fun `unchanged geometry is ignored`() {
        val history = GeckoGeometryHistory()

        val geometry = createGeometry()

        history.record(
            before = geometry,
            after = geometry
        )

        assertEquals(0, history.undoCount)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun `history respects maximum entry count`() {
        val history = GeckoGeometryHistory(maxEntries = 2)

        val first = createGeometry()
        val second = createGeometry(originX = 1f)
        val third = createGeometry(originX = 2f)
        val fourth = createGeometry(originX = 3f)

        history.record(first, second)
        history.record(second, third)
        history.record(third, fourth)

        assertEquals(2, history.undoCount)

        val firstUndo = history.undo(fourth)
        assertEquals(third, firstUndo)

        val secondUndo = history.undo(third)
        assertEquals(second, secondUndo)

        assertFalse(history.canUndo)
    }

    @Test
    fun `invalid current geometry clears history`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 5f)
        val unexpected = createGeometry(originX = 20f)

        history.record(original, modified)

        val result = history.undo(unexpected)

        assertNull(result)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(0, history.undoCount)
        assertEquals(0, history.redoCount)
    }

    @Test
    fun `undo and redo preserve uv data`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 5f)

        history.record(original, modified)

        val restored = history.undo(modified)

        val originalUv = original.bones
            .first()
            .cubes
            .first()
            .uv

        val restoredUv = restored!!
            .bones
            .first()
            .cubes
            .first()
            .uv

        assertEquals(originalUv, restoredUv)

        val redone = history.redo(restored)

        val modifiedUv = modified.bones
            .first()
            .cubes
            .first()
            .uv

        val redoneUv = redone!!
            .bones
            .first()
            .cubes
            .first()
            .uv

        assertEquals(modifiedUv, redoneUv)
    }

    private fun createGeometry(
        originX: Float = 0f
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.test",
                textureWidth = 64,
                textureHeight = 64
            ),
            bones = listOf(
                Bone(
                    name = "body",
                    cubes = listOf(
                        Cube(
                            origin = Vec3(
                                originX,
                                0f,
                                0f
                            ),
                            size = Vec3(
                                2f,
                                2f,
                                2f
                            ),
                            uv = CubeUv(
                                boxUv = Vec2(0f, 0f)
                            )
                        )
                    )
                )
            )
        )
    }
}