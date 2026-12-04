
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import kotlin.math.min

/**
 * Геометрия рамочного выделения UV-граней.
 */
object GeckoUvSelection {

    private const val EDGE_TOLERANCE = 0.001f

    /**
     * Ссылка на UV-грань конкретного куба.
     */
    data class FaceRef(
        val cubeIndex: Int,
        val face: GeckoUvMapper.Face
    )

    /**
     * Выделяет грани одного куба.
     */
    fun selectFullyContainedFaces(
        cube: Cube,
        first: Vec2,
        second: Vec2
    ): Set<GeckoUvMapper.Face> {
        return selectFullyContainedFaces(
            cubes = mapOf(0 to cube),
            first = first,
            second = second
        ).mapTo(linkedSetOf()) {
            it.face
        }
    }

    /**
     * Выделяет грани нескольких кубов.
     *
     * Выбираются только грани, все четыре угла которых
     * полностью находятся внутри прямоугольника.
     *
     * Индекс куба сохраняется в каждом результате.
     */
    fun selectFullyContainedFaces(
        cubes: Map<Int, Cube>,
        first: Vec2,
        second: Vec2
    ): Set<FaceRef> {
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

        val result = linkedSetOf<FaceRef>()

        cubes.toSortedMap().forEach { (cubeIndex, cube) ->
            require(cubeIndex >= 0) {
                "Индекс куба не может быть отрицательным."
            }

            GeckoUvMapper.resolve(cube).forEach { (face, faceUv) ->
                val corners = GeckoUvMapper.corners(faceUv)

                val isFullyContained = corners.size == 4 &&
                        corners.all { corner ->
                            corner.x >= minU - EDGE_TOLERANCE &&
                                    corner.x <= maxU + EDGE_TOLERANCE &&
                                    corner.y >= minV - EDGE_TOLERANCE &&
                                    corner.y <= maxV + EDGE_TOLERANCE
                        }

                if (isFullyContained) {
                    result += FaceRef(
                        cubeIndex = cubeIndex,
                        face = face
                    )
                }
            }
        }

        return result
    }
}
