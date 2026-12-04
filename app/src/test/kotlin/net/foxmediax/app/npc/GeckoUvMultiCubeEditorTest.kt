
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
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef

class GeckoUvMultiCubeEditorTest {

    @Test
    fun `moves selected faces from different cubes`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(4f, 4f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(10f, 0f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(20f, 0f),
                    uvSize = Vec2(3f, 3f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(30f, 5f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val cubes = mapOf(
            2 to firstCube,
            7 to secondCube
        )

        val selected = setOf(
            FaceRef(2, Face.NORTH),
            FaceRef(7, Face.SOUTH)
        )

        val updated = GeckoUvMultiCubeEditor.translateFaces(
            cubes = cubes,
            faces = selected,
            deltaU = 5f,
            deltaV = -3f
        )

        assertEquals(
            setOf(2, 7),
            updated.keys
        )

        val firstUpdated = GeckoUvMapper.resolve(
            firstCube.copy(
                uv = updated.getValue(2)
            )
        )

        val secondUpdated = GeckoUvMapper.resolve(
            secondCube.copy(
                uv = updated.getValue(7)
            )
        )

        assertEquals(
            Vec2(5f, -3f),
            firstUpdated.getValue(Face.NORTH).uv
        )

        assertEquals(
            Vec2(30f, 2f),
            secondUpdated.getValue(Face.SOUTH).uv
        )

        // Другие грани остаются на прежних местах.
        assertEquals(
            firstCube.uv.faces.getValue("south"),
            updated.getValue(2).faces.getValue("south")
        )

        assertEquals(
            secondCube.uv.faces.getValue("north"),
            updated.getValue(7).faces.getValue("north")
        )
    }

    @Test
    fun `keeps box uv support for multiple cubes`() {
        val firstCube = createBoxCube(
            origin = Vec2(0f, 0f)
        )

        val secondCube = createBoxCube(
            origin = Vec2(20f, 10f)
        )

        val updated = GeckoUvMultiCubeEditor.translateFaces(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            ),
            faces = setOf(
                FaceRef(0, Face.NORTH),
                FaceRef(1, Face.SOUTH)
            ),
            deltaU = 4f,
            deltaV = 6f
        )

        // Одиночное выделение Box UV сохраняет формат Box UV
        // и перемещает развёртку соответствующего куба.
        assertEquals(
            Vec2(4f, 6f),
            updated.getValue(0).boxUv
        )

        assertEquals(
            Vec2(24f, 16f),
            updated.getValue(1).boxUv
        )

        assertTrue(
            updated.values.all {
                it.faces.isEmpty()
            }
        )
    }

    @Test
    fun `ignores unknown cube indices`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 2f),
                    uvSize = Vec2(3f, 4f)
                )
            )
        )

        val updated = GeckoUvMultiCubeEditor.translateFaces(
            cubes = mapOf(0 to cube),
            faces = setOf(
                FaceRef(99, Face.NORTH)
            ),
            deltaU = 2f,
            deltaV = 3f
        )

        assertTrue(updated.isEmpty())
    }

    @Test
    fun `does not change empty selection`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 2f),
                    uvSize = Vec2(3f, 4f)
                )
            )
        )

        val updated = GeckoUvMultiCubeEditor.translateFaces(
            cubes = mapOf(0 to cube),
            faces = emptySet(),
            deltaU = 5f,
            deltaV = 5f
        )

        assertTrue(updated.isEmpty())
    }

    @Test
    fun `rejects non finite movement`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 2f),
                    uvSize = Vec2(3f, 4f)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvMultiCubeEditor.translateFaces(
                cubes = mapOf(0 to cube),
                faces = setOf(
                    FaceRef(0, Face.NORTH)
                ),
                deltaU = Float.NaN,
                deltaV = 0f
            )
        }
    }

    @Test
    fun `selects faces from multiple cubes using one rectangle`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(4f, 0f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val selected = GeckoUvSelection.selectFullyContainedFaces(
            cubes = mapOf(
                3 to firstCube,
                8 to secondCube
            ),
            first = Vec2(-1f, -1f),
            second = Vec2(7f, 3f)
        )

        assertEquals(
            setOf(
                FaceRef(3, Face.NORTH),
                FaceRef(8, Face.SOUTH)
            ),
            selected
        )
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

    private fun createBoxCube(
        origin: Vec2
    ): Cube {
        return Cube(
            origin = Vec3(0f, 0f, 0f),
            size = Vec3(8f, 12f, 2f),
            uv = CubeUv(
                boxUv = origin
            )
        )
    }
}
