
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import net.foxmediax.app.npc.GeckoUvMapper.Face
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef

class GeckoUvMultiCubeEditorScaleTest {

    @Test
    fun `scales rotated faces across cubes using actual corners`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(2f, 3f),
                    uvSize = Vec2(6f, 2f),
                    uvRotation = 90
                ),
                Face.EAST to CubeFaceUv(
                    uv = Vec2(30f, 30f),
                    uvSize = Vec2(3f, 3f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(15f, 4f),
                    uvSize = Vec2(-4f, 6f),
                    uvRotation = 270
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

        val originalFirstFaces = GeckoUvMapper.resolve(firstCube)
        val originalSecondFaces = GeckoUvMapper.resolve(secondCube)

        val originalFirstCorners = GeckoUvMapper.corners(
            originalFirstFaces.getValue(Face.NORTH)
        )

        val originalSecondCorners = GeckoUvMapper.corners(
            originalSecondFaces.getValue(Face.SOUTH)
        )

        val allPoints = originalFirstCorners + originalSecondCorners

        val centerU = (
                allPoints.minOf { it.x } +
                        allPoints.maxOf { it.x }
                ) * 0.5f

        val centerV = (
                allPoints.minOf { it.y } +
                        allPoints.maxOf { it.y }
                ) * 0.5f

        val scaleU = 1.5f
        val scaleV = 0.75f

        fun expectedCorners(
            corners: List<Vec2>
        ): List<Vec2> {
            return corners.map { point ->
                Vec2(
                    x = centerU +
                            (point.x - centerU) * scaleU,
                    y = centerV +
                            (point.y - centerV) * scaleV
                )
            }
        }

        val expectedFirst = expectedCorners(originalFirstCorners)
        val expectedSecond = expectedCorners(originalSecondCorners)

        val updated = GeckoUvMultiCubeEditor.scaleFaces(
            cubes = cubes,
            faces = selected,
            scaleU = scaleU,
            scaleV = scaleV
        )

        assertEquals(
            setOf(2, 7),
            updated.keys
        )

        val updatedFirstCube = firstCube.copy(
            uv = updated.getValue(2)
        )

        val updatedSecondCube = secondCube.copy(
            uv = updated.getValue(7)
        )

        val actualFirstCorners = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(updatedFirstCube)
                .getValue(Face.NORTH)
        )

        val actualSecondCorners = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(updatedSecondCube)
                .getValue(Face.SOUTH)
        )

        assertVec2ListNear(
            expected = expectedFirst,
            actual = actualFirstCorners
        )

        assertVec2ListNear(
            expected = expectedSecond,
            actual = actualSecondCorners
        )

        // Невыделенная грань первого куба не меняется.
        assertEquals(
            originalFirstFaces.getValue(Face.EAST),
            GeckoUvMapper.resolve(updatedFirstCube)
                .getValue(Face.EAST)
        )
    }

    @Test
    fun `preserves vertex mapping after anisotropic scaling`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(0f, 0f),
                    uvSize = Vec2(8f, 2f),
                    uvRotation = 90
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to CubeFaceUv(
                    uv = Vec2(14f, 4f),
                    uvSize = Vec2(3f, -6f),
                    uvRotation = 270
                )
            )
        )

        val firstOriginal = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(firstCube).getValue(Face.NORTH)
        )

        val secondOriginal = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(secondCube).getValue(Face.SOUTH)
        )

        val points = firstOriginal + secondOriginal

        val centerU = (
                points.minOf { it.x } +
                        points.maxOf { it.x }
                ) * 0.5f

        val centerV = (
                points.minOf { it.y } +
                        points.maxOf { it.y }
                ) * 0.5f

        val updated = GeckoUvMultiCubeEditor.scaleFaces(
            cubes = mapOf(
                0 to firstCube,
                1 to secondCube
            ),
            faces = setOf(
                FaceRef(0, Face.NORTH),
                FaceRef(1, Face.SOUTH)
            ),
            scaleU = 0.5f,
            scaleV = 2f
        )

        val actualFirst = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(
                firstCube.copy(uv = updated.getValue(0))
            ).getValue(Face.NORTH)
        )

        val actualSecond = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(
                secondCube.copy(uv = updated.getValue(1))
            ).getValue(Face.SOUTH)
        )

        assertVec2ListNear(
            expected = firstOriginal.map {
                Vec2(
                    centerU + (it.x - centerU) * 0.5f,
                    centerV + (it.y - centerV) * 2f
                )
            },
            actual = actualFirst
        )

        assertVec2ListNear(
            expected = secondOriginal.map {
                Vec2(
                    centerU + (it.x - centerU) * 0.5f,
                    centerV + (it.y - centerV) * 2f
                )
            },
            actual = actualSecond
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

    private fun assertVec2ListNear(
        expected: List<Vec2>,
        actual: List<Vec2>,
        tolerance: Float = 0.001f
    ) {
        assertEquals(
            expected.size,
            actual.size
        )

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
}
