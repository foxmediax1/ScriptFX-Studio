package net.foxmediax.app.hud

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HudStoreTest {

    private fun withProject(
        action: (File) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "scriptfx-hud-store-test-"
        ).toFile()

        try {
            action(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `list does not create missing hud directory`() {
        withProject { project ->
            val store = HudStore(project)

            assertTrue(store.list().isEmpty())

            assertFalse(
                File(project, "hud").exists()
            )
        }
    }

    @Test
    fun `save writes runtime compatible hud json`() {
        withProject { project ->
            val store = HudStore(project)

            val definition = HudDefinition.create(
                id = "dialog",
                title = "Диалог"
            )

            val saved = store.save(definition)

            val file = File(
                project,
                "hud/dialog.json"
            )

            assertTrue(file.isFile)

            val content = file.readText()

            assertTrue(content.contains("\"id\""))
            assertTrue(content.contains("\"title\""))
            assertTrue(content.contains("\"width\""))
            assertTrue(content.contains("\"height\""))
            assertTrue(content.contains("\"anchor\""))
            assertTrue(content.contains("\"offsetX\""))
            assertTrue(content.contains("\"offsetY\""))
            assertTrue(content.contains("\"background\""))
            assertTrue(content.contains("\"elements\""))
            assertTrue(content.contains("\"showAnim\""))
            assertTrue(content.contains("\"hideAnim\""))

            // Проект определяется runtime по каталогу.
            assertFalse(
                content.contains("\"project\"")
            )

            assertEquals(
                file.canonicalFile,
                store.openFolder().resolve(file.name).canonicalFile
            )

            assertEquals(
                "dialog",
                saved.id
            )

            assertEquals(
                saved,
                store.get("dialog")
            )
        }
    }

    @Test
    fun `saved hud survives store recreation`() {
        withProject { project ->
            val store = HudStore(project)

            val definition = HudDefinition.create("dialog").copy(
                title = "Инвентарь",
                width = 300f,
                height = 180f,
                anchor = HudAnchor.BOTTOM_RIGHT,
                offsetX = 20f,
                offsetY = 30f
            )

            store.save(definition)

            val restored = HudStore(project)
                .get("dialog")

            assertNotNull(restored)

            assertEquals("Инвентарь", restored.title)
            assertEquals(300f, restored.width)
            assertEquals(180f, restored.height)
            assertEquals(
                HudAnchor.BOTTOM_RIGHT,
                restored.anchor
            )
            assertEquals(20f, restored.offsetX)
            assertEquals(30f, restored.offsetY)
        }
    }

    @Test
    fun `list returns definitions sorted by id`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("z_final")
            )

            store.save(
                HudDefinition.create("a_first")
            )

            store.save(
                HudDefinition.create("m_middle")
            )

            assertEquals(
                listOf(
                    "a_first",
                    "m_middle",
                    "z_final"
                ),
                store.list().map { it.id }
            )
        }
    }

    @Test
    fun `get returns null for missing hud`() {
        withProject { project ->
            val store = HudStore(project)

            assertNull(
                store.get("missing_hud")
            )
        }
    }

    @Test
    fun `save updates only unchanged source file`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            val updated = store.save(
                loaded.copy(
                    title = "Обновлённый диалог",
                    width = 320f
                )
            )

            assertEquals(
                "Обновлённый диалог",
                updated.title
            )

            assertEquals(
                320f,
                updated.width
            )

            val reloaded = store.get("dialog")

            assertNotNull(reloaded)
            assertEquals(
                "Обновлённый диалог",
                reloaded.title
            )
            assertEquals(320f, reloaded.width)
        }
    }

    @Test
    fun `save refuses to overwrite untracked file`() {
        withProject { project ->
            val file = File(
                project,
                "hud/dialog.json"
            )

            file.parentFile.mkdirs()

            file.writeText(
                HudJsonCodec.encode(
                    HudDefinition.create("dialog")
                )
            )

            val store = HudStore(project)

            assertFailsWith<IOException> {
                store.save(
                    HudDefinition.create("dialog").copy(
                        title = "Попытка перезаписи"
                    )
                )
            }

            val content = file.readText()

            assertFalse(
                content.contains("Попытка перезаписи")
            )
        }
    }

    @Test
    fun `save refuses external modification`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            val file = File(
                project,
                "hud/dialog.json"
            )

            file.writeText(
                """{"id":"dialog","title":"External change"}"""
            )

            assertFailsWith<IOException> {
                store.save(
                    loaded.copy(
                        title = "Studio change"
                    )
                )
            }

            assertTrue(
                file.readText().contains("External change")
            )
        }
    }

    @Test
    fun `delete removes only selected hud`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("first")
            )

            store.save(
                HudDefinition.create("second")
            )

            val first = store.get("first")
                ?: error("Первый HUD не найден.")

            assertTrue(
                store.delete(first)
            )

            assertFalse(
                File(
                    project,
                    "hud/first.json"
                ).exists()
            )

            assertTrue(
                File(
                    project,
                    "hud/second.json"
                ).isFile
            )

            assertNotNull(
                store.get("second")
            )
        }
    }

    @Test
    fun `delete refuses draft without source file`() {
        withProject { project ->
            val store = HudStore(project)

            val draft = HudDefinition.create("draft")

            assertFalse(
                store.delete(draft)
            )

            assertFalse(
                File(
                    project,
                    "hud/draft.json"
                ).exists()
            )
        }
    }

    @Test
    fun `delete refuses manually modified file`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            val file = File(
                project,
                "hud/dialog.json"
            )

            file.writeText(
                """{"id":"dialog","title":"Manual modification"}"""
            )

            assertFailsWith<IOException> {
                store.delete(loaded)
            }

            assertTrue(file.isFile)
            assertTrue(
                file.readText().contains("Manual modification")
            )
        }
    }

    @Test
    fun `save rejects changed source identifier`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            assertFailsWith<IOException> {
                store.save(
                    loaded.copy(id = "renamed")
                )
            }

            assertTrue(
                File(
                    project,
                    "hud/dialog.json"
                ).isFile
            )

            assertFalse(
                File(
                    project,
                    "hud/renamed.json"
                ).exists()
            )
        }
    }

    @Test
    fun `delete rejects changed source identifier`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            assertFailsWith<IOException> {
                store.delete(
                    loaded.copy(id = "renamed")
                )
            }

            assertTrue(
                File(
                    project,
                    "hud/dialog.json"
                ).isFile
            )
        }
    }

    @Test
    fun `save rejects modified source path`() {
        withProject { project ->
            val store = HudStore(project)

            store.save(
                HudDefinition.create("dialog")
            )

            val loaded = store.get("dialog")
                ?: error("HUD не найден.")

            assertFailsWith<IOException> {
                store.save(
                    loaded.copy(
                        sourceRelativePath = "../outside.json"
                    )
                )
            }

            assertTrue(
                File(
                    project,
                    "hud/dialog.json"
                ).isFile
            )
        }
    }

    @Test
    fun `invalid hud definition cannot be saved`() {
        withProject { project ->
            val store = HudStore(project)

            val invalid = HudDefinition.create("dialog").copy(
                width = -10f
            )

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(
                    project,
                    "hud/dialog.json"
                ).exists()
            )
        }
    }

    @Test
    fun `path traversal hud id is rejected`() {
        withProject { project ->
            val store = HudStore(project)

            assertFailsWith<IllegalArgumentException> {
                store.get("../outside")
            }

            val invalid = HudDefinition.create("../outside")

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(
                    project,
                    "outside.json"
                ).exists()
            )
        }
    }

    @Test
    fun `windows reserved hud ids are rejected`() {
        assertFalse(
            HudDefinition.isValidId("con")
        )

        assertFalse(
            HudDefinition.isValidId("nul")
        )

        assertFalse(
            HudDefinition.isValidId("com1")
        )

        assertTrue(
            HudDefinition.isValidId("dialog")
        )
    }

    @Test
    fun `list rejects id that differs from file name`() {
        withProject { project ->
            val directory = File(
                project,
                "hud"
            )

            directory.mkdirs()

            File(
                directory,
                "other_name.json"
            ).writeText(
                HudJsonCodec.encode(
                    HudDefinition.create("actual_name")
                )
            )

            val store = HudStore(project)

            assertFailsWith<IOException> {
                store.list()
            }
        }
    }

    @Test
    fun `corrupted hud json is rejected`() {
        withProject { project ->
            val directory = File(
                project,
                "hud"
            )

            directory.mkdirs()

            File(
                directory,
                "broken.json"
            ).writeText(
                "{ invalid json"
            )

            val store = HudStore(project)

            assertFailsWith<IOException> {
                store.get("broken")
            }
        }
    }

    @Test
    fun `unknown json fields survive store update`() {
        withProject { project ->
            val directory = File(
                project,
                "hud"
            )

            directory.mkdirs()

            val source = HudJsonCodec.encode(
                HudDefinition.create("future_hud")
            ).replaceFirst(
                "{",
                """{"futureRoot":{"enabled":true},"""
            )

            File(
                directory,
                "future_hud.json"
            ).writeText(source)

            val store = HudStore(project)

            val loaded = store.get("future_hud")
                ?: error("HUD не найден.")

            store.save(
                loaded.copy(
                    title = "Updated"
                )
            )

            val content = File(
                directory,
                "future_hud.json"
            ).readText()

            assertTrue(
                content.contains("\"futureRoot\"")
            )

            assertTrue(
                content.contains("\"enabled\": true")
            )

            assertEquals(
                "Updated",
                store.get("future_hud")?.title
            )
        }
    }
}