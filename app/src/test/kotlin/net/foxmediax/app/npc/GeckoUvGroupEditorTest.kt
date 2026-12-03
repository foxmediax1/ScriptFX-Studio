
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import net.foxmediax.app.npc.GeckoUvGroupEditor.Operation
import net.foxmediax.app.npc.GeckoUvMapper.Face

class GeckoUvGroupEditorTest {

    @Test
    fun `translates single box uv without converting it`() {
        val cube = createBoxCube(
            origin = Vec2(4f, 5f)
        )

        val updated = GeckoUvGroupEditor.translateFaces(
            cube = cube,
            faces = setOf(Face.NORTH),
            deltaU = 2f,
            deltaV = -3f
        )

        assertEquals(
            Vec2(6f, 2f),
            updated.boxUv
        )

        assertTrue(updated.faces.isEmpty())
    }

    @Test
    fun `translates partial box uv selection independently`() {
        val cube = createBoxCube(
            origin = Vec2(4f, 5f),
            mirror = true
        )

        val originalFaces = GeckoUvMapper.resolve(cube)

        val selected = setOf(
            Face.NORTH,
            Face.EAST
        )

        val updatedUv = GeckoUvGroupEditor.translateFaces(
            cube = cube,
            faces = selected,
            deltaU = 5f,
            deltaV = 7f
        )

        assertNull(updatedUv.boxUv)
        assertEquals(6, updatedUv.faces.size)

        val updatedFaces = GeckoUvMapper.resolve(
            cube.copy(uv = updatedUv)
        )

        for (face in originalFaces.keys) {
            val original = originalFaces.getValue(face)
            val updated = updatedFaces.getValue(face)

            if (face in selected) {
                assertEquals(
                    Vec2(
                        original.uv.x + 5f,
                        original.uv.y + 7f
                    ),
                    updated.uv
                )
            } else {
                assertEquals(
                    original,
                    updated
                )
            }
        }
    }

    @Test
    fun `translating all box uv faces preserves box format`() {
        val cube = createBoxCube(
            origin = Vec2(3f, 8f)
        )

        val updated = GeckoUvGroupEditor.translateFaces(
            cube = cube,
            faces = GeckoUvMapper.resolve(cube).keys,
            deltaU = -2f,
            deltaV = 4f
        )

        assertEquals(
            Vec2(1f, 12f),
            updated.boxUv
        )

        assertTrue(updated.faces.isEmpty())
    }

    @Test
    fun `aligns left edges of selected faces`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 2f),
                    uvSize = Vec2(4f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(10f, 4f),
                    uvSize = Vec2(-2f, 3f)
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(5f, 9f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val originalEast = cube.uv.faces.getValue("east")

        val updatedUv = GeckoUvGroupEditor.apply(
            cube = cube,
            faces = setOf(Face.NORTH, Face.SOUTH),
            operation = Operation.ALIGN_LEFT
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        assertEquals(
            0f,
            bounds(updatedCube, Face.NORTH).minU,
            0.001f
        )

        assertEquals(
            0f,
            bounds(updatedCube, Face.SOUTH).minU,
            0.001f
        )

        assertEquals(
            originalEast,
            updatedCube.uv.faces.getValue("east")
        )

        assertEquals(
            Vec2(-2f, 3f),
            updatedCube.uv.faces.getValue("south").uvSize
        )
    }

    @Test
    fun `distributes horizontal faces evenly and keeps endpoints`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 1f),
                    uvSize = Vec2(2f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(5f, 3f),
                    uvSize = Vec2(4f, 1f)
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(15f, 5f),
                    uvSize = Vec2(2f, 3f)
                )
            )
        )

        val updatedUv = GeckoUvGroupEditor.apply(
            cube = cube,
            faces = setOf(
                Face.NORTH,
                Face.SOUTH,
                Face.EAST
            ),
            operation = Operation.DISTRIBUTE_X
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        val north = bounds(updatedCube, Face.NORTH)
        val south = bounds(updatedCube, Face.SOUTH)
        val east = bounds(updatedCube, Face.EAST)

        // Первая и последняя грани остаются на месте.
        assertEquals(0f, north.minU, 0.001f)
        assertEquals(2f, north.maxU, 0.001f)

        assertEquals(15f, east.minU, 0.001f)
        assertEquals(17f, east.maxU, 0.001f)

        // Между всеми соседними гранями одинаковый зазор.
        assertEquals(6.5f, south.minU, 0.001f)
        assertEquals(10.5f, south.maxU, 0.001f)

        val firstGap = south.minU - north.maxU
        val secondGap = east.minU - south.maxU

        assertEquals(firstGap, secondGap, 0.001f)
    }

    @Test
    fun `distributes vertical faces evenly`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 0f),
                    uvSize = Vec2(2f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(3f, 5f),
                    uvSize = Vec2(1f, 4f)
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(5f, 15f),
                    uvSize = Vec2(3f, 2f)
                )
            )
        )

        val updatedUv = GeckoUvGroupEditor.apply(
            cube = cube,
            faces = setOf(
                Face.NORTH,
                Face.SOUTH,
                Face.EAST
            ),
            operation = Operation.DISTRIBUTE_Y
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        val north = bounds(updatedCube, Face.NORTH)
        val south = bounds(updatedCube, Face.SOUTH)
        val east = bounds(updatedCube, Face.EAST)

        assertEquals(0f, north.minV, 0.001f)
        assertEquals(2f, north.maxV, 0.001f)

        assertEquals(15f, east.minV, 0.001f)
        assertEquals(17f, east.maxV, 0.001f)

        assertEquals(6.5f, south.minV, 0.001f)
        assertEquals(10.5f, south.maxV, 0.001f)

        val firstGap = south.minV - north.maxV
        val secondGap = east.minV - south.maxV

        assertEquals(firstGap, secondGap, 0.001f)
    }

    @Test
    fun `aligns rotated faces using their actual bounds`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 2f),
                    uvSize = Vec2(6f, 2f),
                    uvRotation = 90
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(10f, 3f),
                    uvSize = Vec2(-4f, 6f),
                    uvRotation = 270
                )
            )
        )

        val updatedUv = GeckoUvGroupEditor.apply(
            cube = cube,
            faces = setOf(Face.NORTH, Face.SOUTH),
            operation = Operation.ALIGN_CENTER_X
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        val north = bounds(updatedCube, Face.NORTH)
        val south = bounds(updatedCube, Face.SOUTH)

        assertEquals(
            north.centerU,
            south.centerU,
            0.001f
        )

        assertEquals(
            90,
            updatedCube.uv.faces.getValue("north").uvRotation
        )

        assertEquals(
            270,
            updatedCube.uv.faces.getValue("south").uvRotation
        )

        assertEquals(
            Vec2(6f, 2f),
            updatedCube.uv.faces.getValue("north").uvSize
        )

        assertEquals(
            Vec2(-4f, 6f),
            updatedCube.uv.faces.getValue("south").uvSize
        )
    }

    @Test
    fun `returns null when only one face is selected`() {
        val cube = createBoxCube(
            origin = Vec2(0f, 0f)
        )

        assertNull(
            GeckoUvGroupEditor.apply(
                cube = cube,
                faces = setOf(Face.NORTH),
                operation = Operation.ALIGN_LEFT
            )
        )
    }

    @Test
    fun `returns null when faces are already aligned`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(4f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(0f, 5f),
                    uvSize = Vec2(2f, 3f)
                )
            )
        )

        assertNull(
            GeckoUvGroupEditor.apply(
                cube = cube,
                faces = setOf(Face.NORTH, Face.SOUTH),
                operation = Operation.ALIGN_LEFT
            )
        )
    }

    @Test
    fun `rejects non finite translation`() {
        val cube = createBoxCube(
            origin = Vec2(0f, 0f)
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvGroupEditor.translateFaces(
                cube = cube,
                faces = setOf(Face.NORTH),
                deltaU = Float.NaN,
                deltaV = 0f
            )
        }
    }

    @Test
    fun `empty translation selection preserves original uv`() {
        val cube = createBoxCube(
            origin = Vec2(3f, 5f)
        )

        val updated = GeckoUvGroupEditor.translateFaces(
            cube = cube,
            faces = emptySet(),
            deltaU = 2f,
            deltaV = 2f
        )

        assertEquals(cube.uv, updated)
    }

    private fun createBoxCube(
        origin: Vec2,
        mirror: Boolean = false
    ): Cube {
        return Cube(
            origin = Vec3(0f, 0f, 0f),
            size = Vec3(8f, 12f, 2f),
            mirror = mirror,
            uv = CubeUv(
                boxUv = origin
            )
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

    private fun bounds(
        cube: Cube,
        face: Face
    ): FaceBoundsForTest {
        val faceUv = GeckoUvMapper.resolve(cube)
            .getValue(face)

        val corners = GeckoUvMapper.corners(faceUv)

        return FaceBoundsForTest(
            minU = corners.minOf { it.x },
            maxU = corners.maxOf { it.x },
            minV = corners.minOf { it.y },
            maxV = corners.maxOf { it.y }
        )
    }

    private data class FaceBoundsForTest(
        val minU: Float,
        val maxU: Float,
        val minV: Float,
        val maxV: Float
    ) {
        val centerU: Float
            get() = (minU + maxU) * 0.5f
    }
}
