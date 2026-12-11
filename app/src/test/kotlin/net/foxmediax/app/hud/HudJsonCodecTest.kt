package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HudJsonCodecTest {

    @Test
    fun `default hud produces runtime compatible json`() {
        val definition = HudDefinition.create(
            id = "dialog",
            title = "Диалог"
        )

        val encoded = HudJsonCodec.encode(definition)
        val decoded = HudJsonCodec.decode(encoded)

        assertEquals("dialog", decoded.id)
        assertEquals("Диалог", decoded.title)

        assertEquals(220f, decoded.width)
        assertEquals(120f, decoded.height)
        assertEquals(HudAnchor.TOP_LEFT, decoded.anchor)

        assertEquals(2, decoded.elements.size)
        assertEquals("title", decoded.elements[0].id)
        assertEquals(HudElementType.TEXT, decoded.elements[0].type)

        assertTrue(encoded.contains("\"showAnim\""))
        assertTrue(encoded.contains("\"hideAnim\""))
        assertTrue(encoded.contains("\"fontSize\""))
        assertTrue(encoded.contains("\"visible\""))
    }

    @Test
    fun `all element types survive round trip`() {
        val definition = HudDefinition.create("test").copy(
            elements = listOf(
                HudElement(
                    id = "panel",
                    type = HudElementType.RECT,
                    x = 2f,
                    y = 3f,
                    w = 180f,
                    h = 80f,
                    color = 0xCC102030.toInt()
                ),
                HudElement(
                    id = "label",
                    type = HudElementType.TEXT,
                    x = 10f,
                    y = 12f,
                    w = 140f,
                    h = 24f,
                    text = "Hello\nWorld",
                    color = 0xFFEEDDCC.toInt(),
                    fontSize = 16f
                ),
                HudElement(
                    id = "icon",
                    type = HudElementType.IMAGE,
                    x = 150f,
                    y = 8f,
                    w = 32f,
                    h = 32f,
                    imagePath = "textures/icon.png"
                )
            )
        )

        val decoded = HudJsonCodec.decode(
            HudJsonCodec.encode(definition)
        )

        assertEquals(
            definition.elements,
            decoded.elements
        )
    }

    @Test
    fun `anchors survive round trip`() {
        HudAnchor.entries.forEach { anchor ->
            val definition = HudDefinition.create("anchor_test").copy(
                anchor = anchor
            )

            val decoded = HudJsonCodec.decode(
                HudJsonCodec.encode(definition)
            )

            assertEquals(anchor, decoded.anchor)
        }
    }

    @Test
    fun `animation parameters survive round trip`() {
        val definition = HudDefinition.create("animated").copy(
            showAnim = HudAnimation(
                id = "show",
                type = "scale",
                durationMs = 420,
                from = 0.1f,
                to = 1f
            ),
            hideAnim = HudAnimation(
                id = "hide",
                type = "slide",
                durationMs = 180,
                from = 1f,
                to = 0.2f
            )
        )

        val decoded = HudJsonCodec.decode(
            HudJsonCodec.encode(definition)
        )

        assertEquals(definition.showAnim, decoded.showAnim)
        assertEquals(definition.hideAnim, decoded.hideAnim)
    }

    @Test
    fun `signed argb colors survive round trip`() {
        val definition = HudDefinition.create("colors").copy(
            background = 0xCC12081F.toInt(),
            elements = listOf(
                HudElement(
                    id = "label",
                    color = 0xFFE0D4FF.toInt()
                )
            )
        )

        val decoded = HudJsonCodec.decode(
            HudJsonCodec.encode(definition)
        )

        assertEquals(
            definition.background,
            decoded.background
        )

        assertEquals(
            definition.elements.first().color,
            decoded.elements.first().color
        )
    }

    @Test
    fun `unknown root and nested fields survive editing`() {
        val source = """
            {
              "id": "dialog",
              "title": "Dialog",
              "width": 220,
              "height": 120,
              "anchor": "TOP_LEFT",
              "offsetX": 12,
              "offsetY": 12,
              "background": -871297761,
              "futureRoot": {
                "enabled": true
              },
              "elements": [
                {
                  "id": "title",
                  "type": "TEXT",
                  "x": 12,
                  "y": 14,
                  "w": 196,
                  "h": 22,
                  "text": "Title",
                  "color": -2034433,
                  "fontSize": 14,
                  "imagePath": "",
                  "visible": true,
                  "futureElement": "keep"
                }
              ],
              "showAnim": {
                "id": "show",
                "type": "fade",
                "durationMs": 250,
                "from": 0,
                "to": 1,
                "futureAnimation": 42
              },
              "hideAnim": {
                "id": "hide",
                "type": "fade",
                "durationMs": 200,
                "from": 1,
                "to": 0
              }
            }
        """.trimIndent()

        val decoded = HudJsonCodec.decode(source)

        val updated = decoded.copy(
            title = "Updated dialog"
        )

        val encoded = HudJsonCodec.encode(updated)

        assertTrue(encoded.contains("\"futureRoot\""))
        assertTrue(encoded.contains("\"futureElement\""))
        assertTrue(encoded.contains("\"futureAnimation\""))

        val reloaded = HudJsonCodec.decode(encoded)

        assertEquals("Updated dialog", reloaded.title)
        assertEquals("Title", reloaded.elements.first().text)
    }

    @Test
    fun `unknown anchor falls back to top left`() {
        val source = """
            {
              "id": "dialog",
              "anchor": "FUTURE_ANCHOR"
            }
        """.trimIndent()

        val decoded = HudJsonCodec.decode(source)

        assertEquals(HudAnchor.TOP_LEFT, decoded.anchor)
    }

    @Test
    fun `unknown element type falls back to text`() {
        val source = """
            {
              "id": "dialog",
              "elements": [
                {
                  "id": "label",
                  "type": "FUTURE_TYPE",
                  "text": "Hello"
                }
              ]
            }
        """.trimIndent()

        val decoded = HudJsonCodec.decode(source)

        assertEquals(
            HudElementType.TEXT,
            decoded.elements.first().type
        )
    }

    @Test
    fun `invalid json is rejected`() {
        assertFailsWith<Exception> {
            HudJsonCodec.decode("{ invalid json")
        }
    }

    @Test
    fun `non object element is rejected`() {
        val source = """
            {
              "id": "dialog",
              "elements": ["invalid"]
            }
        """.trimIndent()

        assertFailsWith<IllegalArgumentException> {
            HudJsonCodec.decode(source)
        }
    }

    @Test
    fun `invalid definition is rejected during encoding`() {
        val invalid = HudDefinition.create("dialog").copy(
            width = -10f
        )

        assertFailsWith<IllegalArgumentException> {
            HudJsonCodec.encode(invalid)
        }
    }

    @Test
    fun `source metadata is attached during decoding`() {
        val decoded = HudJsonCodec.decode(
            content = HudJsonCodec.encode(
                HudDefinition.create("dialog")
            ),
            sourceRelativePath = "dialog.json"
        )

        assertEquals("dialog.json", decoded.sourceRelativePath)
        assertNotNull(decoded.sourceContent)
        assertEquals("dialog", decoded.sourceIdentifier)
    }
}