
package net.foxmediax.app.cutscene

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CutsceneScriptGeneratorTest {

    @Test
    fun `generated script starts and ends cutscene`() {
        val definition = CutsceneDefinition.create(
            id = "intro",
            title = "Вступление"
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains("cutscene_start player")
        )

        assertTrue(
            script.contains("cutscene_end")
        )

        assertTrue(
            script.contains("player_lock true")
        )

        assertTrue(
            script.contains("hud_hide true")
        )

        assertTrue(
            script.contains("letterbox true")
        )
    }

    @Test
    fun `target all generates runtime all mode`() {
        val definition = CutsceneDefinition.create(
            id = "intro"
        ).copy(
            targetMode = CutsceneTargetMode.ALL
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains("cutscene_start all")
        )
    }

    @Test
    fun `camera move generates runtime command`() {
        val step = CutsceneStep.create(
            "move_1",
            CutsceneStepKind.CAMERA_MOVE
        ).copy(
            x = 120.0,
            y = 75.0,
            z = 220.0,
            yaw = 90f,
            pitch = 5f,
            durationTicks = 40
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains(
                "camera_move 120.0 75.0 220.0 90.0 5.0 40.tick"
            )
        )
    }

    @Test
    fun `camera set includes optional world`() {
        val step = CutsceneStep.create(
            "set_1",
            CutsceneStepKind.CAMERA_SET
        ).copy(
            x = 10.0,
            y = 70.0,
            z = 20.0,
            yaw = 45f,
            pitch = 5f,
            world = "nether"
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains(
                "camera_set 10.0 70.0 20.0 45.0 5.0 nether"
            )
        )
    }

    @Test
    fun `camera look at with zero duration is immediate`() {
        val step = CutsceneStep.create(
            "look_1",
            CutsceneStepKind.CAMERA_LOOK_AT
        ).copy(
            x = 10.0,
            y = 64.0,
            z = 20.0,
            durationTicks = 0
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains(
                "camera_lookat 10.0 64.0 20.0"
            )
        )

        assertTrue(
            !script.contains(
                "camera_lookat 10.0 64.0 20.0 0.tick"
            )
        )
    }

    @Test
    fun `camera fov uses runtime duration syntax`() {
        val step = CutsceneStep.create(
            "fov_1",
            CutsceneStepKind.CAMERA_FOV
        ).copy(
            value = 45f,
            durationTicks = 60
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains("camera_fov 45.0 60.tick")
        )
    }

    @Test
    fun `big text escapes quotes`() {
        val step = CutsceneStep.create(
            "text_1",
            CutsceneStepKind.BIG_TEXT
        ).copy(
            text = "Привет \"мир\"",
            durationTicks = 60
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(step)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        assertTrue(
            script.contains(
                """cameraBIGText "Привет \"мир\"" 60.tick"""
            )
        )
    }

    @Test
    fun `step order is preserved`() {
        val first = CutsceneStep.create(
            "first",
            CutsceneStepKind.FADE_IN
        )

        val second = CutsceneStep.create(
            "second",
            CutsceneStepKind.CAMERA_MOVE
        )

        val definition = CutsceneDefinition.create(
            "intro"
        ).copy(
            steps = listOf(first, second)
        )

        val script = CutsceneScriptGenerator.generate(
            definition
        )

        val fadeIndex = script.indexOf("cameraINEffect")
        val moveIndex = script.indexOf("camera_move")

        assertTrue(fadeIndex >= 0)
        assertTrue(moveIndex > fadeIndex)
    }

    @Test
    fun `invalid cutscene cannot be generated`() {
        val definition = CutsceneDefinition.create(
            id = "../invalid"
        )

        assertFailsWith<IllegalArgumentException> {
            CutsceneScriptGenerator.generate(definition)
        }
    }
}
