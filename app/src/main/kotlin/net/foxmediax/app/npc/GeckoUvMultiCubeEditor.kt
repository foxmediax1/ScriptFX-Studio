
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef

/**
 * Операции над UV-гранями нескольких кубов.
 *
 * Все методы не изменяют исходную геометрию.
 */
object GeckoUvMultiCubeEditor {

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
}
