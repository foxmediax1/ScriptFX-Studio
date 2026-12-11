package net.foxmediax.app.hud

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudDefinitionTest {

    @Test
    fun `new hud has valid default definition`() {
        val definition = HudDefinition.create("dialog")

        assertTrue(definition.validationIssues().isEmpty())
    }

    @Test
    fun `invalid hud id is rejected`() {
        val definition = HudDefinition.create("../dialog")

        assertTrue(
            definition.validationIssues().any {
                it.contains("ID HUD")
            }
        )
    }

    @Test
    fun `windows reserved hud id is rejected`() {
        val definition = HudDefinition.create("con")

        assertTrue(
            definition.validationIssues().any {
                it.contains("ID HUD")
            }
        )
    }

    @Test
    fun `duplicate element ids are rejected`() {
        val definition = HudDefinition.create("dialog").copy(
            elements = listOf(
                HudElement(id = "title"),
                HudElement(id = "title")
            )
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("уже используется")
            }
        )
    }

    @Test
    fun `non finite panel dimensions are rejected`() {
        val definition = HudDefinition.create("dialog").copy(
            width = Float.NaN
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Ширина HUD")
            }
        )
    }

    @Test
    fun `element outside coordinate range is rejected`() {
        val definition = HudDefinition.create("dialog").copy(
            elements = listOf(
                HudElement(
                    id = "title",
                    x = 10_000f
                )
            )
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Элемент 1 X")
            }
        )
    }

    @Test
    fun `image element requires relative png path`() {
        val definition = HudDefinition.create("dialog").copy(
            elements = listOf(
                HudElement(
                    id = "logo",
                    type = HudElementType.IMAGE,
                    w = 64f,
                    h = 64f,
                    imagePath = "../outside.png"
                )
            )
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("относительный путь")
            }
        )
    }

    @Test
    fun `valid nested image path is accepted`() {
        val definition = HudDefinition.create("dialog").copy(
            elements = listOf(
                HudElement(
                    id = "logo",
                    type = HudElementType.IMAGE,
                    w = 64f,
                    h = 64f,
                    imagePath = "textures/logo.png"
                )
            )
        )

        assertFalse(
            definition.validationIssues().any {
                it.contains("относительный путь")
            }
        )
    }

    @Test
    fun `animation duration is limited`() {
        val definition = HudDefinition.create("dialog").copy(
            showAnim = HudAnimation(
                id = "show",
                type = "fade",
                durationMs = 100_000,
                from = 0f,
                to = 1f
            )
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("длительность")
            }
        )
    }

    @Test
    fun `unsupported animation type is rejected`() {
        val definition = HudDefinition.create("dialog").copy(
            hideAnim = HudAnimation(
                id = "hide",
                type = "bounce",
                durationMs = 200,
                from = 1f,
                to = 0f
            )
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("неподдерживаемый тип")
            }
        )
    }
}