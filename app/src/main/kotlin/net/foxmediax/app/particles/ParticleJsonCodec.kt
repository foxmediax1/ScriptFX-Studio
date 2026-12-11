package net.foxmediax.app.particles

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object ParticleJsonCodec {

    private const val RATE_STEADY =
        "minecraft:emitter_rate_steady"

    private const val RATE_INSTANT =
        "minecraft:emitter_rate_instant"

    private const val RATE_MANUAL =
        "minecraft:emitter_rate_manual"

    private const val LIFETIME_ONCE =
        "minecraft:emitter_lifetime_once"

    private const val LIFETIME_LOOPING =
        "minecraft:emitter_lifetime_looping"

    private const val SHAPE_POINT =
        "minecraft:emitter_shape_point"

    private const val SHAPE_BOX =
        "minecraft:emitter_shape_box"

    private const val SHAPE_SPHERE =
        "minecraft:emitter_shape_sphere"

    private const val SHAPE_DISC =
        "minecraft:emitter_shape_disc"

    private const val PARTICLE_LIFETIME =
        "minecraft:particle_lifetime_expression"

    private const val PARTICLE_SPEED =
        "minecraft:particle_initial_speed"

    private const val PARTICLE_MOTION =
        "minecraft:particle_motion_dynamic"

    private const val PARTICLE_BILLBOARD =
        "minecraft:particle_appearance_billboard"

    private const val PARTICLE_TINTING =
        "minecraft:particle_appearance_tinting"

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private data class ScalarValue(
        val number: Float,
        val expression: String?
    )

    /**
     * Загружает Snowstorm JSON.
     *
     * sourceRelativePath задаётся хранилищем и нужен для безопасного
     * последующего сохранения именно исходного файла.
     */
    fun decode(
        content: String,
        sourceRelativePath: String? = null
    ): ParticleDefinition {
        try {
            val root = json.parseToJsonElement(content) as? JsonObject
                ?: throw IllegalArgumentException(
                    "Корень JSON должен быть объектом."
                )

            val particleEffect =
                root.objectValue("particle_effect")
                    ?: throw IllegalArgumentException(
                        "В JSON отсутствует particle_effect."
                    )

            val description =
                particleEffect.objectValue("description")
                    ?: throw IllegalArgumentException(
                        "В particle_effect отсутствует description."
                    )

            val identifier = description.stringValue("identifier")
                ?: throw IllegalArgumentException(
                    "В description отсутствует identifier."
                )

            val render = description.objectValue(
                "basic_render_parameters"
            )

            val components =
                particleEffect.objectValue("components")
                    ?: JsonObject(emptyMap())

            var rateMode = ParticleRateMode.STEADY
            var particleCount = 10
            var spawnRate = 10f
            var maxParticles = 200

            components.objectValue(RATE_STEADY)?.let { steady ->
                rateMode = ParticleRateMode.STEADY
                spawnRate = steady.floatValue(
                    "spawn_rate",
                    10f
                )
                maxParticles = steady.floatValue(
                    "max_particles",
                    200f
                ).toInt()
            }

            components.objectValue(RATE_INSTANT)?.let { instant ->
                rateMode = ParticleRateMode.BURST

                particleCount = instant.floatValue(
                    "particle_count",
                    10f
                ).toInt()

                spawnRate = particleCount.toFloat()
                maxParticles = particleCount.coerceAtLeast(1)
            }

            // Runtime ScriptFX также поддерживает manual как мгновенный выброс.
            components.objectValue(RATE_MANUAL)?.let { manual ->
                rateMode = ParticleRateMode.BURST

                particleCount = manual.floatValue(
                    "max_particles",
                    50f
                ).toInt()

                spawnRate = particleCount.toFloat()
                maxParticles = particleCount.coerceAtLeast(1)
            }

            var emitterLifetimeMode =
                ParticleEmitterLifetimeMode.ONCE

            var emitterActiveTime = 1f

            components.objectValue(LIFETIME_ONCE)?.let { once ->
                emitterLifetimeMode =
                    ParticleEmitterLifetimeMode.ONCE

                emitterActiveTime = once.floatValue(
                    "active_time",
                    1f
                )
            }

            components.objectValue(LIFETIME_LOOPING)?.let { looping ->
                emitterLifetimeMode =
                    ParticleEmitterLifetimeMode.LOOPING

                emitterActiveTime = looping.floatValue(
                    "active_time",
                    1f
                )
            }

            var shapeKind = ParticleShapeKind.POINT

            var offsetX = 0f
            var offsetY = 0f
            var offsetZ = 0f

            var halfWidth = 0.5f
            var halfHeight = 0.5f
            var halfDepth = 0.5f

            var shapeRadius = 1f

            components.objectValue(SHAPE_POINT)?.let { point ->
                shapeKind = ParticleShapeKind.POINT

                val offset = point.floatVector(
                    "offset",
                    3,
                    0f
                )

                offsetX = offset[0]
                offsetY = offset[1]
                offsetZ = offset[2]
            }

            components.objectValue(SHAPE_BOX)?.let { box ->
                shapeKind = ParticleShapeKind.BOX

                val offset = box.floatVector(
                    "offset",
                    3,
                    0f
                )

                val half = box.floatVector(
                    "half_dimensions",
                    3,
                    0.5f
                )

                offsetX = offset[0]
                offsetY = offset[1]
                offsetZ = offset[2]

                halfWidth = half[0]
                halfHeight = half[1]
                halfDepth = half[2]
            }

            components.objectValue(SHAPE_SPHERE)?.let { sphere ->
                shapeKind = ParticleShapeKind.SPHERE

                val offset = sphere.floatVector(
                    "offset",
                    3,
                    0f
                )

                offsetX = offset[0]
                offsetY = offset[1]
                offsetZ = offset[2]

                shapeRadius = sphere.floatValue(
                    "radius",
                    1f
                )
            }

            components.objectValue(SHAPE_DISC)?.let { disc ->
                shapeKind = ParticleShapeKind.DISC

                val offset = disc.floatVector(
                    "offset",
                    3,
                    0f
                )

                offsetX = offset[0]
                offsetY = offset[1]
                offsetZ = offset[2]

                shapeRadius = disc.floatValue(
                    "radius",
                    1f
                )
            }

            val lifetimeElement =
                components.objectValue(PARTICLE_LIFETIME)
                    ?.get("max_lifetime")

            val lifetime = readScalar(
                lifetimeElement,
                1f
            )

            val speed = readScalar(
                components[PARTICLE_SPEED],
                0f
            )

            val acceleration = components
                .objectValue(PARTICLE_MOTION)
                ?.get("linear_acceleration")

            val accelerationX = readArrayScalar(
                acceleration,
                0,
                0f
            )

            val accelerationY = readArrayScalar(
                acceleration,
                1,
                0f
            )

            val accelerationZ = readArrayScalar(
                acceleration,
                2,
                0f
            )

            val billboard =
                components.objectValue(PARTICLE_BILLBOARD)

            val size = billboard?.get("size")

            val sizeX = readArrayScalar(
                size,
                0,
                0.2f
            )

            val sizeY = readArrayScalar(
                size,
                1,
                0.2f
            )

            val facingMode = billboard?.stringValue(
                "facing_camera_mode"
            ) ?: "rotate_xyz"

            val uv = billboard?.objectValue("uv")

            val textureWidth = uv?.floatValue(
                "texture_width",
                128f
            ) ?: 128f

            val textureHeight = uv?.floatValue(
                "texture_height",
                128f
            ) ?: 128f

            val uvPosition = uv?.floatVector(
                "uv",
                2,
                0f
            ) ?: floatArrayOf(0f, 0f)

            val uvSize = uv?.floatVector(
                "uv_size",
                2,
                8f
            ) ?: floatArrayOf(8f, 8f)

            val tint = components
                .objectValue(PARTICLE_TINTING)
                ?.get("color")

            val color = readFloatVector(
                tint,
                4,
                1f
            )

            val definition = ParticleDefinition(
                identifier = identifier,

                material = render?.stringValue("material")
                    ?: "particles_alpha",

                texture = render?.stringValue("texture")
                    ?: "minecraft:textures/particle/particles",

                rateMode = rateMode,
                particleCount = particleCount,
                spawnRate = spawnRate,
                maxParticles = maxParticles,

                emitterLifetimeMode = emitterLifetimeMode,
                emitterActiveTime = emitterActiveTime,

                shapeKind = shapeKind,

                offsetX = offsetX,
                offsetY = offsetY,
                offsetZ = offsetZ,

                halfWidth = halfWidth,
                halfHeight = halfHeight,
                halfDepth = halfDepth,

                shapeRadius = shapeRadius,

                particleLifetime = lifetime.number,
                particleLifetimeExpression = lifetime.expression,

                initialSpeed = speed.number,
                initialSpeedExpression = speed.expression,

                accelerationX = accelerationX.number,
                accelerationY = accelerationY.number,
                accelerationZ = accelerationZ.number,

                accelerationExpressionX = accelerationX.expression,
                accelerationExpressionY = accelerationY.expression,
                accelerationExpressionZ = accelerationZ.expression,

                sizeX = sizeX.number,
                sizeY = sizeY.number,

                sizeExpressionX = sizeX.expression,
                sizeExpressionY = sizeY.expression,

                uvX = uvPosition[0],
                uvY = uvPosition[1],
                uvWidth = uvSize[0],
                uvHeight = uvSize[1],

                textureWidth = textureWidth,
                textureHeight = textureHeight,

                colorR = color[0],
                colorG = color[1],
                colorB = color[2],
                colorA = color[3],

                facingMode = facingMode,

                sourceRelativePath = sourceRelativePath,
                sourceContent = content,
                sourceIdentifier = identifier
            )

            val issues = definition.validationIssues()

            require(issues.isEmpty()) {
                issues.joinToString("\n")
            }

            return definition
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException(
                "Не удалось прочитать Snowstorm particle JSON: " +
                        (error.message ?: "неизвестная ошибка"),
                error
            )
        }
    }

    /**
     * Сериализует модель обратно в Snowstorm JSON.
     *
     * Исходный документ используется как основа.
     * Неизвестные компоненты и дополнительные поля сохраняются.
     */
    fun encode(
        definition: ParticleDefinition
    ): String {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        val root = definition.sourceContent
            ?.let {
                json.parseToJsonElement(it) as? JsonObject
                    ?: throw IllegalArgumentException(
                        "Исходный JSON частицы повреждён."
                    )
            }

        val rootMap = root?.toMutableMap()
            ?: linkedMapOf()

        if (rootMap["format_version"] == null) {
            rootMap["format_version"] =
                JsonPrimitive("1.10.0")
        }

        val previousEffect =
            rootMap["particle_effect"] as? JsonObject

        val effectMap = previousEffect?.toMutableMap()
            ?: linkedMapOf()

        val previousDescription =
            effectMap["description"] as? JsonObject

        val descriptionMap =
            previousDescription?.toMutableMap()
                ?: linkedMapOf()

        descriptionMap["identifier"] =
            JsonPrimitive(definition.identifier)

        val previousRender =
            descriptionMap["basic_render_parameters"] as? JsonObject

        val renderMap =
            previousRender?.toMutableMap()
                ?: linkedMapOf()

        renderMap["material"] =
            JsonPrimitive(definition.material)

        renderMap["texture"] =
            JsonPrimitive(definition.texture)

        descriptionMap["basic_render_parameters"] =
            JsonObject(renderMap)

        effectMap["description"] =
            JsonObject(descriptionMap)

        val previousComponents =
            effectMap["components"] as? JsonObject

        val componentsMap =
            previousComponents?.toMutableMap()
                ?: linkedMapOf()

        encodeRate(definition, componentsMap)
        encodeEmitterLifetime(definition, componentsMap)
        encodeEmitterShape(definition, componentsMap)

        encodeParticleLifetime(definition, componentsMap)
        encodeInitialSpeed(definition, componentsMap)
        encodeMotion(definition, componentsMap)
        encodeBillboard(definition, componentsMap)
        encodeTinting(definition, componentsMap)

        effectMap["components"] =
            JsonObject(componentsMap)

        rootMap["particle_effect"] =
            JsonObject(effectMap)

        return json.encodeToString(
            JsonElement.serializer(),
            JsonObject(rootMap)
        )
    }

    private fun encodeRate(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val key = when (definition.rateMode) {
            ParticleRateMode.BURST -> RATE_INSTANT
            ParticleRateMode.STEADY -> RATE_STEADY
        }

        val previous = components[key]

        components.remove(RATE_STEADY)
        components.remove(RATE_INSTANT)
        components.remove(RATE_MANUAL)

        val values = when (definition.rateMode) {
            ParticleRateMode.BURST -> mapOf(
                "particle_count" to JsonPrimitive(
                    definition.particleCount
                )
            )

            ParticleRateMode.STEADY -> mapOf(
                "spawn_rate" to JsonPrimitive(
                    definition.spawnRate
                ),
                "max_particles" to JsonPrimitive(
                    definition.maxParticles
                )
            )
        }

        components[key] =
            mergeObject(previous, values)
    }

    private fun encodeEmitterLifetime(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val key = when (definition.emitterLifetimeMode) {
            ParticleEmitterLifetimeMode.ONCE -> LIFETIME_ONCE
            ParticleEmitterLifetimeMode.LOOPING -> LIFETIME_LOOPING
        }

        val previous = components[key]

        components.remove(LIFETIME_ONCE)
        components.remove(LIFETIME_LOOPING)

        components[key] = mergeObject(
            previous,
            mapOf(
                "active_time" to JsonPrimitive(
                    definition.emitterActiveTime
                )
            )
        )
    }

    private fun encodeEmitterShape(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val key = when (definition.shapeKind) {
            ParticleShapeKind.POINT -> SHAPE_POINT
            ParticleShapeKind.BOX -> SHAPE_BOX
            ParticleShapeKind.SPHERE -> SHAPE_SPHERE
            ParticleShapeKind.DISC -> SHAPE_DISC
        }

        val previous = components[key]

        components.remove(SHAPE_POINT)
        components.remove(SHAPE_BOX)
        components.remove(SHAPE_SPHERE)
        components.remove(SHAPE_DISC)

        val values = when (definition.shapeKind) {
            ParticleShapeKind.POINT -> mapOf(
                "offset" to jsonArray(
                    definition.offsetX,
                    definition.offsetY,
                    definition.offsetZ
                )
            )

            ParticleShapeKind.BOX -> mapOf(
                "offset" to jsonArray(
                    definition.offsetX,
                    definition.offsetY,
                    definition.offsetZ
                ),
                "half_dimensions" to jsonArray(
                    definition.halfWidth,
                    definition.halfHeight,
                    definition.halfDepth
                )
            )

            ParticleShapeKind.SPHERE,
            ParticleShapeKind.DISC -> mapOf(
                "offset" to jsonArray(
                    definition.offsetX,
                    definition.offsetY,
                    definition.offsetZ
                ),
                "radius" to JsonPrimitive(
                    definition.shapeRadius
                )
            )
        }

        components[key] =
            mergeObject(previous, values)
    }

    private fun encodeParticleLifetime(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val previous = components[PARTICLE_LIFETIME]

        components[PARTICLE_LIFETIME] = mergeObject(
            previous,
            mapOf(
                "max_lifetime" to scalar(
                    definition.particleLifetime,
                    definition.particleLifetimeExpression
                )
            )
        )
    }

    private fun encodeInitialSpeed(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        components[PARTICLE_SPEED] = scalar(
            definition.initialSpeed,
            definition.initialSpeedExpression
        )
    }

    private fun encodeMotion(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val previous = components[PARTICLE_MOTION]

        components[PARTICLE_MOTION] = mergeObject(
            previous,
            mapOf(
                "linear_acceleration" to JsonArray(
                    listOf(
                        scalar(
                            definition.accelerationX,
                            definition.accelerationExpressionX
                        ),
                        scalar(
                            definition.accelerationY,
                            definition.accelerationExpressionY
                        ),
                        scalar(
                            definition.accelerationZ,
                            definition.accelerationExpressionZ
                        )
                    )
                )
            )
        )
    }

    private fun encodeBillboard(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val previous = components[PARTICLE_BILLBOARD] as? JsonObject

        val billboardMap = previous?.toMutableMap()
            ?: linkedMapOf()

        billboardMap["size"] = JsonArray(
            listOf(
                scalar(
                    definition.sizeX,
                    definition.sizeExpressionX
                ),
                scalar(
                    definition.sizeY,
                    definition.sizeExpressionY
                )
            )
        )

        billboardMap["facing_camera_mode"] =
            JsonPrimitive(definition.facingMode)

        val previousUv =
            billboardMap["uv"] as? JsonObject

        val uvMap = previousUv?.toMutableMap()
            ?: linkedMapOf()

        uvMap["texture_width"] =
            JsonPrimitive(definition.textureWidth)

        uvMap["texture_height"] =
            JsonPrimitive(definition.textureHeight)

        uvMap["uv"] = jsonArray(
            definition.uvX,
            definition.uvY
        )

        uvMap["uv_size"] = jsonArray(
            definition.uvWidth,
            definition.uvHeight
        )

        billboardMap["uv"] =
            JsonObject(uvMap)

        components[PARTICLE_BILLBOARD] =
            JsonObject(billboardMap)
    }

    private fun encodeTinting(
        definition: ParticleDefinition,
        components: MutableMap<String, JsonElement>
    ) {
        val previous = components[PARTICLE_TINTING]

        components[PARTICLE_TINTING] = mergeObject(
            previous,
            mapOf(
                "color" to jsonArray(
                    definition.colorR,
                    definition.colorG,
                    definition.colorB,
                    definition.colorA
                )
            )
        )
    }

    private fun mergeObject(
        previous: JsonElement?,
        updates: Map<String, JsonElement>
    ): JsonObject {
        val result =
            (previous as? JsonObject)?.toMutableMap()
                ?: linkedMapOf()

        result.putAll(updates)

        return JsonObject(result)
    }

    private fun scalar(
        number: Float,
        expression: String?
    ): JsonElement {
        val normalized = expression
            ?.takeIf { it.isNotBlank() }

        return if (normalized != null) {
            JsonPrimitive(normalized)
        } else {
            JsonPrimitive(number)
        }
    }

    private fun jsonArray(
        vararg values: Float
    ): JsonArray =
        JsonArray(
            values.map(::JsonPrimitive)
        )

    private fun JsonObject.objectValue(
        key: String
    ): JsonObject? =
        this[key] as? JsonObject

    private fun JsonObject.stringValue(
        key: String
    ): String? =
        (this[key] as? JsonPrimitive)
            ?.content

    private fun JsonObject.floatValue(
        key: String,
        default: Float
    ): Float =
        (this[key] as? JsonPrimitive)
            ?.content
            ?.toFloatOrNull()
            ?: default

    private fun JsonObject.floatVector(
        key: String,
        size: Int,
        default: Float
    ): FloatArray {
        val array = this[key] as? JsonArray

        return FloatArray(size) { index ->
            array?.getOrNull(index)
                ?.let(::readNumber)
                ?: default
        }
    }

    private fun readFloatVector(
        element: JsonElement?,
        size: Int,
        default: Float
    ): FloatArray {
        val array = element as? JsonArray

        return FloatArray(size) { index ->
            array?.getOrNull(index)
                ?.let(::readNumber)
                ?: default
        }
    }

    private fun readArrayScalar(
        element: JsonElement?,
        index: Int,
        default: Float
    ): ScalarValue {
        val array = element as? JsonArray
            ?: return ScalarValue(default, null)

        return readScalar(
            array.getOrNull(index),
            default
        )
    }

    private fun readScalar(
        element: JsonElement?,
        default: Float
    ): ScalarValue {
        val primitive = element as? JsonPrimitive
            ?: return ScalarValue(default, null)

        val number = primitive.content.toFloatOrNull()

        if (number != null) {
            return ScalarValue(number, null)
        }

        if (primitive.isString) {
            return ScalarValue(
                number = default,
                expression = primitive.content
            )
        }

        return ScalarValue(default, null)
    }

    private fun readNumber(
        element: JsonElement
    ): Float? =
        (element as? JsonPrimitive)
            ?.content
            ?.toFloatOrNull()
}