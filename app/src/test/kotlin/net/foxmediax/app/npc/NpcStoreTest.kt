package net.foxmediax.app.npc

import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.imageio.ImageIO

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NpcStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun tempDirectory(): File {
        val directory = Files
            .createTempDirectory("scriptfx-npc-test-")
            .toFile()

        temporaryDirectories += directory

        return directory
    }

    private fun createProject(): File {
        return tempDirectory().apply {
            mkdirs()
        }
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    // =====================================================
    // DEFINITION STORAGE
    // =====================================================

    @Test
    fun `new NPC is saved in runtime compatible location`() {
        val project = createProject()
        val store = NpcStore(project)

        val definition = NpcDefinition.create(
            id = "merchant",
            preset = NpcModelPreset.MALE
        ).copy(
            displayName = "Торговец",
            defaultMode = NpcMode.TRADING.id,
            maxHealth = 40f,
            invulnerable = true
        )

        val file = store.save(definition)

        assertTrue(file.isFile)

        assertEquals(
            File(project, "npc/merchant/merchant.fxnpc").canonicalFile,
            file.canonicalFile
        )

        val content = file.readText()

        assertTrue(content.contains("\"id\": \"merchant\""))
        assertTrue(content.contains("\"displayName\": \"Торговец\""))
        assertTrue(content.contains("\"defaultMode\": \"traiding\""))
        assertTrue(content.contains("\"maxHealth\": 40.0"))
        assertTrue(content.contains("\"invulnerable\": true"))

        assertEquals(
            definition,
            store.get("merchant")
        )
    }

    @Test
    fun `NPC definitions survive store recreation`() {
        val project = createProject()

        val definition = NpcDefinition.create(
            id = "guard",
            preset = NpcModelPreset.MALE_SLIM
        ).copy(
            displayName = "Охранник",
            maxHealth = 100f,
            speed = 0.35f,
            lookAtPlayer = false
        )

        NpcStore(project).save(definition)

        val recreatedStore = NpcStore(project)

        assertEquals(
            definition,
            recreatedStore.get("guard")
        )
    }

    @Test
    fun `list returns sorted NPC definitions`() {
        val project = createProject()
        val store = NpcStore(project)

        store.save(
            NpcDefinition.create("zombie")
        )

        store.save(
            NpcDefinition.create("merchant")
        )

        store.save(
            NpcDefinition.create("guard")
        )

        assertEquals(
            listOf("guard", "merchant", "zombie"),
            store.list().map { it.id }
        )
    }

    @Test
    fun `missing NPC returns null`() {
        val store = NpcStore(createProject())

        assertEquals(
            null,
            store.get("missing")
        )
    }

    @Test
    fun `missing NPC directory does not get created by list`() {
        val project = createProject()
        val store = NpcStore(project)

        assertTrue(store.list().isEmpty())

        assertFalse(
            File(project, "npc").exists()
        )
    }

    // =====================================================
    // LEGACY COMPATIBILITY
    // =====================================================

    @Test
    fun `legacy root level FXNPC file can be loaded`() {
        val project = createProject()

        val npcRoot = File(project, "npc")
        npcRoot.mkdirs()

        File(npcRoot, "legacy.fxnpc").writeText(
            """
            {
              "id": "legacy",
              "displayName": "Legacy NPC",
              "model": "scriptfx:female_models",
              "texture": "scriptfx:textures/npc/temple_female_skin.png",
              "animation": "scriptfx:female_models",
              "defaultAnim": "idle",
              "defaultMode": "interact",
              "maxHealth": 20.0,
              "invulnerable": false,
              "lookAtPlayer": true,
              "gravity": true,
              "collide": true,
              "nametag": true,
              "silent": false,
              "speed": 0.25,
              "onInteractScript": "",
              "interactKey": "X"
            }
            """.trimIndent()
        )

        val store = NpcStore(project)

        assertEquals(
            "Legacy NPC",
            store.get("legacy")?.displayName
        )

        assertEquals(
            listOf("legacy"),
            store.list().map { it.id }
        )
    }

    @Test
    fun `unknown future JSON fields are ignored`() {
        val project = createProject()

        val npcRoot = File(project, "npc")
        npcRoot.mkdirs()

        File(npcRoot, "future.fxnpc").writeText(
            """
            {
              "id": "future",
              "displayName": "Future NPC",
              "unknownFutureField": true,
              "futureAppearance": {
                "glow": true
              }
            }
            """.trimIndent()
        )

        val store = NpcStore(project)

        val definition = store.get("future")

        assertNotNull(definition)

        assertEquals(
            "Future NPC",
            definition.displayName
        )

        assertEquals(
            NpcMode.INTERACT.id,
            definition.defaultMode
        )

        assertEquals(
            20f,
            definition.maxHealth
        )
    }

    @Test
    fun `saving legacy NPC migrates it into nested folder`() {
        val project = createProject()

        val npcRoot = File(project, "npc")
        npcRoot.mkdirs()

        val legacy = File(
            npcRoot,
            "merchant.fxnpc"
        )

        legacy.writeText(
            """
            {
              "id": "merchant",
              "displayName": "Merchant"
            }
            """.trimIndent()
        )

        val store = NpcStore(project)

        val loaded = store.get("merchant")

        assertNotNull(loaded)

        val updated = loaded.copy(
            displayName = "Updated Merchant"
        )

        val saved = store.save(updated)

        assertTrue(saved.isFile)
        assertFalse(legacy.exists())

        assertEquals(
            File(project, "npc/merchant/merchant.fxnpc").canonicalFile,
            saved.canonicalFile
        )
    }

    // =====================================================
    // ID VALIDATION
    // =====================================================

    @Test
    fun `path traversal NPC ID is rejected`() {
        val project = createProject()
        val store = NpcStore(project)

        assertFailsWith<IllegalArgumentException> {
            store.save(
                NpcDefinition(
                    id = "../outside"
                )
            )
        }

        assertFailsWith<IllegalArgumentException> {
            store.get("../outside")
        }

        assertFalse(
            File(project.parentFile, "outside").exists()
        )
    }

    @Test
    fun `uppercase and unsafe NPC IDs are rejected`() {
        val store = NpcStore(createProject())

        listOf(
            "Merchant",
            "merchant npc",
            "merchant/npc",
            "merchant.npc",
            "merchant:"
        ).forEach { id ->

            assertFailsWith<IllegalArgumentException> {
                store.save(
                    NpcDefinition(id = id)
                )
            }
        }
    }

    // =====================================================
    // MODEL IMPORT
    // =====================================================

    @Test
    fun `GeckoLib model is imported and receives custom reference`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "merchant.geo.json"
        )

        source.writeText(
            """
            {
              "format_version": "1.12.0",
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.merchant",
                    "texture_width": 64,
                    "texture_height": 64
                  },
                  "bones": []
                }
              ]
            }
            """.trimIndent()
        )

        val imported = store.importAsset(
            npcId = "merchant",
            source = source,
            type = NpcStore.AssetType.MODEL
        )

        assertTrue(imported.file.isFile)

        assertEquals(
            "customs:merchant",
            imported.reference
        )

        assertEquals(
            File(
                project,
                "npc/merchant/customs/models/merchant.geo.json"
            ).canonicalFile,
            imported.file.canonicalFile
        )

        assertFalse(
            imported.replacedExisting
        )
    }

    @Test
    fun `plain GeckoLib JSON model receives geo extension`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "traveler.json"
        )

        source.writeText(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.traveler"
                  },
                  "bones": []
                }
              ]
            }
            """.trimIndent()
        )

        val imported = store.importAsset(
            npcId = "traveler",
            source = source,
            type = NpcStore.AssetType.MODEL
        )

        assertEquals(
            "traveler.geo.json",
            imported.file.name
        )
    }

    @Test
    fun `invalid model is rejected`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "broken.geo.json"
        )

        source.writeText(
            """
            {
              "format_version": "1.0.0",
              "some_other_field": true
            }
            """.trimIndent()
        )

        assertFailsWith<IOException> {
            store.importAsset(
                npcId = "merchant",
                source = source,
                type = NpcStore.AssetType.MODEL
            )
        }

        assertTrue(
            store.assetFiles("merchant").models.isEmpty()
        )
    }

    // =====================================================
    // ANIMATION IMPORT
    // =====================================================

    @Test
    fun `GeckoLib animation is imported`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "merchant.animation.json"
        )

        source.writeText(
            """
            {
              "format_version": "1.8.0",
              "animations": {
                "animation.merchant.idle": {
                  "loop": true,
                  "animation_length": 1.0,
                  "bones": {}
                }
              }
            }
            """.trimIndent()
        )

        val imported = store.importAsset(
            npcId = "merchant",
            source = source,
            type = NpcStore.AssetType.ANIMATION
        )

        assertTrue(imported.file.isFile)

        assertEquals(
            "customs:merchant",
            imported.reference
        )

        assertEquals(
            "merchant.animation.json",
            imported.file.name
        )
    }

    @Test
    fun `animation without animations object is rejected`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "broken.animation.json"
        )

        source.writeText(
            """
            {
              "format_version": "1.8.0"
            }
            """.trimIndent()
        )

        assertFailsWith<IOException> {
            store.importAsset(
                npcId = "merchant",
                source = source,
                type = NpcStore.AssetType.ANIMATION
            )
        }
    }

    // =====================================================
    // TEXTURE IMPORT
    // =====================================================

    private fun createPng(
        file: File,
        width: Int = 16,
        height: Int = 16
    ) {
        file.parentFile?.mkdirs()

        val image = BufferedImage(
            width,
            height,
            BufferedImage.TYPE_INT_ARGB
        )

        assertTrue(
            ImageIO.write(
                image,
                "png",
                file
            )
        )
    }

    @Test
    fun `PNG texture is imported`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "merchant.png"
        )

        createPng(source)

        val imported = store.importAsset(
            npcId = "merchant",
            source = source,
            type = NpcStore.AssetType.TEXTURE
        )

        assertTrue(imported.file.isFile)

        assertEquals(
            "customs:merchant",
            imported.reference
        )

        assertEquals(
            "merchant.png",
            imported.file.name
        )
    }

    @Test
    fun `non PNG texture is rejected`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "texture.png"
        )

        source.writeText("not a PNG")

        assertFailsWith<IOException> {
            store.importAsset(
                npcId = "merchant",
                source = source,
                type = NpcStore.AssetType.TEXTURE
            )
        }
    }

    // =====================================================
    // BLOCKBENCH SOURCE
    // =====================================================

    @Test
    fun `Blockbench project is imported without changing its content`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "merchant.bbmodel"
        )

        val originalContent =
            """
            {
              "meta": {
                "format_version": "4.9"
              },
              "elements": [],
              "outliner": [],
              "textures": [],
              "animations": []
            }
            """.trimIndent()

        source.writeText(originalContent)

        val imported = store.importBlockbenchProject(
            npcId = "merchant",
            source = source
        )

        assertTrue(imported.isFile)

        assertEquals(
            originalContent,
            imported.readText()
        )

        assertEquals(
            imported.canonicalFile,
            store.blockbenchProject("merchant")?.canonicalFile
        )
    }

    @Test
    fun `invalid Blockbench project is rejected`() {
        val project = createProject()
        val store = NpcStore(project)

        val source = File(
            tempDirectory(),
            "broken.bbmodel"
        )

        source.writeText(
            "not a JSON document"
        )

        assertFailsWith<IOException> {
            store.importBlockbenchProject(
                npcId = "merchant",
                source = source
            )
        }

        assertEquals(
            null,
            store.blockbenchProject("merchant")
        )
    }

    // =====================================================
    // CUSTOM RESOURCE VALIDATION
    // =====================================================

    @Test
    fun `custom references are valid after importing all assets`() {
        val project = createProject()
        val store = NpcStore(project)

        val model = File(
            tempDirectory(),
            "merchant.geo.json"
        )

        model.writeText(
            """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.merchant"
                  },
                  "bones": []
                }
              ]
            }
            """.trimIndent()
        )

        val animation = File(
            tempDirectory(),
            "merchant.animation.json"
        )

        animation.writeText(
            """
            {
              "animations": {
                "animation.merchant.idle": {
                  "loop": true
                }
              }
            }
            """.trimIndent()
        )

        val texture = File(
            tempDirectory(),
            "merchant.png"
        )

        createPng(texture)

        val modelResult = store.importAsset(
            "merchant",
            model,
            NpcStore.AssetType.MODEL
        )

        val animationResult = store.importAsset(
            "merchant",
            animation,
            NpcStore.AssetType.ANIMATION
        )

        val textureResult = store.importAsset(
            "merchant",
            texture,
            NpcStore.AssetType.TEXTURE
        )

        val definition = NpcDefinition.createCustom(
            id = "merchant",
            assetName = "merchant"
        ).copy(
            model = modelResult.reference,
            animation = animationResult.reference,
            texture = textureResult.reference
        )

        store.save(definition)

        assertTrue(
            store.validateAssets(definition).isEmpty()
        )
    }

    @Test
    fun `missing custom resources are reported`() {
        val store = NpcStore(createProject())

        val definition = NpcDefinition.createCustom(
            id = "merchant",
            assetName = "missing"
        )

        val issues = store.validateAssets(definition)

        assertEquals(
            3,
            issues.size
        )

        assertTrue(
            issues.any { it.contains("модель") }
        )

        assertTrue(
            issues.any { it.contains("анимация") }
        )

        assertTrue(
            issues.any { it.contains("текстура") }
        )
    }

    // =====================================================
    // DELETE
    // =====================================================

    @Test
    fun `deleting NPC removes its definition and assets`() {
        val project = createProject()
        val store = NpcStore(project)

        store.save(
            NpcDefinition.create("merchant")
        )

        val asset = File(
            project,
            "npc/merchant/customs/models/merchant.geo.json"
        )

        asset.parentFile.mkdirs()
        asset.writeText("{}")

        assertTrue(
            store.delete("merchant")
        )

        assertFalse(
            File(project, "npc/merchant").exists()
        )

        assertEquals(
            null,
            store.get("merchant")
        )
    }

    @Test
    fun `deleting unknown NPC returns false`() {
        val store = NpcStore(createProject())

        assertFalse(
            store.delete("missing")
        )
    }
}