package net.foxmediax.app.particles

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ParticleJsonCodecTest {

    @Test
    fun `default particle produces runtime compatible Snowstorm JSON`() {
        val definition = ParticleDefinition.create("smoke")

        val content = ParticleJsonCodec.encode(definition)

        val root = Json.parseToJsonElement(content).jsonObject
        val effect = root["particle_effect"]!!.jsonObject
        val description = effect["description"]!!.jsonObject
        val components = effect["components"]!!.jsonObject

        assertEquals(
            "1.10.0",
            root["format_version"]!!.jsonPrimitive.content
        )

        assertEquals(
            "scriptfx:smoke",
            description["identifier"]!!.jsonPrimitive.content
        )

        assertTrue(
            "minecraft:emitter_rate_instant" in components
        )

        assertTrue(
            "minecraft:emitter_lifetime_once" in components
        )

        assertTrue(
            "minecraft:emitter_shape_point" in components
        )

        assertTrue(
            "minecraft:particle_lifetime_expression" in components
        )

        assertTrue(
            "minecraft:particle_initial_speed" in components
        )

        assertTrue(
            "minecraft:particle_motion_dynamic" in components
        )

        assertTrue(
            "minecraft:particle_appearance_billboard" in components
        )

        assertTrue(
            "minecraft:particle_appearance_tinting" in components
        )
    }

    @Test
    fun `burst definition survives encode and decode`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            rateMode = ParticleRateMode.BURST,
            particleCount = 75
        )

        val decoded = ParticleJsonCodec.decode(
            ParticleJsonCodec.encode(definition)
        )

        assertEquals(
            ParticleRateMode.BURST,
            decoded.rateMode
        )

        assertEquals(
            75,
            decoded.particleCount
        )
    }

    @Test
    fun `steady definition survives encode and decode`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            rateMode = ParticleRateMode.STEADY,
            spawnRate = 32f,
            maxParticles = 500
        )

        val decoded = ParticleJsonCodec.decode(
            ParticleJsonCodec.encode(definition)
        )

        assertEquals(
            ParticleRateMode.STEADY,
            decoded.rateMode
        )

        assertEquals(32f, decoded.spawnRate)
        assertEquals(500, decoded.maxParticles)
    }

    @Test
    fun `looping lifetime survives encode and decode`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            emitterLifetimeMode =
                ParticleEmitterLifetimeMode.LOOPING,
            emitterActiveTime = 5f
        )

        val decoded = ParticleJsonCodec.decode(
            ParticleJsonCodec.encode(definition)
        )

        assertEquals(
            ParticleEmitterLifetimeMode.LOOPING,
            decoded.emitterLifetimeMode
        )

        assertEquals(5f, decoded.emitterActiveTime)
    }

    @Test
    fun `all supported emitter shapes survive round trip`() {
        val shapes = listOf(
            ParticleShapeKind.POINT,
            ParticleShapeKind.BOX,
            ParticleShapeKind.SPHERE,
            ParticleShapeKind.DISC
        )

        shapes.forEach { shape ->
            val definition = ParticleDefinition.create(
                "shape_test"
            ).copy(
                shapeKind = shape,
                offsetX = 1f,
                offsetY = 2f,
                offsetZ = 3f,
                halfWidth = 2f,
                halfHeight = 3f,
                halfDepth = 4f,
                shapeRadius = 5f
            )

            val decoded = ParticleJsonCodec.decode(
                ParticleJsonCodec.encode(definition)
            )

            assertEquals(
                shape,
                decoded.shapeKind
            )

            assertEquals(1f, decoded.offsetX)
            assertEquals(2f, decoded.offsetY)
            assertEquals(3f, decoded.offsetZ)

            if (shape == ParticleShapeKind.BOX) {
                assertEquals(2f, decoded.halfWidth)
                assertEquals(3f, decoded.halfHeight)
                assertEquals(4f, decoded.halfDepth)
            }

            if (
                shape == ParticleShapeKind.SPHERE ||
                shape == ParticleShapeKind.DISC
            ) {
                assertEquals(5f, decoded.shapeRadius)
            }
        }
    }

    @Test
    fun `Molang expressions survive round trip`() {
        val definition = ParticleDefinition.create(
            "molang"
        ).copy(
            particleLifetimeExpression = "query.life_time + 1.0",
            initialSpeedExpression = "math.random(1.0, 3.0)",
            accelerationExpressionX = "query.time * 2.0",
            accelerationExpressionY = "variable.speed",
            sizeExpressionX = "math.sin(query.life_time)"
        )

        val decoded = ParticleJsonCodec.decode(
            ParticleJsonCodec.encode(definition)
        )

        assertEquals(
            "query.life_time + 1.0",
            decoded.particleLifetimeExpression
        )

        assertEquals(
            "math.random(1.0, 3.0)",
            decoded.initialSpeedExpression
        )

        assertEquals(
            "query.time * 2.0",
            decoded.accelerationExpressionX
        )

        assertEquals(
            "variable.speed",
            decoded.accelerationExpressionY
        )

        assertEquals(
            "math.sin(query.life_time)",
            decoded.sizeExpressionX
        )
    }

    @Test
    fun `unknown components survive editing`() {
        val original = """
            {
              "format_version": "1.10.0",
              "particle_effect": {
                "description": {
                  "identifier": "scriptfx:preserve",
                  "basic_render_parameters": {
                    "material": "particles_alpha",
                    "texture": "minecraft:textures/particle/particles"
                  },
                  "vendor_description": "keep-me"
                },
                "vendor_effect_field": {
                  "enabled": true
                },
                "components": {
                  "minecraft:emitter_rate_instant": {
                    "particle_count": 40
                  },
                  "minecraft:emitter_lifetime_once": {
                    "active_time": 1
                  },
                  "minecraft:emitter_shape_point": {
                    "offset": [0, 0, 0]
                  },
                  "minecraft:particle_lifetime_expression": {
                    "max_lifetime": 1.2
                  },
                  "minecraft:particle_initial_speed": 1.5,
                  "minecraft:particle_motion_dynamic": {
                    "linear_acceleration": [0, 1.5, 0]
                  },
                  "minecraft:particle_appearance_billboard": {
                    "size": [0.25, 0.25],
                    "facing_camera_mode": "rotate_xyz",
                    "uv": {
                      "texture_width": 128,
                      "texture_height": 128,
                      "uv": [0, 0],
                      "uv_size": [8, 8],
                      "flipbook": {
                        "max_frame": 4,
                        "stretch_to_lifetime": true
                      },
                      "vendor_uv_field": "keep-uv"
                    }
                  },
                  "minecraft:particle_appearance_tinting": {
                    "color": [1, 1, 1, 1]
                  },
                  "vendor:custom_component": {
                    "value": "keep-component"
                  }
                }
              }
            }
        """.trimIndent()

        val decoded = ParticleJsonCodec.decode(original)

        val edited = decoded.copy(
            colorR = 0.2f
        )

        val encoded = ParticleJsonCodec.encode(edited)

        val root = Json.parseToJsonElement(encoded).jsonObject
        val effect = root["particle_effect"]!!.jsonObject
        val description = effect["description"]!!.jsonObject
        val components = effect["components"]!!.jsonObject

        assertEquals(
            "keep-me",
            description["vendor_description"]!!.jsonPrimitive.content
        )

        assertEquals(
            true,
            effect["vendor_effect_field"]!!
                .jsonObject["enabled"]!!
                .jsonPrimitive.content.toBoolean()
        )

        assertEquals(
            "keep-component",
            components["vendor:custom_component"]!!
                .jsonObject["value"]!!
                .jsonPrimitive.content
        )

        val billboard = components[
            "minecraft:particle_appearance_billboard"
        ]!!.jsonObject

        val uv = billboard["uv"]!!.jsonObject

        assertEquals(
            "keep-uv",
            uv["vendor_uv_field"]!!.jsonPrimitive.content
        )

        assertNotNull(uv["flipbook"])
    }

    @Test
    fun `manual rate is normalized to burst mode`() {
        val content = """
            {
              "particle_effect": {
                "description": {
                  "identifier": "scriptfx:manual_test"
                },
                "components": {
                  "minecraft:emitter_rate_manual": {
                    "max_particles": 60
                  },
                  "minecraft:emitter_lifetime_once": {
                    "active_time": 1
                  }
                }
              }
            }
        """.trimIndent()

        val decoded = ParticleJsonCodec.decode(content)

        assertEquals(
            ParticleRateMode.BURST,
            decoded.rateMode
        )

        assertEquals(60, decoded.particleCount)

        val encoded = ParticleJsonCodec.encode(decoded)
        val components = Json.parseToJsonElement(encoded)
            .jsonObject["particle_effect"]!!
            .jsonObject["components"]!!
            .jsonObject

        assertTrue(
            "minecraft:emitter_rate_instant" in components
        )

        assertTrue(
            "minecraft:emitter_rate_manual" !in components
        )
    }

    @Test
    fun `invalid JSON is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ParticleJsonCodec.decode(
                """{"invalid":true}"""
            )
        }
    }

    @Test
    fun `invalid particle identifier is rejected`() {
        val content = """
            {
              "particle_effect": {
                "description": {
                  "identifier": "../outside"
                },
                "components": {}
              }
            }
        """.trimIndent()

        assertFailsWith<IllegalArgumentException> {
            ParticleJsonCodec.decode(content)
        }
    }
}