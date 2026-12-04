
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import kotlin.math.min

/**
 * Геометрия рамочного выделения UV-граней.
 *
 * Выбираются только грани, все четыре угла которых
 * полностью находятся внутри прямоугольника выделения.
 */
object GeckoUvSelection {

    private const val EDGE_TOLERANCE = 0.001f

    /**
     * Возвращает грани, полностью попавшие в прямоугольник.
     *
     * first и second могут задавать противоположные углы
     * в любом порядке.
     *
     * Учитываются:
     * - отрицательные размеры UV;
     * - uv_rotation;
     * - зеркальная Box UV-развёртка.
     */
    fun selectFullyContainedFaces(
        cube: Cube,
        first: Vec2,
        second: Vec2
    ): Set<GeckoUvMapper.Face> {
        require(
            first.x.isFinite() &&
                    first.y.isFinite() &&
                    second.x.isFinite() &&
                    second.y.isFinite()
        ) {
            "Координаты рамки выделения должны быть конечными числами."
        }

        val minU = min(first.x, second.x)
        val maxU = maxOf(first.x, second.x)
        val minV = min(first.y, second.y)
        val maxV = maxOf(first.y, second.y)

        if (
            maxU - minU <= EDGE_TOLERANCE ||
            maxV - minV <= EDGE_TOLERANCE
        ) {
            return emptySet()
        }

        return GeckoUvMapper.resolve(cube)
            .mapNotNull { (face, faceUv) ->
                val corners = GeckoUvMapper.corners(faceUv)

                val isFullyContained = corners.size == 4 &&
                        corners.all { corner ->
                            corner.x >= minU - EDGE_TOLERANCE &&
                                    corner.x <= maxU + EDGE_TOLERANCE &&
                                    corner.y >= minV - EDGE_TOLERANCE &&
                                    corner.y <= maxV + EDGE_TOLERANCE
                        }

                if (isFullyContained) {
                    face
                } else {
                    null
                }
            }
            .toSet()
    }
}
