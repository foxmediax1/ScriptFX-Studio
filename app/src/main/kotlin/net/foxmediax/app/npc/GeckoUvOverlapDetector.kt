package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoUvMapper.Face
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Поиск пересечений UV-граней.
 *
 * Поддерживает:
 * - Box UV;
 * - per-face UV;
 * - отрицательные размеры UV;
 * - UV-повороты;
 * - выборочный анализ заданных граней;
 * - пересечения внутри одного куба и между разными кубами;
 * - ограничение количества проверок для больших моделей.
 *
 * Класс не зависит от Compose.
 *
 * Найденное пересечение является предупреждением, а не ошибкой:
 * совмещённые UV могут использоваться намеренно.
 */
object GeckoUvOverlapDetector {

    private const val DEFAULT_MINIMUM_AREA = 0.0001f
    private const val EPSILON = 0.0001f

    private data class FaceRectangle(
        val id: Int,
        val reference: FaceRef,
        val bounds: Bounds,
        val area: Float
    )

    /**
     * Прямоугольные границы UV-грани.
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

        val area: Float
            get() = width * height

        val centerU: Float
            get() = (left + right) * 0.5f

        val centerV: Float
            get() = (top + bottom) * 0.5f
    }

    /**
     * Информация о пересечении двух UV-граней.
     *
     * firstCoverage и secondCoverage показывают,
     * какую долю площади каждой грани занимает пересечение.
     *
     * isExactMatch означает, что прямоугольники граней
     * совпадают в пределах EPSILON.
     */
    data class Overlap(
        val first: FaceRef,
        val second: FaceRef,
        val intersection: Bounds,
        val intersectionArea: Float,
        val firstCoverage: Float,
        val secondCoverage: Float,
        val isExactMatch: Boolean
    )

    /**
     * Результат анализа UV-развёртки.
     *
     * truncated = true означает, что достигнут один из лимитов.
     * В этом случае список overlaps может быть неполным.
     */
    data class AnalysisResult(
        val overlaps: List<Overlap>,
        val analyzedFaceCount: Int,
        val pairChecks: Long,
        val truncated: Boolean
    )

    /**
     * Анализирует UV-гранями переданные кубы.
     *
     * cubes:
     * индекс куба -> данные куба.
     *
     * faces:
     * null — анализировать все найденные UV-грани;
     * непустой набор — анализировать только указанные грани.
     *
     * minimumIntersectionArea:
     * минимальная площадь пересечения, которую нужно учитывать.
     * Небольшие численные погрешности и почти нулевые контакты
     * отбрасываются.
     *
     * maxPairChecks:
     * верхний предел проверок пар прямоугольников.
     *
     * maxOverlaps:
     * максимальное количество сохраняемых пересечений.
     *
     * Алгоритм использует sweep-line по горизонтальной оси.
     * Для удаления завершившихся интервалов применяется очередь
     * с приоритетом по правой границе.
     */
    fun analyze(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>? = null,
        minimumIntersectionArea: Float = DEFAULT_MINIMUM_AREA,
        maxPairChecks: Long = 2_000_000L,
        maxOverlaps: Int = 10_000
    ): AnalysisResult {
        require(
            minimumIntersectionArea.isFinite() &&
                    minimumIntersectionArea >= 0f
        ) {
            "Минимальная площадь пересечения должна быть конечным неотрицательным числом."
        }

        require(maxPairChecks > 0L) {
            "maxPairChecks должен быть больше нуля."
        }

        require(maxOverlaps > 0) {
            "maxOverlaps должен быть больше нуля."
        }

        if (cubes.isEmpty()) {
            return AnalysisResult(
                overlaps = emptyList(),
                analyzedFaceCount = 0,
                pairChecks = 0L,
                truncated = false
            )
        }

        val rectangles = collectRectangles(
            cubes = cubes,
            faces = faces
        )

        if (rectangles.size < 2) {
            return AnalysisResult(
                overlaps = emptyList(),
                analyzedFaceCount = rectangles.size,
                pairChecks = 0L,
                truncated = false
            )
        }

        val sorted = rectangles.sortedWith(
            compareBy<FaceRectangle>(
                { it.bounds.left },
                { it.bounds.top },
                { it.reference.cubeIndex },
                { it.reference.face.ordinal }
            )
        )

        val activeByRight = PriorityQueue<FaceRectangle>(
            compareBy<FaceRectangle>(
                { it.bounds.right },
                { it.id }
            )
        )

        val activeById = linkedMapOf<Int, FaceRectangle>()

        val overlaps = mutableListOf<Overlap>()

        var pairChecks = 0L

        for (current in sorted) {
            /*
             * Удаляем прямоугольники, которые уже завершились
             * до текущей левой границы.
             *
             * Равенство границ означает только касание,
             * поэтому такие интервалы можно удалить.
             */
            while (true) {
                val expired = activeByRight.peek()
                    ?: break

                if (
                    expired.bounds.right <=
                    current.bounds.left + EPSILON
                ) {
                    activeByRight.poll()
                    activeById.remove(expired.id)
                } else {
                    break
                }
            }

            /*
             * Проверяем вертикальное пересечение только среди
             * прямоугольников, активных по горизонтальной оси.
             */
            for (previous in activeById.values) {
                if (pairChecks >= maxPairChecks) {
                    return createResult(
                        overlaps = overlaps,
                        analyzedFaceCount = rectangles.size,
                        pairChecks = pairChecks,
                        truncated = true
                    )
                }

                pairChecks++

                val intersection = intersect(
                    first = previous.bounds,
                    second = current.bounds
                ) ?: continue

                val intersectionArea = intersection.area

                if (
                    !intersectionArea.isFinite() ||
                    intersectionArea <= minimumIntersectionArea
                ) {
                    continue
                }

                val overlap = Overlap(
                    first = previous.reference,
                    second = current.reference,
                    intersection = intersection,
                    intersectionArea = intersectionArea,
                    firstCoverage = (
                            intersectionArea / previous.area
                            ).coerceIn(0f, 1f),
                    secondCoverage = (
                            intersectionArea / current.area
                            ).coerceIn(0f, 1f),
                    isExactMatch = areSameBounds(
                        previous.bounds,
                        current.bounds
                    )
                )

                overlaps += overlap

                if (overlaps.size >= maxOverlaps) {
                    return createResult(
                        overlaps = overlaps,
                        analyzedFaceCount = rectangles.size,
                        pairChecks = pairChecks,
                        truncated = true
                    )
                }
            }

            activeById[current.id] = current
            activeByRight.add(current)
        }

        return createResult(
            overlaps = overlaps,
            analyzedFaceCount = rectangles.size,
            pairChecks = pairChecks,
            truncated = false
        )
    }

    /**
     * Собирает прямоугольники существующих UV-граней.
     *
     * Реальные UV-углы берутся из GeckoUvMapper.corners(),
     * поэтому отрицательные размеры и uv_rotation учитываются
     * при вычислении границ.
     */
    private fun collectRectangles(
        cubes: Map<Int, Cube>,
        faces: Set<FaceRef>?
    ): List<FaceRectangle> {
        val result = mutableListOf<FaceRectangle>()

        val selected = faces
            ?.groupBy { it.cubeIndex }
            ?.mapValues { (_, references) ->
                references.mapTo(linkedSetOf()) {
                    it.face
                }
            }

        var nextId = 0

        cubes.toSortedMap().forEach { (cubeIndex, cube) ->
            require(cubeIndex >= 0) {
                "Индекс куба не может быть отрицательным."
            }

            val allowedFaces = selected?.get(cubeIndex)

            if (
                selected != null &&
                allowedFaces == null
            ) {
                return@forEach
            }

            GeckoUvMapper.resolve(cube)
                .toSortedMap(
                    compareBy<Face> {
                        it.ordinal
                    }
                )
                .forEach { (face, faceUv) ->
                    if (
                        allowedFaces != null &&
                        face !in allowedFaces
                    ) {
                        return@forEach
                    }

                    val corners = GeckoUvMapper.corners(faceUv)

                    require(corners.size == 4) {
                        "UV-грань должна содержать четыре угла."
                    }

                    require(
                        corners.all {
                            it.x.isFinite() && it.y.isFinite()
                        }
                    ) {
                        "UV-грань содержит не конечные координаты."
                    }

                    val bounds = Bounds(
                        left = corners.minOf { it.x },
                        top = corners.minOf { it.y },
                        right = corners.maxOf { it.x },
                        bottom = corners.maxOf { it.y }
                    )

                    if (
                        bounds.width <= EPSILON ||
                        bounds.height <= EPSILON
                    ) {
                        return@forEach
                    }

                    val area = bounds.area

                    if (!area.isFinite() || area <= EPSILON) {
                        return@forEach
                    }

                    result += FaceRectangle(
                        id = nextId++,
                        reference = FaceRef(
                            cubeIndex = cubeIndex,
                            face = face
                        ),
                        bounds = bounds,
                        area = area
                    )
                }
        }

        return result
    }

    /**
     * Возвращает общую область двух прямоугольников.
     *
     * Касание границ не считается пересечением.
     */
    private fun intersect(
        first: Bounds,
        second: Bounds
    ): Bounds? {
        val left = max(first.left, second.left)
        val top = max(first.top, second.top)
        val right = min(first.right, second.right)
        val bottom = min(first.bottom, second.bottom)

        val width = right - left
        val height = bottom - top

        if (
            width <= EPSILON ||
            height <= EPSILON
        ) {
            return null
        }

        return Bounds(
            left = left,
            top = top,
            right = right,
            bottom = bottom
        )
    }

    private fun areSameBounds(
        first: Bounds,
        second: Bounds
    ): Boolean {
        return abs(first.left - second.left) <= EPSILON &&
                abs(first.top - second.top) <= EPSILON &&
                abs(first.right - second.right) <= EPSILON &&
                abs(first.bottom - second.bottom) <= EPSILON
    }

    private fun createResult(
        overlaps: List<Overlap>,
        analyzedFaceCount: Int,
        pairChecks: Long,
        truncated: Boolean
    ): AnalysisResult {
        val sortedOverlaps = overlaps.sortedWith(
            compareBy<Overlap>(
                { it.first.cubeIndex },
                { it.first.face.ordinal },
                { it.second.cubeIndex },
                { it.second.face.ordinal }
            )
        )

        return AnalysisResult(
            overlaps = sortedOverlaps,
            analyzedFaceCount = analyzedFaceCount,
            pairChecks = pairChecks,
            truncated = truncated
        )
    }
}