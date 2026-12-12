package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

object GeckoGeometryEditor {

    private const val MAX_COORDINATE_ABS = 1_000_000f
    private const val MAX_INFLATE_ABS = 64f

    fun updateBoneTransform(
        geometry: Geometry,
        boneName: String,
        pivot: Vec3,
        rotation: Vec3?
    ): Geometry {
        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        validateVector(pivot, "Pivot")
        rotation?.let {
            validateVector(it, "Rotation")
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val normalizedRotation = normalizeRotation(rotation)
        val updatedBones = geometry.bones.toMutableList()

        updatedBones[boneIndex] = updatedBones[boneIndex].copy(
            pivot = pivot,
            rotation = normalizedRotation
        )

        return geometry.copy(bones = updatedBones)
    }

    /**
     * Изменяет дополнительные свойства кости.
     *
     * Трансформация и остальные кости остаются нетронутыми.
     * Mirror наследуемых кубов обновляется вместе с костью,
     * а явные настройки кубов сохраняются.
     * Исходная Geometry не модифицируется.
     */
    fun updateBoneProperties(
        geometry: Geometry,
        boneName: String,
        inflate: Float,
        mirror: Boolean,
        reset: Boolean
    ): Geometry {
        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(inflate.isFinite()) {
            "Bone Inflate не может быть NaN или Infinity."
        }

        require(inflate in -MAX_INFLATE_ABS..MAX_INFLATE_ABS) {
            "Bone Inflate должен находиться в диапазоне -64..64."
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val updatedBones = geometry.bones.toMutableList()
        val currentBone = updatedBones[boneIndex]

        /*
         * Cube.mirror хранит эффективное значение:
         * - sourceMirror == null: значение наследуется от кости;
         * - sourceMirror != null: у куба есть собственный override.
         *
         * При изменении Bone Mirror UV обновляем только наследуемые
         * кубы. Явные настройки отдельных кубов остаются неизменными.
         */
        val updatedCubes = if (currentBone.mirror == mirror) {
            currentBone.cubes
        } else {
            currentBone.cubes.map { cube ->
                if (cube.sourceMirror == null) {
                    cube.copy(mirror = mirror)
                } else {
                    cube
                }
            }
        }

        updatedBones[boneIndex] = currentBone.copy(
            inflate = inflate,
            mirror = mirror,
            reset = reset,
            cubes = updatedCubes
        )

        return geometry.copy(
            bones = updatedBones
        )
    }

    fun restoreBoneTransform(
        geometry: Geometry,
        originalGeometry: Geometry,
        boneName: String
    ): Geometry {
        val originalBone = originalGeometry.bones.firstOrNull {
            it.name == boneName
        } ?: throw IllegalArgumentException(
            "Исходная кость '$boneName' не найдена."
        )

        return updateBoneTransform(
            geometry = geometry,
            boneName = boneName,
            pivot = originalBone.pivot,
            rotation = originalBone.rotation
        )
    }

    /**
     * Изменяет параметры отдельного куба.
     *
     * UV и mirror сохраняются из текущего куба.
     * Исходная Geometry не модифицируется.
     */
    fun updateCube(
        geometry: Geometry,
        boneName: String,
        cubeIndex: Int,
        origin: Vec3,
        size: Vec3,
        pivot: Vec3?,
        rotation: Vec3?,
        inflate: Float?
    ): Geometry {
        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(cubeIndex >= 0) {
            "Индекс куба не может быть отрицательным."
        }

        validateVector(origin, "Cube Origin")
        validateVector(size, "Cube Size")

        require(
            size.x >= 0f &&
                    size.y >= 0f &&
                    size.z >= 0f
        ) {
            "Размеры куба не могут быть отрицательными."
        }

        pivot?.let {
            validateVector(it, "Cube Pivot")
        }

        rotation?.let {
            validateVector(it, "Cube Rotation")
        }

        if (inflate != null) {
            require(inflate.isFinite()) {
                "Cube Inflate не может быть NaN или Infinity."
            }

            require(inflate in -MAX_INFLATE_ABS..MAX_INFLATE_ABS) {
                "Cube Inflate должен находиться в диапазоне -64..64."
            }
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val updatedBones = geometry.bones.toMutableList()
        val bone = updatedBones[boneIndex]

        require(cubeIndex in bone.cubes.indices) {
            "Куб №${cubeIndex + 1} не найден в кости '$boneName'."
        }

        val updatedCubes = bone.cubes.toMutableList()
        val currentCube = updatedCubes[cubeIndex]

        updatedCubes[cubeIndex] = currentCube.copy(
            origin = origin,
            size = size,
            pivot = pivot,
            rotation = normalizeRotation(rotation),
            inflate = inflate
        )

        updatedBones[boneIndex] = bone.copy(
            cubes = updatedCubes
        )

        return geometry.copy(
            bones = updatedBones
        )
    }

    /**
     * Восстанавливает параметры куба из исходной геометрии.
     *
     * Трансформации кости и остальные кубы остаются нетронутыми.
     */
    fun restoreCube(
        geometry: Geometry,
        originalGeometry: Geometry,
        boneName: String,
        cubeIndex: Int
    ): Geometry {
        val originalBone = originalGeometry.bones.firstOrNull {
            it.name == boneName
        } ?: throw IllegalArgumentException(
            "Исходная кость '$boneName' не найдена."
        )

        require(cubeIndex in originalBone.cubes.indices) {
            "Исходный куб №${cubeIndex + 1} не найден."
        }

        val originalCube = originalBone.cubes[cubeIndex]

        return updateCube(
            geometry = geometry,
            boneName = boneName,
            cubeIndex = cubeIndex,
            origin = originalCube.origin,
            size = originalCube.size,
            pivot = originalCube.pivot,
            rotation = originalCube.rotation,
            inflate = originalCube.inflate
        )
    }

    private fun normalizeRotation(
        rotation: Vec3?
    ): Vec3? {
        return rotation?.takeUnless {
            it.x == 0f &&
                    it.y == 0f &&
                    it.z == 0f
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

        require(kotlin.math.abs(value) <= MAX_COORDINATE_ABS) {
            "$label выходит за допустимый диапазон."
        }
    }
}