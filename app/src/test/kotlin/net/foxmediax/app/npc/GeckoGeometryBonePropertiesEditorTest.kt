
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry

class GeckoGeometryBonePropertiesEditorTest {

    @Test
    fun `updates only selected bone properties`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateBoneProperties(
            geometry = original,
            boneName = "arm",
            inflate = 2.5f,
            mirror = false,
            reset = true
        )

        val updatedArm = updated.bones.first {
            it.name == "arm"
        }

        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val updatedRoot = updated.bones.first {
            it.name == "root"
        }

        assertEquals(2.5f, updatedArm.inflate)
        assertEquals(false, updatedArm.mirror)
        assertEquals(true, updatedArm.reset)

        assertEquals(originalArm.pivot, updatedArm.pivot)
        assertEquals(originalArm.rotation, updatedArm.rotation)
        assertEquals(originalArm.cubes, updatedArm.cubes)

        assertEquals(
            original.bones.first { it.name == "root" },
            updatedRoot
        )

        assertNotEquals(original, updated)
    }

    @Test
    fun `does not modify original geometry`() {
        val original = createGeometry()
        val originalArm = original.bones.first {
            it.name == "arm"
        }

        GeckoGeometryEditor.updateBoneProperties(
            geometry = original,
            boneName = "arm",
            inflate = 3f,
            mirror = false,
            reset = true
        )

        assertEquals(
            originalArm,
            original.bones.first { it.name == "arm" }
        )
    }

    @Test
    fun `accepts minimum and maximum inflate`() {
        val original = createGeometry()

        val minimum = GeckoGeometryEditor.updateBoneProperties(
            geometry = original,
            boneName = "arm",
            inflate = -64f,
            mirror = true,
            reset = false
        )

        val maximum = GeckoGeometryEditor.updateBoneProperties(
            geometry = original,
            boneName = "arm",
            inflate = 64f,
            mirror = true,
            reset = false
        )

        assertEquals(
            -64f,
            minimum.bones.first { it.name == "arm" }.inflate
        )

        assertEquals(
            64f,
            maximum.bones.first { it.name == "arm" }.inflate
        )
    }

    @Test
    fun `rejects inflate outside allowed range`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneProperties(
                geometry = geometry,
                boneName = "arm",
                inflate = 65f,
                mirror = true,
                reset = false
            )
        }
    }

    @Test
    fun `rejects non finite inflate`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneProperties(
                geometry = geometry,
                boneName = "arm",
                inflate = Float.NaN,
                mirror = true,
                reset = false
            )
        }

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneProperties(
                geometry = geometry,
                boneName = "arm",
                inflate = Float.POSITIVE_INFINITY,
                mirror = true,
                reset = false
            )
        }
    }

    @Test
    fun `unknown bone cannot be updated`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneProperties(
                geometry = geometry,
                boneName = "missing",
                inflate = 1f,
                mirror = true,
                reset = false
            )
        }
    }

    private fun createGeometry(): Geometry {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.bone_properties_test"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0]
                    },
                    {
                      "name": "arm",
                      "parent": "root",
                      "pivot": [1, 2, 3],
                      "rotation": [5, 10, 15],
                      "mirror": true,
                      "inflate": 1.0,
                      "reset": false,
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
