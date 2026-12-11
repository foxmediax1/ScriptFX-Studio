
package net.foxmediax.app.cutscene

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CutsceneDefinitionTest {

    @Test
    fun `new cutscene has valid default definition`() {
        val definition = CutsceneDefinition.create(
            id = "intro",
            title = "Вступление"
        )

        assertTrue(
            definition.validationIssues().isEmpty(),
            definition.validationIssues().joinToString()
        )
    }

    @Test
    fun `windows reserved cutscene ids are rejected`() {
        assertFalse(CutsceneDefinition.isValidId("con"))
        assertFalse(CutsceneDefinition.isValidId("nul"))
        assertFalse(CutsceneDefinition.isValidId("com1"))

        assertTrue(CutsceneDefinition.isValidId("forest_intro"))
    }

    @Test
    fun `path traversal cutscene id is rejected`() {
        val definition = CutsceneDefinition.create(
            id = "../outside"
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("ID катсцены")
            }
        )
    }

    @Test
    fun `empty title is rejected`() {
        val definition = CutsceneDefinition.create(
            id = "intro",
            title = ""
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Название")
            }
        )
    }

    @Test
    fun `duplicate step ids are rejected`() {
        val first = CutsceneStep.create(
            "camera_1",
            CutsceneStepKind.CAMERA_MOVE
        )

        val second = CutsceneStep.create(
            "camera_1",
            CutsceneStepKind.CAMERA_SET
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(first, second)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("ID шага повторяется")
            }
        )
    }

    @Test
    fun `camera move rejects non finite coordinates`() {
        val step = CutsceneStep.create(
            "move_1",
            CutsceneStepKind.CAMERA_MOVE
        ).copy(
            x = Double.NaN
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("координата X")
            }
        )
    }

    @Test
    fun `camera move rejects invalid pitch`() {
        val step = CutsceneStep.create(
            "move_1",
            CutsceneStepKind.CAMERA_MOVE
        ).copy(
            pitch = 120f
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("pitch")
            }
        )
    }

    @Test
    fun `camera move requires positive duration`() {
        val step = CutsceneStep.create(
            "move_1",
            CutsceneStepKind.CAMERA_MOVE
        ).copy(
            durationTicks = 0
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("длительность")
            }
        )
    }

    @Test
    fun `camera fov must be within runtime range`() {
        val step = CutsceneStep.create(
            "fov_1",
            CutsceneStepKind.CAMERA_FOV
        ).copy(
            value = 180f
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("FOV")
            }
        )
    }

    @Test
    fun `text step requires non blank text`() {
        val step = CutsceneStep.create(
            "text_1",
            CutsceneStepKind.BIG_TEXT
        ).copy(
            text = ""
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("текст не может быть пустым")
            }
        )
    }

    @Test
    fun `letterbox height is limited`() {
        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            letterboxEnabled = true,
            letterboxHeight = 0.8f
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("letterbox")
            }
        )
    }

    @Test
    fun `too many steps are rejected`() {
        val steps = (1..CutsceneDefinition.MAX_STEPS + 1).map { index ->
            CutsceneStep.create(
                "step_$index",
                CutsceneStepKind.FADE_OUT
            )
        }

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = steps
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Количество шагов")
            }
        )
    }
}
