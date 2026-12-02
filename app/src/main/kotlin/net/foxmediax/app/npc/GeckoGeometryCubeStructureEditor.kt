package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

/**
 * Операции структурного редактирования кубов GeckoLib.
 *
 * Все операции создают новую Geometry и не изменяют
 * исходную геометрию.
 *
 * Существующие кубы сохраняют sourceIndex.
 * Новые кубы получают sourceIndex = null.
 */
object GeckoGeometryCubeStructureEditor {

    private const val MAX_COORDINATE = 1_000_000f
    private const val MAX_INFLATE = 64f

    /**
     * Добавляет новый куб в конец списка выбранной кости.
     *
     * Новый куб создаётся размером 1x1x1,
     * в начале координат, с box UV [0, 0].
     */
    fun addCube(
        geometry: Geometry,
        boneName: String,
        origin: Vec3 = Vec3.ZERO,
        size: Vec3 = Vec3(1f, 1f, 1f),
        uv: CubeUv = CubeUv(
            boxUv = Vec2(0f, 0f)
        )
    ): Geometry {
        validateGeometry(geometry)

        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        validateVector(origin, "Cube Origin")
        validateVector(size, "Cube Size")
        validateSize(size)
        validateUv(uv)

        require(geometry.cubeCount < GeckoGeometryLoader.MAX_CUBES) {
            "Достигнут максимальный лимит кубов геометрии."
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val bones = geometry.bones.toMutableList()
        val bone = bones[boneIndex]

        require(bone.cubes.size < GeckoGeometryLoader.MAX_CUBES) {
            "Кость '$boneName' содержит слишком много кубов."
        }

        val cube = Cube(
            origin = origin,
            size = size,
            pivot = null,
            rotation = null,
            inflate = null,
            mirror = bone.mirror,
            uv = uv,
            sourceIndex = null
        )

        bones[boneIndex] = bone.copy(
            cubes = bone.cubes + cube
        )

        return geometry.copy(
            bones = bones
        )
    }

    /**
     * Дублирует выбранный куб в конец списка кости.
     *
     * Копируются:
     * - размеры;
     * - координаты;
     * - Pivot;
     * - Rotation;
     * - Inflate;
     * - Mirror;
     * - UV.
     *
     * Исходный индекс не копируется:
     * дубликат считается новым кубом.
     */
    fun duplicateCube(
        geometry: Geometry,
        boneName: String,
        cubeIndex: Int
    ): Geometry {
        validateGeometry(geometry)

        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        require(geometry.cubeCount < GeckoGeometryLoader.MAX_CUBES) {
            "Достигнут максимальный лимит кубов геометрии."
        }

        val bones = geometry.bones.toMutableList()
        val bone = bones[boneIndex]

        val sourceCube = bone.cubes.getOrNull(cubeIndex)
            ?: throw IllegalArgumentException(
                "Куб №${cubeIndex + 1} не найден."
            )

        val duplicate = sourceCube.copy(
            sourceIndex = null
        )

        bones[boneIndex] = bone.copy(
            cubes = bone.cubes + duplicate
        )

        return geometry.copy(
            bones = bones
        )
    }

    /**
     * Удаляет куб по его текущему индексу в редакторе.
     *
     * Остальные кубы сохраняют исходные sourceIndex.
     * Поэтому удалять можно любой куб, а не только последний.
     */
    fun removeCube(
        geometry: Geometry,
        boneName: String,
        cubeIndex: Int
    ): Geometry {
        validateGeometry(geometry)

        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val bones = geometry.bones.toMutableList()
        val bone = bones[boneIndex]

        require(cubeIndex in bone.cubes.indices) {
            "Куб №${cubeIndex + 1} не найден."
        }

        val updatedCubes = bone.cubes.toMutableList()
        updatedCubes.removeAt(cubeIndex)

        bones[boneIndex] = bone.copy(
            cubes = updatedCubes
        )

        return geometry.copy(
            bones = bones
        )
    }

    private fun validateGeometry(
        geometry: Geometry
    ) {
        require(geometry.cubeCount <= GeckoGeometryLoader.MAX_CUBES) {
            "Геометрия превышает максимальное количество кубов."
        }
    }

    private fun validateVector(
        vector: Vec3,
        label: String
    ) {
        validateCoordinate(vector.x, "$label.X")
        validateCoordinate(vector.y, "$label.Y")
        validateCoordinate(vector.z, "$label.Z")
    }

    private fun validateCoordinate(
        value: Float,
        label: String
    ) {
        require(value.isFinite()) {
            "$label не может быть NaN или Infinity."
        }

        require(kotlin.math.abs(value) <= MAX_COORDINATE) {
            "$label выходит за допустимый диапазон."
        }
    }

    private fun validateSize(
        size: Vec3
    ) {
        require(
            size.x >= 0f &&
                    size.y >= 0f &&
                    size.z >= 0f
        ) {
            "Размеры куба не могут быть отрицательными."
        }
    }

    private fun validateUv(
        uv: CubeUv
    ) {
        if (uv.boxUv != null) {
            require(uv.faces.isEmpty()) {
                "UV не может одновременно содержать box UV и UV отдельных граней."
            }

            validateCoordinate(uv.boxUv.x, "UV.X")
            validateCoordinate(uv.boxUv.y, "UV.Y")

            return
        }

        require(uv.faces.isNotEmpty()) {
            "UV куба не может быть пустым."
        }

        val allowedFaces = setOf(
            "north",
            "south",
            "east",
            "west",
            "up",
            "down"
        )

        for ((faceName, face) in uv.faces) {
            require(faceName in allowedFaces) {
                "Неизвестная UV-грань '$faceName'."
            }

            validateCoordinate(face.uv.x, "$faceName.UV.X")
            validateCoordinate(face.uv.y, "$faceName.UV.Y")

            validateCoordinate(face.uvSize.x, "$faceName.UVSize.X")
            validateCoordinate(face.uvSize.y, "$faceName.UVSize.Y")

            require(face.uvRotation in setOf(0, 90, 180, 270)) {
                "Некорректный UV Rotation грани '$faceName'."
            }
        }
    }
}