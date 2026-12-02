
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoUvMapper.Face

class GeckoUvMapperTest {

    @Test
    fun `maps standard box uv layout`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = "[4, 5]"
        )

        val faces = GeckoUvMapper.resolve(cube)

        assertEquals(6, faces.size)

        assertFace(
            faces[Face.EAST],
            uv = Vec2(4f, 7f),
            size = Vec2(2f, 12f)
        )

        assertFace(
            faces[Face.WEST],
            uv = Vec2(14f, 7f),
            size = Vec2(2f, 12f)
        )

        assertFace(
            faces[Face.UP],
            uv = Vec2(14f, 7f),
            size = Vec2(-8f, -2f)
        )

        assertFace(
            faces[Face.DOWN],
            uv = Vec2(22f, 5f),
            size = Vec2(-8f, 2f)
        )

        assertFace(
            faces[Face.SOUTH],
            uv = Vec2(16f, 7f),
            size = Vec2(8f, 12f)
        )

        assertFace(
            faces[Face.NORTH],
            uv = Vec2(6f, 7f),
            size = Vec2(8f, 12f)
        )
    }

    @Test
    fun `mirrors box uv and swaps east west faces`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = "[4, 5]",
            cubeMirror = true
        )

        val faces = GeckoUvMapper.resolve(cube)

        assertEquals(6, faces.size)

        assertFace(
            faces[Face.EAST],
            uv = Vec2(16f, 7f),
            size = Vec2(-2f, 12f)
        )

        assertFace(
            faces[Face.WEST],
            uv = Vec2(6f, 7f),
            size = Vec2(-2f, 12f)
        )

        assertFace(
            faces[Face.UP],
            uv = Vec2(6f, 7f),
            size = Vec2(8f, -2f)
        )

        assertFace(
            faces[Face.DOWN],
            uv = Vec2(14f, 5f),
            size = Vec2(8f, 2f)
        )

        assertFace(
            faces[Face.SOUTH],
            uv = Vec2(24f, 7f),
            size = Vec2(-8f, 12f)
        )

        assertFace(
            faces[Face.NORTH],
            uv = Vec2(14f, 7f),
            size = Vec2(-8f, 12f)
        )
    }

    @Test
    fun `inherits mirror from bone when cube does not override it`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = "[4, 5]",
            boneMirror = true
        )

        assertTrue(cube.mirror)

        val faces = GeckoUvMapper.resolve(cube)

        assertFace(
            faces[Face.EAST],
            uv = Vec2(16f, 7f),
            size = Vec2(-2f, 12f)
        )
    }

    @Test
    fun `explicit cube false overrides bone mirror`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = "[4, 5]",
            boneMirror = true,
            cubeMirror = false
        )

        assertFalse(cube.mirror)

        val faces = GeckoUvMapper.resolve(cube)

        assertFace(
            faces[Face.EAST],
            uv = Vec2(4f, 7f),
            size = Vec2(2f, 12f)
        )
    }

    @Test
    fun `explicit cube true overrides bone mirror false`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = "[4, 5]",
            boneMirror = false,
            cubeMirror = true
        )

        assertTrue(cube.mirror)

        val faces = GeckoUvMapper.resolve(cube)

        assertFace(
            faces[Face.WEST],
            uv = Vec2(6f, 7f),
            size = Vec2(-2f, 12f)
        )
    }

    @Test
    fun `maps only explicitly defined per face uv`() {
        val cube = parseCube(
            size = "[4, 8, 2]",
            uv = """
                {
                  "north": {
                    "uv": [1, 2],
                    "uv_size": [4, 8]
                  },
                  "east": {
                    "uv": [9, 2],
                    "uv_size": [2, 8]
                  }
                }
            """.trimIndent()
        )

        val faces = GeckoUvMapper.resolve(cube)

        assertEquals(2, faces.size)
        assertTrue(Face.NORTH in faces)
        assertTrue(Face.EAST in faces)
        assertFalse(Face.SOUTH in faces)
        assertFalse(Face.WEST in faces)
        assertFalse(Face.UP in faces)
        assertFalse(Face.DOWN in faces)
    }

    @Test
    fun `rotates face uv corners clockwise`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = """
                {
                  "north": {
                    "uv": [4, 5],
                    "uv_size": [8, 12],
                    "uv_rotation": 90
                  }
                }
            """.trimIndent()
        )

        val corners = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(cube).getValue(Face.NORTH)
        )

        assertEquals(
            listOf(
                Vec2(4f, 5f),
                Vec2(4f, 17f),
                Vec2(12f, 17f),
                Vec2(12f, 5f)
            ),
            corners
        )
    }

    @Test
    fun `defaults per face uv size from cube dimensions`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = """
                {
                  "north": {
                    "uv": [0, 0]
                  },
                  "east": {
                    "uv": [12, 0]
                  },
                  "up": {
                    "uv": [20, 0]
                  }
                }
            """.trimIndent()
        )

        val faces = GeckoUvMapper.resolve(cube)

        assertEquals(
            Vec2(8f, 12f),
            faces.getValue(Face.NORTH).uvSize
        )

        assertEquals(
            Vec2(2f, 12f),
            faces.getValue(Face.EAST).uvSize
        )

        assertEquals(
            Vec2(8f, 2f),
            faces.getValue(Face.UP).uvSize
        )
    }

    @Test
    fun `supports negative uv size`() {
        val cube = parseCube(
            size = "[8, 12, 2]",
            uv = """
                {
                  "down": {
                    "uv": [14, 7],
                    "uv_size": [8, -2]
                  }
                }
            """.trimIndent()
        )

        val corners = GeckoUvMapper.corners(
            GeckoUvMapper.resolve(cube).getValue(Face.DOWN)
        )

        assertEquals(
            listOf(
                Vec2(14f, 5f),
                Vec2(22f, 5f),
                Vec2(22f, 7f),
                Vec2(14f, 7f)
            ),
            corners
        )
    }

    @Test
    fun `rejects unsupported uv rotation`() {
        assertFailsWith<IllegalArgumentException> {
            parseCube(
                size = "[2, 2, 2]",
                uv = """
                    {
                      "north": {
                        "uv": [0, 0],
                        "uv_rotation": 45
                      }
                    }
                """.trimIndent()
            )
        }
    }

    private fun parseCube(
        size: String,
        uv: String,
        boneMirror: Boolean? = null,
        cubeMirror: Boolean? = null
    ): GeckoGeometryLoader.Cube {
        val boneMirrorProperty = boneMirror?.let {
            "\"mirror\": $it,"
        }.orEmpty()

        val cubeMirrorProperty = cubeMirror?.let {
            "\"mirror\": $it,"
        }.orEmpty()

        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.uv_test"
                  },
                  "bones": [
                    {
                      "name": "root",
                      $boneMirrorProperty
                      "cubes": [
                        {
                          "origin": [0, 0, 0],
                          "size": $size,
                          $cubeMirrorProperty
                          "uv": $uv
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        return GeckoGeometryLoader.parse(source)
            .geometries
            .single()
            .bones
            .single()
            .cubes
            .single()
    }

    private fun assertFace(
        actual: GeckoUvMapper.FaceUv?,
        uv: Vec2,
        size: Vec2
    ) {
        assertEquals(uv, actual?.uv)
        assertEquals(size, actual?.uvSize)
    }
}
