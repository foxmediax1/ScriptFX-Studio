package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertNotEquals

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryEditorTest {

    @Test
    fun `updates only selected bone transform`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(2f, 3f, 4f),
            rotation = Vec3(10f, 20f, 30f)
        )

        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val updatedArm = updated.bones.first {
            it.name == "arm"
        }

        val updatedRoot = updated.bones.first {
            it.name == "root"
        }

        assertEquals(
            Vec3(2f, 3f, 4f),
            updatedArm.pivot
        )

        assertEquals(
            Vec3(10f, 20f, 30f),
            updatedArm.rotation
        )

        assertEquals(
            original.bones.first { it.name == "root" },
            updatedRoot
        )

        // Импортированная геометрия остаётся неизменной.
        assertEquals(
            Vec3(1f, 2f, 3f),
            originalArm.pivot
        )

        assertNotEquals(original, updated)
    }

    @Test
    fun `zero rotation is normalized to null`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(1f, 2f, 3f),
            rotation = Vec3.ZERO
        )

        val bone = updated.bones.first {
            it.name == "arm"
        }

        assertNull(bone.rotation)
    }

    @Test
    fun `restore returns original transform`() {
        val original = createGeometry()

        val modified = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(100f, 200f, 300f),
            rotation = Vec3(45f, 90f, 120f)
        )

        val restored = GeckoGeometryEditor.restoreBoneTransform(
            geometry = modified,
            originalGeometry = original,
            boneName = "arm"
        )

        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val restoredArm = restored.bones.first {
            it.name == "arm"
        }

        assertEquals(
            originalArm.pivot,
            restoredArm.pivot
        )

        assertEquals(
            originalArm.rotation,
            restoredArm.rotation
        )
    }

    @Test
    fun `unknown bone cannot be updated`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "missing",
                pivot = Vec3.ZERO,
                rotation = null
            )
        }
    }

    @Test
    fun `non finite coordinate is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "arm",
                pivot = Vec3(Float.NaN, 0f, 0f),
                rotation = null
            )
        }
    }

    @Test
    fun `out of range coordinate is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "arm",
                pivot = Vec3(2_000_000f, 0f, 0f),
                rotation = null
            )
        }
    }

    private fun createGeometry(): Geometry {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.editor_test"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0]
                        }
                      ]
                    },
                    {
                      "name": "arm",
                      "parent": "root",
                      "pivot": [1, 2, 3],
                      "rotation": [5, 10, 15],
                      "cubes": [
                        {
                          "origin": [2, 0, 0],
                          "size": [1, 3, 1],
                          "uv": [0, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        return GeckoGeometryLoader.parse(source)
            .geometries
            .single()
    }
}