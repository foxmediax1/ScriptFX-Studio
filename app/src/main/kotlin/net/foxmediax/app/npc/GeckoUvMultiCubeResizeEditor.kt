
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Групповое изменение размеров UV-граней нескольких кубов.
 *
 * Все преобразования выполняются относительно фиксированной
 * противоположной точки рамки выделения.
 *
 * Класс не зависит от Compose.
 */
object GeckoUvMultiCubeResizeEditor {

    private const val EPSILON = 0.0001f
    private const val CORNER_EPSILON = 0.001f

    private const val DEFAULT_MINIMUM_SIZE = 0.25f

    /**
     * Общая ограничивающая рамка выбранных UV-граней.
     */
    data class Bounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float
            get() = right - left

        val height: Float
            get() = bottom - top

        val centerU: Float
            get() = (left + right) * 0.5f

        val centerV: Float
            get() = (top + bottom) * 0.5f
    }

    /**
     * Восемь точек управления размером рамки.
     *
     * Направления:
     * -1 — левая или верхняя сторона;
     *  0 — центр стороны;
     *  1 — правая или нижняя сторона.
     */
    enum class Handle(
        val horizontalDirection: Int,
        val verticalDirection: Int
    ) {
        NORTH_WEST(-1, -1),
        NORTH(0, -1),
        NORTH_EAST(1, -1),
        EAST(1, 0),
        SOUTH_EAST(1, 1),
        SOUTH(0, 1),
        SOUTH_WEST(-1, 1),
        WEST(-1, 0)
    }

    /**
     * Коэффициенты изменения размера по двум осям.
     */
    data class Scale(
        val u: Float,
        val v: Float
    )

    private data class SelectedFace(
        val reference: FaceRef,
        val faceUv: GeckoUvMapper.FaceUv
    )

    /**
     * Рассчитывает общую рамку выбранных UV-граней.
     *
     * Использует реальные четыре UV-угла каждой грани,
     * поэтому учитывает отрицательные размеры и повороты.
     *
     * Неизвестные индексы кубов и отсутствующие грани
     * игнорируются.
     */
    fun calculateBounds(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>
    ): Bounds? {
        val selected = resolveSelectedFaces(
            cubes = cubes,
            faces = faces
        )

        if (selected.isEmpty()) {
            return null
        }

        val corners = selected.flatMap {
            GeckoUvMapper.corners(it.faceUv)
        }

        if (corners.isEmpty()) {
            return null
        }

        if (
            corners.any {
                !it.x.isFinite() || !it.y.isFinite()
            }
        ) {
            return null
        }

        return Bounds(
            left = corners.minOf { it.x },
            top = corners.minOf { it.y },
            right = corners.maxOf { it.x },
            bottom = corners.maxOf { it.y }
        )
    }

    /**
     * Возвращает положение маркера в UV-координатах.
     */
    fun handlePosition(
        bounds: Bounds,
        handle: Handle
    ): Vec2 {
        val u = when (handle.horizontalDirection) {
            -1 -> bounds.left
            1 -> bounds.right
            else -> bounds.centerU
        }

        val v = when (handle.verticalDirection) {
            -1 -> bounds.top
            1 -> bounds.bottom
            else -> bounds.centerV
        }

        return Vec2(u, v)
    }

    /**
     * Возвращает неподвижную точку, противоположную маркеру.
     *
     * Для боковых маркеров противоположная сторона
     * фиксируется по центру.
     */
    fun oppositeAnchor(
        bounds: Bounds,
        handle: Handle
    ): Vec2 {
        val anchorU = when (handle.horizontalDirection) {
            -1 -> bounds.right
            1 -> bounds.left
            else -> bounds.centerU
        }

        val anchorV = when (handle.verticalDirection) {
            -1 -> bounds.bottom
            1 -> bounds.top
            else -> bounds.centerV
        }

        return Vec2(
            x = anchorU,
            y = anchorV
        )
    }

    /**
     * Рассчитывает масштабирование по текущему положению курсора.
     *
     * Пересечение противоположной стороны запрещено:
     * размер ограничивается минимумом minimumSize.
     *
     * При pixelSnapEnabled курсор округляется
     * до целых координат текстуры.
     *
     * Для центральных маркеров масштабирование
     * по соответствующей оси не выполняется.
     */
    fun calculateScale(
        bounds: Bounds,
        handle: Handle,
        pointer: Vec2,
        minimumSize: Float = DEFAULT_MINIMUM_SIZE,
        pixelSnapEnabled: Boolean = false
    ): Scale {
        require(
            bounds.left.isFinite() &&
                    bounds.top.isFinite() &&
                    bounds.right.isFinite() &&
                    bounds.bottom.isFinite()
        ) {
            "Границы UV-выделения должны быть конечными числами."
        }

        require(
            pointer.x.isFinite() &&
                    pointer.y.isFinite()
        ) {
            "Положение курсора должно быть конечным числом."
        }

        require(
            minimumSize.isFinite() &&
                    minimumSize > 0f
        ) {
            "Минимальный размер должен быть положительным числом."
        }

        require(
            bounds.width > EPSILON &&
                    bounds.height > EPSILON
        ) {
            "Нельзя изменять размер нулевой UV-области."
        }

        val anchor = oppositeAnchor(
            bounds = bounds,
            handle = handle
        )

        val start = handlePosition(
            bounds = bounds,
            handle = handle
        )

        val pointerU = if (pixelSnapEnabled) {
            pointer.x.roundToInt().toFloat()
        } else {
            pointer.x
        }

        val pointerV = if (pixelSnapEnabled) {
            pointer.y.roundToInt().toFloat()
        } else {
            pointer.y
        }

        val scaleU = if (handle.horizontalDirection == 0) {
            1f
        } else {
            val target = if (handle.horizontalDirection < 0) {
                minOf(
                    pointerU,
                    anchor.x - minimumSize
                )
            } else {
                maxOf(
                    pointerU,
                    anchor.x + minimumSize
                )
            }

            val denominator = start.x - anchor.x

            require(abs(denominator) > EPSILON) {
                "Нельзя изменить нулевую ширину UV-области."
            }

            (target - anchor.x) / denominator
        }

        val scaleV = if (handle.verticalDirection == 0) {
            1f
        } else {
            val target = if (handle.verticalDirection < 0) {
                minOf(
                    pointerV,
                    anchor.y - minimumSize
                )
            } else {
                maxOf(
                    pointerV,
                    anchor.y + minimumSize
                )
            }

            val denominator = start.y - anchor.y

            require(abs(denominator) > EPSILON) {
                "Нельзя изменить нулевую высоту UV-области."
            }

            (target - anchor.y) / denominator
        }

        require(
            scaleU.isFinite() &&
                    scaleV.isFinite() &&
                    scaleU > 0f &&
                    scaleV > 0f
        ) {
            "Результат изменения размеров UV недопустим."
        }

        return Scale(
            u = scaleU,
            v = scaleV
        )
    }

    /**
     * Изменяет размеры выбранных UV-граней относительно anchor.
     *
     * Все исходные грани преобразуются через реальные UV-углы.
     * Это сохраняет соответствие вершин даже при uv_rotation
     * и отрицательных размерах UV.
     *
     * Box UV при частичном изменении преобразуется в per-face UV.
     * Неизменённые грани и неизвестные ключи сохраняются.
     *
     * Возвращает:
     * индекс куба -> новые UV.
     */
    fun resizeFromAnchor(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>,
        scaleU: Float,
        scaleV: Float,
        anchor: Vec2
    ): Map<Int, CubeUv> {
        require(scaleU.isFinite() && scaleV.isFinite()) {
            "Коэффициенты изменения размеров должны быть конечными числами."
        }

        require(scaleU > 0f && scaleV > 0f) {
            "Коэффициенты изменения размеров должны быть больше нуля."
        }

        require(
            anchor.x.isFinite() &&
                    anchor.y.isFinite()
        ) {
            "Точка фиксации должна содержать конечные координаты."
        }

        if (
            abs(scaleU - 1f) <= EPSILON &&
            abs(scaleV - 1f) <= EPSILON
        ) {
            return emptyMap()
        }

        val selected = resolveSelectedFaces(
            cubes = cubes,
            faces = faces
        )

        if (selected.isEmpty()) {
            return emptyMap()
        }

        val updates = linkedMapOf<FaceRef, GeckoUvMapper.FaceUv>()

        selected.forEach { selectedFace ->
            val transformedCorners = GeckoUvMapper
                .corners(selectedFace.faceUv)
                .map { corner ->
                    Vec2(
                        x = anchor.x +
                                (corner.x - anchor.x) * scaleU,
                        y = anchor.y +
                                (corner.y - anchor.y) * scaleV
                    )
                }

            require(
                transformedCorners.all {
                    it.x.isFinite() && it.y.isFinite()
                }
            ) {
                "Результат изменения UV содержит недопустимые координаты."
            }

            val updatedFace = faceUvFromCorners(
                corners = transformedCorners,
                face = selectedFace.reference.face
            )

            if (updatedFace != selectedFace.faceUv) {
                updates[selectedFace.reference] = updatedFace
            }
        }

        return rebuildUvUpdates(
            cubes = cubes,
            updates = updates
        )
    }

    /**
     * Возвращает существующие грани выделения
     * в детерминированном порядке.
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
     * Восстанавливает прямоугольную UV-грань по четырём углам.
     *
     * Подбирает uv_rotation, при котором
     * GeckoUvMapper.corners() вернёт исходный порядок углов.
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
            "Не удалось восстановить прямоугольную UV-грань после изменения размеров."
        )
    }

    /**
     * Переносит обновлённые UV обратно в кубы.
     *
     * Box UV преобразуется в per-face UV.
     * Все невыделенные грани остаются на прежних местах.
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
