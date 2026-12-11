package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HudGroupEditorTest {

    private val elements = setOf(
        "title",
        "body",
        "logo",
        "background"
    )

    @Test
    fun `create group assigns unique id`() {
        val result = HudGroupEditor.create(
            groups = emptyList(),
            name = "Основная панель",
            elementIds = setOf("title", "body")
        )

        assertEquals(1, result.size)
        assertEquals("group_1", result.first().id)
        assertEquals("Основная панель", result.first().name)
        assertEquals(listOf("title", "body"), result.first().elementIds)
    }

    @Test
    fun `create group trims name`() {
        val result = HudGroupEditor.create(
            emptyList(),
            "  Панель  ",
            setOf("title")
        )

        assertEquals("Панель", result.first().name)
    }

    @Test
    fun `create group generates next available id`() {
        val existing = listOf(
            HudGroup("group_1", "Первая", listOf("title"))
        )

        val result = HudGroupEditor.create(
            existing,
            "Вторая",
            setOf("body")
        )

        assertEquals("group_2", result.last().id)
    }

    @Test
    fun `create group rejects empty name`() {
        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.create(
                emptyList(),
                " ",
                setOf("title")
            )
        }
    }

    @Test
    fun `create group rejects empty membership`() {
        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.create(
                emptyList(),
                "Пустая",
                emptySet()
            )
        }
    }

    @Test
    fun `create group rejects duplicate name`() {
        val existing = listOf(
            HudGroup("group_1", "Панель", listOf("title"))
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.create(
                existing,
                "панель",
                setOf("body")
            )
        }
    }

    @Test
    fun `element cannot belong to two groups`() {
        val existing = listOf(
            HudGroup("group_1", "Первая", listOf("title"))
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.create(
                existing,
                "Вторая",
                setOf("title", "body")
            )
        }
    }

    @Test
    fun `create group rejects invalid element id`() {
        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.create(
                emptyList(),
                "Панель",
                setOf("../outside")
            )
        }
    }

    @Test
    fun `rename changes only selected group`() {
        val groups = listOf(
            HudGroup("group_1", "Первая", listOf("title")),
            HudGroup("group_2", "Вторая", listOf("body"))
        )

        val result = HudGroupEditor.rename(
            groups,
            "group_1",
            "Новая первая"
        )

        assertEquals("Новая первая", result[0].name)
        assertEquals("Вторая", result[1].name)
        assertEquals(groups[0].elementIds, result[0].elementIds)
    }

    @Test
    fun `rename rejects duplicate name`() {
        val groups = listOf(
            HudGroup("group_1", "Первая", listOf("title")),
            HudGroup("group_2", "Вторая", listOf("body"))
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.rename(
                groups,
                "group_1",
                "Вторая"
            )
        }
    }

    @Test
    fun `rename rejects missing group`() {
        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.rename(
                emptyList(),
                "missing",
                "Новая"
            )
        }
    }

    @Test
    fun `membership adds element`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title"))
        )

        val result = HudGroupEditor.setMembership(
            groups,
            "group_1",
            "body",
            true
        )

        assertEquals(
            listOf("title", "body"),
            result.first().elementIds
        )
    }

    @Test
    fun `membership removes element`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title", "body"))
        )

        val result = HudGroupEditor.setMembership(
            groups,
            "group_1",
            "title",
            false
        )

        assertEquals(
            listOf("body"),
            result.first().elementIds
        )
    }

    @Test
    fun `membership can leave group empty`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title"))
        )

        val result = HudGroupEditor.setMembership(
            groups,
            "group_1",
            "title",
            false
        )

        assertEquals(1, result.size)
        assertTrue(result.first().elementIds.isEmpty())
    }

    @Test
    fun `membership rejects element assigned to another group`() {
        val groups = listOf(
            HudGroup("group_1", "Первая", listOf("title")),
            HudGroup("group_2", "Вторая", listOf("body"))
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.setMembership(
                groups,
                "group_2",
                "title",
                true
            )
        }
    }

    @Test
    fun `membership rejects unknown group`() {
        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.setMembership(
                emptyList(),
                "missing",
                "title",
                true
            )
        }
    }

    @Test
    fun `remove element updates its group`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title", "body"))
        )

        val result = HudGroupEditor.removeElement(
            groups,
            "title"
        )

        assertEquals(
            listOf("body"),
            result.first().elementIds
        )
    }

    @Test
    fun `replace element id preserves group membership`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title", "body"))
        )

        val result = HudGroupEditor.replaceElementId(
            groups,
            "title",
            "header"
        )

        assertEquals(
            listOf("header", "body"),
            result.first().elementIds
        )
    }

    @Test
    fun `replace element id rejects duplicate membership`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title", "body"))
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupEditor.replaceElementId(
                groups,
                "title",
                "body"
            )
        }
    }

    @Test
    fun `delete removes group but not elements`() {
        val groups = listOf(
            HudGroup("group_1", "Панель", listOf("title", "body"))
        )

        val result = HudGroupEditor.delete(
            groups,
            "group_1"
        )

        assertTrue(result.isEmpty())
        assertEquals(elements.size, elements.count())
    }

    @Test
    fun `validation rejects duplicate membership`() {
        val groups = listOf(
            HudGroup("group_1", "Первая", listOf("title")),
            HudGroup("group_2", "Вторая", listOf("title"))
        )

        assertTrue(
            HudGroupEditor.validationIssues(groups).any {
                it.contains("более чем в одну группу")
            }
        )
    }
}