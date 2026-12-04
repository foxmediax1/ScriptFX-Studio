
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
import net.foxmediax.app.npc.GeckoUvMultiCubeResizeEditor.Handle
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef

class GeckoUvMultiCubeResizeEditorTest {

    @Test
    fun `calculates bounds across multiple cubes`() {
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
                    uv = Vec2(10f, 0f),
                    size = Vec2(2f, 2f)
                )
            )
        )

        val bounds = GeckoUvMultiCubeResizeEditor.calculateBounds(
            cubes = mapOf(
                2 to firstCube,
                7 to secondCube
            ),
            faces = setOf(
                FaceRef(2, Face.NORTH),
                FaceRef(7, Face.SOUTH)
            )
        )

        assertEquals(
            GeckoUvMultiCubeResizeEditor.Bounds(
                left = 0f,
                top = 0f,
                right = 12f,
                bottom = 4f
            ),
            bounds
        )
    }

    @Test
    fun `calculates opposite anchor for corner and edge handles`() {
        val bounds = GeckoUvMultiCubeResizeEditor.Bounds(
            left = 2f,
            top = 3f,
            right = 12f,
            bottom = 13f
        )

        assertEquals(
            Vec2(12f, 13f),
            GeckoUvMultiCubeResizeEditor.oppositeAnchor(
                bounds,
                Handle.NORTH_WEST
            )
        )

        assertEquals(
            Vec2(2f, 13f),
            GeckoUvMultiCubeResizeEditor.oppositeAnchor(
                bounds,
                Handle.NORTH_EAST
            )
        )

        assertEquals(
            Vec2(7f, 13f),
            GeckoUvMultiCubeResizeEditor.oppositeAnchor(
                bounds,
                Handle.NORTH
            )
        )

        assertEquals(
            Vec2(2f, 8f),
            GeckoUvMultiCubeResizeEditor.oppositeAnchor(
                bounds,
                Handle.EAST
            )
        )
    }

    @Test
    fun `calculates non uniform scale from corner handle`() {
        val bounds = GeckoUvMultiCubeResizeEditor.Bounds(
            left = 0f,
            top = 0f,
            right = 12f,
            bottom = 4f
        )

        val scale = GeckoUvMultiCubeResizeEditor.calculateScale(
            bounds = bounds,
            handle = Handle.SOUTH_EAST,
            pointer = Vec2(18f, 8f)
        )

        assertEquals(
            1.5f,
            scale.u
        )

        assertEquals(
            2f,
            scale.v
        )
    }

    @Test
    fun `resizes multiple faces while keeping opposite anchor fixed`() {
        val firstCube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                ),
                Face.SOUTH to face(
                    uv = Vec2(20f, 20f),
                    size = Vec2(2f, 2f)
                )
            )
        )

        val secondCube = createCube(
            faces = mapOf(
                Face.SOUTH to face(
                    uv = Vec2(10f, 0f),
                    size = Vec2(2f, 2f)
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

        val bounds = GeckoUvMultiCubeResizeEditor.calculateBounds(
            cubes = cubes,
            faces = selected
        )!!

        val anchor = GeckoUvMultiCubeResizeEditor.oppositeAnchor(
            bounds = bounds,
            handle = Handle.SOUTH_EAST
        )

        val scale = GeckoUvMultiCubeResizeEditor.calculateScale(
            bounds = bounds,
            handle = Handle.SOUTH_EAST,
            pointer = Vec2(18f, 8f)
        )

        val updates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = cubes,
            faces = selected,
            scaleU = scale.u,
            scaleV = scale.v,
            anchor = anchor
        )

        assertEquals(
            setOf(2, 7),
            updates.keys
        )

        val firstUpdated = GeckoUvMapper.resolve(
            firstCube.copy(
                uv = updates.getValue(2)
            )
        )

        val secondUpdated = GeckoUvMapper.resolve(
            secondCube.copy(
                uv = updates.getValue(7)
            )
        )

        assertEquals(
            Vec2(0f, 0f),
            firstUpdated.getValue(Face.NORTH).uv
        )

        assertEquals(
            Vec2(6f, 8f),
            firstUpdated.getValue(Face.NORTH).uvSize
        )

        assertEquals(
            Vec2(15f, 0f),
            secondUpdated.getValue(Face.SOUTH).uv
        )

        assertEquals(
            Vec2(3f, 4f),
            secondUpdated.getValue(Face.SOUTH).uvSize
        )

        // Невыделенная грань остаётся без изменений.
        assertEquals(
            firstCube.uv.faces.getValue("south"),
            updates.getValue(2).faces.getValue("south")
        )
    }

    @Test
    fun `resizes rotated face without changing vertex order`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to CubeFaceUv(
                    uv = Vec2(5f, 7f),
                    uvSize = Vec2(-4f, 3f),
                    uvRotation = 90
                )
            )
        )

        val reference = FaceRef(
            cubeIndex = 0,
            face = Face.NORTH
        )

        val originalCorners = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(cube).getValue(Face.NORTH)
        )

        val anchor = Vec2(12f, 15f)

        val updates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = mapOf(0 to cube),
            faces = setOf(reference),
            scaleU = 1.5f,
            scaleV = 0.5f,
            anchor = anchor
        )

        val updatedFace = GeckoUvMapper.resolve(
            cube.copy(
                uv = updates.getValue(0)
            )
        ).getValue(Face.NORTH)

        val updatedCorners = GeckoUvMapper.corners(updatedFace)

        val expectedCorners = originalCorners.map { corner ->
            Vec2(
                x = anchor.x + (corner.x - anchor.x) * 1.5f,
                y = anchor.y + (corner.y - anchor.y) * 0.5f
            )
        }

        assertEquals(
            expectedCorners,
            updatedCorners
        )
    }

    @Test
    fun `converts box uv and preserves unselected faces`() {
        val cube = createBoxCube(
            origin = Vec2(4f, 6f)
        )

        val originalFaces = GeckoUvMapper.resolve(cube)

        val selected = setOf(
            FaceRef(0, Face.NORTH)
        )

        val bounds = GeckoUvMultiCubeResizeEditor.calculateBounds(
            cubes = mapOf(0 to cube),
            faces = selected
        )!!

        val anchor = GeckoUvMultiCubeResizeEditor.oppositeAnchor(
            bounds = bounds,
            handle = Handle.SOUTH_EAST
        )

        val updates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = mapOf(0 to cube),
            faces = selected,
            scaleU = 1.5f,
            scaleV = 1.5f,
            anchor = anchor
        )

        val updatedUv = updates.getValue(0)

        assertEquals(
            null,
            updatedUv.boxUv
        )

        val updatedFaces = GeckoUvMapper.resolve(
            cube.copy(
                uv = updatedUv
            )
        )

        for (face in Face.entries) {
            if (face == Face.NORTH) {
                continue
            }

            assertEquals(
                originalFaces.getValue(face),
                updatedFaces.getValue(face)
            )
        }
    }

    @Test
    fun `prevents resize handle from crossing opposite edge`() {
        val bounds = GeckoUvMultiCubeResizeEditor.Bounds(
            left = 0f,
            top = 0f,
            right = 12f,
            bottom = 4f
        )

        val scale = GeckoUvMultiCubeResizeEditor.calculateScale(
            bounds = bounds,
            handle = Handle.NORTH_WEST,
            pointer = Vec2(30f, 30f),
            minimumSize = 0.25f
        )

        assertTrue(scale.u > 0f)
        assertTrue(scale.v > 0f)

        assertEquals(
            0.25f,
            bounds.width * scale.u,
            0.0001f
        )

        assertEquals(
            0.25f,
            bounds.height * scale.v,
            0.0001f
        )
    }

    @Test
    fun `pixel snap rounds handle target to texture pixels`() {
        val bounds = GeckoUvMultiCubeResizeEditor.Bounds(
            left = 0f,
            top = 0f,
            right = 10f,
            bottom = 10f
        )

        val scale = GeckoUvMultiCubeResizeEditor.calculateScale(
            bounds = bounds,
            handle = Handle.SOUTH_EAST,
            pointer = Vec2(15.4f, 12.6f),
            pixelSnapEnabled = true
        )

        assertEquals(
            1.5f,
            scale.u
        )

        assertEquals(
            1.3f,
            scale.v
        )
    }

    @Test
    fun `rejects invalid resize scale`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
                cubes = mapOf(0 to cube),
                faces = setOf(
                    FaceRef(0, Face.NORTH)
                ),
                scaleU = 0f,
                scaleV = 1f,
                anchor = Vec2(0f, 0f)
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
                cubes = mapOf(0 to cube),
                faces = setOf(
                    FaceRef(0, Face.NORTH)
                ),
                scaleU = Float.NaN,
                scaleV = 1f,
                anchor = Vec2(0f, 0f)
            )
        }
    }

    @Test
    fun `ignores unknown cube references`() {
        val cube = createCube(
            faces = mapOf(
                Face.NORTH to face(
                    uv = Vec2(0f, 0f),
                    size = Vec2(4f, 4f)
                )
            )
        )

        val updates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = mapOf(0 to cube),
            faces = setOf(
                FaceRef(99, Face.NORTH)
            ),
            scaleU = 2f,
            scaleV = 2f,
            anchor = Vec2(0f, 0f)
        )

        assertTrue(updates.isEmpty())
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
