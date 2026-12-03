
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
 * - преобразование Box UV в per-face UV;
 * - отрицательные размеры UV;
 * - UV-повороты;
 * - зеркальные Box UV.
 */
object GeckoUvGroupEditor {

    private const val OPERATION_EPSILON = 0.0001f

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

        val updatedFaces =
            linkedMapOf<String, CubeFaceUv>()

        // При переходе с Box UV материализуем все грани.
        if (boxUv != null) {
            resolvedFaces.forEach { (face, faceUv) ->
                updatedFaces[face.key] = CubeFaceUv(
                    uv = faceUv.uv,
                    uvSize = faceUv.uvSize,
                    uvRotation = faceUv.rotation
                )
            }
        } else {
            updatedFaces.putAll(cube.uv.faces)
        }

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
        if (faces.size < 2) {
            return null
        }

        val resolvedFaces = GeckoUvMapper.resolve(cube)

        val selectedFaces = faces.intersect(resolvedFaces.keys)

        if (selectedFaces.size < 2) {
            return null
        }

        val bounds = selectedFaces.mapNotNull { face ->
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

        val updatedFaces =
            linkedMapOf<String, CubeFaceUv>()

        // При групповых операциях Box UV всегда
        // преобразуется в независимые UV-грани.
        if (cube.uv.boxUv != null) {
            resolvedFaces.forEach { (face, faceUv) ->
                updatedFaces[face.key] = CubeFaceUv(
                    uv = faceUv.uv,
                    uvSize = faceUv.uvSize,
                    uvRotation = faceUv.rotation
                )
            }
        } else {
            updatedFaces.putAll(cube.uv.faces)
        }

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

        val offsets =
            linkedMapOf<GeckoUvMapper.Face, Float>()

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
}
