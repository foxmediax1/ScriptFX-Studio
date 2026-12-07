
package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryBoneStructureExporterTest {

    private val json = Json

    @Test
    fun `renames bone and preserves unknown bone and cube fields`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.renameBone(
            geometry = original,
            currentName = "body",
            newName = "torso"
        )

        val exported = export(
            original = original,
            updated = updated
        )

        val loaded = loadGeometry(exported)

        assertEquals(
            listOf("root", "torso", "hand", "empty_leaf"),
            loaded.bones.map { it.name }
        )

        assertEquals(
            "torso",
            loaded.bones.first { it.name == "hand" }.parent
        )

        val rawBones = exportedBones(exported)

        val torso = rawBones.first {
            it["name"]!!.jsonPrimitive.content == "torso"
        }

        assertEquals(
            "preserve-body",
            torso["custom_bone"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )

        val cube = torso["cubes"]!!
            .jsonArray
            .first()
            .jsonObject

        assertEquals(
            "preserve-cube",
            cube["custom_cube"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )
    }

    @Test
    fun `adds child bone and exports parent reference`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "finger",
            parentName = "hand",
            pivot = Vec3(1f, 2f, 3f)
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        val finger = loaded.bones.first {
            it.name == "finger"
        }

        assertEquals("hand", finger.parent)
        assertEquals(
            Vec3(1f, 2f, 3f),
            finger.pivot
        )
        assertEquals(emptyList(), finger.cubes)
    }

    @Test
    fun `adds bone under new parent and preserves child reference`() {
        val original = loadGeometry()

        var updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "attachment",
            parentName = "root"
        )

        updated = GeckoGeometryBoneStructureEditor.reparentBone(
            geometry = updated,
            boneName = "hand",
            parentName = "attachment"
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        assertEquals(
            "attachment",
            loaded.bones.first { it.name == "hand" }.parent
        )

        assertEquals(
            "root",
            loaded.bones.first { it.name == "attachment" }.parent
        )
    }

    @Test
    fun `reparents existing bone to another existing branch`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.reparentBone(
            geometry = original,
            boneName = "hand",
            parentName = "root"
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        assertEquals(
            "root",
            loaded.bones.first { it.name == "hand" }.parent
        )
    }

    @Test
    fun `removes empty leaf bone`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.removeBone(
            geometry = original,
            boneName = "empty_leaf"
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        assertEquals(
            listOf("root", "body", "hand"),
            loaded.bones.map { it.name }
        )
    }

    @Test
    fun `preserves updated bone order`() {
        val original = loadGeometry()

        val updated = original.copy(
            bones = listOf(
                original.bones.first { it.name == "hand" },
                original.bones.first { it.name == "root" },
                original.bones.first { it.name == "body" },
                original.bones.first { it.name == "empty_leaf" }
            )
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        assertEquals(
            listOf("hand", "root", "body", "empty_leaf"),
            loaded.bones.map { it.name }
        )

        assertEquals(
            "body",
            loaded.bones.first { it.name == "hand" }.parent
        )
    }

    @Test
    fun `new bone supports newly created cubes`() {
        val original = loadGeometry()

        var updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "attachment",
            parentName = "root"
        )

        updated = GeckoGeometryCubeStructureEditor.addCube(
            geometry = updated,
            boneName = "attachment",
            origin = Vec3(10f, 20f, 30f),
            size = Vec3(2f, 3f, 4f)
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        val attachment = loaded.bones.first {
            it.name == "attachment"
        }

        assertEquals(1, attachment.cubes.size)

        assertEquals(
            Vec3(10f, 20f, 30f),
            attachment.cubes.single().origin
        )

        assertEquals(
            Vec3(2f, 3f, 4f),
            attachment.cubes.single().size
        )

        assertEquals(
            0,
            attachment.cubes.single().sourceIndex
        )
    }

    @Test
    fun `simultaneous bone rename and cube addition survive export`() {
        val original = loadGeometry()

        var updated = GeckoGeometryBoneStructureEditor.renameBone(
            geometry = original,
            currentName = "body",
            newName = "torso"
        )

        updated = GeckoGeometryCubeStructureEditor.addCube(
            geometry = updated,
            boneName = "torso",
            origin = Vec3(4f, 5f, 6f),
            size = Vec3(2f, 2f, 2f)
        )

        val exported = export(
            original,
            updated
        )

        val loaded = loadGeometry(exported)

        val torso = loaded.bones.first {
            it.name == "torso"
        }

        assertEquals(2, torso.cubes.size)
        assertEquals("root", torso.parent)

        assertEquals(
            "torso",
            loaded.bones.first { it.name == "hand" }.parent
        )
    }

    @Test
    fun `preserves root fields and other geometries`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "helper"
        )

        val exported = export(
            original,
            updated
        )

        val root = json.parseToJsonElement(exported).jsonObject

        assertEquals(
            "preserve-root",
            root["custom_root"]!!
                .jsonObject["marker"]!!
                .jsonPrimitive.content
        )

        val geometries = root["minecraft:geometry"]!!.jsonArray

        assertEquals(2, geometries.size)

        assertEquals(
            "geometry.secondary",
            geometries[1]
                .jsonObject["description"]!!
                .jsonObject["identifier"]!!
                .jsonPrimitive.content
        )
    }

    @Test
    fun `rejects deleting bone with cubes`() {
        val original = loadGeometry()

        val updated = original.copy(
            bones = original.bones.filterNot {
                it.name == "body"
            }
        )

        assertFailsWith<IllegalArgumentException> {
            export(
                original,
                updated
            )
        }
    }

    @Test
    fun `rejects unknown source identity`() {
        val original = loadGeometry()

        val body = original.bones.first {
            it.name == "body"
        }

        val updated = original.copy(
            bones = original.bones.map {
                if (it.name == "body") {
                    body.copy(
                        sourceName = "missing"
                    )
                } else {
                    it
                }
            }
        )

        assertFailsWith<IllegalArgumentException> {
            export(
                original,
                updated
            )
        }
    }

    @Test
    fun `rejects duplicate source identity`() {
        val original = loadGeometry()

        val body = original.bones.first {
            it.name == "body"
        }

        val duplicate = body.copy(
            name = "body_copy"
        )

        val updated = original.copy(
            bones = original.bones + duplicate
        )

        assertFailsWith<IllegalArgumentException> {
            export(
                original,
                updated
            )
        }
    }

    @Test
    fun `rejects invalid hierarchy`() {
        val original = loadGeometry()

        val updated = original.copy(
            bones = original.bones.map { bone ->
                when (bone.name) {
                    "root" -> bone.copy(
                        parent = "hand"
                    )

                    else -> bone
                }
            }
        )

        assertFailsWith<IllegalArgumentException> {
            export(
                original,
                updated
            )
        }
    }

    @Test
    fun `rejects external source modification`() {
        val original = loadGeometry()

        val updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "helper"
        )

        val externallyModified = SOURCE_JSON.replace(
            "\"pivot\": [1, 2, 3]",
            "\"pivot\": [100, 2, 3]"
        )

        assertTrue(
            externallyModified != SOURCE_JSON
        )

        assertFailsWith<java.io.IOException> {
            GeckoGeometryBoneStructureExporter.serialize(
                sourceJson = externallyModified,
                originalGeometry = original,
                updatedGeometry = updated
            )
        }
    }

    private fun export(
        original: net.foxmediax.app.npc.GeckoGeometryLoader.Geometry,
        updated: net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
    ): String {
        return GeckoGeometryBoneStructureExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = updated
        )
    }

    private fun loadGeometry(
        source: String = SOURCE_JSON
    ): net.foxmediax.app.npc.GeckoGeometryLoader.Geometry {
        return GeckoGeometryLoader.parse(source)
            .geometries
            .first()
    }

    private fun exportedBones(
        source: String
    ) = json.parseToJsonElement(source)
        .jsonObject["minecraft:geometry"]!!
        .jsonArray[0]
        .jsonObject["bones"]!!
        .jsonArray
        .map { it.jsonObject }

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
                    "identifier": "geometry.bone_structure_test",
                    "texture_width": 64,
                    "texture_height": 64,
                    "custom_geometry": "preserve-geometry"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0],
                      "custom_bone": {
                        "marker": "preserve-root-bone"
                      }
                    },
                    {
                      "name": "body",
                      "parent": "root",
                      "pivot": [1, 2, 3],
                      "custom_bone": {
                        "marker": "preserve-body"
                      },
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
                    },
                    {
                      "name": "hand",
                      "parent": "body",
                      "pivot": [2, 3, 4],
                      "custom_child": "preserve-child"
                    },
                    {
                      "name": "empty_leaf",
                      "parent": "hand",
                      "pivot": [0, 0, 0]
                    }
                  ]
                },
                {
                  "description": {
                    "identifier": "geometry.secondary"
                  },
                  "bones": [
                    {
                      "name": "secondary_root"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
    }
}
