package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

object GeckoGeometryEditor {

    private const val MAX_COORDINATE_ABS = 1_000_000f

    /**
     * Обновляет Pivot и Rotation указанной кости.
     *
     * Исходная геометрия не изменяется:
     * создаётся новая Geometry с обновлённым списком костей.
     */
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

        // Нулевое вращение не требует отдельной трансформации.
        val normalizedRotation = rotation?.takeUnless {
            it.x == 0f && it.y == 0f && it.z == 0f
        }

        val updatedBones = geometry.bones.toMutableList()
        val originalBone = updatedBones[boneIndex]

        updatedBones[boneIndex] = originalBone.copy(
            pivot = pivot,
            rotation = normalizedRotation
        )

        return geometry.copy(
            bones = updatedBones
        )
    }

    /**
     * Восстанавливает Pivot и Rotation одной кости
     * из исходной импортированной геометрии.
     *
     * Остальные параметры и кости не затрагиваются.
     */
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