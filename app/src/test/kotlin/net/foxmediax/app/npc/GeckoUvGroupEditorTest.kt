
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

        assertEquals(0f, north.minU, 0.001f)
        assertEquals(2f, north.maxU, 0.001f)

        assertEquals(15f, east.minU, 0.001f)
        assertEquals(17f, east.maxU, 0.001f)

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

    @Test
    fun `scales selected faces using their actual corners`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(2f, 2f),
                    uvRotation = 90
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(8f, 0f),
                    uvSize = Vec2(-2f, 2f),
                    uvRotation = 270
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(20f, 20f),
                    uvSize = Vec2(3f, 3f)
                )
            )
        )

        val selected = setOf(
            Face.NORTH,
            Face.SOUTH
        )

        val originalFaces = GeckoUvMapper.resolve(cube)
        val originalEast = originalFaces.getValue(Face.EAST)

        val originalSelectedCorners = selected.associateWith { face ->
            GeckoUvMapper.corners(
                originalFaces.getValue(face)
            )
        }

        val allSelectedPoints = originalSelectedCorners.values.flatten()

        val centerU = (
                allSelectedPoints.minOf { it.x } +
                        allSelectedPoints.maxOf { it.x }
                ) * 0.5f

        val centerV = (
                allSelectedPoints.minOf { it.y } +
                        allSelectedPoints.maxOf { it.y }
                ) * 0.5f

        val scaleU = 2f
        val scaleV = 0.5f

        val expectedCorners = originalSelectedCorners.mapValues { (_, corners) ->
            corners.map { point ->
                Vec2(
                    x = centerU + (point.x - centerU) * scaleU,
                    y = centerV + (point.y - centerV) * scaleV
                )
            }
        }

        val updatedUv = GeckoUvGroupEditor.scale(
            cube = cube,
            faces = selected,
            scaleU = scaleU,
            scaleV = scaleV
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        val updatedFaces = GeckoUvMapper.resolve(updatedCube)

        for (face in selected) {
            assertVec2ListNear(
                expected = expectedCorners.getValue(face),
                actual = GeckoUvMapper.corners(
                    updatedFaces.getValue(face)
                )
            )
        }

        // Невыбранная грань не изменяется.
        assertEquals(
            originalEast,
            updatedFaces.getValue(Face.EAST)
        )
    }

    @Test
    fun `scales partial box uv selection and converts it to per face`() {
        val cube = createBoxCube(
            origin = Vec2(4f, 5f)
        )

        val originalFaces = GeckoUvMapper.resolve(cube)

        val selected = setOf(
            Face.NORTH,
            Face.EAST
        )

        val originalCorners = selected.associateWith { face ->
            GeckoUvMapper.corners(
                originalFaces.getValue(face)
            )
        }

        val points = originalCorners.values.flatten()

        val centerU = (
                points.minOf { it.x } +
                        points.maxOf { it.x }
                ) * 0.5f

        val centerV = (
                points.minOf { it.y } +
                        points.maxOf { it.y }
                ) * 0.5f

        val expectedCorners = originalCorners.mapValues { (_, corners) ->
            corners.map { point ->
                Vec2(
                    x = centerU + (point.x - centerU) * 1.5f,
                    y = centerV + (point.y - centerV) * 0.75f
                )
            }
        }

        val updatedUv = GeckoUvGroupEditor.scale(
            cube = cube,
            faces = selected,
            scaleU = 1.5f,
            scaleV = 0.75f
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидалось изменение UV.")
        )

        assertNull(updatedCube.uv.boxUv)
        assertEquals(6, updatedCube.uv.faces.size)

        val updatedFaces = GeckoUvMapper.resolve(updatedCube)

        for (face in originalFaces.keys) {
            if (face in selected) {
                assertVec2ListNear(
                    expected = expectedCorners.getValue(face),
                    actual = GeckoUvMapper.corners(
                        updatedFaces.getValue(face)
                    )
                )
            } else {
                assertEquals(
                    originalFaces.getValue(face),
                    updatedFaces.getValue(face)
                )
            }
        }
    }

    @Test
    fun `rejects invalid scale factors`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(2f, 2f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(5f, 0f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvGroupEditor.scale(
                cube = cube,
                faces = setOf(Face.NORTH, Face.SOUTH),
                scaleU = 0f,
                scaleV = 1f
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoUvGroupEditor.scale(
                cube = cube,
                faces = setOf(Face.NORTH, Face.SOUTH),
                scaleU = Float.NaN,
                scaleV = 1f
            )
        }
    }

    @Test
    fun `rotates selected faces clockwise and preserves vertex mapping`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(2f, 4f)
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(6f, 0f),
                    uvSize = Vec2(2f, 2f)
                )
            )
        )

        val originalFaces = GeckoUvMapper.resolve(cube)

        val center = Vec2(4f, 2f)

        val updatedUv = GeckoUvGroupEditor.rotate(
            cube = cube,
            faces = setOf(Face.NORTH, Face.SOUTH),
            quarterTurnsClockwise = 1
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидался поворот UV.")
        )

        for (face in setOf(Face.NORTH, Face.SOUTH)) {
            val originalCorners = GeckoUvMapper.corners(
                originalFaces.getValue(face)
            )

            val expectedCorners = originalCorners.map {
                rotateClockwise(
                    point = it,
                    center = center
                )
            }

            val actualCorners = GeckoUvMapper.corners(
                GeckoUvMapper.resolve(updatedCube).getValue(face)
            )

            assertVec2ListNear(
                expected = expectedCorners,
                actual = actualCorners
            )
        }

        assertEquals(
            90,
            updatedCube.uv.faces.getValue("north").uvRotation
        )

        assertEquals(
            90,
            updatedCube.uv.faces.getValue("south").uvRotation
        )
    }

    @Test
    fun `counterclockwise rotation restores original uv corners`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(1f, 2f),
                    uvSize = Vec2(5f, 3f),
                    uvRotation = 90
                ),
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(10f, 4f),
                    uvSize = Vec2(-4f, 2f),
                    uvRotation = 270
                )
            )
        )

        val originalCorners = GeckoUvMapper.resolve(cube)
            .mapValues { (_, faceUv) ->
                GeckoUvMapper.corners(faceUv)
            }

        val selected = setOf(Face.NORTH, Face.SOUTH)

        val turnedUv = GeckoUvGroupEditor.rotate(
            cube = cube,
            faces = selected,
            quarterTurnsClockwise = 1
        ) ?: error("Ожидался первый поворот.")

        val turnedCube = cube.copy(
            uv = turnedUv
        )

        val restoredUv = GeckoUvGroupEditor.rotate(
            cube = turnedCube,
            faces = selected,
            quarterTurnsClockwise = -1
        ) ?: error("Ожидался обратный поворот.")

        val restoredCube = turnedCube.copy(
            uv = restoredUv
        )

        val restoredCorners = GeckoUvMapper.resolve(restoredCube)

        for (face in selected) {
            assertVec2ListNear(
                expected = originalCorners.getValue(face),
                actual = GeckoUvMapper.corners(
                    restoredCorners.getValue(face)
                )
            )
        }
    }

    @Test
    fun `rotating partial box uv selection converts it to per face`() {
        val cube = createBoxCube(
            origin = Vec2(4f, 5f)
        )

        val originalFaces = GeckoUvMapper.resolve(cube)

        val selected = setOf(
            Face.NORTH,
            Face.EAST
        )

        val selectedCorners = selected.associateWith { face ->
            GeckoUvMapper.corners(
                originalFaces.getValue(face)
            )
        }

        val selectedPoints = selectedCorners.values.flatten()

        val center = Vec2(
            x = (
                    selectedPoints.minOf { it.x } +
                            selectedPoints.maxOf { it.x }
                    ) * 0.5f,
            y = (
                    selectedPoints.minOf { it.y } +
                            selectedPoints.maxOf { it.y }
                    ) * 0.5f
        )

        val updatedUv = GeckoUvGroupEditor.rotate(
            cube = cube,
            faces = selected,
            quarterTurnsClockwise = 1
        )

        val updatedCube = cube.copy(
            uv = updatedUv ?: error("Ожидался поворот UV.")
        )

        assertNull(updatedCube.uv.boxUv)
        assertEquals(6, updatedCube.uv.faces.size)

        val updatedFaces = GeckoUvMapper.resolve(updatedCube)

        for (face in originalFaces.keys) {
            if (face in selected) {
                val expected = selectedCorners.getValue(face).map {
                    rotateClockwise(it, center)
                }

                assertVec2ListNear(
                    expected = expected,
                    actual = GeckoUvMapper.corners(
                        updatedFaces.getValue(face)
                    )
                )
            } else {
                assertEquals(
                    originalFaces.getValue(face),
                    updatedFaces.getValue(face)
                )
            }
        }
    }

    @Test
    fun `does not rotate when zero quarter turns are requested`() {
        val cube = createBoxCube(
            origin = Vec2(0f, 0f)
        )

        assertNull(
            GeckoUvGroupEditor.rotate(
                cube = cube,
                faces = GeckoUvMapper.resolve(cube).keys,
                quarterTurnsClockwise = 0
            )
        )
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

    private fun rotateClockwise(
        point: Vec2,
        center: Vec2
    ): Vec2 {
        return Vec2(
            x = center.x - (point.y - center.y),
            y = center.y + (point.x - center.x)
        )
    }

    private fun assertVec2ListNear(
        expected: List<Vec2>,
        actual: List<Vec2>,
        tolerance: Float = 0.001f
    ) {
        assertEquals(expected.size, actual.size)

        expected.zip(actual).forEach { (expectedPoint, actualPoint) ->
            assertEquals(
                expectedPoint.x,
                actualPoint.x,
                tolerance
            )

            assertEquals(
                expectedPoint.y,
                actualPoint.y,
                tolerance
            )
        }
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
