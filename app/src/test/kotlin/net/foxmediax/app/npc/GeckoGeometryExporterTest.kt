package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GeckoGeometryExporterTest {

    private val json = Json

    @Test
    fun `updates cube origin and preserves unknown json fields`() {
        val original = loadGeometry(SOURCE_JSON)

        val updated = updateFirstCube(original) {
            copy(
                origin = GeckoGeometryLoader.Vec3(
                    5f,
                    6f,
                    7f
                )
            )
        }

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val parsed = GeckoGeometryLoader.parse(exported)
        val exportedGeometry = parsed.geometries.first()

        assertEquals(
            GeckoGeometryLoader.Vec3(5f, 6f, 7f),
            exportedGeometry.bones.first().cubes.first().origin
        )

        val root = json.parseToJsonElement(exported).jsonObject

        assertEquals(
            "preserve-root",
            root["custom_root"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )

        val geometryObject = root["minecraft:geometry"]!!
            .jsonArray[0]
            .jsonObject

        assertEquals(
            "preserve-geometry",
            geometryObject["custom_geometry"]!!
                .jsonPrimitive.content
        )

        val bone = geometryObject["bones"]!!
            .jsonArray[0]
            .jsonObject

        assertEquals(
            123,
            bone["custom_bone"]!!
                .jsonPrimitive.content.toInt()
        )

        val cube = bone["cubes"]!!
            .jsonArray[0]
            .jsonObject

        assertEquals(
            "preserve-cube",
            cube["custom_cube"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )
    }

    @Test
    fun `preserves other geometries in source file`() {
        val original = loadGeometry(SOURCE_JSON)

        val updated = updateFirstCube(original) {
            copy(
                origin = GeckoGeometryLoader.Vec3(
                    2f,
                    3f,
                    4f
                )
            )
        }

        val exported = GeckoGeometryExporter.serialize(
            SOURCE_JSON,
            original,
            updated
        )

        val parsed = GeckoGeometryLoader.parse(exported)

        assertEquals(2, parsed.geometries.size)

        assertEquals(
            "geometry.secondary",
            parsed.geometries[1].description.identifier
        )

        assertEquals(
            original.geometriesForTestSecondaryCubeCount(),
            parsed.geometries[1].cubeCount
        )
    }

    @Test
    fun `preserves original box uv representation`() {
        val original = loadGeometry(SOURCE_JSON)

        val updated = updateFirstCube(original) {
            copy(
                origin = GeckoGeometryLoader.Vec3(
                    1f,
                    2f,
                    3f
                )
            )
        }

        val exported = GeckoGeometryExporter.serialize(
            SOURCE_JSON,
            original,
            updated
        )

        val root = json.parseToJsonElement(exported).jsonObject
        val cube = root["minecraft:geometry"]!!
            .jsonArray[0]
            .jsonObject["bones"]!!
            .jsonArray[0]
            .jsonObject["cubes"]!!
            .jsonArray[0]
            .jsonObject

        assertTrue(cube["uv"] is JsonArray)

        assertEquals(
            "[0.0,0.0]",
            cube["uv"].toString()
        )
    }

    @Test
    fun `preserves face uv metadata while updating face coordinates`() {
        val source = SOURCE_FACE_UV_JSON
        val original = loadGeometry(source)

        val bone = original.bones.first()
        val cube = bone.cubes.first()

        val originalFace = cube.uv.faces.getValue("north")

        val updatedFace = originalFace.copy(
            uv = GeckoGeometryLoader.Vec2(
                8f,
                12f
            )
        )

        val updatedCube = cube.copy(
            uv = cube.uv.copy(
                faces = cube.uv.faces.toMutableMap().apply {
                    put("north", updatedFace)
                }
            )
        )

        val updated = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = listOf(updatedCube)
                )
            )
        )

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = source,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val root = json.parseToJsonElement(exported).jsonObject

        val face = root["minecraft:geometry"]!!
            .jsonArray[0]
            .jsonObject["bones"]!!
            .jsonArray[0]
            .jsonObject["cubes"]!!
            .jsonArray[0]
            .jsonObject["uv"]!!
            .jsonObject["north"]!!
            .jsonObject

        assertEquals(
            "[8.0,12.0]",
            face["uv"].toString()
        )

        assertEquals(
            "preserve-face",
            face["custom_face"]!!
                .jsonPrimitive.content
        )

        assertEquals(
            90,
            face["uv_rotation"]!!
                .jsonPrimitive.content.toInt()
        )
    }

    @Test
    fun `removes nullable rotation when it becomes null`() {
        val original = loadGeometry(SOURCE_ROTATION_JSON)

        val bone = original.bones.first()
        val cube = bone.cubes.first()

        val updated = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = listOf(
                        cube.copy(rotation = null)
                    )
                )
            )
        )

        val exported = GeckoGeometryExporter.serialize(
            SOURCE_ROTATION_JSON,
            original,
            updated
        )

        val root = json.parseToJsonElement(exported).jsonObject

        val exportedCube = root["minecraft:geometry"]!!
            .jsonArray[0]
            .jsonObject["bones"]!!
            .jsonArray[0]
            .jsonObject["cubes"]!!
            .jsonArray[0]
            .jsonObject

        assertEquals(null, exportedCube["rotation"])
    }

    @Test
    fun `does not rewrite source when geometry is unchanged`() {
        val original = loadGeometry(SOURCE_JSON)

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = original
        )

        assertEquals(SOURCE_JSON, exported)
    }

    @Test
    fun `rejects source geometry changed externally`() {
        val original = loadGeometry(SOURCE_JSON)

        val updated = updateFirstCube(original) {
            copy(
                origin = GeckoGeometryLoader.Vec3(
                    9f,
                    9f,
                    9f
                )
            )
        }

        val externallyModified = SOURCE_JSON.replace(
            "\"origin\": [0, 0, 0]",
            "\"origin\": [100, 0, 0]"
        )

        assertNotEquals(SOURCE_JSON, externallyModified)

        assertFailsWith<java.io.IOException> {
            GeckoGeometryExporter.serialize(
                sourceJson = externallyModified,
                originalGeometry = original,
                updatedGeometry = updated
            )
        }
    }

    @Test
    fun `rejects adding bones`() {
        val original = loadGeometry(SOURCE_JSON)

        val updated = original.copy(
            bones = original.bones + original.bones.first().copy(
                name = "new_bone"
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryExporter.serialize(
                SOURCE_JSON,
                original,
                updated
            )
        }
    }

    @Test
    fun `rejects removing cubes`() {
        val original = loadGeometry(SOURCE_JSON)

        val bone = original.bones.first()

        val updated = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = emptyList()
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryExporter.serialize(
                SOURCE_JSON,
                original,
                updated
            )
        }
    }

    private fun loadGeometry(
        source: String
    ): GeckoGeometryLoader.Geometry {
        return GeckoGeometryLoader.parse(source)
            .geometries
            .first()
    }

    private fun updateFirstCube(
        geometry: GeckoGeometryLoader.Geometry,
        transform: GeckoGeometryLoader.Cube.() ->
        GeckoGeometryLoader.Cube
    ): GeckoGeometryLoader.Geometry {
        val bone = geometry.bones.first()
        val cube = bone.cubes.first()

        val updatedCube = cube.transform()

        return geometry.copy(
            bones = listOf(
                bone.copy(
                    cubes = listOf(updatedCube) + bone.cubes.drop(1)
                )
            )
        )
    }

    private fun GeckoGeometryLoader.Model
            .geometriesForTestSecondaryCubeCount(): Int {
        return geometries[1].cubeCount
    }

    private companion object {

        val SOURCE_JSON = """
            {
              "format_version": "1.12.0",
              "custom_root": {
                "marker": "preserve-root"
              },
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.main",
                    "texture_width": 64,
                    "texture_height": 64,
                    "custom_description": "preserve-description"
                  },
                  "custom_geometry": "preserve-geometry",
                  "bones": [
                    {
                      "name": "body",
                      "pivot": [0, 0, 0],
                      "custom_bone": 123,
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0],
                          "custom_cube": {
                            "marker": "preserve-cube"
                          }
                        }
                      ]
                    }
                  ]
                },
                {
                  "description": {
                    "identifier": "geometry.secondary",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "secondary",
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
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

        val SOURCE_FACE_UV_JSON = """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.face_test",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "body",
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": {
                            "north": {
                              "uv": [0, 0],
                              "uv_size": [2, 2],
                              "uv_rotation": 90,
                              "custom_face": "preserve-face"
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

        val SOURCE_ROTATION_JSON = """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.rotation_test",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "body",
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "rotation": [10, 20, 30],
                          "uv": [0, 0]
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