
package net.foxmediax.app.triggers

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TriggerStoreTest {

    private fun withProject(
        action: (File) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "scriptfx-trigger-store-test"
        ).toFile()

        try {
            action(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun sampleTrigger(
        id: String = "forest_enter",
        kind: TriggerKind = TriggerKind.ZONE
    ): TriggerDefinition =
        TriggerDefinition(
            id = id,
            title = "Вход в лес",
            kind = kind,
            x = 100.0,
            y = 64.0,
            z = 200.0,
            dimension = "overworld",
            radius = 8.0,
            actionScript = "startscript forest_intro",
            once = true,
            active = true,
            itemId = if (kind == TriggerKind.INTERACT) {
                "minecraft:compass"
            } else {
                null
            },
            onExit = false
        )

    @Test
    fun `save writes runtime compatible trigger json`() {
        withProject { project ->
            val store = TriggerStore(project)
            val definition = sampleTrigger()

            val savedFile = store.save(definition)

            assertEquals(
                File(
                    project,
                    "triggers/forest_enter.json"
                ).canonicalFile,
                savedFile.canonicalFile
            )

            assertTrue(savedFile.isFile)

            val content = savedFile.readText()

            assertTrue(content.contains("\"id\""))
            assertTrue(content.contains("\"title\""))
            assertTrue(content.contains("\"kind\": \"ZONE\""))
            assertTrue(content.contains("\"x\""))
            assertTrue(content.contains("\"y\""))
            assertTrue(content.contains("\"z\""))
            assertTrue(content.contains("\"dimension\""))
            assertTrue(content.contains("\"radius\""))
            assertTrue(content.contains("\"actionScript\""))
            assertTrue(content.contains("\"once\""))
            assertTrue(content.contains("\"active\""))
            assertTrue(content.contains("\"onExit\""))

            // Проект определяется runtime по каталогу,
            // а не по полю внутри JSON.
            assertFalse(
                content.contains("\"project\"")
            )

            // Для ZONE поле предмета не требуется.
            assertFalse(
                content.contains("\"itemId\"")
            )

            assertEquals(
                definition,
                store.get("forest_enter")
            )
        }
    }

    @Test
    fun `interact trigger saves item id`() {
        withProject { project ->
            val store = TriggerStore(project)
            val definition = sampleTrigger(
                id = "compass_click",
                kind = TriggerKind.INTERACT
            )

            val file = store.save(definition)
            val content = file.readText()

            assertTrue(
                content.contains("\"kind\": \"INTERACT\"")
            )

            assertTrue(
                content.contains("\"itemId\": \"minecraft:compass\"")
            )

            assertEquals(
                definition,
                store.get("compass_click")
            )
        }
    }

    @Test
    fun `list returns definitions sorted by id`() {
        withProject { project ->
            val store = TriggerStore(project)

            store.save(
                sampleTrigger("z_final")
            )

            store.save(
                sampleTrigger("a_first")
            )

            store.save(
                sampleTrigger("m_middle")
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
    fun `list returns empty when trigger directory does not exist`() {
        withProject { project ->
            val store = TriggerStore(project)

            assertTrue(store.list().isEmpty())

            assertFalse(
                File(project, "triggers").exists()
            )
        }
    }

    @Test
    fun `get returns null for missing definition`() {
        withProject { project ->
            val store = TriggerStore(project)

            assertEquals(
                null,
                store.get("missing_trigger")
            )
        }
    }

    @Test
    fun `delete removes only requested trigger`() {
        withProject { project ->
            val store = TriggerStore(project)

            store.save(
                sampleTrigger("first")
            )

            store.save(
                sampleTrigger("second")
            )

            assertTrue(
                store.delete("first")
            )

            assertEquals(
                null,
                store.get("first")
            )

            assertEquals(
                "second",
                store.get("second")?.id
            )

            assertFalse(
                store.delete("first")
            )
        }
    }

    @Test
    fun `save rejects invalid active trigger`() {
        withProject { project ->
            val store = TriggerStore(project)

            val invalid = sampleTrigger().copy(
                actionScript = ""
            )

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(
                    project,
                    "triggers/forest_enter.json"
                ).exists()
            )
        }
    }

    @Test
    fun `inactive trigger may be saved without action`() {
        withProject { project ->
            val store = TriggerStore(project)

            val definition = TriggerDefinition.create(
                id = "new_trigger",
                title = "Новый триггер"
            )

            val file = store.save(definition)

            assertTrue(file.isFile)
            assertFalse(definition.active)
            assertEquals(
                definition,
                store.get("new_trigger")
            )
        }
    }

    @Test
    fun `get rejects path traversal`() {
        withProject { project ->
            val store = TriggerStore(project)

            assertFailsWith<IllegalArgumentException> {
                store.get("../outside")
            }
        }
    }

    @Test
    fun `save rejects invalid trigger id`() {
        withProject { project ->
            val store = TriggerStore(project)

            val invalid = sampleTrigger("../outside")

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(project, "outside.json").exists()
            )
        }
    }

    @Test
    fun `windows reserved trigger ids are rejected`() {
        assertFalse(
            TriggerDefinition.isValidId("con")
        )

        assertFalse(
            TriggerDefinition.isValidId("nul")
        )

        assertFalse(
            TriggerDefinition.isValidId("com1")
        )

        assertTrue(
            TriggerDefinition.isValidId("forest_enter")
        )
    }

    @Test
    fun `zone validation rejects unsupported dimension`() {
        val definition = sampleTrigger().apply {
            dimension = "the_moon"
        }

        assertTrue(
            definition.validationIssues().any {
                it.contains("Неизвестный мир")
            }
        )
    }

    @Test
    fun `zone validation rejects invalid radius`() {
        val definition = sampleTrigger().apply {
            radius = 0.0
        }

        assertTrue(
            definition.validationIssues().any {
                it.contains("Радиус зоны")
            }
        )
    }

    @Test
    fun `zone validation rejects non finite coordinates`() {
        val definition = sampleTrigger().apply {
            x = Double.NaN
            z = Double.POSITIVE_INFINITY
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("координата X")
            }
        )

        assertTrue(
            issues.any {
                it.contains("координата Z")
            }
        )
    }

    @Test
    fun `interact validation requires item id`() {
        val definition = sampleTrigger(
            kind = TriggerKind.INTERACT
        ).apply {
            itemId = null
        }

        assertTrue(
            definition.validationIssues().any {
                it.contains("ID предмета")
            }
        )
    }

    @Test
    fun `interact validation rejects invalid item id`() {
        val definition = sampleTrigger(
            kind = TriggerKind.INTERACT
        ).apply {
            itemId = "../diamond"
        }

        assertTrue(
            definition.validationIssues().any {
                it.contains("Некорректный ID предмета")
            }
        )
    }

    @Test
    fun `item id may omit minecraft namespace`() {
        assertTrue(
            TriggerDefinition.isValidItemId("stick")
        )

        assertTrue(
            TriggerDefinition.isValidItemId("minecraft:stick")
        )

        assertFalse(
            TriggerDefinition.isValidItemId("../stick")
        )
    }

    @Test
    fun `timer remains readable but exposes runtime warning`() {
        val definition = sampleTrigger(
            id = "delayed_event",
            kind = TriggerKind.TIMER
        )

        assertTrue(
            definition.validationIssues().isEmpty()
        )

        assertTrue(
            definition.compatibilityWarnings().any {
                it.contains("TIMER")
            }
        )
    }

    @Test
    fun `unknown future json fields are ignored`() {
        withProject { project ->
            val directory = File(
                project,
                "triggers"
            )

            directory.mkdirs()

            File(
                directory,
                "future_trigger.json"
            ).writeText(
                """
                {
                  "id": "future_trigger",
                  "title": "Будущий триггер",
                  "kind": "WORLD_START",
                  "actionScript": "startscript main",
                  "once": true,
                  "active": true,
                  "futureSetting": {
                    "enabled": true
                  }
                }
                """.trimIndent()
            )

            val store = TriggerStore(project)
            val definition = store.get("future_trigger")

            assertEquals(
                "future_trigger",
                definition?.id
            )

            assertEquals(
                TriggerKind.WORLD_START,
                definition?.kind
            )
        }
    }

    @Test
    fun `list rejects id that differs from file name`() {
        withProject { project ->
            val directory = File(
                project,
                "triggers"
            )

            directory.mkdirs()

            File(
                directory,
                "other_name.json"
            ).writeText(
                """
                {
                  "id": "actual_name",
                  "title": "Несовпадающий ID",
                  "kind": "WORLD_START",
                  "actionScript": "startscript main",
                  "active": true
                }
                """.trimIndent()
            )

            val store = TriggerStore(project)

            assertFailsWith<java.io.IOException> {
                store.list()
            }
        }
    }
}
