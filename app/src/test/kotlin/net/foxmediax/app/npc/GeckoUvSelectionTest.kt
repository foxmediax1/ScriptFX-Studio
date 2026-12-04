
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import net.foxmediax.app.npc.GeckoUvMapper.Face

class GeckoUvSelectionTest {

    @Test
    fun `selects only fully contained faces in reverse drag direction`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 1f),
                    uvSize = Vec2(2f, 2f),
                    uvRotation = 90
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(3.5f, 1f),
                    uvSize = Vec2(2f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(6f, 1f),
                    uvSize = Vec2(2f, 2f)
                ),
                Face.UP to CubeFaceUv(
                    uv = Vec2(3f, 3f),
                    uvSize = Vec2(-2f, -2f),
                    uvRotation = 270
                )
            )
        )

        val selected = GeckoUvSelection.selectFullyContainedFaces(
            cube = cube,
            first = Vec2(4f, 4f),
            second = Vec2(0f, 0f)
        )

        assertEquals(
            setOf(
                Face.NORTH,
                Face.UP
            ),
            selected
        )
    }

    @Test
    fun `does not select partially intersecting faces`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(4f, 4f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(3f, 1f),
                    uvSize = Vec2(3f, 2f)
                )
            )
        )

        val selected = GeckoUvSelection.selectFullyContainedFaces(
            cube = cube,
            first = Vec2(0f, 0f),
            second = Vec2(5f, 5f)
        )

        assertEquals(
            setOf(Face.NORTH),
            selected
        )
    }

    @Test
    fun `returns empty selection for a degenerate rectangle`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(4f, 4f)
                )
            )
        )

        val selected = GeckoUvSelection.selectFullyContainedFaces(
            cube = cube,
            first = Vec2(2f, 0f),
            second = Vec2(2f, 5f)
        )

        assertTrue(selected.isEmpty())
    }

    @Test
    fun `supports box uv and mirrored box uv`() {
        val cube = Cube(
            origin = Vec3(0f, 0f, 0f),
            size = Vec3(8f, 12f, 2f),
            mirror = true,
            uv = CubeUv(
                boxUv = Vec2(4f, 5f)
            )
        )

        val resolved = GeckoUvMapper.resolve(cube)
        val north = resolved.getValue(Face.NORTH)
        val northCorners = GeckoUvMapper.corners(north)

        val first = Vec2(
            x = northCorners.minOf { it.x } - 0.5f,
            y = northCorners.minOf { it.y } - 0.5f
        )

        val second = Vec2(
            x = northCorners.maxOf { it.x } + 0.5f,
            y = northCorners.maxOf { it.y } + 0.5f
        )

        val selected = GeckoUvSelection.selectFullyContainedFaces(
            cube = cube,
            first = first,
            second = second
        )

        assertTrue(Face.NORTH in selected)
    }

    @Test
    fun `rejects non finite rectangle coordinates`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(4f, 4f)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvSelection.selectFullyContainedFaces(
                cube = cube,
                first = Vec2(Float.NaN, 0f),
                second = Vec2(4f, 4f)
            )
        }
    }

    private fun createCube(
        faces: Map<Face, CubeFaceUv>
    ): Cube {
        return Cube(
            origin = Vec3(0f, 0f, 0f),
            size = Vec3(8f, 12f, 2f),
            uv = CubeUv(
                faces = faces.mapKeys { (face, _) ->
                    face.key
                }
            )
        )
    }
}
