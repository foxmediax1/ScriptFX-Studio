
package net.foxmediax.app.cutscene

import kotlinx.serialization.Serializable

@Serializable
enum class CutsceneTargetMode {
    PLAYER,
    ALL
}

@Serializable
enum class CutsceneStepKind {
    CAMERA_SET,
    CAMERA_MOVE,
    CAMERA_LOOK_AT,
    CAMERA_FOV,
    BIG_TEXT,
    SMALL_TEXT,
    FADE_IN,
    FADE_OUT,
    PLAYER_LOCK,
    HUD_HIDE,
    LETTERBOX
}

/**
 * Один шаг последовательности катсцены.
 *
 * Поля зависят от kind:
 * - CAMERA_SET / CAMERA_MOVE: x, y, z, yaw, pitch;
 * - CAMERA_LOOK_AT: x, y, z;
 * - CAMERA_FOV: value, durationTicks;
 * - BIG_TEXT / SMALL_TEXT: text, durationTicks;
 * - FADE_IN: durationTicks;
 * - PLAYER_LOCK / HUD_HIDE: enabled;
 * - LETTERBOX: enabled, value.
 */
@Serializable
data class CutsceneStep(
    val id: String = "",
    val kind: CutsceneStepKind = CutsceneStepKind.CAMERA_MOVE,
    val x: Double = 0.0,
    val y: Double = 64.0,
    val z: Double = 0.0,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val durationTicks: Int = 40,
    val text: String = "",
    val value: Float = 70f,
    val enabled: Boolean = true,
    val world: String = ""
) {
    companion object {
        fun create(
            id: String,
            kind: CutsceneStepKind
        ): CutsceneStep =
            when (kind) {
                CutsceneStepKind.CAMERA_FOV ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        value = 70f
                    )

                CutsceneStepKind.LETTERBOX ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        value = 0.15f
                    )

                CutsceneStepKind.BIG_TEXT,
                CutsceneStepKind.SMALL_TEXT ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        text = "Текст",
                        durationTicks = 60
                    )

                CutsceneStepKind.FADE_IN ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        durationTicks = 20
                    )

                CutsceneStepKind.FADE_OUT ->
                    CutsceneStep(
                        id = id,
                        kind = kind
                    )

                CutsceneStepKind.PLAYER_LOCK,
                CutsceneStepKind.HUD_HIDE ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        enabled = true
                    )

                CutsceneStepKind.CAMERA_SET ->
                    CutsceneStep(
                        id = id,
                        kind = kind
                    )

                CutsceneStepKind.CAMERA_LOOK_AT ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        durationTicks = 20
                    )

                CutsceneStepKind.CAMERA_MOVE ->
                    CutsceneStep(
                        id = id,
                        kind = kind,
                        durationTicks = 40
                    )
            }
    }
}

@Serializable
data class CutsceneDefinition(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val targetMode: CutsceneTargetMode = CutsceneTargetMode.PLAYER,
    val lockPlayer: Boolean = true,
    val hideHud: Boolean = true,
    val letterboxEnabled: Boolean = true,
    val letterboxHeight: Float = 0.15f,
    val steps: List<CutsceneStep> = emptyList()
) {

    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!isValidId(id)) {
            issues +=
                "ID катсцены должен содержать строчные латинские буквы, цифры, дефис и подчёркивание."
        }

        if (title.isBlank()) {
            issues += "Название катсцены не может быть пустым."
        }

        if (title.length > MAX_TITLE_LENGTH) {
            issues +=
                "Название катсцены не должно превышать $MAX_TITLE_LENGTH символов."
        }

        if (description.length > MAX_DESCRIPTION_LENGTH) {
            issues +=
                "Описание катсцены не должно превышать $MAX_DESCRIPTION_LENGTH символов."
        }

        if (steps.size > MAX_STEPS) {
            issues +=
                "Количество шагов катсцены не должно превышать $MAX_STEPS."
        }

        if (
            letterboxEnabled &&
            (
                    !letterboxHeight.isFinite() ||
                            letterboxHeight !in 0f..MAX_LETTERBOX_HEIGHT
                    )
        ) {
            issues +=
                "Высота letterbox должна находиться в диапазоне от 0 до $MAX_LETTERBOX_HEIGHT."
        }

        val seenIds = mutableSetOf<String>()

        steps.forEachIndexed { index, step ->
            val prefix = "Шаг ${index + 1} (${step.id.ifBlank { "без ID" }}): "

            if (!isValidStepId(step.id)) {
                issues +=
                    "${prefix}недопустимый ID шага."
            }

            if (!seenIds.add(step.id)) {
                issues +=
                    "${prefix}ID шага повторяется."
            }

            fun validateCoordinates() {
                if (
                    !step.x.isFinite() ||
                    step.x !in -MAX_COORDINATE..MAX_COORDINATE
                ) {
                    issues += "${prefix}некорректная координата X."
                }

                if (
                    !step.y.isFinite() ||
                    step.y !in -MAX_COORDINATE..MAX_COORDINATE
                ) {
                    issues += "${prefix}некорректная координата Y."
                }

                if (
                    !step.z.isFinite() ||
                    step.z !in -MAX_COORDINATE..MAX_COORDINATE
                ) {
                    issues += "${prefix}некорректная координата Z."
                }
            }

            fun validateOrientation() {
                if (
                    !step.yaw.isFinite() ||
                    step.yaw !in -MAX_YAW..MAX_YAW
                ) {
                    issues += "${prefix}некорректный yaw."
                }

                if (
                    !step.pitch.isFinite() ||
                    step.pitch !in -90f..90f
                ) {
                    issues += "${prefix}pitch должен находиться в диапазоне от -90 до 90."
                }
            }

            fun validateDuration(
                minimum: Int
            ) {
                if (
                    step.durationTicks < minimum ||
                    step.durationTicks > MAX_DURATION_TICKS
                ) {
                    issues +=
                        "${prefix}длительность должна находиться в диапазоне от $minimum до $MAX_DURATION_TICKS тиков."
                }
            }

            when (step.kind) {
                CutsceneStepKind.CAMERA_SET -> {
                    validateCoordinates()
                    validateOrientation()

                    if (step.world !in SUPPORTED_WORLDS) {
                        issues +=
                            "${prefix}неизвестный мир '${step.world}'."
                    }
                }

                CutsceneStepKind.CAMERA_MOVE -> {
                    validateCoordinates()
                    validateOrientation()
                    validateDuration(minimum = 1)
                }

                CutsceneStepKind.CAMERA_LOOK_AT -> {
                    validateCoordinates()
                    validateDuration(minimum = 0)
                }

                CutsceneStepKind.CAMERA_FOV -> {
                    if (
                        !step.value.isFinite() ||
                        step.value !in MIN_FOV..MAX_FOV
                    ) {
                        issues +=
                            "${prefix}FOV должен находиться в диапазоне от $MIN_FOV до $MAX_FOV."
                    }

                    validateDuration(minimum = 0)
                }

                CutsceneStepKind.BIG_TEXT,
                CutsceneStepKind.SMALL_TEXT -> {
                    if (step.text.isBlank()) {
                        issues +=
                            "${prefix}текст не может быть пустым."
                    }

                    if (step.text.length > MAX_TEXT_LENGTH) {
                        issues +=
                            "${prefix}текст не должен превышать $MAX_TEXT_LENGTH символов."
                    }

                    validateDuration(minimum = 1)
                }

                CutsceneStepKind.FADE_IN -> {
                    validateDuration(minimum = 0)
                }

                CutsceneStepKind.FADE_OUT -> Unit

                CutsceneStepKind.PLAYER_LOCK,
                CutsceneStepKind.HUD_HIDE -> Unit

                CutsceneStepKind.LETTERBOX -> {
                    if (
                        step.enabled &&
                        (
                                !step.value.isFinite() ||
                                        step.value !in 0f..MAX_LETTERBOX_HEIGHT
                                )
                    ) {
                        issues +=
                            "${prefix}высота letterbox должна находиться в диапазоне от 0 до $MAX_LETTERBOX_HEIGHT."
                    }
                }
            }
        }

        return issues
    }

    companion object {
        const val MAX_TITLE_LENGTH = 128
        const val MAX_DESCRIPTION_LENGTH = 2048
        const val MAX_TEXT_LENGTH = 512

        const val MAX_STEPS = 128

        const val MAX_COORDINATE = 29_999_984.0
        const val MAX_YAW = 36_000f

        const val MAX_DURATION_TICKS = 12_000

        const val MIN_FOV = 10f
        const val MAX_FOV = 170f

        const val MAX_LETTERBOX_HEIGHT = 0.4f

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

        private val SUPPORTED_WORLDS = setOf(
            "",
            "overworld",
            "nether",
            "end"
        )

        private val WINDOWS_RESERVED_NAMES = setOf(
            "con",
            "prn",
            "aux",
            "nul",
            "com1",
            "com2",
            "com3",
            "com4",
            "com5",
            "com6",
            "com7",
            "com8",
            "com9",
            "lpt1",
            "lpt2",
            "lpt3",
            "lpt4",
            "lpt5",
            "lpt6",
            "lpt7",
            "lpt8",
            "lpt9"
        )

        fun isValidId(value: String): Boolean =
            ID_PATTERN.matches(value) &&
                    value.lowercase() !in WINDOWS_RESERVED_NAMES

        fun isValidStepId(value: String): Boolean =
            ID_PATTERN.matches(value)

        fun create(
            id: String,
            title: String = id
        ): CutsceneDefinition =
            CutsceneDefinition(
                id = id,
                title = title
            )
    }
}
