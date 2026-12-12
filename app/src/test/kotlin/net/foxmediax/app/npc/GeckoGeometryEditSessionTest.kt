package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryEditSessionTest {

    @Test
    fun `complete edit session supports undo redo save and reload`() {
        withTemporaryDirectory { directory ->
            val modelFile = createModelFile(directory)

            val original = GeckoGeometryLoader
                .load(modelFile)
                .geometries
                .single()

            val history = GeckoGeometryHistory(
                maxEntries = 100
            )

            var current = original

            fun applyEdit(updated: Geometry) {
                history.record(
                    before = current,
                    after = updated
                )

                current = updated
            }

            // 1. Переименование существующей кости.
            applyEdit(
                GeckoGeometryBoneStructureEditor.renameBone(
                    geometry = current,
                    currentName = "body",
                    newName = "torso"
                )
            )

            assertTrue(
                current.bones.any {
                    it.name == "torso"
                }
            )

            // 2. Создание новой дочерней кости.
            applyEdit(
                GeckoGeometryBoneStructureEditor.addBone(
                    geometry = current,
                    name = "attachment",
                    parentName = "torso",
                    pivot = Vec3(1f, 2f, 3f)
                )
            )

            // 3. Перемещение существующей кости в новую ветку.
            applyEdit(
                GeckoGeometryBoneStructureEditor.reparentBone(
                    geometry = current,
                    boneName = "hand",
                    parentName = "attachment"
                )
            )

            // 4. Создание нового куба.
            applyEdit(
                GeckoGeometryCubeStructureEditor.addCube(
                    geometry = current,
                    boneName = "attachment",
                    origin = Vec3(10f, 20f, 30f),
                    size = Vec3(2f, 3f, 4f),
                    uv = GeckoGeometryLoader.CubeUv(
                        boxUv = Vec2(32f, 16f)
                    )
                )
            )

            // 5. Изменение трансформации существующего куба.
            val torsoCube = current.bones
                .first { it.name == "torso" }
                .cubes
                .single()

            applyEdit(
                GeckoGeometryEditor.updateCube(
                    geometry = current,
                    boneName = "torso",
                    cubeIndex = 0,
                    origin = Vec3(3f, 4f, 5f),
                    size = torsoCube.size,
                    pivot = torsoCube.pivot,
                    rotation = torsoCube.rotation,
                    inflate = torsoCube.inflate
                )
            )

            // 6. Изменение UV существующего куба.
            applyEdit(
                GeckoGeometryUvEditor.updateCubeUv(
                    geometry = current,
                    boneName = "torso",
                    cubeIndex = 0,
                    uv = GeckoGeometryLoader.CubeUv(
                        boxUv = Vec2(16f, 8f)
                    )
                )
            )

            // 7. Изменение дополнительных свойств кости.
            applyEdit(
                GeckoGeometryEditor.updateBoneProperties(
                    geometry = current,
                    boneName = "torso",
                    inflate = 0.35f,
                    mirror = true,
                    reset = true
                )
            )

            val finalGeometry = current

            assertEquals(7, history.undoCount)
            assertTrue(history.canUndo)
            assertEquals(0, history.redoCount)

            // Проверяем новые свойства до Undo.
            val editedTorso = current.bones.first {
                it.name == "torso"
            }

            assertEquals(0.35f, editedTorso.inflate)
            assertEquals(true, editedTorso.mirror)
            assertEquals(true, editedTorso.reset)

            // Проверяем последовательный Undo всех операций.
            repeat(7) {
                current = history.undo(current)
                    ?: error("Undo неожиданно вернул null.")
            }

            assertEquals(original, current)
            assertTrue(history.canRedo)
            assertEquals(0, history.undoCount)
            assertEquals(7, history.redoCount)

            // Проверяем последовательный Redo всех операций.
            repeat(7) {
                current = history.redo(current)
                    ?: error("Redo неожиданно вернул null.")
            }

            assertEquals(finalGeometry, current)
            assertEquals(7, history.undoCount)
            assertEquals(0, history.redoCount)

            // Сохраняем итоговую геометрию в настоящий JSON-файл.
            val savedFile = GeckoGeometryBoneStructureExporter.save(
                sourceFile = modelFile,
                originalGeometry = original,
                updatedGeometry = current
            )

            assertTrue(savedFile.exists())

            // Повторно загружаем геометрию из сохранённого файла.
            val reloaded = GeckoGeometryLoader
                .load(savedFile)
                .geometries
                .single()

            assertEquals(
                listOf("root", "torso", "hand", "attachment"),
                reloaded.bones.map { it.name }
            )

            val torso = reloaded.bones.first {
                it.name == "torso"
            }

            val hand = reloaded.bones.first {
                it.name == "hand"
            }

            val attachment = reloaded.bones.first {
                it.name == "attachment"
            }

            // Проверяем восстановление иерархии.
            assertEquals("root", torso.parent)
            assertEquals("attachment", hand.parent)
            assertEquals("torso", attachment.parent)

            // Проверяем Pivot новой кости.
            assertEquals(
                Vec3(1f, 2f, 3f),
                attachment.pivot
            )

            // Проверяем дополнительные свойства кости после загрузки.
            assertEquals(0.35f, torso.inflate)
            assertEquals(true, torso.mirror)
            assertEquals(true, torso.reset)

            // Проверяем трансформацию существующего куба.
            val reloadedTorsoCube = torso.cubes.single()

            assertEquals(
                Vec3(3f, 4f, 5f),
                reloadedTorsoCube.origin
            )

            // Проверяем UV существующего куба.
            assertEquals(
                Vec2(16f, 8f),
                reloadedTorsoCube.uv.boxUv
            )

            // Проверяем созданный куб.
            val reloadedAttachmentCube = attachment.cubes.single()

            assertEquals(
                Vec3(10f, 20f, 30f),
                reloadedAttachmentCube.origin
            )

            assertEquals(
                Vec3(2f, 3f, 4f),
                reloadedAttachmentCube.size
            )

            assertEquals(
                Vec2(32f, 16f),
                reloadedAttachmentCube.uv.boxUv
            )

            // После повторной загрузки новые объекты получают
            // полноценные исходные идентификаторы.
            assertEquals(
                "attachment",
                attachment.sourceName
            )

            assertEquals(
                0,
                torso.cubes.single().sourceIndex
            )

            assertEquals(
                0,
                reloadedAttachmentCube.sourceIndex
            )

            // Проверяем сохранность неизвестных JSON-полей.
            val root = Json.parseToJsonElement(
                savedFile.readText(Charsets.UTF_8)
            ).jsonObject

            assertEquals(
                "keep-root",
                root["custom_root"]!!
                    .jsonObject["marker"]!!
                    .jsonPrimitive.content
            )

            val rawGeometry = root["minecraft:geometry"]!!
                .jsonArray
                .single()
                .jsonObject

            assertEquals(
                "keep-geometry",
                rawGeometry["custom_geometry"]!!
                    .jsonPrimitive.content
            )

            val rawTorso = rawGeometry["bones"]!!
                .jsonArray
                .first {
                    it.jsonObject["name"]!!
                        .jsonPrimitive.content == "torso"
                }
                .jsonObject

            assertEquals(
                "keep-bone",
                rawTorso["custom_bone"]!!
                    .jsonObject["marker"]!!
                    .jsonPrimitive.content
            )

            // Проверяем, что дополнительные свойства записаны в JSON.
            assertEquals(
                "true",
                rawTorso["reset"]!!.jsonPrimitive.content
            )

            assertEquals(
                "true",
                rawTorso["mirror"]!!.jsonPrimitive.content
            )

            assertEquals(
                0.35f,
                rawTorso["inflate"]!!.jsonPrimitive.content.toFloat()
            )

            val rawOriginalCube = rawTorso["cubes"]!!
                .jsonArray
                .single()
                .jsonObject

            assertEquals(
                "keep-cube",
                rawOriginalCube["custom_cube"]!!
                    .jsonObject["marker"]!!
                    .jsonPrimitive.content
            )

            // Имитируем поведение NpcModelWorkspace:
            // после успешного сохранения история очищается.
            history.clear()

            assertEquals(0, history.undoCount)
            assertEquals(0, history.redoCount)
            assertTrue(!history.canUndo)
            assertTrue(!history.canRedo)

            // Повторное сохранение неизменённой геометрии
            // не должно переписывать JSON.
            val contentAfterSave = savedFile.readText(
                Charsets.UTF_8
            )

            GeckoGeometryBoneStructureExporter.save(
                sourceFile = savedFile,
                originalGeometry = reloaded,
                updatedGeometry = reloaded
            )

            assertEquals(
                contentAfterSave,
                savedFile.readText(Charsets.UTF_8)
            )
        }
    }

    @Test
    fun `save rejects externally modified source and preserves external changes`() {
        withTemporaryDirectory { directory ->
            val modelFile = createModelFile(directory)

            val original = GeckoGeometryLoader
                .load(modelFile)
                .geometries
                .single()

            val updated = GeckoGeometryBoneStructureEditor.addBone(
                geometry = original,
                name = "helper",
                parentName = "root"
            )

            // Имитируем изменение файла другой программой.
            val externallyModified = SOURCE_JSON.replace(
                "\"texture_width\": 64",
                "\"texture_width\": 128"
            )

            assertNotEquals(
                SOURCE_JSON,
                externallyModified
            )

            modelFile.writeText(
                externallyModified,
                Charsets.UTF_8
            )

            // Экспортёр не должен затереть внешние изменения.
            assertFailsWith<IOException> {
                GeckoGeometryBoneStructureExporter.save(
                    sourceFile = modelFile,
                    originalGeometry = original,
                    updatedGeometry = updated
                )
            }

            assertEquals(
                externallyModified,
                modelFile.readText(Charsets.UTF_8)
            )
        }
    }

    private fun createModelFile(
        directory: File
    ): File {
        return File(
            directory,
            "test_model.geo.json"
        ).apply {
            writeText(
                SOURCE_JSON,
                Charsets.UTF_8
            )
        }
    }

    private fun <T> withTemporaryDirectory(
        block: (File) -> T
    ): T {
        val directory = Files.createTempDirectory(
            "scriptfx-npc-edit-session"
        ).toFile()

        return try {
            block(directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    private companion object {
        val SOURCE_JSON = """
            {
              "format_version": "1.12.0",
              "custom_root": {
                "marker": "keep-root"
              },
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.test",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "custom_geometry": "keep-geometry",
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0]
                    },
                    {
                      "name": "body",
                      "parent": "root",
                      "pivot": [0, 0, 0],
                      "custom_bone": {
                        "marker": "keep-bone"
                      },
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0],
                          "custom_cube": {
                            "marker": "keep-cube"
                          }
                        }
                      ]
                    },
                    {
                      "name": "hand",
                      "parent": "body",
                      "pivot": [0, 0, 0]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
    }
}