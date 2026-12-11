package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class HudGroupTransformEditorTest {

    private fun element(
        id: String,
        x: Float,
        y: Float,
        width: Float = 20f,
        height: Float = 10f,
        type: HudElementType = HudElementType.RECT,
        fontSize: Float = 12f
    ) = HudElement(
        id = id,
        type = type,
        x = x,
        y = y,
        w = width,
        h = height,
        text = if (type == HudElementType.TEXT) "Text" else "",
        fontSize = fontSize
    )

    private fun definition(
        vararg elements: HudElement
    ) = HudDefinition.create("test").copy(
        elements = elements.toList()
    )

    private fun group(
        id: String = "group_1",
        vararg elementIds: String
    ) = HudGroup(
        id = id,
        name = id,
        elementIds = elementIds.toList()
    )

    @Test
    fun `move translates all group members by the same delta`() {
        val first = element("first", 10f, 20f)
        val second = element(
            "second",
            40f,
            50f,
            type = HudElementType.TEXT
        )
        val outside = element("outside", 100f, 120f)

        val source = definition(first, second, outside)

        val result = HudGroupTransformEditor.move(
            definition = source,
            group = group("group_1", "first", "second"),
            deltaX = 5f,
            deltaY = -10f
        )

        assertEquals(first.copy(x = 15f, y = 10f), result.elements[0])
        assertEquals(second.copy(x = 45f, y = 40f), result.elements[1])
        assertEquals(outside, result.elements[2])
    }

    @Test
    fun `move preserves sizes and element properties`() {
        val image = element(
            id = "image",
            x = 20f,
            y = 30f,
            width = 64f,
            height = 48f,
            type = HudElementType.IMAGE
        ).copy(
            imagePath = "textures/logo.png",
            visible = false
        )

        val source = definition(image)

        val result = HudGroupTransformEditor.move(
            definition = source,
            group = group("group_1", "image"),
            deltaX = 12f,
            deltaY = 8f
        )

        assertEquals(
            image.copy(x = 32f, y = 38f),
            result.elements.single()
        )
    }

    @Test
    fun `move rejects coordinates outside allowed range`() {
        val source = definition(
            element(
                id = "edge",
                x = HudDefinition.MAX_POSITION - 5f,
                y = 20f
            )
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.move(
                definition = source,
                group = group("group_1", "edge"),
                deltaX = 10f,
                deltaY = 0f
            )
        }
    }

    @Test
    fun `move rejects non finite delta`() {
        val source = definition(element("first", 10f, 10f))

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.move(
                definition = source,
                group = group("group_1", "first"),
                deltaX = Float.NaN,
                deltaY = 0f
            )
        }
    }

    @Test
    fun `move rejects missing group member`() {
        val source = definition(element("first", 10f, 10f))

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.move(
                definition = source,
                group = group("group_1", "first", "missing"),
                deltaX = 5f,
                deltaY = 5f
            )
        }
    }

    @Test
    fun `move rejects empty group`() {
        val source = definition(element("first", 10f, 10f))

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.move(
                definition = source,
                group = group("group_1"),
                deltaX = 5f,
                deltaY = 5f
            )
        }
    }

    @Test
    fun `bounds returns combined group rectangle`() {
        val source = definition(
            element("first", 10f, 20f, 20f, 10f),
            element("second", 50f, 60f, 30f, 40f)
        )

        val result = HudGroupTransformEditor.bounds(
            definition = source,
            group = group("group_1", "first", "second")
        )

        assertEquals(
            HudGroupBounds(
                left = 10f,
                top = 20f,
                right = 80f,
                bottom = 100f
            ),
            result
        )
    }

    @Test
    fun `bounds returns null for empty group`() {
        val source = definition(element("first", 10f, 10f))

        val result = HudGroupTransformEditor.bounds(
            definition = source,
            group = group("group_1")
        )

        assertNull(result)
    }

    @Test
    fun `align to element aligns left edges`() {
        val member = element("member", 10f, 20f)
        val reference = element(
            "reference",
            100f,
            200f,
            50f,
            40f
        )

        val source = definition(member, reference)

        val result = HudGroupTransformEditor.alignToElement(
            definition = source,
            group = group("group_1", "member"),
            referenceElementId = "reference",
            alignment = HudElementAlignment.LEFT
        )

        assertEquals(100f, result.elements[0].x)
        assertEquals(20f, result.elements[0].y)
        assertEquals(20f, result.elements[0].w)
        assertEquals(10f, result.elements[0].h)
    }

    @Test
    fun `align to element aligns group center`() {
        val first = element("first", 10f, 20f, 20f, 10f)
        val second = element("second", 40f, 20f, 20f, 10f)
        val reference = element("reference", 100f, 100f, 100f, 60f)

        val source = definition(first, second, reference)

        val result = HudGroupTransformEditor.alignToElement(
            definition = source,
            group = group("group_1", "first", "second"),
            referenceElementId = "reference",
            alignment = HudElementAlignment.CENTER_X
        )

        val newBounds = HudGroupTransformEditor.bounds(
            definition = result,
            group = group("group_1", "first", "second")
        )!!

        assertEquals(150f, newBounds.centerX)
    }

    @Test
    fun `align to element aligns right edge`() {
        val member = element("member", 10f, 20f, 20f, 10f)
        val reference = element("reference", 100f, 30f, 50f, 40f)

        val source = definition(member, reference)

        val result = HudGroupTransformEditor.alignToElement(
            definition = source,
            group = group("group_1", "member"),
            referenceElementId = "reference",
            alignment = HudElementAlignment.RIGHT
        )

        assertEquals(
            reference.x + reference.w,
            result.elements[0].x + result.elements[0].w
        )
    }

    @Test
    fun `align to element aligns bottom edge`() {
        val member = element("member", 10f, 20f, 20f, 10f)
        val reference = element("reference", 100f, 100f, 50f, 40f)

        val source = definition(member, reference)

        val result = HudGroupTransformEditor.alignToElement(
            definition = source,
            group = group("group_1", "member"),
            referenceElementId = "reference",
            alignment = HudElementAlignment.BOTTOM
        )

        assertEquals(
            reference.y + reference.h,
            result.elements[0].y + result.elements[0].h
        )
    }

    @Test
    fun `align rejects reference inside selected group`() {
        val source = definition(
            element("first", 10f, 10f),
            element("second", 40f, 40f)
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.alignToElement(
                definition = source,
                group = group("group_1", "first", "second"),
                referenceElementId = "second",
                alignment = HudElementAlignment.LEFT
            )
        }
    }

    @Test
    fun `align rejects unknown reference element`() {
        val source = definition(element("first", 10f, 10f))

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.alignToElement(
                definition = source,
                group = group("group_1", "first"),
                referenceElementId = "missing",
                alignment = HudElementAlignment.LEFT
            )
        }
    }

    @Test
    fun `align to another group matches group centers`() {
        val source = definition(
            element("first", 0f, 0f, 10f, 10f),
            element("second", 20f, 0f, 10f, 10f),
            element("reference_a", 100f, 50f, 20f, 20f),
            element("reference_b", 130f, 50f, 10f, 20f)
        )

        val result = HudGroupTransformEditor.alignToGroup(
            definition = source,
            group = group("group_1", "first", "second"),
            referenceGroup = group("group_2", "reference_a", "reference_b"),
            alignment = HudElementAlignment.CENTER_X
        )

        val selectedBounds = HudGroupTransformEditor.bounds(
            result,
            group("group_1", "first", "second")
        )!!

        val referenceBounds = HudGroupTransformEditor.bounds(
            result,
            group("group_2", "reference_a", "reference_b")
        )!!

        assertEquals(referenceBounds.centerX, selectedBounds.centerX)
    }

    @Test
    fun `align rejects same group`() {
        val source = definition(element("first", 10f, 10f))
        val selected = group("group_1", "first")

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.alignToGroup(
                definition = source,
                group = selected,
                referenceGroup = selected,
                alignment = HudElementAlignment.LEFT
            )
        }
    }

    @Test
    fun `align rejects groups with common members`() {
        val source = definition(
            element("first", 10f, 10f),
            element("second", 20f, 20f)
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.alignToGroup(
                definition = source,
                group = group("group_1", "first"),
                referenceGroup = group("group_2", "first", "second"),
                alignment = HudElementAlignment.LEFT
            )
        }
    }

    @Test
    fun `scale preserves group center and proportions`() {
        val first = element("first", 10f, 20f, 20f, 10f)

        val second = element(
            "second",
            40f,
            20f,
            20f,
            10f,
            type = HudElementType.TEXT,
            fontSize = 10f
        )

        val source = definition(first, second)

        val selectedGroup = group("group_1", "first", "second")

        val result = HudGroupTransformEditor.scale(
            definition = source,
            group = selectedGroup,
            factor = 2f
        )

        assertEquals(
            first.copy(
                x = -15f,
                y = 15f,
                w = 40f,
                h = 20f
            ),
            result.elements[0]
        )

        assertEquals(
            second.copy(
                x = 45f,
                y = 15f,
                w = 40f,
                h = 20f,
                fontSize = 20f
            ),
            result.elements[1]
        )

        val before = HudGroupTransformEditor.bounds(
            source,
            selectedGroup
        )!!

        val after = HudGroupTransformEditor.bounds(
            result,
            selectedGroup
        )!!

        assertEquals(before.centerX, after.centerX)
        assertEquals(before.centerY, after.centerY)
    }

    @Test
    fun `scale does not modify elements outside group`() {
        val member = element("member", 10f, 10f, 20f, 20f)
        val outside = element("outside", 100f, 100f, 30f, 30f)

        val source = definition(member, outside)

        val result = HudGroupTransformEditor.scale(
            definition = source,
            group = group("group_1", "member"),
            factor = 2f
        )

        assertEquals(outside, result.elements[1])
    }

    @Test
    fun `scale rejects factor outside allowed range`() {
        val source = definition(element("first", 10f, 10f))

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.scale(
                definition = source,
                group = group("group_1", "first"),
                factor = 0f
            )
        }

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.scale(
                definition = source,
                group = group("group_1", "first"),
                factor = 11f
            )
        }
    }

    @Test
    fun `scale rejects coordinates outside allowed range`() {
        val source = definition(
            element("left", -4000f, 10f),
            element("right", 4000f, 10f)
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.scale(
                definition = source,
                group = group("group_1", "left", "right"),
                factor = 2f
            )
        }
    }

    @Test
    fun `scale rejects invalid text font size`() {
        val source = definition(
            element(
                id = "text",
                x = 10f,
                y = 10f,
                type = HudElementType.TEXT,
                fontSize = 5f
            )
        )

        assertFailsWith<IllegalArgumentException> {
            HudGroupTransformEditor.scale(
                definition = source,
                group = group("group_1", "text"),
                factor = 0.1f
            )
        }
    }

    @Test
    fun `scale by one is no op`() {
        val source = definition(element("first", 10f, 10f))

        val result = HudGroupTransformEditor.scale(
            definition = source,
            group = group("group_1", "first"),
            factor = 1f
        )

        assertSame(source, result)
    }
}