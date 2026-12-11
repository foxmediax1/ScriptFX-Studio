package net.foxmediax.app.particles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ParticleDefinitionTest {

    @Test
    fun `new particle has valid default definition`() {
        val definition = ParticleDefinition.create("smoke")

        assertTrue(
            definition.validationIssues().isEmpty(),
            definition.validationIssues().joinToString("\n")
        )

        assertEquals(
            "scriptfx:smoke",
            definition.identifier
        )

        assertEquals(
            ParticleRateMode.BURST,
            definition.rateMode
        )

        assertEquals(40, definition.particleCount)
        assertEquals(1.2f, definition.particleLifetime)
    }

    @Test
    fun `valid custom namespace is accepted`() {
        val definition = ParticleDefinition.create(
            id = "spark",
            namespace = "my_pack"
        )

        assertTrue(definition.validationIssues().isEmpty())
        assertEquals("my_pack:spark", definition.identifier)
    }

    @Test
    fun `full identifier is preserved`() {
        val definition = ParticleDefinition.create(
            "custom:spark"
        )

        assertEquals(
            "custom:spark",
            definition.identifier
        )
    }

    @Test
    fun `invalid identifier is rejected`() {
        val invalidIds = listOf(
            "../smoke",
            "scriptfx:../smoke",
            "ScriptFX:smoke",
            "scriptfx:",
            ":smoke",
            "scriptfx:smoke/other",
            "scriptfx:con"
        )

        invalidIds.forEach { id ->
            val definition = ParticleDefinition(
                identifier = id
            )

            assertFalse(
                definition.validationIssues().isEmpty(),
                "Ожидалась ошибка для ID '$id'."
            )
        }
    }

    @Test
    fun `burst count is limited`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            particleCount = 0
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Burst")
            }
        )
    }

    @Test
    fun `steady mode validates rate and maximum particles`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            rateMode = ParticleRateMode.STEADY,
            spawnRate = 0f,
            maxParticles = ParticleDefinition.MAX_PARTICLES + 1
        )

        val issues = definition.validationIssues()

        assertTrue(
            issues.any {
                it.contains("частота", ignoreCase = true)
            }
        )

        assertTrue(
            issues.any {
                it.contains("Максимальное количество")
            }
        )
    }

    @Test
    fun `non finite values are rejected`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            accelerationY = Float.NaN,
            initialSpeed = Float.POSITIVE_INFINITY
        )

        val issues = definition.validationIssues()

        assertTrue(issues.any { it.contains("Ускорение Y") })
        assertTrue(issues.any { it.contains("Начальная скорость") })
    }

    @Test
    fun `particle size is limited to runtime range`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            sizeX = 3f
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Размер частицы X")
            }
        )
    }

    @Test
    fun `uv must stay inside texture`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            textureWidth = 64f,
            uvX = 60f,
            uvWidth = 8f
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("UV-область выходит за пределы текстуры по X")
            }
        )
    }

    @Test
    fun `Molang expression cannot contain line breaks`() {
        val definition = ParticleDefinition.create(
            "smoke"
        ).copy(
            particleLifetimeExpression = "query.life_time\nquery.life_time"
        )

        assertTrue(
            definition.validationIssues().any {
                it.contains("Molang-выражение")
            }
        )
    }

    @Test
    fun `sphere and disc require positive radius`() {
        val sphere = ParticleDefinition.create(
            "sphere"
        ).copy(
            shapeKind = ParticleShapeKind.SPHERE,
            shapeRadius = 0f
        )

        val disc = ParticleDefinition.create(
            "disc"
        ).copy(
            shapeKind = ParticleShapeKind.DISC,
            shapeRadius = -1f
        )

        assertTrue(
            sphere.validationIssues().any {
                it.contains("Радиус")
            }
        )

        assertTrue(
            disc.validationIssues().any {
                it.contains("Радиус")
            }
        )
    }
}