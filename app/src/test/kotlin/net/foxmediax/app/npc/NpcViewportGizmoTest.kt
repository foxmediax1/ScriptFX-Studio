package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

import net.foxmediax.app.npc.NpcViewportGizmo.Axis
import net.foxmediax.app.npc.NpcViewportGizmo.Vector2

class NpcViewportGizmoTest {

    @Test
    fun `selects horizontal move axis`() {
        val axis = NpcViewportGizmo.pickMoveAxis(
            pointerX = 40f,
            pointerY = 2f,
            centerX = 0f,
            centerY = 0f,
            axisVectors = mapOf(
                Axis.X to Vector2(1f, 0f),
                Axis.Y to Vector2(0f, 1f),
                Axis.Z to Vector2(-1f, -1f)
            )
        )

        assertEquals(Axis.X, axis)
    }

    @Test
    fun `selects vertical move axis`() {
        val axis = NpcViewportGizmo.pickMoveAxis(
            pointerX = 1f,
            pointerY = -50f,
            centerX = 0f,
            centerY = 0f,
            axisVectors = mapOf(
                Axis.X to Vector2(1f, 0f),
                Axis.Y to Vector2(0f, -1f),
                Axis.Z to Vector2(-1f, -1f)
            )
        )

        assertEquals(Axis.Y, axis)
    }

    @Test
    fun `does not select move axis outside handle`() {
        val axis = NpcViewportGizmo.pickMoveAxis(
            pointerX = 100f,
            pointerY = 100f,
            centerX = 0f,
            centerY = 0f,
            axisVectors = mapOf(
                Axis.X to Vector2(1f, 0f),
                Axis.Y to Vector2(0f, 1f),
                Axis.Z to Vector2(-1f, -1f)
            )
        )

        assertNull(axis)
    }

    @Test
    fun `ignores collapsed projected axis`() {
        val axis = NpcViewportGizmo.pickMoveAxis(
            pointerX = 30f,
            pointerY = 0f,
            centerX = 0f,
            centerY = 0f,
            axisVectors = mapOf(
                Axis.X to Vector2(0f, 0f),
                Axis.Y to Vector2(0f, 1f),
                Axis.Z to Vector2(-1f, -1f)
            )
        )

        assertNull(axis)
    }

    @Test
    fun `selects inner rotation ring`() {
        val axis = NpcViewportGizmo.pickRotationAxis(
            pointerX = 30f,
            pointerY = 0f,
            centerX = 0f,
            centerY = 0f
        )

        assertEquals(Axis.X, axis)
    }

    @Test
    fun `selects middle rotation ring`() {
        val axis = NpcViewportGizmo.pickRotationAxis(
            pointerX = 0f,
            pointerY = 43f,
            centerX = 0f,
            centerY = 0f
        )

        assertEquals(Axis.Y, axis)
    }

    @Test
    fun `selects outer rotation ring`() {
        val axis = NpcViewportGizmo.pickRotationAxis(
            pointerX = -56f,
            pointerY = 0f,
            centerX = 0f,
            centerY = 0f
        )

        assertEquals(Axis.Z, axis)
    }

    @Test
    fun `returns null outside rotation rings`() {
        val axis = NpcViewportGizmo.pickRotationAxis(
            pointerX = 100f,
            pointerY = 100f,
            centerX = 0f,
            centerY = 0f
        )

        assertNull(axis)
    }

    @Test
    fun `projects drag onto horizontal axis`() {
        val result = NpcViewportGizmo.projectDragToAxis(
            dragX = 20f,
            dragY = 10f,
            axisScreenVector = Vector2(10f, 0f)
        )

        assertEquals(2f, result)
    }

    @Test
    fun `projects drag onto diagonal axis`() {
        val result = NpcViewportGizmo.projectDragToAxis(
            dragX = 10f,
            dragY = 10f,
            axisScreenVector = Vector2(5f, 5f)
        )

        assertEquals(2f, result)
    }

    @Test
    fun `rejects zero length projection`() {
        val result = NpcViewportGizmo.projectDragToAxis(
            dragX = 10f,
            dragY = 10f,
            axisScreenVector = Vector2(0f, 0f)
        )

        assertNull(result)
    }

    @Test
    fun `angle delta handles normal rotation`() {
        assertEquals(
            45f,
            NpcViewportGizmo.angleDeltaDegrees(
                startAngle = 20f,
                currentAngle = 65f
            )
        )
    }

    @Test
    fun `angle delta handles positive wrap`() {
        assertEquals(
            20f,
            NpcViewportGizmo.angleDeltaDegrees(
                startAngle = 170f,
                currentAngle = -170f
            )
        )
    }

    @Test
    fun `angle delta handles negative wrap`() {
        assertEquals(
            -20f,
            NpcViewportGizmo.angleDeltaDegrees(
                startAngle = -170f,
                currentAngle = 170f
            )
        )
    }

    @Test
    fun `sets selected vector component`() {
        val result = NpcViewportGizmo.withComponent(
            vector = GeckoGeometryLoader.Vec3(1f, 2f, 3f),
            axis = Axis.Y,
            value = 25f
        )

        assertEquals(
            GeckoGeometryLoader.Vec3(1f, 25f, 3f),
            result
        )
    }

    @Test
    fun `component reads selected axis`() {
        val result = NpcViewportGizmo.component(
            vector = GeckoGeometryLoader.Vec3(4f, 5f, 6f),
            axis = Axis.Z
        )

        assertEquals(6f, result)
    }

    @Test
    fun `angle result is finite`() {
        val result = NpcViewportGizmo.angleDegrees(
            pointerX = 10f,
            pointerY = 10f,
            centerX = 0f,
            centerY = 0f
        )

        assertTrue(result.isFinite())
        assertEquals(45f, result)
    }
}