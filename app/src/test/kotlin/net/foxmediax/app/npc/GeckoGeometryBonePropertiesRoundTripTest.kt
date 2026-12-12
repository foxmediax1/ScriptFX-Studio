
package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeckoGeometryBonePropertiesRoundTripTest {

    @Test
    fun `bone properties survive export and reload without changing cube mirror overrides`() {
        val original = GeckoGeometryLoader.parse(
            SOURCE_JSON
        ).geometries.single()

        val updated = GeckoGeometryEditor.updateBoneProperties(
            geometry = original,
            boneName = "arm",
            inflate = 0.75f,
            mirror = true,
            reset = true
        )

        val exported = GeckoGeometryExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val reloaded = GeckoGeometryLoader.parse(
            exported
        ).geometries.single()

        val arm = reloaded.bones.single {
            it.name == "arm"
        }

        // Свойства кости должны пережить экспорт и повторную загрузку.
        assertEquals(0.75f, arm.inflate)
        assertTrue(arm.mirror)
        assertTrue(arm.reset)

        assertEquals(3, arm.cubes.size)

        // Первый куб наследует Mirror UV от кости.
        val inheritedCube = arm.cubes[0]

        assertTrue(inheritedCube.mirror)
        assertNull(inheritedCube.sourceMirror)

        // Второй куб явно отключает Mirror UV.
        val explicitlyDisabledCube = arm.cubes[1]

        assertFalse(explicitlyDisabledCube.mirror)
        assertEquals(false, explicitlyDisabledCube.sourceMirror)

        // Третий куб явно включает Mirror UV.
        val explicitlyEnabledCube = arm.cubes[2]

        assertTrue(explicitlyEnabledCube.mirror)
        assertEquals(true, explicitlyEnabledCube.sourceMirror)

        // Проверяем фактическую структуру экспортированного JSON.
        val root = Json.parseToJsonElement(
            exported
        ).jsonObject

        val rawBones = root["minecraft:geometry"]!!
            .jsonArray
            .single()
            .jsonObject["bones"]!!
            .jsonArray

        val rawArm = rawBones.single {
            it.jsonObject["name"]!!
                .jsonPrimitive.content == "arm"
        }.jsonObject

        assertEquals(
            "0.75",
            rawArm["inflate"]!!.jsonPrimitive.content
        )

        assertEquals(
            "true",
            rawArm["mirror"]!!.jsonPrimitive.content
        )

        assertEquals(
            "true",
            rawArm["reset"]!!.jsonPrimitive.content
        )

        val rawCubes = rawArm["cubes"]!!.jsonArray

        // У наследуемого куба не должно появиться собственное mirror.
        assertNull(
            rawCubes[0].jsonObject["mirror"]
        )

        // Явные переопределения должны остаться в JSON.
        assertEquals(
            "false",
            rawCubes[1].jsonObject["mirror"]!!
                .jsonPrimitive.content
        )

        assertEquals(
            "true",
            rawCubes[2].jsonObject["mirror"]!!
                .jsonPrimitive.content
        )

        // Неизвестные поля исходной модели не должны потеряться.
        assertEquals(
            "preserve-bone",
            rawArm["custom_bone"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )

        assertEquals(
            "preserve-cube",
            rawCubes[0].jsonObject["custom_cube"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )
    }

    private companion object {

        val SOURCE_JSON = """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.bone_properties_round_trip",
                    "texture_width": 64,
                    "texture_height": 64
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
                      "inflate": 0.0,
                      "mirror": false,
                      "reset": false,
                      "custom_bone": {
                        "marker": "preserve-bone"
                      },
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0],
                          "custom_cube": {
                            "marker": "preserve-cube"
                          }
                        },
                        {
                          "origin": [3, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [8, 0],
                          "mirror": false
                        },
                        {
                          "origin": [6, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [16, 0],
                          "mirror": true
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
