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
        assertEquals(1, updatedArm.cubes.size)
        assertEquals(
            originalArm.cubes.single().copy(mirror = false),
            updatedArm.cubes.single()
        )
        assertEquals(
            null,
            updatedArm.cubes.single().sourceMirror
        )

        assertEquals(
            original.bones.first { it.name == "root" },
            updatedRoot
        )

        assertNotEquals(original, updated)
    }

    @Test
    fun `updates inherited mirror and preserves explicit cube overrides`() {
        val geometry = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.mirror_inheritance_test"
                  },
                  "bones": [
                    {
                      "name": "root"
                    },
                    {
                      "name": "arm",
                      "parent": "root",
                      "mirror": false,
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [1, 1, 1],
                          "uv": [0, 0]
                        },
                        {
                          "origin": [2, 0, 0],
                          "size": [1, 1, 1],
                          "mirror": false,
                          "uv": [2, 0]
                        },
                        {
                          "origin": [4, 0, 0],
                          "size": [1, 1, 1],
                          "mirror": true,
                          "uv": [4, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        ).geometries.single()

        val updated = GeckoGeometryEditor.updateBoneProperties(
            geometry = geometry,
            boneName = "arm",
            inflate = 0.5f,
            mirror = true,
            reset = false
        )

        val updatedArm = updated.bones.first {
            it.name == "arm"
        }

        assertEquals(true, updatedArm.mirror)
        assertEquals(
            listOf(true, false, true),
            updatedArm.cubes.map { it.mirror }
        )
        assertEquals(
            listOf(null, false, true),
            updatedArm.cubes.map { it.sourceMirror }
        )

        // Исходная геометрия остаётся неизменной.
        val originalArm = geometry.bones.first {
            it.name == "arm"
        }

        assertEquals(false, originalArm.mirror)
        assertEquals(
            listOf(false, false, true),
            originalArm.cubes.map { it.mirror }
        )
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