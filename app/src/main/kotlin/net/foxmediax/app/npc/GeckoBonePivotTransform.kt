package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Вычисление мировых Pivot и направлений локальных осей костей.
 *
 * В отличие от GeckoGeometryTransform, этот класс рассчитывает
 * трансформации для всех костей, в том числе для костей без кубов.
 *
 * Порядок применения вращений соответствует GeckoGeometryTransform:
 * X, затем Y, затем Z.
 */
object GeckoBonePivotTransform {

    data class TransformedBone(
        val boneName: String,
        val pivot: Vec3,
        val axisX: Vec3,
        val axisY: Vec3,
        val axisZ: Vec3
    )

    /**
     * Рассчитывает мировые Pivot и оси всех костей.
     *
     * Результат соответствует исходному порядку geometry.bones.
     */
    fun transform(
        geometry: Geometry
    ): List<TransformedBone> {
        val bones = geometry.bones

        if (bones.isEmpty()) {
            return emptyList()
        }

        require(bones.size <= GeckoGeometryLoader.MAX_BONES) {
            "Геометрия превышает максимальное количество костей."
        }

        val bonesByName = bones.associateBy {
            it.name
        }

        require(bonesByName.size == bones.size) {
            "Геометрия содержит повторяющиеся имена костей."
        }

        bones.forEach { bone ->
            require(bone.name.isNotBlank()) {
                "Имя кости не может быть пустым."
            }

            val parentName = bone.parent
                ?: return@forEach

            require(parentName != bone.name) {
                "Кость '${bone.name}' не может быть родителем самой себя."
            }

            require(parentName in bonesByName) {
                "У кости '${bone.name}' отсутствует родитель '$parentName'."
            }
        }

        val worldMatrices = mutableMapOf<String, Matrix4>()

        /**
         * Вычисляет матрицу кости и всех её родителей.
         *
         * Алгоритм итеративный: длинная иерархия не приводит
         * к рекурсивному переполнению стека.
         */
        fun worldMatrix(
            bone: Bone
        ): Matrix4 {
            worldMatrices[bone.name]?.let {
                return it
            }

            val chain = mutableListOf<Bone>()
            val visited = mutableSetOf<String>()

            var current: Bone? = bone
            var parentMatrix = Matrix4.IDENTITY

            while (current != null) {
                val currentBone = current

                val cached = worldMatrices[currentBone.name]

                if (cached != null) {
                    parentMatrix = cached
                    break
                }

                require(visited.add(currentBone.name)) {
                    "Обнаружен цикл трансформаций костей " +
                            "около '${currentBone.name}'."
                }

                chain += currentBone

                current = currentBone.parent?.let { parentName ->
                    bonesByName[parentName]
                        ?: throw IllegalArgumentException(
                            "У кости '${currentBone.name}' " +
                                    "отсутствует родитель '$parentName'."
                        )
                }
            }

            for (entry in chain.asReversed()) {
                val localMatrix = Matrix4.aroundPivot(
                    pivot = entry.pivot,
                    rotation = entry.rotation
                )

                parentMatrix = parentMatrix * localMatrix

                worldMatrices[entry.name] = parentMatrix
            }

            return worldMatrices.getValue(bone.name)
        }

        return bones.map { bone ->
            val matrix = worldMatrix(bone)

            TransformedBone(
                boneName = bone.name,
                pivot = matrix.transformPoint(bone.pivot),
                axisX = matrix.transformDirection(
                    Vec3(1f, 0f, 0f)
                ),
                axisY = matrix.transformDirection(
                    Vec3(0f, 1f, 0f)
                ),
                axisZ = matrix.transformDirection(
                    Vec3(0f, 0f, 1f)
                )
            )
        }
    }

    /**
     * Матрица 4x4 с row-major хранением.
     *
     * Используется та же система координат и порядок
     * матричного умножения, что и в GeckoGeometryTransform.
     */
    private class Matrix4 private constructor(
        private val values: DoubleArray
    ) {

        operator fun times(
            other: Matrix4
        ): Matrix4 {
            val result = DoubleArray(16)

            for (row in 0..3) {
                for (column in 0..3) {
                    var value = 0.0

                    for (index in 0..3) {
                        value +=
                            values[row * 4 + index] *
                                    other.values[index * 4 + column]
                    }

                    result[row * 4 + column] = value
                }
            }

            return Matrix4(result)
        }

        fun transformPoint(
            point: Vec3
        ): Vec3 {
            val x = point.x.toDouble()
            val y = point.y.toDouble()
            val z = point.z.toDouble()

            val transformedX =
                values[0] * x +
                        values[1] * y +
                        values[2] * z +
                        values[3]

            val transformedY =
                values[4] * x +
                        values[5] * y +
                        values[6] * z +
                        values[7]

            val transformedZ =
                values[8] * x +
                        values[9] * y +
                        values[10] * z +
                        values[11]

            val w =
                values[12] * x +
                        values[13] * y +
                        values[14] * z +
                        values[15]

            val divisor = if (abs(w) > 1.0e-12) {
                w
            } else {
                1.0
            }

            return Vec3(
                x = (transformedX / divisor).toFloat(),
                y = (transformedY / divisor).toFloat(),
                z = (transformedZ / divisor).toFloat()
            )
        }

        fun transformDirection(
            direction: Vec3
        ): Vec3 {
            val x = direction.x.toDouble()
            val y = direction.y.toDouble()
            val z = direction.z.toDouble()

            return Vec3(
                x = (
                        values[0] * x +
                                values[1] * y +
                                values[2] * z
                        ).toFloat(),
                y = (
                        values[4] * x +
                                values[5] * y +
                                values[6] * z
                        ).toFloat(),
                z = (
                        values[8] * x +
                                values[9] * y +
                                values[10] * z
                        ).toFloat()
            )
        }

        companion object {

            val IDENTITY = Matrix4(
                doubleArrayOf(
                    1.0, 0.0, 0.0, 0.0,
                    0.0, 1.0, 0.0, 0.0,
                    0.0, 0.0, 1.0, 0.0,
                    0.0, 0.0, 0.0, 1.0
                )
            )

            private fun translation(
                x: Double,
                y: Double,
                z: Double
            ): Matrix4 {
                return Matrix4(
                    doubleArrayOf(
                        1.0, 0.0, 0.0, x,
                        0.0, 1.0, 0.0, y,
                        0.0, 0.0, 1.0, z,
                        0.0, 0.0, 0.0, 1.0
                    )
                )
            }

            private fun rotationX(
                degrees: Double
            ): Matrix4 {
                val radians = Math.toRadians(degrees)
                val cosine = cos(radians)
                val sine = sin(radians)

                return Matrix4(
                    doubleArrayOf(
                        1.0, 0.0, 0.0, 0.0,
                        0.0, cosine, -sine, 0.0,
                        0.0, sine, cosine, 0.0,
                        0.0, 0.0, 0.0, 1.0
                    )
                )
            }

            private fun rotationY(
                degrees: Double
            ): Matrix4 {
                val radians = Math.toRadians(degrees)
                val cosine = cos(radians)
                val sine = sin(radians)

                return Matrix4(
                    doubleArrayOf(
                        cosine, 0.0, sine, 0.0,
                        0.0, 1.0, 0.0, 0.0,
                        -sine, 0.0, cosine, 0.0,
                        0.0, 0.0, 0.0, 1.0
                    )
                )
            }

            private fun rotationZ(
                degrees: Double
            ): Matrix4 {
                val radians = Math.toRadians(degrees)
                val cosine = cos(radians)
                val sine = sin(radians)

                return Matrix4(
                    doubleArrayOf(
                        cosine, -sine, 0.0, 0.0,
                        sine, cosine, 0.0, 0.0,
                        0.0, 0.0, 1.0, 0.0,
                        0.0, 0.0, 0.0, 1.0
                    )
                )
            }

            /**
             * Последовательность вращений: X, затем Y, затем Z.
             */
            private fun rotation(
                rotation: Vec3?
            ): Matrix4 {
                if (rotation == null) {
                    return IDENTITY
                }

                return rotationZ(rotation.z.toDouble()) *
                        rotationY(rotation.y.toDouble()) *
                        rotationX(rotation.x.toDouble())
            }

            fun aroundPivot(
                pivot: Vec3,
                rotation: Vec3?
            ): Matrix4 {
                if (
                    rotation == null ||
                    (
                            rotation.x == 0f &&
                                    rotation.y == 0f &&
                                    rotation.z == 0f
                            )
                ) {
                    return IDENTITY
                }

                return translation(
                    pivot.x.toDouble(),
                    pivot.y.toDouble(),
                    pivot.z.toDouble()
                ) *
                        rotation(rotation) *
                        translation(
                            -pivot.x.toDouble(),
                            -pivot.y.toDouble(),
                            -pivot.z.toDouble()
                        )
            }
        }
    }
}