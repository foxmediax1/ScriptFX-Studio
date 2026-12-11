package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HudElementLayoutEditorTest {

    private fun element(
        id: String,
        x: Float = 0f,
        y: Float = 0f,
        w: Float = 100f,
        h: Float = 40f
    ) = HudElement(
        id = id,
        type = HudElementType.RECT,
        x = x,
        y = y,
        w = w,
        h = h
    )

    @Test
    fun `snap rounds coordinates to nearest grid`() {
        val source = element(
            id = "panel",
            x = 13f,
            y = 22f
        )

        val result = HudElementLayoutEditor.snapPosition(
            source,
            8
        )

        assertEquals(16f, result.x)
        assertEquals(24f, result.y)
    }

    @Test
    fun `snap supports negative coordinates`() {
        val source = element(
            id = "panel",
            x = -13f,
            y = -22f
        )

        val result = HudElementLayoutEditor.snapPosition(
            source,
            8
        )

        assertEquals(-16f, result.x)
        assertEquals(-24f, result.y)
    }

    @Test
    fun `snap preserves element dimensions and properties`() {
        val source = HudElement(
            id = "label",
            type = HudElementType.TEXT,
            x = 13f,
            y = 22f,
            w = 180f,
            h = 30f,
            text = "Hello",
            color = 0xFFEEDDCC.toInt(),
            fontSize = 16f
        )

        val result = HudElementLayoutEditor.snapPosition(
            source,
            8
        )

        assertEquals(source.w, result.w)
        assertEquals(source.h, result.h)
        assertEquals(source.text, result.text)
        assertEquals(source.color, result.color)
        assertEquals(source.fontSize, result.fontSize)
    }

    @Test
    fun `snap rejects invalid grid size`() {
        val source = element("panel")

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.snapPosition(
                source,
                0
            )
        }

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.snapPosition(
                source,
                257
            )
        }
    }

    @Test
    fun `align left uses reference left edge`() {
        val source = element(
            "source",
            x = 200f,
            y = 50f,
            w = 40f
        )

        val reference = element(
            "reference",
            x = 20f,
            y = 30f,
            w = 100f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.LEFT
        )

        assertEquals(20f, result.x)
        assertEquals(50f, result.y)
    }

    @Test
    fun `align horizontal center uses reference center`() {
        val source = element(
            "source",
            x = 200f,
            w = 40f
        )

        val reference = element(
            "reference",
            x = 20f,
            w = 100f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.CENTER_X
        )

        assertEquals(50f, result.x)
    }

    @Test
    fun `align right uses reference right edge`() {
        val source = element(
            "source",
            x = 200f,
            w = 40f
        )

        val reference = element(
            "reference",
            x = 20f,
            w = 100f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.RIGHT
        )

        assertEquals(80f, result.x)
    }

    @Test
    fun `align top uses reference top edge`() {
        val source = element(
            "source",
            y = 200f
        )

        val reference = element(
            "reference",
            y = 35f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.TOP
        )

        assertEquals(35f, result.y)
    }

    @Test
    fun `align vertical center uses reference center`() {
        val source = element(
            "source",
            y = 200f,
            h = 20f
        )

        val reference = element(
            "reference",
            y = 30f,
            h = 60f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.CENTER_Y
        )

        assertEquals(50f, result.y)
    }

    @Test
    fun `align bottom uses reference bottom edge`() {
        val source = element(
            "source",
            y = 200f,
            h = 20f
        )

        val reference = element(
            "reference",
            y = 30f,
            h = 60f
        )

        val result = HudElementLayoutEditor.align(
            source,
            reference,
            HudElementAlignment.BOTTOM
        )

        assertEquals(70f, result.y)
    }

    @Test
    fun `align rejects same element as reference`() {
        val source = element("same")

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.align(
                source,
                source,
                HudElementAlignment.LEFT
            )
        }
    }

    @Test
    fun `duplicate creates independent element with offset`() {
        val original = HudElement(
            id = "logo",
            type = HudElementType.IMAGE,
            x = 20f,
            y = 40f,
            w = 64f,
            h = 64f,
            imagePath = "textures/logo.png"
        )

        val definition = HudDefinition.create("test").copy(
            elements = listOf(original)
        )

        val result = HudElementLayoutEditor.duplicate(
            definition,
            "logo"
        )

        assertEquals(2, result.definition.elements.size)
        assertEquals(36f, result.duplicatedElement.x)
        assertEquals(56f, result.duplicatedElement.y)
        assertEquals("textures/logo.png", result.duplicatedElement.imagePath)

        assertNotEquals(
            original.id,
            result.duplicatedElement.id
        )

        assertEquals(
            original,
            result.definition.elements.first()
        )
    }

    @Test
    fun `duplicate generates another unique id when copy already exists`() {
        val definition = HudDefinition.create("test").copy(
            elements = listOf(
                element("button"),
                element("button_copy")
            )
        )

        val result = HudElementLayoutEditor.duplicate(
            definition,
            "button"
        )

        assertEquals(
            "button_copy_2",
            result.duplicatedElement.id
        )
    }

    @Test
    fun `duplicate rejects unknown element`() {
        val definition = HudDefinition.create("test")

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.duplicate(
                definition,
                "missing"
            )
        }
    }

    @Test
    fun `duplicate rejects maximum element count`() {
        val elements = (1..HudDefinition.MAX_ELEMENTS).map {
            element("element_$it")
        }

        val definition = HudDefinition.create("test").copy(
            elements = elements
        )

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.duplicate(
                definition,
                "element_1"
            )
        }
    }

    @Test
    fun `duplicate rejects negative offset`() {
        val definition = HudDefinition.create("test")

        assertFailsWith<IllegalArgumentException> {
            HudElementLayoutEditor.duplicate(
                definition,
                "title",
                -1f
            )
        }
    }

    @Test
    fun `duplicate preserves original element`() {
        val original = element(
            id = "panel",
            x = 100f,
            y = 200f
        )

        val definition = HudDefinition.create("test").copy(
            elements = listOf(original)
        )

        val result = HudElementLayoutEditor.duplicate(
            definition,
            "panel"
        )

        assertEquals(
            original,
            definition.elements.first()
        )

        assertTrue(
            result.definition.elements.contains(original)
        )
    }
}