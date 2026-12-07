package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import net.foxmediax.app.npc.GeckoUvMapper.Face
import net.foxmediax.app.npc.GeckoUvOverlapDetector.Bounds
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef

class GeckoUvOverlapDetectorTest {

    @Test
    fun `detects partial overlap between different cubes`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(2f, 1f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            )
        )

        assertFalse(result.truncated)
        assertEquals(2, result.analyzedFaceCount)
        assertEquals(1, result.overlaps.size)

        val overlap = result.overlaps.single()

        assertEquals(
            FaceRef(0, Face.NORTH),
            overlap.first
        )

        assertEquals(
            FaceRef(1, Face.SOUTH),
            overlap.second
        )

        assertEquals(
            Bounds(
                left = 2f,
                top = 1f,
                right = 4f,
                bottom = 4f
            ),
            overlap.intersection
        )

        assertEquals(
            6f,
            overlap.intersectionArea,
            0.001f
        )

        assertEquals(
            0.375f,
            overlap.firstCoverage,
            0.001f
        )

        assertEquals(
            0.375f,
            overlap.secondCoverage,
            0.001f
        )

        assertFalse(overlap.isExactMatch)
    }

    @Test
    fun `detects exact matching UV rectangles`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(5f, 7f),
                    size = Vec2(4f, 3f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(5f, 7f),
                    size = Vec2(4f, 3f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            )
        )

        val overlap = result.overlaps.single()

        assertTrue(overlap.isExactMatch)
        assertEquals(
            1f,
            overlap.firstCoverage,
            0.001f
        )
        assertEquals(
            1f,
            overlap.secondCoverage,
            0.001f
        )
    }

    @Test
    fun `does not report rectangles that only touch at edge`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(4f, 0f),
                    size = Vec2(3f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            )
        )

        assertTrue(result.overlaps.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `detects overlapping faces inside the same cube`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                ),
                Face.SOUTH to face(
                    uv = Vec2(2f, 2f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                3 to cube
            )
        )

        assertEquals(1, result.overlaps.size)

        val overlap = result.overlaps.single()

        assertEquals(
            FaceRef(3, Face.NORTH),
            overlap.first
        )

        assertEquals(
            FaceRef(3, Face.SOUTH),
            overlap.second
        )

        assertEquals(
            4f,
            overlap.intersectionArea,
            0.001f
        )
    }

    @Test
    fun `uses actual bounds for negative UV size and rotation`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(6f, 6f),
                    uvSize = Vec2(-4f, -4f),
                    uvRotation = 90
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(4f, 4f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            )
        )

        val overlap = result.overlaps.single()

        assertEquals(
            Bounds(
                left = 4f,
                top = 4f,
                right = 6f,
                bottom = 6f
            ),
            overlap.intersection
        )

        assertEquals(
            4f,
            overlap.intersectionArea,
            0.001f
        )
    }

    @Test
    fun `analyzes only requested faces`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                ),
                Face.EAST to face(
                    uv = Vec2(1f, 1f),
                    size = Vec2(2f, 2f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(1f, 1f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            ),
            faces = setOf(
                FaceRef(0, Face.NORTH),
                FaceRef(1, Face.SOUTH)
            )
        )

        assertEquals(2, result.analyzedFaceCount)
        assertEquals(1, result.overlaps.size)

        assertEquals(
            FaceRef(0, Face.NORTH),
            result.overlaps.single().first
        )
    }

    @Test
    fun `respects minimum intersection area`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(3f, 3f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            ),
            minimumIntersectionArea = 2f
        )

        assertTrue(result.overlaps.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `reports when pair check budget is reached`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val thirdCube = createCube(
            faces = mapOf(
                Face.EAST to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube,
                2 to thirdCube
            ),
            maxPairChecks = 1L
        )

        assertTrue(result.truncated)
        assertEquals(1L, result.pairChecks)
        assertEquals(1, result.overlaps.size)
    }

    @Test
    fun `reports when overlap result limit is reached`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val thirdCube = createCube(
            faces = mapOf(
                Face.EAST to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube,
                2 to thirdCube
            ),
            maxOverlaps = 1
        )

        assertTrue(result.truncated)
        assertEquals(1, result.overlaps.size)
    }

    @Test
    fun `returns empty result for empty input`() {
        val result = GeckoUvOverlapDetector.analyze(
            cubes = emptyMap()
        )

        assertTrue(result.overlaps.isEmpty())
        assertEquals(0, result.analyzedFaceCount)
        assertEquals(0L, result.pairChecks)
        assertFalse(result.truncated)
    }

    @Test
    fun `does not compare a single face with itself`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val result = GeckoUvOverlapDetector.analyze(
            cubes = mapOf(0 to cube)
        )

        assertEquals(1, result.analyzedFaceCount)
        assertEquals(0, result.overlaps.size)
        assertEquals(0L, result.pairChecks)
        assertFalse(result.truncated)
    }

    @Test
    fun `rejects invalid analysis limits`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvOverlapDetector.analyze(
                cubes = mapOf(0 to cube),
                minimumIntersectionArea = Float.NaN
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoUvOverlapDetector.analyze(
                cubes = mapOf(0 to cube),
                minimumIntersectionArea = -1f
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoUvOverlapDetector.analyze(
                cubes = mapOf(0 to cube),
                maxPairChecks = 0L
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoUvOverlapDetector.analyze(
                cubes = mapOf(0 to cube),
                maxOverlaps = 0
            )
        }
    }

    private fun face(
        uv: Vec2,
        size: Vec2
    ): CubeFaceUv {
        return CubeFaceUv(
            uv = uv,
            uvSize = size
        )
    }

    private fun createCube(
        faces: Map<Face, CubeFaceUv>
    ): Cube {
        return Cube(
            origin = Vec3(0f, 0f, 0f),
            size = Vec3(8f, 8f, 8f),
            uv = CubeUv(
                faces = faces.mapKeys { (face, _) ->
                    face.key
                }
            )
        )
    }
}