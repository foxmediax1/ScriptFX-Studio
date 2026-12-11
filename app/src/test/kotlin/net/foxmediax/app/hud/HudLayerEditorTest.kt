package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HudLayerEditorTest {

    private fun createDefinition(): HudDefinition {
        return HudDefinition.create("layers").copy(
            elements = listOf(
                HudElement(
                    id = "background",
                    type = HudElementType.RECT,
                    x = 0f,
                    y = 0f,
                    w = 220f,
                    h = 120f,
                    color = 0xCC12081F.toInt()
                ),
                HudElement(
                    id = "title",
                    type = HudElementType.TEXT,
                    x = 12f,
                    y = 14f,
                    w = 196f,
                    h = 22f,
                    text = "Title"
                ),
                HudElement(
                    id = "logo",
                    type = HudElementType.IMAGE,
                    x = 160f,
                    y = 10f,
                    w = 32f,
                    h = 32f,
                    imagePath = "textures/logo.png"
                )
            )
        )
    }

    private fun ids(
        definition: HudDefinition
    ): List<String> {
        return definition.elements.map {
            it.id
        }
    }

    @Test
    fun `move forward moves element one layer up`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "background",
            HudLayerAction.MOVE_FORWARD
        )

        assertEquals(
            listOf("title", "background", "logo"),
            ids(result)
        )
    }

    @Test
    fun `move backward moves element one layer down`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "logo",
            HudLayerAction.MOVE_BACKWARD
        )

        assertEquals(
            listOf("background", "logo", "title"),
            ids(result)
        )
    }

    @Test
    fun `bring to front moves element to last position`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "background",
            HudLayerAction.BRING_TO_FRONT
        )

        assertEquals(
            listOf("title", "logo", "background"),
            ids(result)
        )
    }

    @Test
    fun `send to back moves element to first position`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "logo",
            HudLayerAction.SEND_TO_BACK
        )

        assertEquals(
            listOf("logo", "background", "title"),
            ids(result)
        )
    }

    @Test
    fun `moving front element forward is no op`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "logo",
            HudLayerAction.MOVE_FORWARD
        )

        assertSame(definition, result)
    }

    @Test
    fun `moving back element backward is no op`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "background",
            HudLayerAction.MOVE_BACKWARD
        )

        assertSame(definition, result)
    }

    @Test
    fun `bringing front element to front is no op`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "logo",
            HudLayerAction.BRING_TO_FRONT
        )

        assertSame(definition, result)
    }

    @Test
    fun `sending back element to back is no op`() {
        val definition = createDefinition()

        val result = HudLayerEditor.move(
            definition,
            "background",
            HudLayerAction.SEND_TO_BACK
        )

        assertSame(definition, result)
    }

    @Test
    fun `unknown element is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            HudLayerEditor.move(
                createDefinition(),
                "missing",
                HudLayerAction.BRING_TO_FRONT
            )
        }
    }

    @Test
    fun `layer index returns original position`() {
        val definition = createDefinition()

        assertEquals(
            0,
            HudLayerEditor.layerIndex(
                definition,
                "background"
            )
        )

        assertEquals(
            1,
            HudLayerEditor.layerIndex(
                definition,
                "title"
            )
        )

        assertEquals(
            2,
            HudLayerEditor.layerIndex(
                definition,
                "logo"
            )
        )
    }

    @Test
    fun `layer index returns minus one for missing element`() {
        assertEquals(
            -1,
            HudLayerEditor.layerIndex(
                createDefinition(),
                "missing"
            )
        )
    }

    @Test
    fun `front and back status is detected`() {
        val definition = createDefinition()

        assertTrue(
            HudLayerEditor.isAtBack(
                definition,
                "background"
            )
        )

        assertTrue(
            HudLayerEditor.isAtFront(
                definition,
                "logo"
            )
        )
    }

    @Test
    fun `moving layer preserves element properties`() {
        val definition = createDefinition()

        val originalLogo = definition.elements.first {
            it.id == "logo"
        }

        val result = HudLayerEditor.move(
            definition,
            "logo",
            HudLayerAction.SEND_TO_BACK
        )

        val movedLogo = result.elements.first()

        assertEquals(originalLogo, movedLogo)
    }

    @Test
    fun `layer order survives json round trip`() {
        val definition = createDefinition()

        val reordered = HudLayerEditor.move(
            definition,
            "background",
            HudLayerAction.BRING_TO_FRONT
        )

        val encoded = HudJsonCodec.encode(reordered)
        val decoded = HudJsonCodec.decode(encoded)

        assertEquals(
            listOf("title", "logo", "background"),
            ids(decoded)
        )
    }

    @Test
    fun `unknown element fields survive layer reorder`() {
        val source = """
            {
              "id": "layers",
              "title": "Layers",
              "width": 220,
              "height": 120,
              "elements": [
                {
                  "id": "back",
                  "type": "RECT",
                  "x": 0,
                  "y": 0,
                  "w": 100,
                  "h": 100,
                  "futureProperty": "keep"
                },
                {
                  "id": "front",
                  "type": "TEXT",
                  "x": 10,
                  "y": 10,
                  "text": "Front"
                }
              ]
            }
        """.trimIndent()

        val definition = HudJsonCodec.decode(source)

        val reordered = HudLayerEditor.move(
            definition,
            "back",
            HudLayerAction.BRING_TO_FRONT
        )

        val encoded = HudJsonCodec.encode(reordered)

        assertTrue(
            encoded.contains("\"futureProperty\"")
        )

        val decoded = HudJsonCodec.decode(encoded)

        assertEquals(
            listOf("front", "back"),
            ids(decoded)
        )
    }
}