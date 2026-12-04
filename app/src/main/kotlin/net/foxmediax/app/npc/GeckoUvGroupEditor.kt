
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import kotlin.math.abs

/**
 * Операции над группами UV-граней одного куба.
 *
 * Класс не зависит от Compose и может проверяться
 * обычными unit-тестами.
 *
 * Поддерживает:
 * - перемещение одной UV-грани;
 * - групповое перемещение;
 * - выравнивание по краям;
 * - выравнивание по центру;
 * - равномерное распределение;
 * - групповое масштабирование;
 * - групповой поворот на 90 градусов;
 * - преобразование Box UV в per-face UV;
 * - отрицательные размеры UV;
 * - UV-повороты;
 * - зеркальные Box UV.
 */
object GeckoUvGroupEditor {

    private const val OPERATION_EPSILON = 0.0001f
    private const val CORNER_EPSILON = 0.001f

    enum class Operation {
        ALIGN_LEFT,
        ALIGN_CENTER_X,
        ALIGN_RIGHT,
        ALIGN_TOP,
        ALIGN_CENTER_Y,
        ALIGN_BOTTOM,
        DISTRIBUTE_X,
        DISTRIBUTE_Y
    }

    private data class FaceBounds(
        val face: GeckoUvMapper.Face,
        val minU: Float,
        val maxU: Float,
        val minV: Float,
        val maxV: Float
    ) {
        val width: Float
            get() = maxU - minU

        val height: Float
            get() = maxV - minV

        val centerU: Float
            get() = (minU + maxU) * 0.5f

        val centerV: Float
            get() = (minV + maxV) * 0.5f
    }

    /**
     * Перемещает набор UV-граней.
     *
     * Для Box UV:
     * - одиночное выделение перемещает всю Box UV-развёртку;
     * - выделение всех граней также перемещает всю развёртку;
     * - частичное групповое выделение преобразует Box UV
     *   в per-face UV и перемещает только выбранные грани.
     *
     * Для per-face UV перемещаются только выбранные грани.
     */
    fun translateFaces(
        cube: Cube,
        faces: Set<GeckoUvMapper.Face>,
        deltaU: Float,
        deltaV: Float
    ): CubeUv {
        if (faces.isEmpty()) {
            return cube.uv
        }

        require(deltaU.isFinite() && deltaV.isFinite()) {
            "Смещение UV должно быть конечным числом."
        }

        if (deltaU == 0f && deltaV == 0f) {
            return cube.uv
        }

        val resolvedFaces = GeckoUvMapper.resolve(cube)
        val selectedFaces = faces.intersect(resolvedFaces.keys)
        val boxUv = cube.uv.boxUv

        if (selectedFaces.isEmpty()) {
            return cube.uv
        }

        // Одиночное перемещение Box UV сохраняет исходный формат.
        if (
            boxUv != null &&
            (
                    selectedFaces.size == 1 ||
                            selectedFaces.containsAll(resolvedFaces.keys)
                    )
        ) {
            return cube.uv.copy(
                boxUv = Vec2(
                    x = boxUv.x + deltaU,
                    y = boxUv.y + deltaV
                )
            )
        }

        val updatedFaces = materializeFaces(
            cube = cube,
            resolvedFaces = resolvedFaces
        )

        selectedFaces.forEach { face ->
            val currentFace = updatedFaces[face.key]
                ?: return@forEach

            updatedFaces[face.key] = currentFace.copy(
                uv = Vec2(
                    x = currentFace.uv.x + deltaU,
                    y = currentFace.uv.y + deltaV
                )
            )
        }

        return CubeUv(
            boxUv = null,
            faces = updatedFaces
        )
    }

    /**
     * Выравнивает или распределяет группу UV-граней.
     *
     * Возвращает null, если операция невозможна
     * или не приводит к изменению координат.
     *
     * Первая и последняя грани при распределении
     * остаются на исходных местах.
     *
     * Box UV перед групповой операцией преобразуется
     * в per-face UV.
     */
    fun apply(
        cube: Cube,
        faces: Set<GeckoUvMapper.Face>,
        operation: Operation
    ): CubeUv? {
        val resolvedFaces = GeckoUvMapper.resolve(cube)
        val selectedFaces = faces.intersect(resolvedFaces.keys)

        if (selectedFaces.size < 2) {
            return null
        }

        val bounds = calculateBounds(
            resolvedFaces = resolvedFaces,
            faces = selectedFaces
        )

        if (bounds.size < 2) {
            return null
        }

        val offsets = when (operation) {
            Operation.ALIGN_LEFT -> {
                val target = bounds.minOf { it.minU }

                bounds.associate {
                    it.face to (target - it.minU)
                }
            }

            Operation.ALIGN_CENTER_X -> {
                val target = (
                        bounds.minOf { it.minU } +
                                bounds.maxOf { it.maxU }
                        ) * 0.5f

                bounds.associate {
                    it.face to (target - it.centerU)
                }
            }

            Operation.ALIGN_RIGHT -> {
                val target = bounds.maxOf { it.maxU }

                bounds.associate {
                    it.face to (target - it.maxU)
                }
            }

            Operation.ALIGN_TOP -> {
                val target = bounds.minOf { it.minV }

                bounds.associate {
                    it.face to (target - it.minV)
                }
            }

            Operation.ALIGN_CENTER_Y -> {
                val target = (
                        bounds.minOf { it.minV } +
                                bounds.maxOf { it.maxV }
                        ) * 0.5f

                bounds.associate {
                    it.face to (target - it.centerV)
                }
            }

            Operation.ALIGN_BOTTOM -> {
                val target = bounds.maxOf { it.maxV }

                bounds.associate {
                    it.face to (target - it.maxV)
                }
            }

            Operation.DISTRIBUTE_X ->
                distributeBounds(
                    bounds = bounds,
                    horizontal = true
                )

            Operation.DISTRIBUTE_Y ->
                distributeBounds(
                    bounds = bounds,
                    horizontal = false
                )
        }

        if (
            offsets.isEmpty() ||
            offsets.values.all {
                abs(it) < OPERATION_EPSILON
            }
        ) {
            return null
        }

        val updatedFaces = materializeFaces(
            cube = cube,
            resolvedFaces = resolvedFaces
        )

        val horizontal = when (operation) {
            Operation.ALIGN_LEFT,
            Operation.ALIGN_CENTER_X,
            Operation.ALIGN_RIGHT,
            Operation.DISTRIBUTE_X -> true

            Operation.ALIGN_TOP,
            Operation.ALIGN_CENTER_Y,
            Operation.ALIGN_BOTTOM,
            Operation.DISTRIBUTE_Y -> false
        }

        offsets.forEach { (face, delta) ->
            if (abs(delta) < OPERATION_EPSILON) {
                return@forEach
            }

            val currentFace = updatedFaces[face.key]
                ?: return@forEach

            updatedFaces[face.key] = currentFace.copy(
                uv = Vec2(
                    x = currentFace.uv.x +
                            if (horizontal) delta else 0f,
                    y = currentFace.uv.y +
                            if (horizontal) 0f else delta
                )
            )
        }

        return CubeUv(
            boxUv = null,
            faces = updatedFaces
        )
    }

    /**
     * Масштабирует выбранные UV-грани относительно общего центра.
     *
     * scaleU и scaleV должны быть положительными конечными числами.
     *
     * Значения:
     * - 0.9f — уменьшение на 10%;
     * - 1.1f — увеличение на 10%;
     * - 1.0f — без изменения.
     *
     * Масштабируются фактические четыре угла каждой грани.
     * После преобразования прямоугольник восстанавливается
     * с подходящим uv_rotation.
     *
     * Такой подход сохраняет соответствие UV-вершин модели
     * даже при отрицательных размерах и поворотах.
     *
     * Box UV преобразуется в per-face UV.
     */
    fun scale(
        cube: Cube,
        faces: Set<GeckoUvMapper.Face>,
        scaleU: Float,
        scaleV: Float
    ): CubeUv? {
        require(scaleU.isFinite() && scaleV.isFinite()) {
            "Коэффициенты масштабирования должны быть конечными числами."
        }

        require(scaleU > 0f && scaleV > 0f) {
            "Коэффициенты масштабирования должны быть больше нуля."
        }

        if (
            abs(scaleU - 1f) < OPERATION_EPSILON &&
            abs(scaleV - 1f) < OPERATION_EPSILON
        ) {
            return null
        }

        val resolvedFaces = GeckoUvMapper.resolve(cube)
        val selectedFaces = faces.intersect(resolvedFaces.keys)

        if (selectedFaces.size < 2) {
            return null
        }

        val bounds = calculateBounds(
            resolvedFaces = resolvedFaces,
            faces = selectedFaces
        )

        if (bounds.size < 2) {
            return null
        }

        val centerU = (
                bounds.minOf { it.minU } +
                        bounds.maxOf { it.maxU }
                ) * 0.5f

        val centerV = (
                bounds.minOf { it.minV } +
                        bounds.maxOf { it.maxV }
                ) * 0.5f

        val updatedFaces = materializeFaces(
            cube = cube,
            resolvedFaces = resolvedFaces
        )

        selectedFaces.forEach { face ->
            val currentFace = resolvedFaces[face]
                ?: return@forEach

            val scaledCorners = GeckoUvMapper
                .corners(currentFace)
                .map { corner ->
                    scalePoint(
                        point = corner,
                        centerU = centerU,
                        centerV = centerV,
                        scaleU = scaleU,
                        scaleV = scaleV
                    )
                }

            require(
                scaledCorners.all {
                    it.x.isFinite() && it.y.isFinite()
                }
            ) {
                "Результат масштабирования UV содержит недопустимые координаты."
            }

            updatedFaces[face.key] = faceUvFromCorners(
                corners = scaledCorners
            )
        }

        return CubeUv(
            boxUv = null,
            faces = updatedFaces
        )
    }

    /**
     * Поворачивает выбранные UV-грани вокруг общего центра.
     *
     * quarterTurnsClockwise:
     * - 1 — на 90 градусов по часовой стрелке;
     * - 2 — на 180 градусов;
     * - 3 или -1 — на 270 градусов по часовой стрелке
     *   или на 90 градусов против часовой стрелки;
     * - 0 — без изменения.
     *
     * Поворот выполняется в координатах текстуры.
     * Координаты и uv_rotation пересчитываются так,
     * чтобы сохранить соответствие вершин модели.
     *
     * Box UV преобразуется в per-face UV.
     */
    fun rotate(
        cube: Cube,
        faces: Set<GeckoUvMapper.Face>,
        quarterTurnsClockwise: Int
    ): CubeUv? {
        val turns = (
                quarterTurnsClockwise % 4 + 4
                ) % 4

        if (turns == 0) {
            return null
        }

        val resolvedFaces = GeckoUvMapper.resolve(cube)
        val selectedFaces = faces.intersect(resolvedFaces.keys)

        if (selectedFaces.size < 2) {
            return null
        }

        val bounds = calculateBounds(
            resolvedFaces = resolvedFaces,
            faces = selectedFaces
        )

        if (bounds.size < 2) {
            return null
        }

        val centerU = (
                bounds.minOf { it.minU } +
                        bounds.maxOf { it.maxU }
                ) * 0.5f

        val centerV = (
                bounds.minOf { it.minV } +
                        bounds.maxOf { it.maxV }
                ) * 0.5f

        val updatedFaces = materializeFaces(
            cube = cube,
            resolvedFaces = resolvedFaces
        )

        selectedFaces.forEach { face ->
            val currentFace = resolvedFaces[face]
                ?: return@forEach

            val rotatedCorners = GeckoUvMapper
                .corners(currentFace)
                .map { corner ->
                    rotatePoint(
                        point = corner,
                        centerU = centerU,
                        centerV = centerV,
                        quarterTurnsClockwise = turns
                    )
                }

            updatedFaces[face.key] = faceUvFromCorners(
                corners = rotatedCorners
            )
        }

        return CubeUv(
            boxUv = null,
            faces = updatedFaces
        )
    }

    /**
     * Рассчитывает ограничивающие прямоугольники граней.
     *
     * Используются фактические UV-углы, поэтому учитываются:
     * - отрицательные размеры;
     * - mirror;
     * - uv_rotation.
     */
    private fun calculateBounds(
        resolvedFaces: Map<GeckoUvMapper.Face, GeckoUvMapper.FaceUv>,
        faces: Set<GeckoUvMapper.Face>
    ): List<FaceBounds> {
        return faces.mapNotNull { face ->
            val faceUv = resolvedFaces[face]
                ?: return@mapNotNull null

            val corners = GeckoUvMapper.corners(faceUv)

            if (corners.isEmpty()) {
                return@mapNotNull null
            }

            FaceBounds(
                face = face,
                minU = corners.minOf { it.x },
                maxU = corners.maxOf { it.x },
                minV = corners.minOf { it.y },
                maxV = corners.maxOf { it.y }
            )
        }
    }

    /**
     * Преобразует Box UV в карту per-face UV.
     *
     * При per-face UV копирует исходную карту без изменений.
     */
    private fun materializeFaces(
        cube: Cube,
        resolvedFaces: Map<GeckoUvMapper.Face, GeckoUvMapper.FaceUv>
    ): MutableMap<String, CubeFaceUv> {
        val result = linkedMapOf<String, CubeFaceUv>()

        if (cube.uv.boxUv != null) {
            resolvedFaces.forEach { (face, faceUv) ->
                result[face.key] = CubeFaceUv(
                    uv = faceUv.uv,
                    uvSize = faceUv.uvSize,
                    uvRotation = faceUv.rotation
                )
            }
        } else {
            result.putAll(cube.uv.faces)
        }

        return result
    }

    /**
     * Распределяет грани с одинаковым интервалом
     * между ограничивающими прямоугольниками.
     *
     * Крайние грани не перемещаются.
     */
    private fun distributeBounds(
        bounds: List<FaceBounds>,
        horizontal: Boolean
    ): Map<GeckoUvMapper.Face, Float> {
        if (bounds.size < 3) {
            return emptyMap()
        }

        val sorted = if (horizontal) {
            bounds.sortedBy { it.minU }
        } else {
            bounds.sortedBy { it.minV }
        }

        val first = sorted.first()
        val last = sorted.last()

        val firstEnd = if (horizontal) {
            first.maxU
        } else {
            first.maxV
        }

        val lastStart = if (horizontal) {
            last.minU
        } else {
            last.minV
        }

        val middleSize = sorted
            .subList(1, sorted.lastIndex)
            .sumOf {
                if (horizontal) {
                    it.width.toDouble()
                } else {
                    it.height.toDouble()
                }
            }
            .toFloat()

        val gap = (
                lastStart - firstEnd - middleSize
                ) / (sorted.size - 1).toFloat()

        val offsets = linkedMapOf<GeckoUvMapper.Face, Float>()

        var cursor = firstEnd + gap

        for (index in 1 until sorted.lastIndex) {
            val item = sorted[index]

            val currentStart = if (horizontal) {
                item.minU
            } else {
                item.minV
            }

            val extent = if (horizontal) {
                item.width
            } else {
                item.height
            }

            offsets[item.face] = cursor - currentStart

            cursor += extent + gap
        }

        return offsets
    }

    /**
     * Масштабирует точку относительно центра группы.
     */
    private fun scalePoint(
        point: Vec2,
        centerU: Float,
        centerV: Float,
        scaleU: Float,
        scaleV: Float
    ): Vec2 {
        return Vec2(
            x = centerU + (point.x - centerU) * scaleU,
            y = centerV + (point.y - centerV) * scaleV
        )
    }

    /**
     * Поворачивает точку на указанное количество четвертей оборота.
     *
     * Положительное направление — по часовой стрелке
     * в экранной системе координат UV, где Y направлена вниз.
     */
    private fun rotatePoint(
        point: Vec2,
        centerU: Float,
        centerV: Float,
        quarterTurnsClockwise: Int
    ): Vec2 {
        var deltaU = point.x - centerU
        var deltaV = point.y - centerV

        repeat(quarterTurnsClockwise) {
            val previousU = deltaU

            deltaU = -deltaV
            deltaV = previousU
        }

        return Vec2(
            x = centerU + deltaU,
            y = centerV + deltaV
        )
    }

    /**
     * Восстанавливает CubeFaceUv по четырём углам.
     *
     * Подбирает uv_rotation, при котором GeckoUvMapper.corners()
     * возвращает исходный порядок углов.
     *
     * Это позволяет масштабировать и поворачивать UV-грань,
     * не теряя соответствие UV-координат вершинам модели.
     */
    private fun faceUvFromCorners(
        corners: List<Vec2>
    ): CubeFaceUv {
        require(corners.size == 4) {
            "Для восстановления UV-граней требуется четыре угла."
        }

        val candidates = listOf(
            0 to corners,

            90 to listOf(
                corners[1],
                corners[2],
                corners[3],
                corners[0]
            ),

            180 to listOf(
                corners[2],
                corners[3],
                corners[0],
                corners[1]
            ),

            270 to listOf(
                corners[3],
                corners[0],
                corners[1],
                corners[2]
            )
        )

        for ((rotation, base) in candidates) {
            val u = base[0].x
            val v = base[3].y

            val width = base[1].x - u
            val height = base[0].y - v

            val expectedBase = listOf(
                Vec2(u, v + height),
                Vec2(u + width, v + height),
                Vec2(u + width, v),
                Vec2(u, v)
            )

            val isRectangle = base.indices.all { index ->
                pointsEqual(
                    base[index],
                    expectedBase[index]
                )
            }

            if (!isRectangle) {
                continue
            }

            return CubeFaceUv(
                uv = Vec2(u, v),
                uvSize = Vec2(width, height),
                uvRotation = rotation
            )
        }

        error(
            "Не удалось восстановить прямоугольную UV-грань после преобразования."
        )
    }

    private fun pointsEqual(
        first: Vec2,
        second: Vec2
    ): Boolean {
        return abs(first.x - second.x) <= CORNER_EPSILON &&
                abs(first.y - second.y) <= CORNER_EPSILON
    }
}
