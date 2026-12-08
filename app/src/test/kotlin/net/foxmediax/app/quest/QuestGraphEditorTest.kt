
package net.foxmediax.app.quest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuestGraphEditorTest {

    private fun definition(): QuestDefinition =
        QuestDefinition(
            id = "test_quest",
            title = "Тестовый квест",
            objectives = mutableListOf(
                QuestObjective(
                    id = "start",
                    text = "Начало",
                    target = 1,
                    x = 40f,
                    y = 40f
                ),
                QuestObjective(
                    id = "middle",
                    text = "Середина",
                    target = 3,
                    x = 300f,
                    y = 40f
                ),
                QuestObjective(
                    id = "finish",
                    text = "Финал",
                    target = 1,
                    x = 600f,
                    y = 40f
                )
            ),
            edges = mutableListOf(
                QuestEdge("start", "middle")
            )
        )

    @Test
    fun `add objective creates independent graph copy`() {
        val original = definition()

        val updated = QuestGraphEditor.addObjective(
            original,
            QuestObjective(
                id = "bonus",
                text = "Дополнительная цель",
                target = 2,
                x = 200f,
                y = 240f
            )
        )

        assertNotNull(updated)
        assertEquals(4, updated.objectives.size)
        assertEquals(3, original.objectives.size)
        assertEquals("bonus", updated.objectives.last().id)
    }

    @Test
    fun `add objective rejects duplicate id`() {
        val updated = QuestGraphEditor.addObjective(
            definition(),
            QuestObjective(
                id = "start",
                text = "Другая цель"
            )
        )

        assertNull(updated)
    }

    @Test
    fun `add objective rejects invalid id`() {
        val updated = QuestGraphEditor.addObjective(
            definition(),
            QuestObjective(
                id = "../outside",
                text = "Небезопасная цель"
            )
        )

        assertNull(updated)
    }

    @Test
    fun `move objective changes only requested coordinates`() {
        val original = definition()

        val updated = QuestGraphEditor.moveObjective(
            original,
            objectiveId = "middle",
            x = 420f,
            y = 260f
        )

        assertNotNull(updated)

        val moved = updated.objectives.first {
            it.id == "middle"
        }

        assertEquals(420f, moved.x)
        assertEquals(260f, moved.y)

        val start = updated.objectives.first {
            it.id == "start"
        }

        assertEquals(40f, start.x)
        assertEquals(40f, start.y)

        assertEquals(300f, original.objectives[1].x)
    }

    @Test
    fun `move objective rejects non finite coordinates`() {
        assertNull(
            QuestGraphEditor.moveObjective(
                definition(),
                "middle",
                Float.NaN,
                100f
            )
        )

        assertNull(
            QuestGraphEditor.moveObjective(
                definition(),
                "middle",
                100f,
                Float.POSITIVE_INFINITY
            )
        )
    }

    @Test
    fun `move objective rejects unknown id`() {
        assertNull(
            QuestGraphEditor.moveObjective(
                definition(),
                "missing",
                100f,
                100f
            )
        )
    }

    @Test
    fun `replace objective preserves id and connections`() {
        val original = definition()

        val updated = QuestGraphEditor.replaceObjective(
            original,
            "middle",
            original.objectives[1].copy(
                text = "Собрать три предмета",
                target = 3
            )
        )

        assertNotNull(updated)
        assertEquals(
            "Собрать три предмета",
            updated.objectives[1].text
        )
        assertEquals(original.edges, updated.edges)
    }

    @Test
    fun `replace objective cannot change id`() {
        assertNull(
            QuestGraphEditor.replaceObjective(
                definition(),
                "middle",
                QuestObjective(
                    id = "another",
                    text = "Новое имя"
                )
            )
        )
    }

    @Test
    fun `remove objective also removes connected edges`() {
        val original = definition()

        val withTwoEdges = QuestGraphEditor.connect(
            original,
            "middle",
            "finish"
        )

        assertNotNull(withTwoEdges)

        val updated = QuestGraphEditor.removeObjective(
            withTwoEdges,
            "middle"
        )

        assertNotNull(updated)
        assertEquals(2, updated.objectives.size)
        assertTrue(
            updated.edges.none {
                it.from == "middle" || it.to == "middle"
            }
        )
    }

    @Test
    fun `last objective cannot be removed`() {
        val single = QuestDefinition(
            id = "single",
            title = "Один узел",
            objectives = mutableListOf(
                QuestObjective(
                    id = "start",
                    text = "Начало"
                )
            )
        )

        assertNull(
            QuestGraphEditor.removeObjective(
                single,
                "start"
            )
        )
    }

    @Test
    fun `connect creates directed dependency`() {
        val original = definition()

        val updated = QuestGraphEditor.connect(
            original,
            "middle",
            "finish"
        )

        assertNotNull(updated)
        assertTrue(
            updated.edges.contains(
                QuestEdge("middle", "finish")
            )
        )
        assertEquals(1, original.edges.size)
    }

    @Test
    fun `connect rejects duplicate edge`() {
        assertNull(
            QuestGraphEditor.connect(
                definition(),
                "start",
                "middle"
            )
        )
    }

    @Test
    fun `connect rejects self dependency`() {
        assertNull(
            QuestGraphEditor.connect(
                definition(),
                "middle",
                "middle"
            )
        )
    }

    @Test
    fun `connect rejects unknown objective`() {
        assertNull(
            QuestGraphEditor.connect(
                definition(),
                "start",
                "missing"
            )
        )
    }

    @Test
    fun `connect rejects cyclic dependency`() {
        val original = definition()

        val withSecondEdge = QuestGraphEditor.connect(
            original,
            "middle",
            "finish"
        )

        assertNotNull(withSecondEdge)

        val cyclic = QuestGraphEditor.connect(
            withSecondEdge,
            "finish",
            "start"
        )

        assertNull(cyclic)
        assertFalse(
            original.edges.any {
                it.from == "finish" && it.to == "start"
            }
        )
    }

    @Test
    fun `disconnect removes selected edge only`() {
        val original = definition()

        val withTwoEdges = QuestGraphEditor.connect(
            original,
            "middle",
            "finish"
        )

        assertNotNull(withTwoEdges)

        val updated = QuestGraphEditor.disconnect(
            withTwoEdges,
            "start",
            "middle"
        )

        assertNotNull(updated)
        assertEquals(
            listOf(QuestEdge("middle", "finish")),
            updated.edges
        )
    }

    @Test
    fun `disconnect rejects missing edge`() {
        assertNull(
            QuestGraphEditor.disconnect(
                definition(),
                "finish",
                "start"
            )
        )
    }
}
