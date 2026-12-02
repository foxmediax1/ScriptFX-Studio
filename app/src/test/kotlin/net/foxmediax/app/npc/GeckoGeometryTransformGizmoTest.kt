package net.foxmediax.app.npc

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryTransformGizmoTest {

    @Test
    fun `transformed cube exposes world pivot and parent local axes`() {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.gizmo_test"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0],
                      "rotation": [0, 90, 0]
                    },
                    {
                      "name": "body",
                      "parent": "root",
                      "pivot": [0, 0, 0],
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "pivot": [1, 1, 1],
                          "rotation": [0, 0, 90],
                          "uv": [0, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val geometry = GeckoGeometryLoader.parse(source)
            .geometries
            .single()

        val transformed = GeckoGeometryTransform.transform(geometry)
            .single()

        assertVecEquals(
            expected = Vec3(1f, 1f, -1f),
            actual = transformed.pivot
        )

        // Оси Origin/Rotation остаются в системе координат кости.
        // Поворот самого куба не должен менять эти оси.
        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = transformed.axisX
        )

        assertVecEquals(
            expected = Vec3(0f, 1f, 0f),
            actual = transformed.axisY
        )

        assertVecEquals(
            expected = Vec3(1f, 0f, 0f),
            actual = transformed.axisZ
        )
    }

    @Test
    fun `unrotated bone exposes standard gizmo axes`() {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.gizmo_axes"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [0, 0]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val geometry = GeckoGeometryLoader.parse(source)
            .geometries
            .single()

        val transformed = GeckoGeometryTransform.transform(geometry)
            .single()

        assertVecEquals(
            expected = Vec3(1f, 1f, 1f),
            actual = transformed.pivot
        )

        assertVecEquals(
            expected = Vec3(1f, 0f, 0f),
            actual = transformed.axisX
        )

        assertVecEquals(
            expected = Vec3(0f, 1f, 0f),
            actual = transformed.axisY
        )

        assertVecEquals(
            expected = Vec3(0f, 0f, 1f),
            actual = transformed.axisZ
        )
    }

    private fun assertVecEquals(
        expected: Vec3,
        actual: Vec3
    ) {
        val epsilon = 0.0001f

        assertTrue(
            abs(expected.x - actual.x) < epsilon,
            "Ожидался X=${expected.x}, получен X=${actual.x}"
        )

        assertTrue(
            abs(expected.y - actual.y) < epsilon,
            "Ожидался Y=${expected.y}, получен Y=${actual.y}"
        )

        assertTrue(
            abs(expected.z - actual.z) < epsilon,
            "Ожидался Z=${expected.z}, получен Z=${actual.z}"
        )
    }
}