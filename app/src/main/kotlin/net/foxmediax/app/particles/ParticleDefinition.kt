package net.foxmediax.app.particles

enum class ParticleRateMode {
    BURST,
    STEADY
}

enum class ParticleEmitterLifetimeMode {
    ONCE,
    LOOPING
}

enum class ParticleShapeKind {
    POINT,
    BOX,
    SPHERE,
    DISC
}

/**
 * Модель частичного эффекта, поддерживаемая текущим runtime ScriptFX.
 *
 * Формат файла — Bedrock/Snowstorm particle_effect JSON.
 *
 * sourceRelativePath и sourceContent используются хранилищем
 * для защиты от перезаписи файлов, изменённых вне Studio.
 */
data class ParticleDefinition(
    val identifier: String,

    val material: String = "particles_alpha",
    val texture: String = "minecraft:textures/particle/particles",

    val rateMode: ParticleRateMode = ParticleRateMode.BURST,
    val particleCount: Int = 40,
    val spawnRate: Float = 20f,
    val maxParticles: Int = 200,

    val emitterLifetimeMode: ParticleEmitterLifetimeMode =
        ParticleEmitterLifetimeMode.ONCE,

    val emitterActiveTime: Float = 1f,

    val shapeKind: ParticleShapeKind = ParticleShapeKind.POINT,

    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val offsetZ: Float = 0f,

    val halfWidth: Float = 0.5f,
    val halfHeight: Float = 0.5f,
    val halfDepth: Float = 0.5f,

    val shapeRadius: Float = 1f,

    val particleLifetime: Float = 1.2f,
    val particleLifetimeExpression: String? = null,

    val initialSpeed: Float = 1.5f,
    val initialSpeedExpression: String? = null,

    val accelerationX: Float = 0f,
    val accelerationY: Float = 1.5f,
    val accelerationZ: Float = 0f,

    val accelerationExpressionX: String? = null,
    val accelerationExpressionY: String? = null,
    val accelerationExpressionZ: String? = null,

    val sizeX: Float = 0.25f,
    val sizeY: Float = 0.25f,

    val sizeExpressionX: String? = null,
    val sizeExpressionY: String? = null,

    val uvX: Float = 0f,
    val uvY: Float = 0f,
    val uvWidth: Float = 8f,
    val uvHeight: Float = 8f,

    val textureWidth: Float = 128f,
    val textureHeight: Float = 128f,

    val colorR: Float = 0.7f,
    val colorG: Float = 0.3f,
    val colorB: Float = 1f,
    val colorA: Float = 1f,

    val facingMode: String = "rotate_xyz",

    internal val sourceRelativePath: String? = null,
    internal val sourceContent: String? = null,
    internal val sourceIdentifier: String? = null
) {

    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!isValidIdentifier(identifier)) {
            issues +=
                "Некорректный ID частицы. Используй формат namespace:name, " +
                        "строчные латинские буквы, цифры, точку, дефис и подчёркивание."
        }

        if (!RESOURCE_PART_PATTERN.matches(material)) {
            issues += "Некорректный material: '$material'."
        }

        if (!isValidResourceLocation(texture)) {
            issues += "Некорректный texture: '$texture'."
        }

        if (rateMode == ParticleRateMode.BURST) {
            if (particleCount !in 1..MAX_PARTICLES) {
                issues +=
                    "Количество частиц Burst должно быть от 1 до $MAX_PARTICLES."
            }
        }

        if (rateMode == ParticleRateMode.STEADY) {
            checkRange(
                issues,
                "Частота появления",
                spawnRate,
                0.01f,
                MAX_SPAWN_RATE
            )

            if (maxParticles !in 1..MAX_PARTICLES) {
                issues +=
                    "Максимальное количество частиц должно быть от 1 до $MAX_PARTICLES."
            }
        }

        checkRange(
            issues,
            "Время активности эмиттера",
            emitterActiveTime,
            0.01f,
            MAX_LIFETIME
        )

        checkRange(
            issues,
            "Смещение эмиттера X",
            offsetX,
            -MAX_POSITION,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Смещение эмиттера Y",
            offsetY,
            -MAX_POSITION,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Смещение эмиттера Z",
            offsetZ,
            -MAX_POSITION,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Размер эмиттера X",
            halfWidth,
            0f,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Размер эмиттера Y",
            halfHeight,
            0f,
            MAX_POSITION
        )

        checkRange(
            issues,
            "Размер эмиттера Z",
            halfDepth,
            0f,
            MAX_POSITION
        )

        if (
            shapeKind == ParticleShapeKind.SPHERE ||
            shapeKind == ParticleShapeKind.DISC
        ) {
            checkRange(
                issues,
                "Радиус эмиттера",
                shapeRadius,
                0.001f,
                MAX_POSITION
            )
        }

        checkRange(
            issues,
            "Время жизни частицы",
            particleLifetime,
            0.01f,
            MAX_LIFETIME
        )

        checkRange(
            issues,
            "Начальная скорость",
            initialSpeed,
            -MAX_SPEED,
            MAX_SPEED
        )

        checkRange(
            issues,
            "Ускорение X",
            accelerationX,
            -MAX_ACCELERATION,
            MAX_ACCELERATION
        )

        checkRange(
            issues,
            "Ускорение Y",
            accelerationY,
            -MAX_ACCELERATION,
            MAX_ACCELERATION
        )

        checkRange(
            issues,
            "Ускорение Z",
            accelerationZ,
            -MAX_ACCELERATION,
            MAX_ACCELERATION
        )

        checkRange(
            issues,
            "Размер частицы X",
            sizeX,
            MIN_PARTICLE_SIZE,
            MAX_PARTICLE_SIZE
        )

        checkRange(
            issues,
            "Размер частицы Y",
            sizeY,
            MIN_PARTICLE_SIZE,
            MAX_PARTICLE_SIZE
        )

        checkRange(
            issues,
            "Ширина текстуры",
            textureWidth,
            1f,
            MAX_TEXTURE_DIMENSION
        )

        checkRange(
            issues,
            "Высота текстуры",
            textureHeight,
            1f,
            MAX_TEXTURE_DIMENSION
        )

        checkRange(
            issues,
            "UV X",
            uvX,
            0f,
            MAX_TEXTURE_DIMENSION
        )

        checkRange(
            issues,
            "UV Y",
            uvY,
            0f,
            MAX_TEXTURE_DIMENSION
        )

        checkRange(
            issues,
            "UV ширина",
            uvWidth,
            0.001f,
            MAX_TEXTURE_DIMENSION
        )

        checkRange(
            issues,
            "UV высота",
            uvHeight,
            0.001f,
            MAX_TEXTURE_DIMENSION
        )

        if (
            textureWidth.isFinite() &&
            uvX.isFinite() &&
            uvWidth.isFinite() &&
            uvX + uvWidth > textureWidth
        ) {
            issues += "UV-область выходит за пределы текстуры по X."
        }

        if (
            textureHeight.isFinite() &&
            uvY.isFinite() &&
            uvHeight.isFinite() &&
            uvY + uvHeight > textureHeight
        ) {
            issues += "UV-область выходит за пределы текстуры по Y."
        }

        checkRange(issues, "Красный канал", colorR, 0f, 1f)
        checkRange(issues, "Зелёный канал", colorG, 0f, 1f)
        checkRange(issues, "Синий канал", colorB, 0f, 1f)
        checkRange(issues, "Альфа-канал", colorA, 0f, 1f)

        if (
            facingMode.isBlank() ||
            facingMode.length > 64 ||
            facingMode.any(Char::isWhitespace)
        ) {
            issues += "Некорректный facing_camera_mode."
        }

        validateExpression(
            issues,
            "Время жизни",
            particleLifetimeExpression
        )

        validateExpression(
            issues,
            "Начальная скорость",
            initialSpeedExpression
        )

        validateExpression(
            issues,
            "Ускорение X",
            accelerationExpressionX
        )

        validateExpression(
            issues,
            "Ускорение Y",
            accelerationExpressionY
        )

        validateExpression(
            issues,
            "Ускорение Z",
            accelerationExpressionZ
        )

        validateExpression(
            issues,
            "Размер X",
            sizeExpressionX
        )

        validateExpression(
            issues,
            "Размер Y",
            sizeExpressionY
        )

        return issues
    }

    private fun validateExpression(
        issues: MutableList<String>,
        label: String,
        expression: String?
    ) {
        if (expression == null) return

        if (
            expression.length > MAX_EXPRESSION_LENGTH ||
            '\n' in expression ||
            '\r' in expression
        ) {
            issues +=
                "Molang-выражение '$label' слишком длинное или содержит перевод строки."
        }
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
        const val MAX_PARTICLES = 10_000
        const val MAX_SPAWN_RATE = 2_000f
        const val MAX_LIFETIME = 3_600f
        const val MAX_POSITION = 1_000f
        const val MAX_SPEED = 1_000f
        const val MAX_ACCELERATION = 1_000f
        const val MIN_PARTICLE_SIZE = 0.02f
        const val MAX_PARTICLE_SIZE = 2f
        const val MAX_TEXTURE_DIMENSION = 8_192f
        const val MAX_EXPRESSION_LENGTH = 256

        private val IDENTIFIER_PATTERN =
            Regex(
                "^[a-z0-9][a-z0-9_.-]{0,63}:" +
                        "[a-z0-9][a-z0-9_.-]{0,63}$"
            )

        private val RESOURCE_PART_PATTERN =
            Regex("^[a-z0-9_./:-]{1,128}$")

        private val RESOURCE_LOCATION_PATTERN =
            Regex("^(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+$")

        private val RESERVED_NAMES = setOf(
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

        fun isValidIdentifier(
            value: String
        ): Boolean {
            if (!IDENTIFIER_PATTERN.matches(value)) {
                return false
            }

            val name = value.substringAfter(':')

            return name.lowercase() !in RESERVED_NAMES &&
                    !name.endsWith('.')
        }

        private fun isValidResourceLocation(
            value: String
        ): Boolean {
            if (!RESOURCE_LOCATION_PATTERN.matches(value)) {
                return false
            }

            if (
                value.startsWith("/") ||
                value.endsWith("/") ||
                "\\" in value ||
                "//" in value
            ) {
                return false
            }

            return value.split('/').none {
                it == "." || it == ".."
            }
        }

        /**
         * Создаёт новую частицу.
         *
         * Если namespace не указан, используется scriptfx.
         */
        fun create(
            id: String,
            namespace: String = "scriptfx"
        ): ParticleDefinition {
            val cleanId = id.trim()

            val identifier = if (':' in cleanId) {
                cleanId
            } else {
                "$namespace:$cleanId"
            }

            return ParticleDefinition(
                identifier = identifier
            )
        }
    }
}