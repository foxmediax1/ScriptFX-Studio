
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2

/**
 * Редактор UV-развёртки кубов GeckoLib.
 *
 * Поддерживает:
 * - Box UV;
 * - UV отдельных граней;
 * - размеры UV;
 * - поворот UV граней.
 *
 * Все операции создают новую Geometry.
 * Исходная геометрия не изменяется.
 */
object GeckoGeometryUvEditor {

    private const val MAX_UV_COORDINATE_ABS = 1_000_000f

    private val allowedFaces = setOf(
        "north",
        "south",
        "east",
        "west",
        "up",
        "down"
    )

    /**
     * Обновляет UV указанного куба.
     */
    fun updateCubeUv(
        geometry: Geometry,
        boneName: String,
        cubeIndex: Int,
        uv: CubeUv
    ): Geometry {
        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(cubeIndex >= 0) {
            "Индекс куба не может быть отрицательным."
        }

        validateUv(uv)

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val bones = geometry.bones.toMutableList()
        val bone = bones[boneIndex]

        require(cubeIndex in bone.cubes.indices) {
            "Куб №${cubeIndex + 1} не найден в кости '$boneName'."
        }

        val cubes = bone.cubes.toMutableList()
        val cube = cubes[cubeIndex]

        if (cube.uv == uv) {
            return geometry
        }

        cubes[cubeIndex] = cube.copy(
            uv = uv
        )

        bones[boneIndex] = bone.copy(
            cubes = cubes
        )

        return geometry.copy(
            bones = bones
        )
    }

    /**
     * Проверяет корректность UV перед изменением геометрии.
     */
    private fun validateUv(
        uv: CubeUv
    ) {
        if (uv.boxUv != null) {
            require(uv.faces.isEmpty()) {
                "UV не может одновременно содержать Box UV и UV отдельных граней."
            }

            validateVector(
                uv.boxUv,
                "Box UV"
            )

            return
        }

        require(uv.faces.isNotEmpty()) {
            "UV куба не может быть пустым."
        }

        for ((faceName, face) in uv.faces) {
            require(faceName in allowedFaces) {
                "Неизвестная UV-грань '$faceName'."
            }

            validateVector(
                face.uv,
                "$faceName UV"
            )

            validateVector(
                face.uvSize,
                "$faceName UV Size"
            )

            require(
                face.uvRotation in setOf(0, 90, 180, 270)
            ) {
                "UV Rotation грани '$faceName' должен быть 0, 90, 180 или 270."
            }
        }
    }

    private fun validateVector(
        vector: Vec2,
        label: String
    ) {
        validateCoordinate(
            vector.x,
            "$label.X"
        )

        validateCoordinate(
            vector.y,
            "$label.Y"
        )
    }

    private fun validateCoordinate(
        value: Float,
        label: String
    ) {
        require(value.isFinite()) {
            "$label не может быть NaN или Infinity."
        }

        require(
            kotlin.math.abs(value) <= MAX_UV_COORDINATE_ABS
        ) {
            "$label выходит за допустимый диапазон."
        }
    }
}
