package net.foxmediax.app.npc

import kotlin.math.atan2
import kotlin.math.sqrt

object NpcViewportGizmo {

    enum class Mode {
        MOVE,
        ROTATE
    }

    enum class Axis {
        X,
        Y,
        Z
    }

    data class Vector2(
        val x: Float,
        val y: Float
    )

    const val MOVE_HANDLE_LENGTH = 76f
    const val MOVE_HANDLE_TOLERANCE = 12f

    const val ROTATE_HANDLE_TOLERANCE = 8f

    val ROTATION_RADII = mapOf(
        Axis.X to 30f,
        Axis.Y to 43f,
        Axis.Z to 56f
    )

    /**
     * Определяет выбранную стрелку перемещения.
     *
     * axisVectors содержат экранное направление
     * каждой локальной оси в пикселях на единицу модели.
     */
    fun pickMoveAxis(
        pointerX: Float,
        pointerY: Float,
        centerX: Float,
        centerY: Float,
        axisVectors: Map<Axis, Vector2>,
        handleLength: Float = MOVE_HANDLE_LENGTH,
        tolerance: Float = MOVE_HANDLE_TOLERANCE
    ): Axis? {
        if (
            !pointerX.isFinite() ||
            !pointerY.isFinite() ||
            !centerX.isFinite() ||
            !centerY.isFinite()
        ) {
            return null
        }

        var selectedAxis: Axis? = null
        var minimumDistance = Float.POSITIVE_INFINITY

        Axis.entries.forEach { axis ->
            val vector = axisVectors[axis] ?: return@forEach

            val vectorLength = length(vector)

            if (vectorLength < 0.001f) {
                return@forEach
            }

            val directionX = vector.x / vectorLength
            val directionY = vector.y / vectorLength

            val endX = centerX + directionX * handleLength
            val endY = centerY + directionY * handleLength

            val distance = distanceToSegment(
                pointX = pointerX,
                pointY = pointerY,
                startX = centerX,
                startY = centerY,
                endX = endX,
                endY = endY
            )

            if (
                distance <= tolerance &&
                distance < minimumDistance
            ) {
                minimumDistance = distance
                selectedAxis = axis
            }
        }

        return selectedAxis
    }

    /**
     * Определяет кольцо вращения по расстоянию
     * от указателя до одного из концентрических колец.
     */
    fun pickRotationAxis(
        pointerX: Float,
        pointerY: Float,
        centerX: Float,
        centerY: Float,
        radii: Map<Axis, Float> = ROTATION_RADII,
        tolerance: Float = ROTATE_HANDLE_TOLERANCE
    ): Axis? {
        if (
            !pointerX.isFinite() ||
            !pointerY.isFinite() ||
            !centerX.isFinite() ||
            !centerY.isFinite()
        ) {
            return null
        }

        val distance = sqrt(
            (pointerX - centerX) * (pointerX - centerX) +
                    (pointerY - centerY) * (pointerY - centerY)
        )

        var selectedAxis: Axis? = null
        var minimumDifference = Float.POSITIVE_INFINITY

        Axis.entries.forEach { axis ->
            val radius = radii[axis] ?: return@forEach

            if (!radius.isFinite() || radius <= 0f) {
                return@forEach
            }

            val difference = kotlin.math.abs(distance - radius)

            if (
                difference <= tolerance &&
                difference < minimumDifference
            ) {
                minimumDifference = difference
                selectedAxis = axis
            }
        }

        return selectedAxis
    }

    /**
     * Переводит экранное смещение мыши
     * в перемещение вдоль заданной локальной оси.
     *
     * axisScreenVector — проекция единичного вектора
     * локальной оси в пикселях.
     */
    fun projectDragToAxis(
        dragX: Float,
        dragY: Float,
        axisScreenVector: Vector2
    ): Float? {
        if (
            !dragX.isFinite() ||
            !dragY.isFinite() ||
            !axisScreenVector.x.isFinite() ||
            !axisScreenVector.y.isFinite()
        ) {
            return null
        }

        val denominator =
            axisScreenVector.x * axisScreenVector.x +
                    axisScreenVector.y * axisScreenVector.y

        if (denominator < 0.0001f) {
            return null
        }

        return (
                dragX * axisScreenVector.x +
                        dragY * axisScreenVector.y
                ) / denominator
    }

    fun angleDegrees(
        pointerX: Float,
        pointerY: Float,
        centerX: Float,
        centerY: Float
    ): Float {
        return Math.toDegrees(
            atan2(
                (pointerY - centerY).toDouble(),
                (pointerX - centerX).toDouble()
            )
        ).toFloat()
    }

    /**
     * Учитывает переход угла через границу -180/180.
     */
    fun angleDeltaDegrees(
        startAngle: Float,
        currentAngle: Float
    ): Float {
        var delta = (currentAngle - startAngle) % 360f

        if (delta > 180f) {
            delta -= 360f
        }

        if (delta < -180f) {
            delta += 360f
        }

        return delta
    }

    fun component(
        vector: GeckoGeometryLoader.Vec3,
        axis: Axis
    ): Float {
        return when (axis) {
            Axis.X -> vector.x
            Axis.Y -> vector.y
            Axis.Z -> vector.z
        }
    }

    fun withComponent(
        vector: GeckoGeometryLoader.Vec3,
        axis: Axis,
        value: Float
    ): GeckoGeometryLoader.Vec3 {
        require(value.isFinite()) {
            "Координата манипулятора должна быть конечным числом."
        }

        return when (axis) {
            Axis.X -> vector.copy(x = value)
            Axis.Y -> vector.copy(y = value)
            Axis.Z -> vector.copy(z = value)
        }
    }

    private fun length(
        vector: Vector2
    ): Float {
        return sqrt(
            vector.x * vector.x +
                    vector.y * vector.y
        )
    }

    private fun distanceToSegment(
        pointX: Float,
        pointY: Float,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Float {
        val dx = endX - startX
        val dy = endY - startY

        val lengthSquared = dx * dx + dy * dy

        if (lengthSquared < 0.0001f) {
            return sqrt(
                (pointX - startX) * (pointX - startX) +
                        (pointY - startY) * (pointY - startY)
            )
        }

        val projection = (
                (pointX - startX) * dx +
                        (pointY - startY) * dy
                ) / lengthSquared

        val t = projection.coerceIn(0f, 1f)

        val closestX = startX + t * dx
        val closestY = startY + t * dy

        return sqrt(
            (pointX - closestX) * (pointX - closestX) +
                    (pointY - closestY) * (pointY - closestY)
        )
    }
}