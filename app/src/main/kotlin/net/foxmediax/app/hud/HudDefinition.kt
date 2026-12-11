package net.foxmediax.app.hud

enum class HudAnchor {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    CENTER_LEFT,
    CENTER,
    CENTER_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT
}

enum class HudElementType {
    RECT,
    TEXT,
    IMAGE
}

data class HudAnimation(
    val id: String = "fade",
    val type: String = "fade",
    val durationMs: Int = 250,
    val from: Float = 0f,
    val to: Float = 1f
)

data class HudElement(
    val id: String,
    val type: HudElementType = HudElementType.TEXT,
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 100f,
    val h: Float = 24f,
    val text: String = "",
    val color: Int = 0xFFFFFFFF.toInt(),
    val fontSize: Float = 12f,
    val imagePath: String = "",
    val visible: Boolean = true
)

data class HudDefinition(
    val id: String,
    val title: String = id,

    val width: Float = 220f,
    val height: Float = 120f,

    val anchor: HudAnchor = HudAnchor.TOP_LEFT,

    val offsetX: Float = 12f,
    val offsetY: Float = 12f,

    val background: Int = 0xCC12081F.toInt(),

    val elements: List<HudElement> = emptyList(),

    val showAnim: HudAnimation =
        HudAnimation("show", "fade", 250, 0f, 1f),

    val hideAnim: HudAnimation =
        HudAnimation("hide", "fade", 200, 1f, 0f),

    internal val sourceRelativePath: String? = null,
    internal val sourceContent: String? = null,
    internal val sourceIdentifier: String? = null
) {

    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!isValidId(id)) {
            issues +=
                "Некорректный ID HUD. Используй строчные латинские буквы, цифры, дефис и подчёркивание."
        }

        if (title.isBlank()) {
            issues += "Название HUD не может быть пустым."
        }

        if (title.length > MAX_TITLE_LENGTH) {
            issues +=
                "Название HUD не должно превышать $MAX_TITLE_LENGTH символов."
        }

        checkRange(
            issues,
            "Ширина HUD",
            width,
            MIN_SIZE,
            MAX_SIZE
        )

        checkRange(
            issues,
            "Высота HUD",
            height,
            MIN_SIZE,
            MAX_SIZE
        )

        checkRange(
            issues,
            "Смещение HUD X",
            offsetX,
            -MAX_POSITION,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Смещение HUD Y",
            offsetY,
            -MAX_POSITION,
            MAX_POSITION
        )

        if (elements.size > MAX_ELEMENTS) {
            issues +=
                "HUD не может содержать больше $MAX_ELEMENTS элементов."
        }

        val elementIds = mutableSetOf<String>()

        elements.forEachIndexed { index, element ->
            val prefix = "Элемент ${index + 1}"

            if (!isValidElementId(element.id)) {
                issues +=
                    "$prefix: некорректный ID '${element.id}'."
            }

            if (!elementIds.add(element.id)) {
                issues +=
                    "$prefix: ID '${element.id}' уже используется."
            }

            checkRange(
                issues,
                "$prefix X",
                element.x,
                -MAX_POSITION,
                MAX_POSITION
            )

            checkRange(
                issues,
                "$prefix Y",
                element.y,
                -MAX_POSITION,
                MAX_POSITION
            )

            checkRange(
                issues,
                "$prefix ширина",
                element.w,
                0f,
                MAX_SIZE
            )

            checkRange(
                issues,
                "$prefix высота",
                element.h,
                0f,
                MAX_SIZE
            )

            if (
                element.type == HudElementType.RECT ||
                element.type == HudElementType.IMAGE
            ) {
                if (element.w <= 0f || element.h <= 0f) {
                    issues +=
                        "$prefix: ширина и высота должны быть больше нуля."
                }
            }

            if (element.type == HudElementType.TEXT) {
                if (element.text.length > MAX_TEXT_LENGTH) {
                    issues +=
                        "$prefix: текст не должен превышать $MAX_TEXT_LENGTH символов."
                }

                checkRange(
                    issues,
                    "$prefix размер шрифта",
                    element.fontSize,
                    MIN_FONT_SIZE,
                    MAX_FONT_SIZE
                )
            }

            if (element.type == HudElementType.IMAGE) {
                if (!isValidImagePath(element.imagePath)) {
                    issues +=
                        "$prefix: укажи безопасный относительный путь к PNG-файлу."
                }
            }
        }

        validateAnimation(
            issues,
            "Анимация появления",
            showAnim
        )

        validateAnimation(
            issues,
            "Анимация скрытия",
            hideAnim
        )

        return issues
    }

    private fun validateAnimation(
        issues: MutableList<String>,
        label: String,
        animation: HudAnimation
    ) {
        if (!isValidElementId(animation.id)) {
            issues += "$label: некорректный ID анимации."
        }

        if (animation.type !in SUPPORTED_ANIMATION_TYPES) {
            issues +=
                "$label: неподдерживаемый тип '${animation.type}'."
        }

        if (animation.durationMs !in 0..MAX_ANIMATION_DURATION) {
            issues +=
                "$label: длительность должна быть от 0 до $MAX_ANIMATION_DURATION мс."
        }

        checkRange(
            issues,
            "$label начальное значение",
            animation.from,
            0f,
            1f
        )

        checkRange(
            issues,
            "$label конечное значение",
            animation.to,
            0f,
            1f
        )
    }

    private fun checkRange(
        issues: MutableList<String>,
        label: String,
        value: Float,
        min: Float,
        max: Float
    ) {
        if (!value.isFinite() || value !in min..max) {
            issues +=
                "$label должно находиться в диапазоне $min..$max."
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 128
        const val MAX_TEXT_LENGTH = 4096
        const val MAX_ELEMENTS = 256

        const val MIN_SIZE = 1f
        const val MAX_SIZE = 4096f

        const val MAX_POSITION = 4096f

        const val MIN_FONT_SIZE = 1f
        const val MAX_FONT_SIZE = 256f

        const val MAX_ANIMATION_DURATION = 60_000

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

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

        private val SUPPORTED_ANIMATION_TYPES = setOf(
            "fade",
            "slide",
            "scale"
        )

        fun isValidId(value: String): Boolean {
            return ID_PATTERN.matches(value) &&
                    value.lowercase() !in WINDOWS_RESERVED_NAMES
        }

        fun isValidElementId(value: String): Boolean =
            isValidId(value)

        private fun isValidImagePath(value: String): Boolean {
            if (
                value.isBlank() ||
                value.length > 240 ||
                value.startsWith("/") ||
                value.contains('\\') ||
                value.contains(':') ||
                !value.endsWith(".png", ignoreCase = true)
            ) {
                return false
            }

            val segments = value.split('/')

            if (
                segments.any {
                    it.isBlank() ||
                            it == "." ||
                            it == ".." ||
                            it.startsWith(".")
                }
            ) {
                return false
            }

            return true
        }

        fun create(
            id: String,
            title: String = id
        ): HudDefinition {
            return HudDefinition(
                id = id,
                title = title,
                width = 220f,
                height = 120f,
                anchor = HudAnchor.TOP_LEFT,
                offsetX = 12f,
                offsetY = 12f,
                background = 0xCC12081F.toInt(),
                elements = listOf(
                    HudElement(
                        id = "title",
                        type = HudElementType.TEXT,
                        x = 12f,
                        y = 14f,
                        w = 196f,
                        h = 22f,
                        text = title,
                        color = 0xFFE0D4FF.toInt(),
                        fontSize = 14f
                    ),
                    HudElement(
                        id = "body",
                        type = HudElementType.TEXT,
                        x = 12f,
                        y = 42f,
                        w = 196f,
                        h = 60f,
                        text = "Описание HUD",
                        color = 0xFFB0A0C8.toInt(),
                        fontSize = 12f
                    )
                )
            )
        }
    }
}