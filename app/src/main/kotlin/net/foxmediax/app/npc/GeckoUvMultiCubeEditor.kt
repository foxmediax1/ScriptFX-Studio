
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef
import kotlin.math.abs

/**
 * Операции над UV-гранями нескольких кубов.
 *
 * Все методы не изменяют исходную геометрию.
 *
 * Поддерживает:
 * - перемещение выделенных граней;
 * - групповое выравнивание;
 * - групповое распределение;
 * - масштабирование относительно общего центра;
 * - поворот относительно общего центра;
 * - Box UV и per-face UV;
 * - отрицательные размеры UV;
 * - UV-повороты.
 */
object GeckoUvMultiCubeEditor {

    private const val OPERATION_EPSILON = 0.0001f
    private const val CORNER_EPSILON = 0.001f

    private data class SelectedFace(
        val reference: FaceRef,
        val faceUv: GeckoUvMapper.FaceUv
    )

    private data class FaceBounds(
        val reference: FaceRef,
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
     * Перемещает выделенные UV-грани нескольких кубов.
     *
     * Возвращает карту:
     * индекс куба -> новые UV.
     *
     * Неизвестные индексы и грани игнорируются.
     * Неизменившиеся кубы не попадают в результат.
     *
     * Для каждого куба используются существующие правила
     * GeckoUvGroupEditor, включая поддержку Box UV.
     */
    fun translateFaces(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>,
        deltaU: Float,
        deltaV: Float
    ): Map<Int, CubeUv> {
        if (faces.isEmpty()) {
            return emptyMap()
        }

        require(deltaU.isFinite() && deltaV.isFinite()) {
            "Смещение UV должно быть конечным числом."
        }

        if (deltaU == 0f && deltaV == 0f) {
            return emptyMap()
        }

        val groupedFaces = faces.groupBy {
            it.cubeIndex
        }

        val result = linkedMapOf<Int, CubeUv>()

        groupedFaces.toSortedMap().forEach { (cubeIndex, references) ->
            val cube = cubes[cubeIndex]
                ?: return@forEach

            val selectedFaces = references
                .mapTo(linkedSetOf()) {
                    it.face
                }

            val updatedUv = GeckoUvGroupEditor.translateFaces(
                cube = cube,
                faces = selectedFaces,
                deltaU = deltaU,
                deltaV = deltaV
            )

            if (updatedUv != cube.uv) {
                result[cubeIndex] = updatedUv
            }
        }

        return result
    }

    /**
     * Выравнивает или распределяет UV-грани
     * нескольких кубов относительно общей группы.
     *
     * Возвращает пустую карту, если:
     * - выделено меньше двух граней;
     * - операция не приводит к изменению координат;
     * - для распределения выделено меньше трёх граней.
     *
     * Box UV преобразуется в per-face UV
     * только для кубов, UV которых действительно изменились.
     */
    fun apply(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>,
        operation: GeckoUvGroupEditor.Operation
    ): Map<Int, CubeUv> {
        val selected = resolveSelectedFaces(
            cubes = cubes,
            faces = faces
        )

        if (selected.size < 2) {
            return emptyMap()
        }

        val bounds = calculateBounds(selected)

        val offsets = when (operation) {
            GeckoUvGroupEditor.Operation.ALIGN_LEFT -> {
                val target = bounds.minOf {
                    it.minU
                }

                bounds.associate {
                    it.reference to (target - it.minU)
                }
            }

            GeckoUvGroupEditor.Operation.ALIGN_CENTER_X -> {
                val target = (
                        bounds.minOf { it.minU } +
                                bounds.maxOf { it.maxU }
                        ) * 0.5f

                bounds.associate {
                    it.reference to (target - it.centerU)
                }
            }

            GeckoUvGroupEditor.Operation.ALIGN_RIGHT -> {
                val target = bounds.maxOf {
                    it.maxU
                }

                bounds.associate {
                    it.reference to (target - it.maxU)
                }
            }

            GeckoUvGroupEditor.Operation.ALIGN_TOP -> {
                val target = bounds.minOf {
                    it.minV
                }

                bounds.associate {
                    it.reference to (target - it.minV)
                }
            }

            GeckoUvGroupEditor.Operation.ALIGN_CENTER_Y -> {
                val target = (
                        bounds.minOf { it.minV } +
                                bounds.maxOf { it.maxV }
                        ) * 0.5f

                bounds.associate {
                    it.reference to (target - it.centerV)
                }
            }

            GeckoUvGroupEditor.Operation.ALIGN_BOTTOM -> {
                val target = bounds.maxOf {
                    it.maxV
                }

                bounds.associate {
                    it.reference to (target - it.maxV)
                }
            }

            GeckoUvGroupEditor.Operation.DISTRIBUTE_X -> {
                distributeBounds(
                    bounds = bounds,
                    horizontal = true
                )
            }

            GeckoUvGroupEditor.Operation.DISTRIBUTE_Y -> {
                distributeBounds(
                    bounds = bounds,
                    horizontal = false
                )
            }
        }

        if (
            offsets.isEmpty() ||
            offsets.values.all {
                abs(it) < OPERATION_EPSILON
            }
        ) {
            return emptyMap()
        }

        val updates = linkedMapOf<FaceRef, GeckoUvMapper.FaceUv>()

        selected.forEach { selectedFace ->
            val delta = offsets[selectedFace.reference]
                ?: return@forEach

            if (abs(delta) < OPERATION_EPSILON) {
                return@forEach
            }

            val current = selectedFace.faceUv

            val updated = when (operation) {
                GeckoUvGroupEditor.Operation.ALIGN_LEFT,
                GeckoUvGroupEditor.Operation.ALIGN_CENTER_X,
                GeckoUvGroupEditor.Operation.ALIGN_RIGHT,
                GeckoUvGroupEditor.Operation.DISTRIBUTE_X -> {
                    current.copy(
                        uv = Vec2(
                            x = current.uv.x + delta,
                            y = current.uv.y
                        )
                    )
                }

                GeckoUvGroupEditor.Operation.ALIGN_TOP,
                GeckoUvGroupEditor.Operation.ALIGN_CENTER_Y,
                GeckoUvGroupEditor.Operation.ALIGN_BOTTOM,
                GeckoUvGroupEditor.Operation.DISTRIBUTE_Y -> {
                    current.copy(
                        uv = Vec2(
                            x = current.uv.x,
                            y = current.uv.y + delta
                        )
                    )
                }
            }

            if (updated != current) {
                updates[selectedFace.reference] = updated
            }
        }

        return rebuildUvUpdates(
            cubes = cubes,
            updates = updates
        )
    }

    /**
     * Масштабирует выделенные UV-грани относительно
     * общего центра всех выбранных граней.
     *
     * scaleU и scaleV должны быть положительными
     * конечными числами.
     *
     * Значения:
     * - 0.9f — уменьшение на 10%;
     * - 1.1f — увеличение на 10%;
     * - 1.0f — отсутствие изменения по соответствующей оси.
     *
     * Взаимные расстояния между кубами сохраняются
     * относительно общего центра группы.
     */


    fun scaleFaces(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>,
        scaleU: Float,
        scaleV: Float
    ): Map<Int, CubeUv> {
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
            return emptyMap()
        }

        val selected = resolveSelectedFaces(
            cubes = cubes,
            faces = faces
        )

        if (selected.size < 2) {
            return emptyMap()
        }

        val bounds = calculateBounds(selected)

        val centerU = (
                bounds.minOf { it.minU } +
                        bounds.maxOf { it.maxU }
                ) * 0.5f

        val centerV = (
                bounds.minOf { it.minV } +
                        bounds.maxOf { it.maxV }
                ) * 0.5f

        val updates = linkedMapOf<FaceRef, GeckoUvMapper.FaceUv>()

        selected.forEach { selectedFace ->
            val current = selectedFace.faceUv

            // Масштабируем настоящие четыре угла,
            // а не только uv и uvSize.
            val scaledCorners = GeckoUvMapper
                .corners(current)
                .map { corner ->
                    Vec2(
                        x = centerU +
                                (corner.x - centerU) * scaleU,
                        y = centerV +
                                (corner.y - centerV) * scaleV
                    )
                }

            require(
                scaledCorners.all {
                    it.x.isFinite() && it.y.isFinite()
                }
            ) {
                "Результат масштабирования UV содержит недопустимые координаты."
            }

            // Восстанавливаем UV и uv_rotation по углам.
            val updated = faceUvFromCorners(
                corners = scaledCorners,
                face = selectedFace.reference.face
            )

            if (updated != current) {
                updates[selectedFace.reference] = updated
            }
        }

        return rebuildUvUpdates(
            cubes = cubes,
            updates = updates
        )
    }


    /**
     * Поворачивает UV-грани нескольких кубов
     * вокруг общего центра выделенной группы.
     *
     * quarterTurnsClockwise:
     * - 1 — 90 градусов по часовой стрелке;
     * - 2 — 180 градусов;
     * - 3 или -1 — 270 градусов;
     * - 0 — без изменений.
     *
     * Порядок UV-углов каждой грани сохраняется,
     * поэтому соответствие UV-вершин модели не теряется.
     */
    fun rotateFaces(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>,
        quarterTurnsClockwise: Int
    ): Map<Int, CubeUv> {
        val turns = (
                quarterTurnsClockwise % 4 + 4
                ) % 4

        if (turns == 0) {
            return emptyMap()
        }

        val selected = resolveSelectedFaces(
            cubes = cubes,
            faces = faces
        )

        if (selected.size < 2) {
            return emptyMap()
        }

        val bounds = calculateBounds(selected)

        val centerU = (
                bounds.minOf { it.minU } +
                        bounds.maxOf { it.maxU }
                ) * 0.5f

        val centerV = (
                bounds.minOf { it.minV } +
                        bounds.maxOf { it.maxV }
                ) * 0.5f

        val updates = linkedMapOf<FaceRef, GeckoUvMapper.FaceUv>()

        selected.forEach { selectedFace ->
            val rotatedCorners = GeckoUvMapper
                .corners(selectedFace.faceUv)
                .map { corner ->
                    rotatePoint(
                        point = corner,
                        centerU = centerU,
                        centerV = centerV,
                        quarterTurnsClockwise = turns
                    )
                }

            require(
                rotatedCorners.all {
                    it.x.isFinite() && it.y.isFinite()
                }
            ) {
                "Результат поворота UV содержит недопустимые координаты."
            }

            val updated = faceUvFromCorners(
                corners = rotatedCorners,
                face = selectedFace.reference.face
            )

            if (updated != selectedFace.faceUv) {
                updates[selectedFace.reference] = updated
            }
        }

        return rebuildUvUpdates(
            cubes = cubes,
            updates = updates
        )
    }

    /**
     * Находит существующие UV-грани выделения.
     *
     * Неизвестные кубы и отсутствующие грани игнорируются.
     */
    private fun resolveSelectedFaces(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>
    ): List<SelectedFace> {
        return faces
            .asSequence()
            .filter {
                it.cubeIndex >= 0
            }
            .sortedWith(
                compareBy<FaceRef>(
                    { it.cubeIndex },
                    { it.face.ordinal }
                )
            )
            .mapNotNull { reference ->
                val cube = cubes[reference.cubeIndex]
                    ?: return@mapNotNull null

                val faceUv = GeckoUvMapper
                    .resolve(cube)
                    .get(reference.face)
                    ?: return@mapNotNull null

                SelectedFace(
                    reference = reference,
                    faceUv = faceUv
                )
            }
            .toList()
    }

    /**
     * Рассчитывает ограничивающие прямоугольники
     * по фактическим UV-углам.
     *
     * Учитывает отрицательные размеры
     * и uv_rotation.
     */
    private fun calculateBounds(
        selected: List<SelectedFace>
    ): List<FaceBounds> {
        return selected.map { selectedFace ->
            val corners = GeckoUvMapper.corners(
                selectedFace.faceUv
            )

            FaceBounds(
                reference = selectedFace.reference,
                minU = corners.minOf { it.x },
                maxU = corners.maxOf { it.x },
                minV = corners.minOf { it.y },
                maxV = corners.maxOf { it.y }
            )
        }
    }

    /**
     * Распределяет выбранные грани с одинаковыми
     * промежутками между ограничивающими прямоугольниками.
     *
     * Первая и последняя грани остаются на исходных местах.
     */
    private fun distributeBounds(
        bounds: List<FaceBounds>,
        horizontal: Boolean
    ): Map<FaceRef, Float> {
        if (bounds.size < 3) {
            return emptyMap()
        }

        val sorted = if (horizontal) {
            bounds.sortedWith(
                compareBy<FaceBounds>(
                    { it.minU },
                    { it.reference.cubeIndex },
                    { it.reference.face.ordinal }
                )
            )
        } else {
            bounds.sortedWith(
                compareBy<FaceBounds>(
                    { it.minV },
                    { it.reference.cubeIndex },
                    { it.reference.face.ordinal }
                )
            )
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

        val offsets = linkedMapOf<FaceRef, Float>()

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

            offsets[item.reference] = cursor - currentStart

            cursor += extent + gap
        }

        return offsets
    }

    /**
     * Поворачивает точку вокруг общего центра UV-группы.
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
     * Восстанавливает UV-грань по четырём преобразованным углам.
     *
     * Подбирает uv_rotation так, чтобы GeckoUvMapper.corners()
     * возвращал тот же порядок UV-вершин.
     */
    private fun faceUvFromCorners(
        corners: List<Vec2>,
        face: GeckoUvMapper.Face
    ): GeckoUvMapper.FaceUv {
        require(corners.size == 4) {
            "Для восстановления UV-грани требуется четыре угла."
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

            return GeckoUvMapper.FaceUv(
                face = face,
                uv = Vec2(u, v),
                uvSize = Vec2(width, height),
                rotation = rotation
            )
        }

        error(
            "Не удалось восстановить прямоугольную UV-грань после поворота."
        )
    }

    /**
     * Применяет изменения к кубам.
     *
     * Box UV преобразуется в per-face UV.
     * Неизменённые UV-грани сохраняются.
     * Неизвестные ключи существующей per-face UV-карты
     * не удаляются.
     */
    private fun rebuildUvUpdates(
        cubes: Map<Int, Cube>,
        updates: Map<FaceRef, GeckoUvMapper.FaceUv>
    ): Map<Int, CubeUv> {
        if (updates.isEmpty()) {
            return emptyMap()
        }

        val affectedCubeIndices = updates.keys
            .map { it.cubeIndex }
            .distinct()
            .sorted()

        val result = linkedMapOf<Int, CubeUv>()

        affectedCubeIndices.forEach { cubeIndex ->
            val cube = cubes[cubeIndex]
                ?: return@forEach

            val resolvedFaces = GeckoUvMapper.resolve(cube)

            val updatedFaces = linkedMapOf<String, CubeFaceUv>()

            if (cube.uv.boxUv == null) {
                updatedFaces.putAll(cube.uv.faces)
            }

            resolvedFaces.forEach { (face, originalFaceUv) ->
                val reference = FaceRef(
                    cubeIndex = cubeIndex,
                    face = face
                )

                val faceUv = updates[reference]
                    ?: originalFaceUv

                updatedFaces[face.key] = CubeFaceUv(
                    uv = faceUv.uv,
                    uvSize = faceUv.uvSize,
                    uvRotation = faceUv.rotation
                )
            }

            val updatedUv = CubeUv(
                boxUv = null,
                faces = updatedFaces
            )

            if (updatedUv != cube.uv) {
                result[cubeIndex] = updatedUv
            }
        }

        return result
    }

    private fun pointsEqual(
        first: Vec2,
        second: Vec2
    ): Boolean {
        return abs(first.x - second.x) <= CORNER_EPSILON &&
                abs(first.y - second.y) <= CORNER_EPSILON
    }
}
