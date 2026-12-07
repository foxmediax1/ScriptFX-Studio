package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Проверяет совместимость структуры NPC-экспорта Studio
 * с каталогами, которые использует загрузчик ресурсов ScriptFX.
 *
 * Ожидаемая структура:
 *
 * config/scriptfx/projects/<project>/npc/<npc>/
 *   <npc>.fxnpc
 *   customs/
 *     models/<npc>.geo.json
 *     animations/<npc>.animation.json
 *     textures/<npc>.png
 */
class NpcStudioModExportContractTest {

    private val temporaryDirectories = mutableListOf<File>()

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private data class Workspace(
        val project: File,
        val minecraft: File,
        val store: NpcStore,
        val definition: NpcDefinition,
        val modelSource: File,
        val animationSource: File,
        val textureSource: File
    )

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    private fun tempDir(): File {
        val directory = Files.createTempDirectory(
            "scriptfx-npc-export-contract-"
        ).toFile()

        temporaryDirectories += directory
        return directory
    }

    private fun createWorkspace(): Workspace {
        val project = tempDir().resolve("merchant_project")

        check(project.mkdirs()) {
            "Не удалось создать временный проект."
        }

        File(
            project,
            "scriptfx.project.json"
        ).writeText(
            """{"name":"NPC export contract test"}"""
        )

        File(
            project,
            "scenarios"
        ).mkdirs()

        val minecraft = tempDir()

        File(minecraft, "config").mkdirs()
        File(minecraft, "mods").mkdirs()

        val store = NpcStore(project)

        val sources = tempDir()

        val modelSource = File(
            sources,
            "merchant.geo.json"
        ).apply {
            writeText(createModelJson("geometry.merchant"))
        }

        val animationSource = File(
            sources,
            "merchant.animation.json"
        ).apply {
            writeText(createAnimationJson("animation.merchant.idle"))
        }

        val textureSource = File(
            sources,
            "merchant.png"
        )

        writePng(
            file = textureSource,
            color = 0xFF336699.toInt()
        )

        val model = store.importAsset(
            npcId = "merchant",
            source = modelSource,
            type = NpcStore.AssetType.MODEL
        )

        val animation = store.importAsset(
            npcId = "merchant",
            source = animationSource,
            type = NpcStore.AssetType.ANIMATION
        )

        val texture = store.importAsset(
            npcId = "merchant",
            source = textureSource,
            type = NpcStore.AssetType.TEXTURE
        )

        assertEquals("customs:merchant", model.reference)
        assertEquals("customs:merchant", animation.reference)
        assertEquals("customs:merchant", texture.reference)

        val definition = NpcDefinition.createCustom(
            id = "merchant",
            assetName = "merchant"
        ).copy(
            model = model.reference,
            animation = animation.reference,
            texture = texture.reference
        )

        store.save(definition)

        assertTrue(
            store.validateAssets(definition).isEmpty(),
            "Импортированные ресурсы должны проходить проверку NPC."
        )

        return Workspace(
            project = project,
            minecraft = minecraft,
            store = store,
            definition = definition,
            modelSource = modelSource,
            animationSource = animationSource,
            textureSource = textureSource
        )
    }

    private fun createExportedNpcDirectory(
        workspace: Workspace
    ): File {
        return File(
            workspace.minecraft,
            "config/scriptfx/projects/${workspace.project.name}/npc/merchant"
        )
    }

    private fun createModelJson(
        identifier: String
    ): String {
        return """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "$identifier",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0]
                    },
                    {
                      "name": "body",
                      "parent": "root",
                      "pivot": [0, 12, 0],
                      "cubes": [
                        {
                          "origin": [-4, 8, -2],
                          "size": [8, 8, 4],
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

    private fun createAnimationJson(
        animationName: String
    ): String {
        return """
            {
              "format_version": "1.8.0",
              "animations": {
                "$animationName": {
                  "loop": true,
                  "animation_length": 1.0,
                  "bones": {
                    "body": {
                      "rotation": {
                        "vector": [0, 0, 0]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }

    private fun writePng(
        file: File,
        color: Int
    ) {
        file.parentFile?.mkdirs()

        val image = BufferedImage(
            2,
            2,
            BufferedImage.TYPE_INT_ARGB
        )

        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                image.setRGB(x, y, color)
            }
        }

        check(
            ImageIO.write(image, "png", file)
        ) {
            "Не удалось записать тестовую PNG-текстуру."
        }
    }

    @Test
    fun `exports custom NPC resources to ScriptFX runtime paths`() {
        val workspace = createWorkspace()

        val result = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            result.success,
            result.message
        )

        val npcDirectory = createExportedNpcDirectory(workspace)

        val definitionFile = File(
            npcDirectory,
            "merchant.fxnpc"
        )

        val modelFile = File(
            npcDirectory,
            "customs/models/merchant.geo.json"
        )

        val animationFile = File(
            npcDirectory,
            "customs/animations/merchant.animation.json"
        )

        val textureFile = File(
            npcDirectory,
            "customs/textures/merchant.png"
        )

        assertTrue(
            definitionFile.isFile,
            "Не экспортирован файл определения NPC."
        )

        assertTrue(
            modelFile.isFile,
            "Модель должна находиться в customs/models."
        )

        assertTrue(
            animationFile.isFile,
            "Анимация должна находиться в customs/animations."
        )

        assertTrue(
            textureFile.isFile,
            "Текстура должна находиться в customs/textures."
        )

        val exportedDefinition = json.parseToJsonElement(
            definitionFile.readText()
        ).jsonObject

        assertEquals(
            "merchant",
            exportedDefinition["id"]?.jsonPrimitive?.content
        )

        assertEquals(
            "customs:merchant",
            exportedDefinition["model"]?.jsonPrimitive?.content
        )

        assertEquals(
            "customs:merchant",
            exportedDefinition["animation"]?.jsonPrimitive?.content
        )

        assertEquals(
            "customs:merchant",
            exportedDefinition["texture"]?.jsonPrimitive?.content
        )

        val exportedModel = json.parseToJsonElement(
            modelFile.readText()
        ).jsonObject

        assertTrue(
            exportedModel.containsKey("minecraft:geometry")
        )

        val exportedAnimation = json.parseToJsonElement(
            animationFile.readText()
        ).jsonObject

        assertTrue(
            exportedAnimation.containsKey("animations")
        )

        assertEquals(
            workspace.textureSource.readBytes().toList(),
            textureFile.readBytes().toList()
        )

        assertEquals(
            4,
            result.copied,
            "Должны экспортироваться определение и три ресурса NPC."
        )
    }

    @Test
    fun `second export does not report changes`() {
        val workspace = createWorkspace()

        val first = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(first.success, first.message)

        val plan = NpcExportService.createPlan(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            plan.canExport,
            plan.error ?: "Повторный экспорт должен быть разрешён."
        )

        assertEquals(
            4,
            plan.entries.size
        )

        assertTrue(
            plan.entries.all {
                it.action == NpcExportService.Action.UNCHANGED
            },
            "Все четыре файла должны определяться как неизменённые."
        )

        val second = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            second.success,
            second.message
        )

        assertEquals(
            0,
            second.copied
        )

        assertEquals(
            0,
            second.removed
        )
    }

    @Test
    fun `updated model animation and texture replace only managed resources`() {
        val workspace = createWorkspace()

        val first = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(first.success, first.message)

        /*
         * Подготавливаем обновлённые версии исходных ресурсов.
         */
        val updatedModel = createModelJson(
            "geometry.merchant_updated"
        )

        val updatedAnimation = createAnimationJson(
            "animation.merchant.walking"
        )

        workspace.modelSource.writeText(updatedModel)
        workspace.animationSource.writeText(updatedAnimation)

        writePng(
            file = workspace.textureSource,
            color = 0xFFAA5522.toInt()
        )

        /*
         * Импорт с теми же именами должен заменить
         * существующие ресурсы в проекте.
         */
        val model = workspace.store.importAsset(
            npcId = "merchant",
            source = workspace.modelSource,
            type = NpcStore.AssetType.MODEL
        )

        val animation = workspace.store.importAsset(
            npcId = "merchant",
            source = workspace.animationSource,
            type = NpcStore.AssetType.ANIMATION
        )

        val texture = workspace.store.importAsset(
            npcId = "merchant",
            source = workspace.textureSource,
            type = NpcStore.AssetType.TEXTURE
        )

        assertTrue(model.replacedExisting)
        assertTrue(animation.replacedExisting)
        assertTrue(texture.replacedExisting)

        assertEquals("customs:merchant", model.reference)
        assertEquals("customs:merchant", animation.reference)
        assertEquals("customs:merchant", texture.reference)

        val plan = NpcExportService.createPlan(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            plan.canExport,
            plan.error ?: "Обновление ресурсов не должно создавать конфликт."
        )

        val updateEntries = plan.entries.filter {
            it.action == NpcExportService.Action.UPDATE
        }

        assertEquals(
            3,
            updateEntries.size,
            "Studio должна определить изменения модели, анимации и текстуры."
        )

        assertTrue(
            updateEntries.any { it.path.endsWith("merchant.geo.json") }
        )

        assertTrue(
            updateEntries.any { it.path.endsWith("merchant.animation.json") }
        )

        assertTrue(
            updateEntries.any { it.path.endsWith("merchant.png") }
        )

        val updated = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            updated.success,
            updated.message
        )

        val npcDirectory = createExportedNpcDirectory(workspace)

        val exportedModel = File(
            npcDirectory,
            "customs/models/merchant.geo.json"
        )

        val exportedAnimation = File(
            npcDirectory,
            "customs/animations/merchant.animation.json"
        )

        val exportedTexture = File(
            npcDirectory,
            "customs/textures/merchant.png"
        )

        assertEquals(
            updatedModel,
            exportedModel.readText()
        )

        assertEquals(
            updatedAnimation,
            exportedAnimation.readText()
        )

        assertEquals(
            workspace.textureSource.readBytes().toList(),
            exportedTexture.readBytes().toList()
        )

        val finalPlan = NpcExportService.createPlan(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(
            finalPlan.canExport,
            finalPlan.error ?: "Проверка после обновления должна пройти."
        )

        assertTrue(
            finalPlan.entries.all {
                it.action == NpcExportService.Action.UNCHANGED
            }
        )
    }

    @Test
    fun `exported asset files do not appear in another NPC directory`() {
        val workspace = createWorkspace()

        val result = NpcExportService.export(
            projectRoot = workspace.project,
            minecraftRoot = workspace.minecraft
        )

        assertTrue(result.success, result.message)

        val npcRoot = File(
            workspace.minecraft,
            "config/scriptfx/projects/${workspace.project.name}/npc"
        )

        val merchantDirectory = File(
            npcRoot,
            "merchant"
        )

        val unrelatedDirectory = File(
            npcRoot,
            "another_npc"
        )

        assertTrue(merchantDirectory.isDirectory)
        assertFalse(unrelatedDirectory.exists())

        assertTrue(
            File(
                merchantDirectory,
                "customs/models/merchant.geo.json"
            ).isFile
        )
    }
}