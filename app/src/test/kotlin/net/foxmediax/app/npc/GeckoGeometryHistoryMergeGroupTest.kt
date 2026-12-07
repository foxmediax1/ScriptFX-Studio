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

class GeckoGeometryHistoryMergeGroupTest {

    companion object {
        private const val UV_GROUP_KEY = "uv-group:body:0-1"
        private const val SECOND_UV_GROUP_KEY = "uv-group:body:2-3"
    }

    @Test
    fun `long resize gesture is stored as one history entry`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 1f)
        val secondUpdate = createGeometry(originX = 2f)
        val finalUpdate = createGeometry(originX = 3f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = firstUpdate,
            after = secondUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 3_000_000_000L
        )

        history.record(
            before = secondUpdate,
            after = finalUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 15_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        assertEquals(1, history.undoCount)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
        assertFalse(history.hasActiveMergeGroup)
        assertNull(history.activeMergeKey)

        val restored = history.undo(finalUpdate)

        assertEquals(original, restored)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        val redone = history.redo(original)

        assertEquals(finalUpdate, redone)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun `explicit group overrides different per record merge keys`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 2f)
        val secondUpdate = createGeometry(originX = 4f)
        val finalUpdate = createGeometry(originX = 7f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = "uv:body:0",
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = firstUpdate,
            after = secondUpdate,
            mergeKey = "uv:body:1",
            nowNanos = 5_000_000_000L
        )

        history.record(
            before = secondUpdate,
            after = finalUpdate,
            mergeKey = null,
            nowNanos = 12_000_000_000L
        )

        assertTrue(history.hasActiveMergeGroup)
        assertEquals(UV_GROUP_KEY, history.activeMergeKey)
        assertEquals(1, history.undoCount)

        history.endMergeGroup()

        assertFalse(history.hasActiveMergeGroup)
        assertEquals(1, history.undoCount)

        val restored = history.undo(finalUpdate)

        assertEquals(original, restored)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        val redone = history.redo(original)

        assertEquals(finalUpdate, redone)
    }

    @Test
    fun `separate resize gestures create separate history entries`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstGestureResult = createGeometry(originX = 5f)
        val secondGestureResult = createGeometry(originX = 10f)

        // Первое перетаскивание.
        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstGestureResult,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        // Второе перетаскивание с тем же ключом.
        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = firstGestureResult,
            after = secondGestureResult,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_100_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        assertEquals(2, history.undoCount)

        // Первый Undo отменяет только второе перетаскивание.
        val firstUndo = history.undo(secondGestureResult)

        assertEquals(firstGestureResult, firstUndo)
        assertEquals(1, history.undoCount)
        assertEquals(1, history.redoCount)

        // Второй Undo отменяет первое перетаскивание.
        val secondUndo = history.undo(firstGestureResult)

        assertEquals(original, secondUndo)
        assertEquals(0, history.undoCount)
        assertEquals(2, history.redoCount)

        // Проверяем последовательный Redo.
        val firstRedo = history.redo(original)

        assertEquals(firstGestureResult, firstRedo)

        val secondRedo = history.redo(firstGestureResult)

        assertEquals(secondGestureResult, secondRedo)
    }

    @Test
    fun `returning to original geometry removes grouped history entry`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 8f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = modified,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.record(
            before = modified,
            after = original,
            mergeKey = "different-key",
            nowNanos = 5_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        assertEquals(0, history.undoCount)
        assertEquals(0, history.redoCount)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)

        assertNull(history.undo(original))
        assertNull(history.redo(original))
    }

    @Test
    fun `different explicit groups create separate entries`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 2f)
        val secondUpdate = createGeometry(originX = 4f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        history.beginMergeGroup(SECOND_UV_GROUP_KEY)

        history.record(
            before = firstUpdate,
            after = secondUpdate,
            mergeKey = SECOND_UV_GROUP_KEY,
            nowNanos = 1_100_000_000L
        )

        history.endMergeGroup(SECOND_UV_GROUP_KEY)

        assertEquals(2, history.undoCount)

        val firstUndo = history.undo(secondUpdate)

        assertEquals(firstUpdate, firstUndo)

        val secondUndo = history.undo(firstUpdate)

        assertEquals(original, secondUndo)
    }

    @Test
    fun `explicit group does not merge with previous automatic entry`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 2f)
        val secondUpdate = createGeometry(originX = 4f)

        // Обычное автоматическое изменение.
        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        // Новая явная группа с тем же ключом.
        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = firstUpdate,
            after = secondUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_100_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        // Автоматическая запись и явная группа разделены.
        assertEquals(2, history.undoCount)

        val firstUndo = history.undo(secondUpdate)

        assertEquals(firstUpdate, firstUndo)

        val secondUndo = history.undo(firstUpdate)

        assertEquals(original, secondUndo)
    }

    @Test
    fun `undo closes active group`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 2f)
        val secondUpdate = createGeometry(originX = 5f)
        val thirdUpdate = createGeometry(originX = 8f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        val restored = history.undo(firstUpdate)

        assertEquals(original, restored)
        assertFalse(history.hasActiveMergeGroup)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        // Новая операция не должна попасть в старую группу.
        history.record(
            before = original,
            after = secondUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 2_000_000_000L
        )

        history.record(
            before = secondUpdate,
            after = thirdUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 5_000_000_000L
        )

        assertEquals(2, history.undoCount)
        assertFalse(history.canRedo)

        val firstUndo = history.undo(thirdUpdate)

        assertEquals(secondUpdate, firstUndo)

        val secondUndo = history.undo(secondUpdate)

        assertEquals(original, secondUndo)
    }

    @Test
    fun `redo closes active group`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 3f)
        val secondUpdate = createGeometry(originX = 6f)
        val thirdUpdate = createGeometry(originX = 9f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        assertEquals(original, history.undo(firstUpdate))

        // Начинаем другую группу, но пока не записываем изменения.
        history.beginMergeGroup(SECOND_UV_GROUP_KEY)

        val redone = history.redo(original)

        assertEquals(firstUpdate, redone)
        assertFalse(history.hasActiveMergeGroup)

        // Новые записи после Redo не продолжают прежнюю группу.
        history.record(
            before = firstUpdate,
            after = secondUpdate,
            mergeKey = SECOND_UV_GROUP_KEY,
            nowNanos = 2_000_000_000L
        )

        history.record(
            before = secondUpdate,
            after = thirdUpdate,
            mergeKey = SECOND_UV_GROUP_KEY,
            nowNanos = 5_000_000_000L
        )

        assertEquals(3, history.undoCount)
    }

    @Test
    fun `clear removes entries and active merge group`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val firstUpdate = createGeometry(originX = 2f)
        val secondUpdate = createGeometry(originX = 4f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.clear()

        assertEquals(0, history.undoCount)
        assertEquals(0, history.redoCount)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertFalse(history.hasActiveMergeGroup)
        assertNull(history.activeMergeKey)

        // После clear новое изменение не продолжает старую группу.
        history.record(
            before = original,
            after = secondUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_100_000_000L
        )

        history.record(
            before = secondUpdate,
            after = firstUpdate,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 2_000_000_000L
        )

        assertEquals(2, history.undoCount)
    }

    @Test
    fun `mismatched geometry clears grouped history`() {
        val history = GeckoGeometryHistory()

        val original = createGeometry()
        val modified = createGeometry(originX = 5f)
        val unexpected = createGeometry(originX = 20f)

        history.beginMergeGroup(UV_GROUP_KEY)

        history.record(
            before = original,
            after = modified,
            mergeKey = UV_GROUP_KEY,
            nowNanos = 1_000_000_000L
        )

        history.endMergeGroup(UV_GROUP_KEY)

        val result = history.undo(unexpected)

        assertNull(result)
        assertEquals(0, history.undoCount)
        assertEquals(0, history.redoCount)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertFalse(history.hasActiveMergeGroup)
    }

    private fun createGeometry(
        originX: Float = 0f
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.history.test",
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