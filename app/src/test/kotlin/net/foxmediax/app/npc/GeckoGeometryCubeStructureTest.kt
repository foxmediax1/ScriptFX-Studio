
package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GeckoGeometryCubeStructureTest {

    private val json = Json

    @Test
    fun `loader assigns original cube indexes`() {
        val geometry = loadGeometry()

        val indexes = geometry.bones
            .single()
            .cubes
            .map { it.sourceIndex }

        assertEquals(
            listOf(0, 1, 2),
            indexes
        )
    }

    @Test
    fun `add cube creates new cube without source index`() {
        val original = loadGeometry()

        val updated = GeckoGeometryCubeStructureEditor.addCube(
            geometry = original,
            boneName = "body",
            origin = Vec3(10f, 20f, 30f),
            size = Vec3(2f, 3f, 4f)
        )

        val cubes = updated.bones.single().cubes

        assertEquals(4, cubes.size)

        assertNull(cubes.last().sourceIndex)

        assertEquals(
            Vec3(10f, 20f, 30f),
            cubes.last().origin
        )

        assertEquals(
            Vec3(2f, 3f, 4f),
            cubes.last().size
        )

        assertEquals(
            listOf(0, 1, 2, null),
            cubes.map { it.sourceIndex }
        )
    }

    @Test
    fun `duplicate cube creates independent new cube`() {
        val original = loadGeometry()

        val updated = GeckoGeometryCubeStructureEditor.duplicateCube(
            geometry = original,
            boneName = "body",
            cubeIndex = 1
        )

        val cubes = updated.bones.single().cubes

        assertEquals(4, cubes.size)

        assertEquals(
            original.bones.single().cubes[1].origin,
            cubes.last().origin
        )

        assertEquals(
            original.bones.single().cubes[1].size,
            cubes.last().size
        )

        assertEquals(
            original.bones.single().cubes[1].uv,
            cubes.last().uv
        )

        assertNull(cubes.last().sourceIndex)
    }

    @Test
    fun `remove middle cube preserves source indexes`() {
        val original = loadGeometry()

        val updated = GeckoGeometryCubeStructureEditor.removeCube(
            geometry = original,
            boneName = "body",
            cubeIndex = 1
        )

        val cubes = updated.bones.single().cubes

        assertEquals(2, cubes.size)

        assertEquals(
            listOf(0, 2),
            cubes.map { it.sourceIndex }
        )
    }

    @Test
    fun `remove unknown cube is rejected`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryCubeStructureEditor.removeCube(
                geometry = original,
                boneName = "body",
                cubeIndex = 100
            )
        }
    }

    @Test
    fun `add cube rejects unknown bone`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryCubeStructureEditor.addCube(
                geometry = original,
                boneName = "missing"
            )
        }
    }

    @Test
    fun `add cube rejects negative size`() {
        val original = loadGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryCubeStructureEditor.addCube(
                geometry = original,
                boneName = "body",
                size = Vec3(-1f, 1f, 1f)
            )
        }
    }

    @Test
    fun `export removes middle cube and preserves other cube metadata`() {
        val original = loadGeometry()

        val removed = GeckoGeometryCubeStructureEditor.removeCube(
            geometry = original,
            boneName = "body",
            cubeIndex = 1
        )

        val currentCube = removed.bones.single().cubes[1]

        val updated = GeckoGeometryEditor.updateCube(
            geometry = removed,
            boneName = "body",
            cubeIndex = 1,
            origin = Vec3(30f, 40f, 50f),
            size = currentCube.size,
            pivot = currentCube.pivot,
            rotation = currentCube.rotation,
            inflate = currentCube.inflate
        )

        val exported = GeckoGeometryCubeStructureExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val cubes = exportedCubes(exported)

        assertEquals(2, cubes.size)

        assertEquals(
            listOf("first", "third"),
            cubes.map {
                it.jsonObject["marker"]!!
                    .jsonPrimitive.content
            }
        )

        assertEquals(
            "[30.0,40.0,50.0]",
            cubes[1].jsonObject["origin"].toString()
        )

        assertEquals(
            "preserve-third",
            cubes[1].jsonObject["custom_data"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )
    }

    @Test
    fun `export adds new cube and preserves existing cubes`() {
        val original = loadGeometry()

        val updated = GeckoGeometryCubeStructureEditor.addCube(
            geometry = original,
            boneName = "body",
            origin = Vec3(10f, 20f, 30f),
            size = Vec3(2f, 2f, 2f)
        )

        val exported = GeckoGeometryCubeStructureExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val cubes = exportedCubes(exported)

        assertEquals(4, cubes.size)

        assertEquals(
            listOf("first", "second", "third"),
            cubes.take(3).map {
                it.jsonObject["marker"]!!
                    .jsonPrimitive.content
            }
        )

        assertEquals(
            "[10.0,20.0,30.0]",
            cubes.last().jsonObject["origin"].toString()
        )

        assertEquals(
            "[2.0,2.0,2.0]",
            cubes.last().jsonObject["size"].toString()
        )

        assertNull(
            cubes.last().jsonObject["marker"]
        )
    }

    @Test
    fun `export duplicate cube does not reuse source metadata`() {
        val original = loadGeometry()

        val updated = GeckoGeometryCubeStructureEditor.duplicateCube(
            geometry = original,
            boneName = "body",
            cubeIndex = 0
        )

        val exported = GeckoGeometryCubeStructureExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )

        val cubes = exportedCubes(exported)

        assertEquals(4, cubes.size)

        assertEquals(
            "first",
            cubes[0].jsonObject["marker"]!!
                .jsonPrimitive.content
        )

        assertEquals(
            "[0.0,0.0,0.0]",
            cubes[3].jsonObject["origin"].toString()
        )

        assertNull(
            cubes[3].jsonObject["marker"]
        )

        assertNull(
            cubes[3].jsonObject["custom_data"]
        )
    }

    @Test
    fun `export rejects duplicated source index`() {
        val original = loadGeometry()
        val bone = original.bones.single()

        val invalid = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = listOf(
                        bone.cubes[0],
                        bone.cubes[0]
                    )
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryCubeStructureExporter.serialize(
                sourceJson = SOURCE_JSON,
                originalGeometry = original,
                updatedGeometry = invalid
            )
        }
    }

    @Test
    fun `export rejects unknown source index`() {
        val original = loadGeometry()
        val bone = original.bones.single()

        val invalidCube = bone.cubes[0].copy(
            sourceIndex = 100
        )

        val invalid = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = listOf(invalidCube) + bone.cubes.drop(1)
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryCubeStructureExporter.serialize(
                sourceJson = SOURCE_JSON,
                originalGeometry = original,
                updatedGeometry = invalid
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
                    "identifier": "geometry.structure_test",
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
                          "size": [1, 1, 1],
                          "uv": [0, 0],
                          "marker": "first"
                        },
                        {
                          "origin": [10, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [2, 2],
                          "marker": "second"
                        },
                        {
                          "origin": [20, 0, 0],
                          "size": [3, 3, 3],
                          "uv": [4, 4],
                          "marker": "third",
                          "custom_data": {
                            "marker": "preserve-third"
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
