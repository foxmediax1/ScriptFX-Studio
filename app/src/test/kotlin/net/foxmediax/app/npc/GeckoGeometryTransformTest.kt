package net.foxmediax.app.npc

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryTransformTest {

    @Test
    fun `parent bone rotation is applied to child cube`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "pivot": [0, 0, 0],
              "rotation": [0, 90, 0]
            }
            """,
            """
            {
              "name": "body",
              "parent": "root",
              "pivot": [0, 0, 0],
              "cubes": [
                {
                  "origin": [1, 0, 0],
                  "size": [1, 1, 1],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertEquals(1, transformed.size)
        assertEquals("body", transformed.single().boneName)

        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = transformed.single().vertices[0]
        )
    }

    @Test
    fun `child rotation is composed with parent rotation`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "pivot": [0, 0, 0],
              "rotation": [0, 90, 0]
            }
            """,
            """
            {
              "name": "arm",
              "parent": "root",
              "pivot": [1, 0, 0],
              "rotation": [0, 0, 90],
              "cubes": [
                {
                  "origin": [1, 0, 0],
                  "size": [2, 2, 2],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)
        val vertex = transformed.single().vertices[1]

        assertVecEquals(
            expected = Vec3(0f, 2f, -1f),
            actual = vertex
        )
    }

    @Test
    fun `cube rotation uses its center when pivot is omitted`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "cubes": [
                {
                  "origin": [0, 0, 0],
                  "size": [2, 2, 2],
                  "rotation": [0, 0, 90],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertVecEquals(
            expected = Vec3(2f, 0f, 0f),
            actual = transformed.single().vertices[0]
        )
    }

    @Test
    fun `cube rotation uses explicit pivot`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "cubes": [
                {
                  "origin": [1, 0, 0],
                  "size": [1, 1, 1],
                  "pivot": [0, 0, 0],
                  "rotation": [0, 90, 0],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertVecEquals(
            expected = Vec3(0f, 0f, -1f),
            actual = transformed.single().vertices[0]
        )
    }

    @Test
    fun `bone rotations are applied in x then y then z order`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "pivot": [0, 0, 0],
              "rotation": [90, 90, 0],
              "cubes": [
                {
                  "origin": [0, 1, 0],
                  "size": [0, 0, 0],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertVecEquals(
            expected = Vec3(1f, 0f, 0f),
            actual = transformed.single().vertices[0]
        )
    }

    @Test
    fun `bone inflate is inherited by cubes`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "inflate": 1,
              "cubes": [
                {
                  "origin": [0, 0, 0],
                  "size": [2, 2, 2],
                  "uv": [0, 0]
                },
                {
                  "origin": [10, 0, 0],
                  "size": [2, 2, 2],
                  "inflate": 0,
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertEquals(2, transformed.size)

        assertVecEquals(
            expected = Vec3(-1f, -1f, -1f),
            actual = transformed[0].vertices[0]
        )

        // Explicit cube inflate = 0 overrides the bone's inflate = 1.
        assertVecEquals(
            expected = Vec3(10f, 0f, 0f),
            actual = transformed[1].vertices[0]
        )
    }

    @Test
    fun `cube inflate overrides bone inflate`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "inflate": 1,
              "cubes": [
                {
                  "origin": [0, 0, 0],
                  "size": [2, 2, 2],
                  "inflate": 0.5,
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertVecEquals(
            expected = Vec3(-0.5f, -0.5f, -0.5f),
            actual = transformed.single().vertices[0]
        )
    }

    @Test
    fun `unrotated geometry keeps original coordinates`() {
        val geometry = geometry(
            """
            {
              "name": "root",
              "cubes": [
                {
                  "origin": [-2, 3, -4],
                  "size": [4, 5, 6],
                  "uv": [0, 0]
                }
              ]
            }
            """
        )

        val transformed = GeckoGeometryTransform.transform(geometry)

        assertVecEquals(
            expected = Vec3(-2f, 3f, -4f),
            actual = transformed.single().vertices[0]
        )

        assertVecEquals(
            expected = Vec3(2f, 8f, 2f),
            actual = transformed.single().vertices[6]
        )
    }

    private fun geometry(
        vararg bones: String
    ): GeckoGeometryLoader.Geometry {
        val bonesJson = bones.joinToString(",")

        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.transform_test"
                  },
                  "bones": [
                    $bonesJson
                  ]
                }
              ]
            }
        """.trimIndent()

        return GeckoGeometryLoader.parse(source)
            .geometries
            .single()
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