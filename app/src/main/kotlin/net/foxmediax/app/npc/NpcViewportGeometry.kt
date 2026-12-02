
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

    data class PickTriangle(
        val boneName: String,
        val first: ScreenVertex,
        val second: ScreenVertex,
        val third: ScreenVertex
    )

    val QUAD_TRIANGLES = listOf(
        Triangle(0, 1, 2),
        Triangle(0, 2, 3)
    )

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

    /**
     * Определяет кость под указателем мыши.
     *
     * Если под указателем находятся несколько треугольников,
     * выбирается ближайшая к камере поверхность.
     */
    fun pickBoneAt(
        triangles: List<PickTriangle>,
        x: Float,
        y: Float
    ): String? {
        if (!x.isFinite() || !y.isFinite()) {
            return null
        }

        var selectedBone: String? = null
        var nearestDepth = Float.NEGATIVE_INFINITY

        triangles.forEach { triangle ->
            val depth = depthAt(
                x = x,
                y = y,
                first = triangle.first,
                second = triangle.second,
                third = triangle.third
            ) ?: return@forEach

            if (depth > nearestDepth) {
                nearestDepth = depth
                selectedBone = triangle.boneName
            }
        }

        return selectedBone
    }

    private fun depthAt(
        x: Float,
        y: Float,
        first: ScreenVertex,
        second: ScreenVertex,
        third: ScreenVertex
    ): Float? {
        val ax = first.x.toDouble()
        val ay = first.y.toDouble()

        val bx = second.x.toDouble()
        val by = second.y.toDouble()

        val cx = third.x.toDouble()
        val cy = third.y.toDouble()

        val px = x.toDouble()
        val py = y.toDouble()

        val denominator =
            (by - cy) * (ax - cx) +
                    (cx - bx) * (ay - cy)

        if (kotlin.math.abs(denominator) < 0.000001) {
            return null
        }

        val weightA = (
                (by - cy) * (px - cx) +
                        (cx - bx) * (py - cy)
                ) / denominator

        val weightB = (
                (cy - ay) * (px - cx) +
                        (ax - cx) * (py - cy)
                ) / denominator

        val weightC = 1.0 - weightA - weightB

        val epsilon = 0.0001

        if (
            weightA < -epsilon ||
            weightB < -epsilon ||
            weightC < -epsilon
        ) {
            return null
        }

        val depth =
            weightA * first.depth +
                    weightB * second.depth +
                    weightC * third.depth

        return depth.toFloat()
    }
}
