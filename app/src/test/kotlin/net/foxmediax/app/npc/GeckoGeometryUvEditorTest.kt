
package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame

class GeckoGeometryUvEditorTest {

    private val json = Json

    @Test
    fun `updates box uv`() {
        val original = loadGeometry()

        val updated = GeckoGeometryUvEditor.updateCubeUv(
            geometry = original,
            boneName = "body",
            cubeIndex = 0,
            uv = CubeUv(
                boxUv = Vec2(12f, 18f)
            )
        )

        val cube = updated.bones.single().cubes[0]

        assertEquals(
            CubeUv(
                boxUv = Vec2(12f, 18f)
            ),
            cube.uv
        )

        assertEquals(
            0,
            cube.sourceIndex
        )

        assertEquals(
            original.bones.single().cubes[0].origin,
            cube.origin
        )

        assertEquals(
            original.bones.single().cubes[0].size,
            cube.size
        )

        assertNotSame(
            original,
            updated
        )
    }

    @Test
    fun `updates face uv without changing other faces`() {
        val original = loadGeometry()
        val originalCube = original.bones.single().cubes[1]

        val originalFaces = originalCube.uv.faces

        val updatedFaces = originalFaces.toMutableMap()

        val north = originalFaces.getValue("north")

        updatedFaces["north"] = north.copy(
            uv = Vec2(20f, 24f),
            uvRotation = 270
        )

        val updated = GeckoGeometryUvEditor.updateCubeUv(
            geometry = original,
            boneName = "body",
            cubeIndex = 1,
            uv = CubeUv(
                faces = updatedFaces
            )
        )

        val updatedCube = updated.bones.single().cubes[1]

        assertEquals(
            Vec2(20f, 24f),
            updatedCube.uv.faces.getValue("north").uv
        )

        assertEquals(
            270,
            updatedCube.uv.faces.getValue("north").uvRotation
        )

        assertEquals(
            originalFaces.getValue("up"),
            updatedCube.uv.faces.getValue("up")
        )

        assertEquals(
            1,
            updatedCube.sourceIndex
        )
    }

    @Test
    fun `exporter writes box uv changes`() {
        val original = loadGeometry()

        val updated = GeckoGeometryUvEditor.updateCubeUv(
            geometry = original,
            boneName = "body",
            cubeIndex = 0,
            uv = CubeUv(
                boxUv = Vec2(8f, 16f)
            )
        )

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val cubes = exportedCubes(exported)

        assertEquals(
            "[8.0,16.0]",
            cubes[0].jsonObject["uv"].toString()
        )
    }

    @Test
    fun `exporter preserves unknown face properties`() {
        val original = loadGeometry()

        val originalFaces = original.bones
            .single()
            .cubes[1]
            .uv
            .faces

        val updatedFaces = originalFaces.toMutableMap()

        updatedFaces["north"] = updatedFaces
            .getValue("north")
            .copy(
                uv = Vec2(15f, 16f)
            )

        val updated = GeckoGeometryUvEditor.updateCubeUv(
            geometry = original,
            boneName = "body",
            cubeIndex = 1,
            uv = CubeUv(
                faces = updatedFaces
            )
        )

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val north = exportedCubes(exported)[1]
            .jsonObject["uv"]!!
            .jsonObject["north"]!!
            .jsonObject

        assertEquals(
            "[15.0,16.0]",
            north["uv"].toString()
        )

        assertEquals(
            "keep-me",
            north["custom_face_data"]!!
                .jsonPrimitive.content
        )
    }

    @Test
    fun `rejects empty face uv`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 0,
                uv = CubeUv()
            )
        }
    }

    @Test
    fun `rejects mixed box and face uv`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 0,
                uv = CubeUv(
                    boxUv = Vec2(0f, 0f),
                    faces = mapOf(
                        "north" to CubeFaceUv(
                            uv = Vec2(0f, 0f),
                            uvSize = Vec2(1f, 1f)
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `rejects unknown face`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 0,
                uv = CubeUv(
                    faces = mapOf(
                        "middle" to CubeFaceUv(
                            uv = Vec2(0f, 0f),
                            uvSize = Vec2(1f, 1f)
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `rejects invalid face rotation`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 0,
                uv = CubeUv(
                    faces = mapOf(
                        "north" to CubeFaceUv(
                            uv = Vec2(0f, 0f),
                            uvSize = Vec2(1f, 1f),
                            uvRotation = 45
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `rejects non finite uv`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 0,
                uv = CubeUv(
                    boxUv = Vec2(
                        Float.NaN,
                        0f
                    )
                )
            )
        }
    }

    @Test
    fun `rejects unknown bone`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "missing",
                cubeIndex = 0,
                uv = CubeUv(
                    boxUv = Vec2(0f, 0f)
                )
            )
        }
    }

    @Test
    fun `rejects invalid cube index`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryUvEditor.updateCubeUv(
                geometry = original,
                boneName = "body",
                cubeIndex = 100,
                uv = CubeUv(
                    boxUv = Vec2(0f, 0f)
                )
            )
        }
    }

    private fun loadGeometry(): GeckoGeometryLoader.Geometry {
        return GeckoGeometryLoader.parse(SOURCE_JSON)
            .geometries
            .single()
    }

    private fun exportedCubes(
        source: String
    ) = json.parseToJsonElement(source)
        .jsonObject["minecraft:geometry"]!!
        .jsonArray[0]
        .jsonObject["bones"]!!
        .jsonArray[0]
        .jsonObject["cubes"]!!
        .jsonArray

    private companion object {

        val SOURCE_JSON = """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.uv_editor_test",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "body",
                      "pivot": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0]
                        },
                        {
                          "origin": [4, 0, 0],
                          "size": [2, 2, 2],
                          "uv": {
                            "north": {
                              "uv": [0, 0],
                              "uv_size": [2, 2],
                              "uv_rotation": 90,
                              "custom_face_data": "keep-me"
                            },
                            "up": {
                              "uv": [4, 4],
                              "uv_size": [2, 2]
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
    }
}
