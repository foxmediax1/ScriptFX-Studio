
package net.foxmediax.app.quest

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuestStoreTest {

    private fun withProject(
        action: (File) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "scriptfx-quest-store-test"
        ).toFile()

        try {
            action(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun sampleQuest(
        id: String = "forest_intro"
    ): QuestDefinition =
        QuestDefinition(
            id = id,
            title = "Начало пути",
            description = "Первое задание в лесу.",
            objectives = mutableListOf(
                QuestObjective(
                    id = "talk_to_guide",
                    text = "Поговорить с проводником",
                    target = 1,
                    x = 40f,
                    y = 80f
                ),
                QuestObjective(
                    id = "collect_wood",
                    text = "Собрать древесину",
                    target = 5,
                    x = 320f,
                    y = 80f
                ),
                QuestObjective(
                    id = "return_to_guide",
                    text = "Вернуться к проводнику",
                    target = 1,
                    x = 600f,
                    y = 80f
                )
            ),
            edges = mutableListOf(
                QuestEdge(
                    from = "talk_to_guide",
                    to = "collect_wood"
                ),
                QuestEdge(
                    from = "collect_wood",
                    to = "return_to_guide"
                )
            )
        )

    @Test
    fun `save writes runtime compatible fxquest file`() {
        withProject { project ->
            val store = QuestStore(project)
            val definition = sampleQuest()

            val savedFile = store.save(definition)

            assertEquals(
                File(
                    project,
                    "quests/forest_intro.fxquest"
                ).canonicalFile,
                savedFile.canonicalFile
            )

            assertTrue(savedFile.isFile)

            val content = savedFile.readText()

            assertTrue(content.contains("\"id\""))
            assertTrue(content.contains("\"title\""))
            assertTrue(content.contains("\"description\""))
            assertTrue(content.contains("\"objectives\""))
            assertTrue(content.contains("\"edges\""))
            assertTrue(content.contains("\"target\""))
            assertTrue(content.contains("\"from\""))
            assertTrue(content.contains("\"to\""))
            assertTrue(content.contains("\"x\""))
            assertTrue(content.contains("\"y\""))

            assertEquals(
                definition,
                store.get("forest_intro")
            )
        }
    }

    @Test
    fun `list returns definitions sorted by id`() {
        withProject { project ->
            val store = QuestStore(project)

            store.save(
                sampleQuest("z_final")
            )

            store.save(
                sampleQuest("a_first")
            )

            store.save(
                sampleQuest("m_middle")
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
    fun `list returns empty when quest directory does not exist`() {
        withProject { project ->
            val store = QuestStore(project)

            assertTrue(store.list().isEmpty())

            assertFalse(
                File(project, "quests").exists()
            )
        }
    }

    @Test
    fun `get returns null for missing definition`() {
        withProject { project ->
            val store = QuestStore(project)

            assertEquals(
                null,
                store.get("missing_quest")
            )
        }
    }

    @Test
    fun `delete removes only requested quest`() {
        withProject { project ->
            val store = QuestStore(project)

            store.save(
                sampleQuest("first")
            )

            store.save(
                sampleQuest("second")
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
    fun `save rejects invalid definition`() {
        withProject { project ->
            val store = QuestStore(project)

            val invalid = sampleQuest().copy(
                title = ""
            )

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(
                    project,
                    "quests/forest_intro.fxquest"
                ).exists()
            )
        }
    }

    @Test
    fun `get rejects path traversal`() {
        withProject { project ->
            val store = QuestStore(project)

            assertFailsWith<IllegalArgumentException> {
                store.get("../outside")
            }
        }
    }

    @Test
    fun `save rejects invalid quest id`() {
        withProject { project ->
            val store = QuestStore(project)

            val invalid = sampleQuest("../outside")

            assertFailsWith<IllegalArgumentException> {
                store.save(invalid)
            }

            assertFalse(
                File(project, "outside.fxquest").exists()
            )
        }
    }

    @Test
    fun `validation rejects duplicate objective ids`() {
        val definition = sampleQuest().apply {
            objectives += QuestObjective(
                id = "talk_to_guide",
                text = "Повторная цель",
                target = 1,
                x = 100f,
                y = 200f
            )
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("уже используется")
            }
        )
    }

    @Test
    fun `validation rejects edges with missing objectives`() {
        val definition = sampleQuest().apply {
            edges += QuestEdge(
                from = "talk_to_guide",
                to = "missing_objective"
            )
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("не существует")
            }
        )
    }

    @Test
    fun `validation rejects duplicate edges`() {
        val definition = sampleQuest().apply {
            edges += QuestEdge(
                from = "talk_to_guide",
                to = "collect_wood"
            )
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("уже существует")
            }
        )
    }

    @Test
    fun `validation rejects self dependency`() {
        val definition = sampleQuest().apply {
            edges += QuestEdge(
                from = "collect_wood",
                to = "collect_wood"
            )
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("сама на себя")
            }
        )
    }

    @Test
    fun `validation rejects cyclic graph`() {
        val definition = sampleQuest().apply {
            edges = mutableListOf(
                QuestEdge(
                    from = "talk_to_guide",
                    to = "collect_wood"
                ),
                QuestEdge(
                    from = "collect_wood",
                    to = "return_to_guide"
                ),
                QuestEdge(
                    from = "return_to_guide",
                    to = "talk_to_guide"
                )
            )
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("цикл")
            }
        )
    }

    @Test
    fun `validation accepts graph with multiple prerequisites`() {
        val definition = QuestDefinition(
            id = "two_paths",
            title = "Два пути",
            objectives = mutableListOf(
                QuestObjective(
                    id = "start",
                    text = "Начало",
                    target = 1
                ),
                QuestObjective(
                    id = "left",
                    text = "Левая ветка",
                    target = 1
                ),
                QuestObjective(
                    id = "right",
                    text = "Правая ветка",
                    target = 1
                ),
                QuestObjective(
                    id = "finish",
                    text = "Финал",
                    target = 1
                )
            ),
            edges = mutableListOf(
                QuestEdge("start", "left"),
                QuestEdge("start", "right"),
                QuestEdge("left", "finish"),
                QuestEdge("right", "finish")
            )
        )

        assertTrue(
            definition.validationIssues().isEmpty()
        )
    }

    @Test
    fun `validation rejects invalid target and coordinates`() {
        val definition = sampleQuest().apply {
            objectives[0].target = 0
            objectives[1].x = Float.NaN
            objectives[2].y = Float.POSITIVE_INFINITY
        }

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("количество")
            }
        )

        assertTrue(
            issues.any {
                it.contains("координата X")
            }
        )

        assertTrue(
            issues.any {
                it.contains("координата Y")
            }
        )
    }

    @Test
    fun `windows reserved quest ids are rejected`() {
        assertFalse(
            QuestDefinition.isValidId("con")
        )

        assertFalse(
            QuestDefinition.isValidId("nul")
        )

        assertFalse(
            QuestDefinition.isValidId("com1")
        )

        assertTrue(
            QuestDefinition.isValidId("forest_intro")
        )
    }
}
