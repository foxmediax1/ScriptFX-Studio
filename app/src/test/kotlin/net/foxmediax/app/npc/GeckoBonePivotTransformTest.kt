package net.foxmediax.app.npc

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.GeometryDescription
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoBonePivotTransformTest {

    @Test
    fun `returns all bones in original order`() {
        val geometry = geometry(
            Bone(name = "root"),
            Bone(
                name = "body",
                parent = "root"
            ),
            Bone(
                name = "head",
                parent = "body"
            )
        )

        val transformed = GeckoBonePivotTransform.transform(geometry)

        assertEquals(
            listOf("root", "body", "head"),
            transformed.map { it.boneName }
        )
    }

    @Test
    fun `transforms child pivot using parent rotation`() {
        val geometry = geometry(
            Bone(
                name = "root",
                rotation = Vec3(0f, 90f, 0f)
            ),
            Bone(
                name = "arm",
                parent = "root",
                pivot = Vec3(1f, 0f, 0f)
            )
        )

        val transformed = GeckoBonePivotTransform.transform(geometry)
        val arm = transformed.first {
            it.boneName == "arm"
        }

        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = arm.pivot
        )
    }

    @Test
    fun `transforms bone axes using its own rotation`() {
        val geometry = geometry(
            Bone(
                name = "root",
                rotation = Vec3(0f, 90f, 0f)
            )
        )

        val root = GeckoBonePivotTransform
            .transform(geometry)
            .single()

        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = root.axisX
        )

        assertVecEquals(
            expected = Vec3(0f, 1f, 0f),
            actual = root.axisY
        )

        assertVecEquals(
            expected = Vec3(1f, 0f, 0f),
            actual = root.axisZ
        )
    }

    @Test
    fun `combines parent and child rotations`() {
        val geometry = geometry(
            Bone(
                name = "root",
                rotation = Vec3(0f, 90f, 0f)
            ),
            Bone(
                name = "arm",
                parent = "root",
                pivot = Vec3(1f, 0f, 0f),
                rotation = Vec3(0f, 0f, 90f)
            )
        )

        val arm = GeckoBonePivotTransform
            .transform(geometry)
            .first { it.boneName == "arm" }

        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = arm.pivot
        )

        assertVecEquals(
            expected = Vec3(0f, 1f, 0f),
            actual = arm.axisX
        )
    }

    @Test
    fun `transforms empty bones without cubes`() {
        val geometry = geometry(
            Bone(
                name = "root",
                rotation = Vec3(0f, 90f, 0f)
            ),
            Bone(
                name = "empty_arm",
                parent = "root",
                pivot = Vec3(2f, 0f, 0f)
            ),
            Bone(
                name = "empty_hand",
                parent = "empty_arm",
                pivot = Vec3(3f, 0f, 0f)
            )
        )

        assertTrue(
            geometry.bones.all {
                it.cubes.isEmpty()
            }
        )

        val transformed = GeckoBonePivotTransform.transform(geometry)

        assertEquals(3, transformed.size)

        assertVecEquals(
            expected = Vec3(0f, 0f, -2f),
            actual = transformed.first {
                it.boneName == "empty_arm"
            }.pivot
        )

        assertVecEquals(
            expected = Vec3(0f, 0f, -3f),
            actual = transformed.first {
                it.boneName == "empty_hand"
            }.pivot
        )
    }

    @Test
    fun `bone pivot remains fixed under its own rotation`() {
        val geometry = geometry(
            Bone(
                name = "root",
                pivot = Vec3(2f, 3f, 4f),
                rotation = Vec3(0f, 0f, 90f)
            )
        )

        val transformed = GeckoBonePivotTransform
            .transform(geometry)
            .single()

        assertVecEquals(
            expected = Vec3(2f, 3f, 4f),
            actual = transformed.pivot
        )
    }

    @Test
    fun `returns empty list for geometry without bones`() {
        val geometry = geometry()

        assertTrue(
            GeckoBonePivotTransform
                .transform(geometry)
                .isEmpty()
        )
    }

    @Test
    fun `rejects duplicate bone names`() {
        val geometry = geometry(
            Bone(name = "root"),
            Bone(name = "root")
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoBonePivotTransform.transform(geometry)
        }
    }

    @Test
    fun `rejects missing parent`() {
        val geometry = geometry(
            Bone(
                name = "arm",
                parent = "missing"
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoBonePivotTransform.transform(geometry)
        }
    }

    @Test
    fun `rejects cyclic hierarchy`() {
        val geometry = geometry(
            Bone(
                name = "root",
                parent = "arm"
            ),
            Bone(
                name = "arm",
                parent = "root"
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoBonePivotTransform.transform(geometry)
        }
    }

    private fun geometry(
        vararg bones: Bone
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.bone_pivot_test",
                textureWidth = 64,
                textureHeight = 64
            ),
            bones = bones.toList()
        )
    }

    private fun assertVecEquals(
        expected: Vec3,
        actual: Vec3
    ) {
        val epsilon = 0.0001f

        assertTrue(
            abs(expected.x - actual.x) < epsilon,
            "Ожидался X=${expected.x}, получен X=${actual.x}"
        )

        assertTrue(
            abs(expected.y - actual.y) < epsilon,
            "Ожидался Y=${expected.y}, получен Y=${actual.y}"
        )

        assertTrue(
            abs(expected.z - actual.z) < epsilon,
            "Ожидался Z=${expected.z}, получен Z=${actual.z}"
        )
    }
}