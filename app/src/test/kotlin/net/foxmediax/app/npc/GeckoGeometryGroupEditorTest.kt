package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

import net.foxmediax.app.npc.GeckoGeometryGroupEditor.Axis
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.GeometryDescription
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryGroupEditorTest {

    @Test
    fun `translates all selected cubes by same delta`() {
        val original = createGeometry()

        val updated = GeckoGeometryGroupEditor.translate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            delta = Vec3(3f, 4f, 5f)
        )

        val cubes = updated.bones.first().cubes

        assertEquals(
            Vec3(3f, 4f, 5f),
            cubes[0].origin
        )

        assertEquals(
            Vec3(7f, 4f, 5f),
            cubes[1].origin
        )

        // Третий куб не входит в группу.
        assertEquals(
            original.bones.first().cubes[2],
            cubes[2]
        )
    }

    @Test
    fun `translation moves explicit pivots with origins`() {
        val original = createGeometry(
            firstPivot = Vec3(1f, 2f, 3f)
        )

        val updated = GeckoGeometryGroupEditor.translate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0),
            delta = Vec3(5f, -2f, 1f)
        )

        val cube = updated.bones.first().cubes[0]

        assertEquals(
            Vec3(5f, -2f, 1f),
            cube.origin
        )

        assertEquals(
            Vec3(6f, 0f, 4f),
            cube.pivot
        )
    }

    @Test
    fun `translation preserves cube properties and uv`() {
        val original = createGeometry()

        val source = original.bones.first().cubes[0]

        val updated = GeckoGeometryGroupEditor.translate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0),
            delta = Vec3(1f, 2f, 3f)
        )

        val result = updated.bones.first().cubes[0]

        assertEquals(source.size, result.size)
        assertEquals(source.rotation, result.rotation)
        assertEquals(source.inflate, result.inflate)
        assertEquals(source.mirror, result.mirror)
        assertEquals(source.uv, result.uv)
    }

    @Test
    fun `rotates selected cubes around shared center`() {
        val original = createGeometry()

        val updated = GeckoGeometryGroupEditor.rotate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            axis = Axis.Z,
            angleDegrees = 90f
        )

        val cubes = updated.bones.first().cubes

        // Исходные центры кубов:
        // (1, 1, 1) и (5, 1, 1).
        //
        // Центр группы:
        // (3, 1, 1).
        //
        // После поворота на 90 градусов вокруг Z:
        // (3, -1, 1) и (3, 3, 1).
        //
        // Размер каждого куба — 2 × 2 × 2,
        // поэтому Origin смещается на единицу
        // относительно нового центра.

        assertVec3Near(
            expected = Vec3(2f, -2f, 0f),
            actual = cubes[0].origin
        )

        assertVec3Near(
            expected = Vec3(2f, 2f, 0f),
            actual = cubes[1].origin
        )

        assertEquals(
            original.bones.first().cubes[2],
            cubes[2]
        )
    }

    @Test
    fun `rotation moves explicit pivots around group center`() {
        val original = createGeometry(
            firstPivot = Vec3(1f, 1f, 1f)
        )

        val updated = GeckoGeometryGroupEditor.rotate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            axis = Axis.Z,
            angleDegrees = 90f
        )

        val first = updated.bones.first().cubes[0]

        assertVec3Near(
            expected = Vec3(3f, -1f, 1f),
            actual = first.pivot!!
        )
    }

    @Test
    fun `rotation composes with existing cube rotation`() {
        val original = createGeometry(
            firstRotation = Vec3(20f, 0f, 0f)
        )

        val updated = GeckoGeometryGroupEditor.rotate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0),
            axis = Axis.Z,
            angleDegrees = 90f
        )

        val rotation = updated.bones.first()
            .cubes[0]
            .rotation!!

        assertEquals(20f, rotation.x, 0.001f)
        assertEquals(0f, rotation.y, 0.001f)
        assertEquals(90f, rotation.z, 0.001f)
    }

    @Test
    fun `active cube transform moves whole group`() {
        val original = createGeometry()

        val updated = GeckoGeometryGroupEditor.transformFromActiveCube(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            activeCubeIndex = 0,
            targetOrigin = Vec3(3f, 4f, 5f),
            targetRotation = Vec3.ZERO
        )

        val cubes = updated.bones.first().cubes

        assertEquals(
            Vec3(3f, 4f, 5f),
            cubes[0].origin
        )

        assertEquals(
            Vec3(7f, 4f, 5f),
            cubes[1].origin
        )
    }

    @Test
    fun `active cube rotation rotates group without applying stale origin`() {
        val original = createGeometry()

        val firstRotation =
            GeckoGeometryGroupEditor.transformFromActiveCube(
                geometry = original,
                boneName = "body",
                cubeIndices = setOf(0, 1),
                activeCubeIndex = 0,
                targetOrigin = original.bones.first().cubes[0].origin,
                targetRotation = Vec3(0f, 0f, 45f)
            )

        // Viewport продолжает передавать начальный Origin жеста.
        // Несмотря на это, повторный вызов должен вращать группу,
        // а не перемещать активный куб обратно.
        val secondRotation =
            GeckoGeometryGroupEditor.transformFromActiveCube(
                geometry = firstRotation,
                boneName = "body",
                cubeIndices = setOf(0, 1),
                activeCubeIndex = 0,
                targetOrigin = original.bones.first().cubes[0].origin,
                targetRotation = Vec3(0f, 0f, 90f)
            )

        val cubes = secondRotation.bones.first().cubes

        assertVec3Near(
            expected = Vec3(2f, -2f, 0f),
            actual = cubes[0].origin
        )

        assertVec3Near(
            expected = Vec3(2f, 2f, 0f),
            actual = cubes[1].origin
        )

        assertEquals(
            90f,
            cubes[0].rotation!!.z,
            0.001f
        )
    }

    @Test
    fun `rejects empty selection`() {
        val original = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryGroupEditor.translate(
                geometry = original,
                boneName = "body",
                cubeIndices = emptySet(),
                delta = Vec3(1f, 0f, 0f)
            )
        }
    }

    @Test
    fun `rejects missing cube index`() {
        val original = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryGroupEditor.translate(
                geometry = original,
                boneName = "body",
                cubeIndices = setOf(0, 99),
                delta = Vec3(1f, 0f, 0f)
            )
        }
    }

    @Test
    fun `rejects unknown bone`() {
        val original = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryGroupEditor.rotate(
                geometry = original,
                boneName = "missing",
                cubeIndices = setOf(0),
                axis = Axis.X,
                angleDegrees = 20f
            )
        }
    }

    @Test
    fun `zero translation does not create geometry copy`() {
        val original = createGeometry()

        val updated = GeckoGeometryGroupEditor.translate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            delta = Vec3.ZERO
        )

        assertEquals(original, updated)
    }

    @Test
    fun `zero rotation does not change geometry`() {
        val original = createGeometry()

        val updated = GeckoGeometryGroupEditor.rotate(
            geometry = original,
            boneName = "body",
            cubeIndices = setOf(0, 1),
            axis = Axis.Y,
            angleDegrees = 0f
        )

        assertEquals(original, updated)
    }

    @Test
    fun `rejects non finite rotation`() {
        val original = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryGroupEditor.rotate(
                geometry = original,
                boneName = "body",
                cubeIndices = setOf(0),
                axis = Axis.X,
                angleDegrees = Float.NaN
            )
        }
    }

    private fun createGeometry(
        firstPivot: Vec3? = null,
        firstRotation: Vec3? = null
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.group_test",
                textureWidth = 64,
                textureHeight = 64
            ),
            bones = listOf(
                Bone(
                    name = "body",
                    cubes = listOf(
                        createCube(
                            origin = Vec3(0f, 0f, 0f),
                            pivot = firstPivot,
                            rotation = firstRotation,
                            mirror = true,
                            inflate = 0.25f
                        ),
                        createCube(
                            origin = Vec3(4f, 0f, 0f),
                            pivot = null,
                            rotation = null
                        ),
                        createCube(
                            origin = Vec3(10f, 0f, 0f)
                        )
                    )
                )
            )
        )
    }

    private fun createCube(
        origin: Vec3,
        pivot: Vec3? = null,
        rotation: Vec3? = null,
        mirror: Boolean = false,
        inflate: Float? = null
    ): Cube {
        return Cube(
            origin = origin,
            size = Vec3(2f, 2f, 2f),
            pivot = pivot,
            rotation = rotation,
            inflate = inflate,
            mirror = mirror,
            uv = CubeUv(
                faces = mapOf(
                    "north" to CubeFaceUv(
                        uv = Vec2(0f, 0f),
                        uvSize = Vec2(2f, 2f)
                    )
                )
            )
        )
    }

    private fun assertVec3Near(
        expected: Vec3,
        actual: Vec3,
        tolerance: Float = 0.001f
    ) {
        assertEquals(expected.x, actual.x, tolerance)
        assertEquals(expected.y, actual.y, tolerance)
        assertEquals(expected.z, actual.z, tolerance)
    }
}