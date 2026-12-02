package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.math.cos
import kotlin.math.sin

object GeckoGeometryTransform {

    /**
     * Куб после применения трансформаций его кости
     * и собственной трансформации куба.
     *
     * Порядок вершин:
     * 0 — minX, minY, minZ
     * 1 — maxX, minY, minZ
     * 2 — maxX, maxY, minZ
     * 3 — minX, maxY, minZ
     * 4 — minX, minY, maxZ
     * 5 — maxX, minY, maxZ
     * 6 — maxX, maxY, maxZ
     * 7 — minX, maxY, maxZ
     */
    data class TransformedCube(
        val boneName: String,
        val vertices: List<Vec3>,
        val pivot: Vec3,
        val axisX: Vec3,
        val axisY: Vec3,
        val axisZ: Vec3
    )

    /**
     * Преобразует все кубы геометрии в мировые координаты модели.
     *
     * Учитываются:
     * - родительские кости;
     * - pivot и rotation каждой кости;
     * - rotation и pivot куба;
     * - центр куба как pivot по умолчанию;
     * - наследование inflate от кости.
     *
     * Оси манипулятора возвращаются в системе координат
     * родительской кости. Именно в этой системе задаются
     * Origin и Rotation куба в GeckoLib JSON.
     */
    fun transform(geometry: Geometry): List<TransformedCube> {
        if (geometry.bones.isEmpty()) {
            return emptyList()
        }

        val bonesByName = geometry.bones.associateBy { it.name }

        require(bonesByName.size == geometry.bones.size) {
            "Геометрия содержит повторяющиеся имена костей."
        }

        val worldMatrices = mutableMapOf<String, Matrix4>()

        fun worldMatrix(bone: Bone): Matrix4 {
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
                    "Обнаружен цикл трансформаций костей около '${currentBone.name}'."
                }

                chain += currentBone

                current = currentBone.parent?.let { parentName ->
                    bonesByName[parentName]
                        ?: throw IllegalArgumentException(
                            "У кости '${currentBone.name}' отсутствует родитель '$parentName'."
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

        val result = ArrayList<TransformedCube>(geometry.cubeCount)

        geometry.bones.forEach { bone ->
            val boneMatrix = worldMatrix(bone)

            bone.cubes.forEach { cube ->
                result += transformCube(
                    boneName = bone.name,
                    boneMatrix = boneMatrix,
                    boneInflate = bone.inflate,
                    cube = cube
                )
            }
        }

        return result
    }

    private fun transformCube(
        boneName: String,
        boneMatrix: Matrix4,
        boneInflate: Float,
        cube: Cube
    ): TransformedCube {
        val inflate = cube.inflate ?: boneInflate

        val x0 = cube.origin.x - inflate
        val y0 = cube.origin.y - inflate
        val z0 = cube.origin.z - inflate

        val x1 = cube.origin.x + cube.size.x + inflate
        val y1 = cube.origin.y + cube.size.y + inflate
        val z1 = cube.origin.z + cube.size.z + inflate

        val localVertices = listOf(
            Vec3(x0, y0, z0),
            Vec3(x1, y0, z0),
            Vec3(x1, y1, z0),
            Vec3(x0, y1, z0),
            Vec3(x0, y0, z1),
            Vec3(x1, y0, z1),
            Vec3(x1, y1, z1),
            Vec3(x0, y1, z1)
        )

        val cubePivot = cube.pivot ?: Vec3(
            x = cube.origin.x + cube.size.x * 0.5f,
            y = cube.origin.y + cube.size.y * 0.5f,
            z = cube.origin.z + cube.size.z * 0.5f
        )

        val cubeMatrix = Matrix4.aroundPivot(
            pivot = cubePivot,
            rotation = cube.rotation
        )

        val completeMatrix = boneMatrix * cubeMatrix

        return TransformedCube(
            boneName = boneName,
            vertices = localVertices.map(completeMatrix::transformPoint),
            pivot = boneMatrix.transformPoint(cubePivot),

            // Origin и Rotation куба задаются относительно
            // координат родительской кости.
            axisX = boneMatrix.transformDirection(
                Vec3(1f, 0f, 0f)
            ),
            axisY = boneMatrix.transformDirection(
                Vec3(0f, 1f, 0f)
            ),
            axisZ = boneMatrix.transformDirection(
                Vec3(0f, 0f, 1f)
            )
        )
    }

    /**
     * Матрица 4x4 с row-major хранением и умножением
     * столбцов векторов.
     */
    private class Matrix4 private constructor(
        private val values: DoubleArray
    ) {

        operator fun times(other: Matrix4): Matrix4 {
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

        fun transformPoint(point: Vec3): Vec3 {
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

            val divisor = if (kotlin.math.abs(w) > 1.0e-12) {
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

        fun transformDirection(direction: Vec3): Vec3 {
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

            private fun rotationX(degrees: Double): Matrix4 {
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

            private fun rotationY(degrees: Double): Matrix4 {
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

            private fun rotationZ(degrees: Double): Matrix4 {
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
            private fun rotation(rotation: Vec3?): Matrix4 {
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