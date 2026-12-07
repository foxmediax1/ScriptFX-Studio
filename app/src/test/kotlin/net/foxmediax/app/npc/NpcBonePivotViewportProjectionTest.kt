package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class NpcBonePivotViewportProjectionTest {

    @Test
    fun `projects centered pivot to viewport center`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(createBone("root", Vec3.ZERO)),
            cubeVertices = emptyList(),
            viewportWidth = 200f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = 1f
        )

        assertEquals(1, result.size)
        assertEquals("root", result.single().boneName)
        assertNear(100f, result.single().x)
        assertNear(56f, result.single().y)
        assertNear(0f, result.single().depth)
    }

    @Test
    fun `uses cube bounds when cubes are present`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(
                createBone(
                    "root",
                    Vec3(0f, 0f, 0f)
                )
            ),
            cubeVertices = listOf(
                Vec3(0f, 0f, 0f),
                Vec3(4f, 2f, 2f)
            ),
            viewportWidth = 200f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = 1f
        )

        val pivot = result.single()

        /*
         * Границы куба:
         * X: 0..4
         * Y: 0..2
         * Z: 0..2
         *
         * Центр: (2, 1, 1)
         * Extent: 4
         * Scale: 100 * 0.62 / 4 = 15.5
         * Camera distance: 4 * 4.5 = 18
         *
         * Pivot (0, 0, 0) после центрирования:
         * (-2, -1, -1)
         *
         * Perspective: 18 / (18 - (-1)) = 18 / 19
         */
        val perspective = 18f / 19f

        val expectedX = 100f - 31f * perspective
        val expectedY = 56f + 15.5f * perspective

        assertNear(expectedX, pivot.x)
        assertNear(expectedY, pivot.y)
    }

    @Test
    fun `uses bone pivots as bounds when geometry has no cubes`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(
                createBone(
                    "root",
                    Vec3(0f, 0f, 0f)
                ),
                createBone(
                    "arm",
                    Vec3(2f, 0f, 0f)
                )
            ),
            cubeVertices = emptyList(),
            viewportWidth = 200f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = 1f
        )

        assertEquals(2, result.size)

        assertNear(69f, result[0].x)
        assertNear(131f, result[1].x)

        assertNear(56f, result[0].y)
        assertNear(56f, result[1].y)
    }

    @Test
    fun `keeps all empty bones in projected result`() {
        val bones = listOf(
            createBone("root", Vec3.ZERO),
            createBone("body", Vec3(0f, 2f, 0f)),
            createBone("arm", Vec3(2f, 2f, 0f)),
            createBone("hand", Vec3(3f, 2f, 0f))
        )

        val result = NpcBonePivotViewportProjection.project(
            bones = bones,
            cubeVertices = emptyList(),
            viewportWidth = 500f,
            viewportHeight = 400f,
            yaw = -35f,
            pitch = -15f,
            zoom = 1f
        )

        assertEquals(
            listOf("root", "body", "arm", "hand"),
            result.map { it.boneName }
        )
    }

    @Test
    fun `returns empty result for zero viewport size`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(createBone("root", Vec3.ZERO)),
            cubeVertices = emptyList(),
            viewportWidth = 0f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = 1f
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `returns empty result for invalid zoom`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(createBone("root", Vec3.ZERO)),
            cubeVertices = emptyList(),
            viewportWidth = 200f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = Float.NaN
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `returns empty result for invalid bone coordinates`() {
        val result = NpcBonePivotViewportProjection.project(
            bones = listOf(
                createBone(
                    "root",
                    Vec3(Float.NaN, 0f, 0f)
                )
            ),
            cubeVertices = emptyList(),
            viewportWidth = 200f,
            viewportHeight = 100f,
            yaw = 0f,
            pitch = 0f,
            zoom = 1f
        )

        assertTrue(result.isEmpty())
    }

    private fun createBone(
        name: String,
        pivot: Vec3
    ): GeckoBonePivotTransform.TransformedBone {
        return GeckoBonePivotTransform.TransformedBone(
            boneName = name,
            pivot = pivot,
            axisX = Vec3(1f, 0f, 0f),
            axisY = Vec3(0f, 1f, 0f),
            axisZ = Vec3(0f, 0f, 1f)
        )
    }

    private fun assertNear(
        expected: Float,
        actual: Float
    ) {
        assertTrue(
            kotlin.math.abs(expected - actual) < 0.0001f,
            "Ожидалось $expected, получено $actual"
        )
    }
}