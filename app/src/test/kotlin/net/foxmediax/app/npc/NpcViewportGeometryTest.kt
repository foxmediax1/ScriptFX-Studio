
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

        val first = NpcViewportGeometry.triangleDepth(
            vertices,
            NpcViewportGeometry.QUAD_TRIANGLES[0]
        )

        val second = NpcViewportGeometry.triangleDepth(
            vertices,
            NpcViewportGeometry.QUAD_TRIANGLES[1]
        )

        assertEquals(10f, first)
        assertEquals(20f, second)
    }

    @Test
    fun `rejects invalid triangle indices`() {
        val vertices = listOf(
            vertex(0f, 0f),
            vertex(10f, 0f),
            vertex(10f, 10f),
            vertex(0f, 10f)
        )

        assertFailsWithIllegalArgument {
            NpcViewportGeometry.triangleDepth(
                vertices,
                NpcViewportGeometry.Triangle(0, 1, 5)
            )
        }
    }

    private fun vertex(
        x: Float,
        y: Float,
        depth: Float = 0f
    ) = NpcViewportGeometry.ScreenVertex(
        x = x,
        y = y,
        depth = depth
    )

    private fun assertFailsWithIllegalArgument(
        block: () -> Unit
    ) {
        kotlin.test.assertFailsWith<IllegalArgumentException>(
            block = block
        )
    }
}
