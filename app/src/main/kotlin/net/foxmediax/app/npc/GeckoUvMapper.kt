package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2

object GeckoUvMapper {

    enum class Face(val key: String) {
        NORTH("north"),
        SOUTH("south"),
        EAST("east"),
        WEST("west"),
        UP("up"),
        DOWN("down");

        companion object {
            fun fromKey(key: String): Face? =
                entries.firstOrNull {
                    it.key == key.lowercase()
                }
        }
    }

    data class FaceUv(
        val face: Face,
        val uv: Vec2,
        val uvSize: Vec2,
        val rotation: Int = 0
    )

    /**
     * Возвращает UV-развёртку всех присутствующих граней куба.
     *
     * Для Box UV вычисляются все шесть граней.
     * Для Per-face UV отсутствующие грани не добавляются.
     */
    fun resolve(cube: Cube): Map<Face, FaceUv> {
        val boxUv = cube.uv.boxUv

        if (boxUv != null) {
            return resolveBoxUv(cube, boxUv)
        }

        val result = linkedMapOf<Face, FaceUv>()

        cube.uv.faces.forEach { (key, value) ->
            val face = Face.fromKey(key) ?: return@forEach

            result[face] = FaceUv(
                face = face,
                uv = value.uv,
                uvSize = value.uvSize,
                rotation = value.uvRotation
            )
        }

        return result
    }

    private fun resolveBoxUv(
        cube: Cube,
        origin: Vec2
    ): Map<Face, FaceUv> {
        val u = origin.x
        val v = origin.y

        val width = cube.size.x
        val height = cube.size.y
        val depth = cube.size.z

        return linkedMapOf(
            Face.UP to FaceUv(
                face = Face.UP,
                uv = Vec2(u + depth, v),
                uvSize = Vec2(width, depth)
            ),

            Face.DOWN to FaceUv(
                face = Face.DOWN,
                uv = Vec2(
                    u + depth + width,
                    v + depth
                ),
                uvSize = Vec2(width, -depth)
            ),

            Face.WEST to FaceUv(
                face = Face.WEST,
                uv = Vec2(u, v + depth),
                uvSize = Vec2(depth, height)
            ),

            Face.NORTH to FaceUv(
                face = Face.NORTH,
                uv = Vec2(
                    u + depth,
                    v + depth
                ),
                uvSize = Vec2(width, height)
            ),

            Face.EAST to FaceUv(
                face = Face.EAST,
                uv = Vec2(
                    u + depth + width,
                    v + depth
                ),
                uvSize = Vec2(depth, height)
            ),

            Face.SOUTH to FaceUv(
                face = Face.SOUTH,
                uv = Vec2(
                    u + depth + width + depth,
                    v + depth
                ),
                uvSize = Vec2(width, height)
            )
        )
    }

    /**
     * Возвращает четыре UV-вершины в том же порядке,
     * в котором рендерер передаёт вершины грани:
     *
     * bottom-left, bottom-right, top-right, top-left.
     *
     * Отрицательные uv_size поддерживаются.
     */
    fun corners(faceUv: FaceUv): List<Vec2> {
        val u = faceUv.uv.x
        val v = faceUv.uv.y
        val width = faceUv.uvSize.x
        val height = faceUv.uvSize.y

        val base = listOf(
            Vec2(u, v + height),
            Vec2(u + width, v + height),
            Vec2(u + width, v),
            Vec2(u, v)
        )

        return when (faceUv.rotation) {
            0 -> base

            90 -> listOf(
                base[3],
                base[0],
                base[1],
                base[2]
            )

            180 -> listOf(
                base[2],
                base[3],
                base[0],
                base[1]
            )

            270 -> listOf(
                base[1],
                base[2],
                base[3],
                base[0]
            )

            else -> throw IllegalArgumentException(
                "Неподдерживаемый UV-поворот: ${faceUv.rotation}."
            )
        }
    }
}