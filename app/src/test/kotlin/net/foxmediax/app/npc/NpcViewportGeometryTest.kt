package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class NpcViewportGeometryTest {

    @Test
    fun `recognizes front facing quad`() {
        val vertices = listOf(
            vertex(0f, 0f),
            vertex(10f, 0f),
            vertex(10f, 10f),
            vertex(0f, 10f)
        )

        assertTrue(
            NpcViewportGeometry.isFrontFacing(vertices)
        )
    }

    @Test
    fun `rejects back facing quad`() {
        val vertices = listOf(
            vertex(0f, 10f),
            vertex(10f, 10f),
            vertex(10f, 0f),
            vertex(0f, 0f)
        )

        assertFalse(
            NpcViewportGeometry.isFrontFacing(vertices)
        )
    }

    @Test
    fun `rejects edge on quad`() {
        val vertices = listOf(
            vertex(0f, 0f),
            vertex(10f, 0f),
            vertex(20f, 0f),
            vertex(30f, 0f)
        )

        assertFalse(
            NpcViewportGeometry.isFrontFacing(vertices)
        )
    }

    @Test
    fun `rejects invalid vertex count`() {
        assertFalse(
            NpcViewportGeometry.isFrontFacing(
                listOf(
                    vertex(0f, 0f),
                    vertex(10f, 0f),
                    vertex(10f, 10f)
                )
            )
        )
    }

    @Test
    fun `splits quad into expected triangles`() {
        assertEquals(
            listOf(
                NpcViewportGeometry.Triangle(0, 1, 2),
                NpcViewportGeometry.Triangle(0, 2, 3)
            ),
            NpcViewportGeometry.QUAD_TRIANGLES
        )
    }

    @Test
    fun `calculates depth independently for each triangle`() {
        val vertices = listOf(
            vertex(0f, 0f, 0f),
            vertex(10f, 0f, 10f),
            vertex(10f, 10f, 20f),
            vertex(0f, 10f, 40f)
        )

        assertEquals(
            10f,
            NpcViewportGeometry.triangleDepth(
                vertices,
                NpcViewportGeometry.QUAD_TRIANGLES[0]
            )
        )

        assertEquals(
            20f,
            NpcViewportGeometry.triangleDepth(
                vertices,
                NpcViewportGeometry.QUAD_TRIANGLES[1]
            )
        )
    }

    @Test
    fun `rejects invalid triangle indices`() {
        val vertices = listOf(
            vertex(0f, 0f),
            vertex(10f, 0f),
            vertex(10f, 10f),
            vertex(0f, 10f)
        )

        assertFailsWith<IllegalArgumentException> {
            NpcViewportGeometry.triangleDepth(
                vertices,
                NpcViewportGeometry.Triangle(0, 1, 5)
            )
        }
    }

    @Test
    fun `selects bone inside triangle`() {
        val triangles = listOf(
            pickTriangle("head", depth = 0f)
        )

        assertEquals(
            "head",
            NpcViewportGeometry.pickBoneAt(
                triangles = triangles,
                x = 2f,
                y = 2f
            )
        )
    }

    @Test
    fun `returns null outside all triangles`() {
        val triangles = listOf(
            pickTriangle("head", depth = 0f)
        )

        assertNull(
            NpcViewportGeometry.pickBoneAt(
                triangles = triangles,
                x = 20f,
                y = 20f
            )
        )
    }

    @Test
    fun `selects nearest bone when triangles overlap`() {
        val triangles = listOf(
            pickTriangle("body", depth = 5f),
            pickTriangle("head", depth = 15f),
            pickTriangle("arm", depth = 9f)
        )

        assertEquals(
            "head",
            NpcViewportGeometry.pickBoneAt(
                triangles = triangles,
                x = 2f,
                y = 2f
            )
        )
    }

    @Test
    fun `selects triangle on its edge`() {
        val triangles = listOf(
            pickTriangle("arm", depth = 3f)
        )

        assertEquals(
            "arm",
            NpcViewportGeometry.pickBoneAt(
                triangles = triangles,
                x = 5f,
                y = 5f
            )
        )
    }

    @Test
    fun `ignores degenerate picking triangle`() {
        val triangle = NpcViewportGeometry.PickTriangle(
            boneName = "invalid",
            first = vertex(0f, 0f),
            second = vertex(5f, 5f),
            third = vertex(10f, 10f)
        )

        assertNull(
            NpcViewportGeometry.pickBoneAt(
                triangles = listOf(triangle),
                x = 5f,
                y = 5f
            )
        )
    }

    @Test
    fun `selects exact cube inside triangle`() {
        val triangles = listOf(
            pickTriangle(
                boneName = "body",
                depth = 5f,
                cubeIndex = 0
            ),
            pickTriangle(
                boneName = "body",
                depth = 10f,
                cubeIndex = 1
            )
        )

        val hit = NpcViewportGeometry.pickCubeAt(
            triangles = triangles,
            x = 2f,
            y = 2f
        )

        assertEquals(
            NpcViewportGeometry.PickHit(
                boneName = "body",
                cubeIndex = 1,
                depth = 10f
            ),
            hit
        )
    }

    @Test
    fun `selects nearest cube when different cubes overlap`() {
        val triangles = listOf(
            pickTriangle("body", depth = 3f, cubeIndex = 0),
            pickTriangle("body", depth = 12f, cubeIndex = 1),
            pickTriangle("arm", depth = 8f, cubeIndex = 0)
        )

        val hit = NpcViewportGeometry.pickCubeAt(
            triangles = triangles,
            x = 2f,
            y = 2f
        )

        assertEquals("body", hit?.boneName)
        assertEquals(1, hit?.cubeIndex)
        assertEquals(12f, hit?.depth)
    }

    @Test
    fun `returns null cube hit outside all triangles`() {
        val hit = NpcViewportGeometry.pickCubeAt(
            triangles = listOf(
                pickTriangle("body", depth = 5f, cubeIndex = 3)
            ),
            x = 50f,
            y = 50f
        )

        assertNull(hit)
    }

    @Test
    fun `rejects non finite picking coordinates`() {
        val triangles = listOf(
            pickTriangle("body", depth = 5f)
        )

        assertNull(
            NpcViewportGeometry.pickCubeAt(
                triangles = triangles,
                x = Float.NaN,
                y = 2f
            )
        )

        assertNull(
            NpcViewportGeometry.pickCubeAt(
                triangles = triangles,
                x = 2f,
                y = Float.POSITIVE_INFINITY
            )
        )
    }

    private fun pickTriangle(
        boneName: String,
        depth: Float,
        cubeIndex: Int = 0
    ) = NpcViewportGeometry.PickTriangle(
        boneName = boneName,
        first = vertex(0f, 0f, depth),
        second = vertex(10f, 0f, depth),
        third = vertex(0f, 10f, depth),
        cubeIndex = cubeIndex
    )

    private fun vertex(
        x: Float,
        y: Float,
        depth: Float = 0f
    ) = NpcViewportGeometry.ScreenVertex(
        x = x,
        y = y,
        depth = depth
    )
}