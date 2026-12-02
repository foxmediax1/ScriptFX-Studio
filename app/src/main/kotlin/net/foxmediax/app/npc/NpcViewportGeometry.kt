
package net.foxmediax.app.npc

object NpcViewportGeometry {

    data class ScreenVertex(
        val x: Float,
        val y: Float,
        val depth: Float
    )

    data class Triangle(
        val first: Int,
        val second: Int,
        val third: Int
    ) {
        fun indices(): IntArray = intArrayOf(
            first,
            second,
            third
        )
    }

    /**
     * Разбиение четырёхугольника на два треугольника.
     *
     *     3 -------- 2
     *     |        / |
     *     |      /   |
     *     |    /     |
     *     |  /       |
     *     0 -------- 1
     */
    val QUAD_TRIANGLES = listOf(
        Triangle(0, 1, 2),
        Triangle(0, 2, 3)
    )

    /**
     * Проверяет направление обхода вершин
     * проецированной грани.
     *
     * Для используемого в предпросмотре порядка вершин
     * положительная площадь соответствует лицевой стороне.
     *
     * Обратные грани и вырожденные полигоны пропускаются.
     */
    fun isFrontFacing(
        vertices: List<ScreenVertex>
    ): Boolean {
        if (vertices.size != 4) {
            return false
        }

        var twiceArea = 0.0

        for (index in vertices.indices) {
            val current = vertices[index]
            val next = vertices[(index + 1) % vertices.size]

            twiceArea +=
                current.x.toDouble() * next.y.toDouble() -
                        next.x.toDouble() * current.y.toDouble()
        }

        return twiceArea > 0.0001
    }

    /**
     * Рассчитывает глубину отдельного треугольника.
     *
     * Большая глубина означает, что треугольник ближе
     * к камере.
     *
     * Сортировка по возрастанию позволяет сначала
     * нарисовать дальние поверхности.
     */
    fun triangleDepth(
        vertices: List<ScreenVertex>,
        triangle: Triangle
    ): Float {
        val indices = triangle.indices()

        require(indices.all { it in vertices.indices }) {
            "Треугольник содержит недопустимый индекс вершины."
        }

        return (
                vertices[triangle.first].depth +
                        vertices[triangle.second].depth +
                        vertices[triangle.third].depth
                ) / 3f
    }
}
