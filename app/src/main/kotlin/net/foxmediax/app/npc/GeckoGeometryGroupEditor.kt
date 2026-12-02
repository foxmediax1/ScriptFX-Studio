package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

object GeckoGeometryGroupEditor {

    private const val EPSILON = 0.00001f
    private const val MAX_COORDINATE = 1_000_000f
    private const val MAX_ROTATION = 360_000f

    enum class Axis {
        X,
        Y,
        Z
    }

    /**
     * Перемещает группу кубов на один и тот же вектор.
     *
     * У всех выбранных кубов:
     * - Origin перемещается на delta;
     * - явно заданный Pivot перемещается на delta;
     * - Size, Rotation, UV, Inflate и Mirror сохраняются.
     *
     * Неизменённые кубы и кости остаются нетронутыми.
     */
    fun translate(
        geometry: Geometry,
        boneName: String,
        cubeIndices: Set<Int>,
        delta: Vec3
    ): Geometry {
        validateVector(delta, "Group translation")

        if (isZero(delta)) {
            return geometry
        }

        val (boneIndex, indices) = validateSelection(
            geometry = geometry,
            boneName = boneName,
            cubeIndices = cubeIndices
        )

        val bones = geometry.bones.toMutableList()
        val bone = bones[boneIndex]
        val cubes = bone.cubes.toMutableList()

        indices.forEach { index ->
            val cube = cubes[index]

            val newOrigin = add(
                cube.origin,
                delta
            )

            val newPivot = cube.pivot?.let {
                add(it, delta)
            }

            cubes[index] = cube.copy(
                origin = newOrigin,
                pivot = newPivot
            )
        }

        bones[boneIndex] = bone.copy(
            cubes = cubes
        )

        return geometry.copy(
            bones = bones
        )
    }

    /**
     * Вращает выбранные кубы вокруг общего центра выделения.
     *
     * Центр группы рассчитывается как среднее арифметическое
     * эффективных Pivot всех выбранных кубов.
     *
     * Если Pivot куба не задан, используется центр его объёма.
     *
     * При вращении:
     * - Pivot перемещается по окружности вокруг центра группы;
     * - Origin сдвигается на то же расстояние, что и Pivot;
     * - Rotation композиционно изменяется матрицей поворота;
     * - индивидуальные параметры куба сохраняются.
     */
    fun rotate(
        geometry: Geometry,
        boneName: String,
        cubeIndices: Set<Int>,
        axis: Axis,
        angleDegrees: Float
    ): Geometry {
        require(angleDegrees.isFinite()) {
            "Угол вращения должен быть конечным числом."
        }

        require(abs(angleDegrees) <= MAX_ROTATION) {
            "Угол вращения выходит за допустимый диапазон."
        }

        if (abs(angleDegrees) <= EPSILON) {
            return geometry
        }

        val (boneIndex, indices) = validateSelection(
            geometry = geometry,
            boneName = boneName,
            cubeIndices = cubeIndices
        )

        val bone = geometry.bones[boneIndex]
        val selectedCubes = indices.map { bone.cubes[it] }

        val groupCenter = calculateGroupCenter(
            selectedCubes
        )

        val rotationMatrix = Matrix3.axisRotation(
            axis = axis,
            degrees = angleDegrees
        )

        val updatedBones = geometry.bones.toMutableList()
        val updatedCubes = bone.cubes.toMutableList()

        indices.forEach { index ->
            val cube = updatedCubes[index]

            val previousPivot = effectivePivot(cube)

            val relativePivot = subtract(
                previousPivot,
                groupCenter
            )

            val rotatedRelativePivot = rotationMatrix.transform(
                relativePivot
            )

            val newPivot = add(
                groupCenter,
                rotatedRelativePivot
            )

            val pivotDelta = subtract(
                newPivot,
                previousPivot
            )

            val newOrigin = add(
                cube.origin,
                pivotDelta
            )

            val newRotation = composeRotation(
                current = cube.rotation ?: Vec3.ZERO,
                delta = rotationMatrix
            )

            updatedCubes[index] = cube.copy(
                origin = newOrigin,
                pivot = cube.pivot?.let { newPivot },
                rotation = newRotation
            )
        }

        updatedBones[boneIndex] = bone.copy(
            cubes = updatedCubes
        )

        return geometry.copy(
            bones = updatedBones
        )
    }

    /**
     * Обрабатывает изменение от манипулятора активного куба.
     *
     * В viewport манипулятор сообщает целевые Origin и Rotation
     * активного куба. Здесь вычисляется разница между целевыми
     * и текущими значениями, после чего применяется ко всей группе.
     *
     * Во время вращения целевой Origin активного куба остаётся
     * начальным значением жеста. Поэтому при наличии изменения
     * Rotation Origin намеренно не используется для вычисления
     * перемещения.
     */
    fun transformFromActiveCube(
        geometry: Geometry,
        boneName: String,
        cubeIndices: Set<Int>,
        activeCubeIndex: Int,
        targetOrigin: Vec3,
        targetRotation: Vec3
    ): Geometry {
        validateVector(
            targetOrigin,
            "Active cube Origin"
        )

        validateVector(
            targetRotation,
            "Active cube Rotation"
        )

        require(activeCubeIndex in cubeIndices) {
            "Активный куб должен входить в выделенную группу."
        }

        val (boneIndex, indices) = validateSelection(
            geometry = geometry,
            boneName = boneName,
            cubeIndices = cubeIndices
        )

        val activeCube = geometry.bones[boneIndex]
            .cubes[activeCubeIndex]

        val currentRotation = activeCube.rotation ?: Vec3.ZERO

        val rotationDelta = subtract(
            targetRotation,
            currentRotation
        )

        val rotationChanges = listOf(
            Axis.X to rotationDelta.x,
            Axis.Y to rotationDelta.y,
            Axis.Z to rotationDelta.z
        ).filter { (_, value) ->
            abs(value) > EPSILON
        }

        // Манипулятор вращения изменяет только одну ось.
        // Если изменена Rotation, применяем вращение группы.
        if (rotationChanges.isNotEmpty()) {
            require(rotationChanges.size == 1) {
                "Одновременное изменение нескольких осей вращения не поддерживается."
            }

            val (axis, angle) = rotationChanges.single()

            return rotate(
                geometry = geometry,
                boneName = boneName,
                cubeIndices = indices,
                axis = axis,
                angleDegrees = angle
            )
        }

        // Если вращение не менялось, это перемещение группы.
        val translationDelta = subtract(
            targetOrigin,
            activeCube.origin
        )

        return translate(
            geometry = geometry,
            boneName = boneName,
            cubeIndices = indices,
            delta = translationDelta
        )
    }

    /**
     * Рассчитывает центр группы по эффективным Pivot кубов.
     */
    fun calculateGroupCenter(
        cubes: List<net.foxmediax.app.npc.GeckoGeometryLoader.Cube>
    ): Vec3 {
        require(cubes.isNotEmpty()) {
            "Невозможно определить центр пустой группы."
        }

        var x = 0.0
        var y = 0.0
        var z = 0.0

        cubes.forEach { cube ->
            val pivot = effectivePivot(cube)

            x += pivot.x.toDouble()
            y += pivot.y.toDouble()
            z += pivot.z.toDouble()
        }

        val count = cubes.size.toDouble()

        return Vec3(
            x = (x / count).toFloat(),
            y = (y / count).toFloat(),
            z = (z / count).toFloat()
        )
    }

    private fun validateSelection(
        geometry: Geometry,
        boneName: String,
        cubeIndices: Set<Int>
    ): Pair<Int, Set<Int>> {
        require(boneName.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(cubeIndices.isNotEmpty()) {
            "Группа должна содержать хотя бы один куб."
        }

        val boneIndex = geometry.bones.indexOfFirst {
            it.name == boneName
        }

        require(boneIndex >= 0) {
            "Кость '$boneName' не найдена."
        }

        val bone = geometry.bones[boneIndex]

        cubeIndices.forEach { index ->
            require(index in bone.cubes.indices) {
                "Куб №${index + 1} не найден в кости '$boneName'."
            }
        }

        return boneIndex to cubeIndices.toSortedSet()
    }

    private fun effectivePivot(
        cube: net.foxmediax.app.npc.GeckoGeometryLoader.Cube
    ): Vec3 {
        return cube.pivot ?: Vec3(
            x = cube.origin.x + cube.size.x * 0.5f,
            y = cube.origin.y + cube.size.y * 0.5f,
            z = cube.origin.z + cube.size.z * 0.5f
        )
    }

    private fun composeRotation(
        current: Vec3,
        delta: Matrix3
    ): Vec3? {
        val currentMatrix = Matrix3.fromEuler(
            current
        )

        val result = (delta * currentMatrix).toEulerNear(
            reference = current
        )

        if (
            abs(result.x) <= EPSILON &&
            abs(result.y) <= EPSILON &&
            abs(result.z) <= EPSILON
        ) {
            return null
        }

        return result
    }

    private fun add(
        first: Vec3,
        second: Vec3
    ): Vec3 {
        val result = Vec3(
            x = first.x + second.x,
            y = first.y + second.y,
            z = first.z + second.z
        )

        validateVector(
            result,
            "Group transform result"
        )

        return result
    }

    private fun subtract(
        first: Vec3,
        second: Vec3
    ): Vec3 {
        return Vec3(
            x = first.x - second.x,
            y = first.y - second.y,
            z = first.z - second.z
        )
    }

    private fun isZero(
        vector: Vec3
    ): Boolean {
        return abs(vector.x) <= EPSILON &&
                abs(vector.y) <= EPSILON &&
                abs(vector.z) <= EPSILON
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
            "$label должен быть конечным числом."
        }

        require(abs(value) <= MAX_COORDINATE) {
            "$label выходит за допустимый диапазон."
        }
    }

    /**
     * Матрица вращения 3x3.
     *
     * Формат углов соответствует GeckoGeometryTransform:
     * R = Rz * Ry * Rx.
     */
    private class Matrix3(
        private val values: DoubleArray
    ) {

        operator fun times(
            other: Matrix3
        ): Matrix3 {
            val result = DoubleArray(9)

            for (row in 0..2) {
                for (column in 0..2) {
                    var value = 0.0

                    for (index in 0..2) {
                        value +=
                            values[row * 3 + index] *
                                    other.values[index * 3 + column]
                    }

                    result[row * 3 + column] = value
                }
            }

            return Matrix3(result)
        }

        fun transform(
            vector: Vec3
        ): Vec3 {
            val x = vector.x.toDouble()
            val y = vector.y.toDouble()
            val z = vector.z.toDouble()

            return Vec3(
                x = (
                        values[0] * x +
                                values[1] * y +
                                values[2] * z
                        ).toFloat(),
                y = (
                        values[3] * x +
                                values[4] * y +
                                values[5] * z
                        ).toFloat(),
                z = (
                        values[6] * x +
                                values[7] * y +
                                values[8] * z
                        ).toFloat()
            )
        }

        /**
         * Извлекает Euler XYZ из матрицы Rz * Ry * Rx.
         *
         * Результат разворачивается рядом с reference,
         * чтобы значения не прыгали на границе -180/180
         * во время непрерывного перетаскивания.
         */
        fun toEulerNear(
            reference: Vec3
        ): Vec3 {
            val sinY = (-values[6]).coerceIn(-1.0, 1.0)
            val y = asin(sinY)
            val cosY = cos(y)

            val x: Double
            val z: Double

            if (abs(cosY) > 0.000001) {
                x = atan2(
                    values[7],
                    values[8]
                )

                z = atan2(
                    values[3],
                    values[0]
                )
            } else {
                // Обработка положения около gimbal lock.
                x = 0.0

                z = atan2(
                    -values[1],
                    values[4]
                )
            }

            return Vec3(
                x = unwrapDegrees(
                    Math.toDegrees(x).toFloat(),
                    reference.x
                ),
                y = unwrapDegrees(
                    Math.toDegrees(y).toFloat(),
                    reference.y
                ),
                z = unwrapDegrees(
                    Math.toDegrees(z).toFloat(),
                    reference.z
                )
            )
        }

        companion object {

            fun axisRotation(
                axis: Axis,
                degrees: Float
            ): Matrix3 {
                val radians = Math.toRadians(
                    degrees.toDouble()
                )

                val c = cos(radians)
                val s = sin(radians)

                return when (axis) {
                    Axis.X -> Matrix3(
                        doubleArrayOf(
                            1.0, 0.0, 0.0,
                            0.0, c, -s,
                            0.0, s, c
                        )
                    )

                    Axis.Y -> Matrix3(
                        doubleArrayOf(
                            c, 0.0, s,
                            0.0, 1.0, 0.0,
                            -s, 0.0, c
                        )
                    )

                    Axis.Z -> Matrix3(
                        doubleArrayOf(
                            c, -s, 0.0,
                            s, c, 0.0,
                            0.0, 0.0, 1.0
                        )
                    )
                }
            }

            fun fromEuler(
                rotation: Vec3
            ): Matrix3 {
                val x = Math.toRadians(rotation.x.toDouble())
                val y = Math.toRadians(rotation.y.toDouble())
                val z = Math.toRadians(rotation.z.toDouble())

                val cx = cos(x)
                val sx = sin(x)

                val cy = cos(y)
                val sy = sin(y)

                val cz = cos(z)
                val sz = sin(z)

                return Matrix3(
                    doubleArrayOf(
                        cz * cy,
                        cz * sy * sx - sz * cx,
                        cz * sy * cx + sz * sx,

                        sz * cy,
                        sz * sy * sx + cz * cx,
                        sz * sy * cx - cz * sx,

                        -sy,
                        cy * sx,
                        cy * cx
                    )
                )
            }
        }
    }

    private fun unwrapDegrees(
        angle: Float,
        reference: Float
    ): Float {
        val turns = round(
            (reference - angle) / 360f
        )

        return angle + turns * 360f
    }
}