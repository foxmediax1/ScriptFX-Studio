package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoUvMapper.Face
import net.foxmediax.app.npc.GeckoUvMultiCubeResizeEditor.Handle
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef
import java.io.File
import java.nio.file.Files

class GeckoGeometryUvRoundTripTest {

    private val json = Json

    @Test
    fun `multi cube resize survives save and reload`() {
        val original = loadGeometry(SOURCE_JSON)
        val originalBone = original.bones.first()

        val cubes = originalBone.cubes
            .mapIndexed { index, cube ->
                index to cube
            }
            .toMap()

        val selectedFaces = setOf(
            FaceRef(
                cubeIndex = 0,
                face = Face.NORTH
            ),
            FaceRef(
                cubeIndex = 1,
                face = Face.SOUTH
            )
        )

        val bounds = assertNotNull(
            GeckoUvMultiCubeResizeEditor.calculateBounds(
                cubes = cubes,
                faces = selectedFaces
            )
        )

        val anchor = GeckoUvMultiCubeResizeEditor.oppositeAnchor(
            bounds = bounds,
            handle = Handle.SOUTH_EAST
        )

        val updates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = cubes,
            faces = selectedFaces,
            scaleU = 1.5f,
            scaleV = 1.25f,
            anchor = anchor
        )

        assertEquals(
            setOf(0, 1),
            updates.keys
        )

        val updatedCubes = originalBone.cubes.mapIndexed {
                index,
                cube ->
            val updatedUv = updates[index]

            if (updatedUv == null) {
                cube
            } else {
                cube.copy(uv = updatedUv)
            }
        }

        val updatedGeometry = original.copy(
            bones = listOf(
                originalBone.copy(
                    cubes = updatedCubes
                )
            )
        )

        val directory = Files.createTempDirectory(
            "scriptfx-uv-roundtrip"
        ).toFile()

        try {
            val modelFile = File(
                directory,
                "npc.geo.json"
            )

            modelFile.writeText(
                SOURCE_JSON,
                Charsets.UTF_8
            )

            val savedFile = GeckoGeometryCubeStructureExporter.save(
                sourceFile = modelFile,
                originalGeometry = original,
                updatedGeometry = updatedGeometry
            )

            assertEquals(
                modelFile.canonicalFile,
                savedFile.canonicalFile
            )

            val reloadedGeometry = GeckoGeometryLoader
                .load(savedFile)
                .geometries
                .single()

            // После повторной загрузки все UV должны совпадать
            // с геометрией, которую передавали на сохранение.
            assertEquals(
                updatedGeometry,
                reloadedGeometry
            )

            // Box UV второго куба после частичного изменения
            // должен быть преобразован в per-face UV.
            assertEquals(
                null,
                reloadedGeometry.bones
                    .first()
                    .cubes[1]
                    .uv
                    .boxUv
            )

            assertTrue(
                reloadedGeometry.bones
                    .first()
                    .cubes[1]
                    .uv
                    .faces
                    .isNotEmpty()
            )

            // Невыбранные грани второго куба не должны сместиться.
            val originalBoxFaces = GeckoUvMapper.resolve(
                originalBone.cubes[1]
            )

            val reloadedBoxFaces = GeckoUvMapper.resolve(
                reloadedGeometry.bones.first().cubes[1]
            )

            for (face in Face.entries) {
                if (face == Face.SOUTH) {
                    continue
                }

                assertEquals(
                    originalBoxFaces[face],
                    reloadedBoxFaces[face],
                    "Невыбранная грань $face изменилась после сохранения."
                )
            }

            // Проверяем JSON-поля, которых нет в Kotlin-модели.
            val root = json.parseToJsonElement(
                savedFile.readText(Charsets.UTF_8)
            ).jsonObject

            assertEquals(
                "preserve-root",
                root["custom_root"]!!
                    .jsonObject["marker"]!!
                    .jsonPrimitive.content
            )

            val firstCubeJson = findCubeJson(
                root = root,
                cubeIndex = 0
            )

            assertEquals(
                "preserve-cube-0",
                firstCubeJson["custom_cube"]!!
                    .jsonPrimitive.content
            )

            val northFaceJson = firstCubeJson["uv"]!!
                .jsonObject["north"]!!
                .jsonObject

            assertEquals(
                "preserve-north-face",
                northFaceJson["custom_face"]!!
                    .jsonPrimitive.content
            )

            // Проверяем, что UV rotation записан в JSON
            // с тем же значением, которое хранит обновлённая модель.
            val expectedRotation = updates
                .getValue(0)
                .faces
                .getValue("north")
                .uvRotation

            val actualRotation = northFaceJson["uv_rotation"]
                ?.jsonPrimitive
                ?.content
                ?.toIntOrNull() ?: 0

            assertEquals(
                expectedRotation,
                actualRotation
            )

            val secondCubeJson = findCubeJson(
                root = root,
                cubeIndex = 1
            )

            assertEquals(
                "preserve-cube-1",
                secondCubeJson["custom_cube"]!!
                    .jsonPrimitive.content
            )

            assertTrue(
                secondCubeJson["uv"] is JsonObject,
                "Box UV должен быть сохранён как объект per-face UV."
            )
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `resized UV can be undone and redone before export`() {
        val original = loadGeometry(SOURCE_JSON)
        val bone = original.bones.first()

        val cubes = bone.cubes
            .mapIndexed { index, cube ->
                index to cube
            }
            .toMap()

        val selectedFaces = setOf(
            FaceRef(0, Face.NORTH),
            FaceRef(1, Face.SOUTH)
        )

        val bounds = assertNotNull(
            GeckoUvMultiCubeResizeEditor.calculateBounds(
                cubes = cubes,
                faces = selectedFaces
            )
        )

        val anchor = GeckoUvMultiCubeResizeEditor.oppositeAnchor(
            bounds = bounds,
            handle = Handle.SOUTH_EAST
        )

        val uvUpdates = GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
            cubes = cubes,
            faces = selectedFaces,
            scaleU = 1.75f,
            scaleV = 1.5f,
            anchor = anchor
        )

        val resizedGeometry = original.copy(
            bones = listOf(
                bone.copy(
                    cubes = bone.cubes.mapIndexed { index, cube ->
                        uvUpdates[index]?.let { updatedUv ->
                            cube.copy(uv = updatedUv)
                        } ?: cube
                    }
                )
            )
        )

        val history = GeckoGeometryHistory()

        history.beginMergeGroup("uv-group:body:0-1")

        history.record(
            before = original,
            after = resizedGeometry,
            mergeKey = "uv-group:body:0-1",
            nowNanos = 1_000_000_000L
        )

        history.endMergeGroup("uv-group:body:0-1")

        // Undo возвращает исходное состояние.
        val undoneGeometry = history.undo(resizedGeometry)

        assertEquals(
            original,
            undoneGeometry
        )

        // Redo возвращает изменённые UV.
        val redoneGeometry = history.redo(
            assertNotNull(undoneGeometry)
        )

        assertEquals(
            resizedGeometry,
            redoneGeometry
        )

        // Проверяем, что состояние после Redo можно экспортировать.
        val exported = GeckoGeometryCubeStructureExporter.serialize(
            sourceJson = SOURCE_JSON,
            originalGeometry = original,
            updatedGeometry = assertNotNull(redoneGeometry)
        )

        val reloadedGeometry = GeckoGeometryLoader
            .parse(exported)
            .geometries
            .single()

        assertEquals(
            resizedGeometry,
            reloadedGeometry
        )
    }

    private fun loadGeometry(
        source: String
    ): GeckoGeometryLoader.Geometry {
        return GeckoGeometryLoader
            .parse(source)
            .geometries
            .single()
    }

    private fun findCubeJson(
        root: JsonObject,
        cubeIndex: Int
    ): JsonObject {
        return root["minecraft:geometry"]!!
            .jsonArray
            .single()
            .jsonObject["bones"]!!
            .jsonArray
            .single()
            .jsonObject["cubes"]!!
            .jsonArray[cubeIndex]
            .jsonObject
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
                    "identifier": "geometry.uv_roundtrip",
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
                          "uv": {
                            "north": {
                              "uv": [2, 3],
                              "uv_size": [4, 3],
                              "uv_rotation": 90,
                              "custom_face": "preserve-north-face"
                            }
                          },
                          "custom_cube": "preserve-cube-0"
                        },
                        {
                          "origin": [3, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [12, 8],
                          "custom_cube": "preserve-cube-1"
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