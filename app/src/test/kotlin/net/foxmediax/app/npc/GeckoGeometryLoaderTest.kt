
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class GeckoGeometryLoaderTest {

    @Test
    fun `parses basic geometry with bones and cubes`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.test",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [-2, 0, -2],
                          "size": [4, 8, 4],
                          "uv": [0, 0]
                        }
                      ]
                    },
                    {
                      "name": "head",
                      "parent": "root",
                      "pivot": [0, 8, 0],
                      "rotation": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [-4, 8, -4],
                          "size": [8, 8, 8],
                          "uv": [16, 16]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals("1.12.0", model.formatVersion)
        assertEquals(1, model.geometries.size)

        val geometry = model.geometries.single()
        assertEquals("geometry.test", geometry.description.identifier)
        assertEquals(64, geometry.description.textureWidth)
        assertEquals(64, geometry.description.textureHeight)

        assertEquals(2, geometry.bones.size)
        assertEquals(2, geometry.cubeCount)
        assertEquals(setOf("root", "head"), geometry.boneNames)

        val head = geometry.bones.first { it.name == "head" }
        assertEquals("root", head.parent)
        assertEquals(8f, head.pivot.y)
        assertEquals(1, head.cubes.size)
        assertEquals(16f, head.cubes.single().uv.boxUv?.x)
    }

    @Test
    fun `parses cube with face uv format`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.faces",
                    "texture_width": 128,
                    "texture_height": 128
                  },
                  "bones": [
                    {
                      "name": "root",
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [4, 4, 4],
                          "uv": {
                            "north": {
                              "uv": [0, 0],
                              "uv_size": [4, 4]
                            },
                            "south": {
                              "uv": [4, 0],
                              "uv_size": [4, 4]
                            },
                            "east": {
                              "uv": [8, 0],
                              "uv_size": [4, 4]
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val cube = model.geometries.single().bones.single().cubes.single()

        assertNull(cube.uv.boxUv)
        assertEquals(3, cube.uv.faces.size)
        assertEquals(4f, cube.uv.faces["north"]?.uvSize?.x)
        assertEquals(8f, cube.uv.faces["east"]?.uv?.x)
    }

    @Test
    fun `parses cube rotation inflate and mirror`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.rotated"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "cubes": [
                        {
                          "origin": [1, 2, 3],
                          "size": [2, 3, 4],
                          "pivot": [2, 3, 4],
                          "rotation": [0, 45, 0],
                          "inflate": 0.5,
                          "mirror": true,
                          "uv": [0, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val cube = model.geometries.single().bones.single().cubes.single()

        assertEquals(0.5f, cube.inflate)
        assertTrue(cube.mirror)
        assertEquals(45f, cube.rotation?.y)
        assertEquals(2f, cube.pivot?.x)
    }

    @Test
    fun `defaults texture size when description omits it`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.defaults"
                  },
                  "bones": [
                    {
                      "name": "root"
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val description = model.geometries.single().description
        assertEquals(64, description.textureWidth)
        assertEquals(64, description.textureHeight)
    }

    @Test
    fun `parses visible bounds`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.bounds",
                    "visible_bounds_width": 3,
                    "visible_bounds_height": 4,
                    "visible_bounds_offset": [0, 1, 0]
                  },
                  "bones": [
                    {
                      "name": "root"
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val description = model.geometries.single().description
        assertEquals(3f, description.visibleBoundsWidth)
        assertEquals(4f, description.visibleBoundsHeight)
        assertEquals(1f, description.visibleBoundsOffset?.y)
    }

    @Test
    fun `rejects invalid json`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse("{ invalid json")
        }
    }

    @Test
    fun `rejects missing geometry array`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """{"format_version":"1.12.0"}"""
            )
        }
    }

    @Test
    fun `rejects empty geometry array`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """{"minecraft:geometry":[]}"""
            )
        }
    }

    @Test
    fun `rejects missing identifier`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {},
                      "bones": []
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects missing bones`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.invalid"
                      }
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects duplicate bone names`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.duplicate"
                      },
                      "bones": [
                        {"name": "root"},
                        {"name": "root"}
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects unknown parent`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.parent"
                      },
                      "bones": [
                        {
                          "name": "head",
                          "parent": "missing"
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects bone hierarchy cycle`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.cycle"
                      },
                      "bones": [
                        {
                          "name": "a",
                          "parent": "b"
                        },
                        {
                          "name": "b",
                          "parent": "a"
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects cube without origin`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.cube"
                      },
                      "bones": [
                        {
                          "name": "root",
                          "cubes": [
                            {
                              "size": [1, 1, 1],
                              "uv": [0, 0]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects negative cube size`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.size"
                      },
                      "bones": [
                        {
                          "name": "root",
                          "cubes": [
                            {
                              "origin": [0, 0, 0],
                              "size": [-1, 1, 1],
                              "uv": [0, 0]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects invalid cube uv`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.uv"
                      },
                      "bones": [
                        {
                          "name": "root",
                          "cubes": [
                            {
                              "origin": [0, 0, 0],
                              "size": [1, 1, 1],
                              "uv": [0]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects non finite cube coordinates`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.nan"
                      },
                      "bones": [
                        {
                          "name": "root",
                          "cubes": [
                            {
                              "origin": [0, 0, 0],
                              "size": [1, 1, 1],
                              "rotation": [0, 0, "NaN"],
                              "uv": [0, 0]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `rejects oversized texture dimensions`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryLoader.parse(
                """
                {
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.texture",
                        "texture_width": 100000
                      },
                      "bones": [
                        {
                          "name": "root"
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        }
    }

    @Test
    fun `geometry contains bone lookup`() {
        val model = GeckoGeometryLoader.parse(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.lookup"
                  },
                  "bones": [
                    {"name": "root"},
                    {"name": "body", "parent": "root"}
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val geometry = model.geometries.single()
        assertTrue("body" in geometry.boneNames)
        assertFalse("missing" in geometry.boneNames)
        assertNotNull(geometry.bones.firstOrNull { it.name == "body" })
    }
}
