
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.math.abs

/**
 * Безопасное редактирование структуры иерархии костей GeckoLib.
 *
 * Поддерживает:
 * - добавление корневых костей и дочерних костей;
 * - переименование костей;
 * - автоматическое обновление ссылок дочерних костей;
 * - изменение родителя;
 * - удаление пустых конечных костей.
 *
 * Все операции возвращают новую геометрию и не изменяют
 * исходный объект.
 *
 * Экспорт JSON выполняется отдельно.
 */
object GeckoGeometryBoneStructureEditor {

    private const val MAX_NAME_LENGTH = 256
    private const val MAX_COORDINATE_ABS = 1_000_000f

    /**
     * Добавляет новую кость.
     *
     * parentName = null создаёт корневую кость.
     *
     * Новая кость добавляется в конец массива bones.
     * Положение в массиве не определяет родительскую связь:
     * она задаётся полем parent.
     */
    fun addBone(
        geometry: Geometry,
        name: String,
        parentName: String? = null,
        pivot: Vec3 = Vec3.ZERO
    ): Geometry {
        validateGeometry(geometry)

        validateName(name)

        require(geometry.bones.none { it.name == name }) {
            "Кость с именем '$name' уже существует."
        }

        require(geometry.bones.size < GeckoGeometryLoader.MAX_BONES) {
            "Достигнут максимальный лимит костей."
        }

        if (parentName != null) {
            require(geometry.bones.any { it.name == parentName }) {
                "Родительская кость '$parentName' не найдена."
            }
        }

        validateVector(
            value = pivot,
            label = "Pivot новой кости"
        )

        val newBone = Bone(
            name = name,
            parent = parentName,
            pivot = pivot
        )

        return geometry.copy(
            bones = geometry.bones + newBone
        )
    }

    /**
     * Переименовывает кость.
     *
     * Все непосредственные дочерние кости автоматически
     * получают обновлённое значение parent.
     *
     * Кубы и остальные параметры костей сохраняются.
     */
    fun renameBone(
        geometry: Geometry,
        currentName: String,
        newName: String
    ): Geometry {
        validateGeometry(geometry)

        val target = geometry.bones.firstOrNull {
            it.name == currentName
        } ?: throw IllegalArgumentException(
            "Кость '$currentName' не найдена."
        )

        validateName(newName)

        if (currentName == newName) {
            return geometry
        }

        require(geometry.bones.none { it.name == newName }) {
            "Кость с именем '$newName' уже существует."
        }

        return geometry.copy(
            bones = geometry.bones.map { bone ->
                when {
                    bone.name == currentName -> {
                        bone.copy(
                            name = newName
                        )
                    }

                    bone.parent == currentName -> {
                        bone.copy(
                            parent = newName
                        )
                    }

                    else -> {
                        bone
                    }
                }
            }
        )
    }

    /**
     * Изменяет родительскую кость.
     *
     * parentName = null превращает кость в корневую.
     *
     * Запрещает:
     * - назначение самой себя родителем;
     * - назначение собственного потомка родителем;
     * - ссылку на неизвестную кость;
     * - создание циклической иерархии.
     */
    fun reparentBone(
        geometry: Geometry,
        boneName: String,
        parentName: String?
    ): Geometry {
        validateGeometry(geometry)

        val target = geometry.bones.firstOrNull {
            it.name == boneName
        } ?: throw IllegalArgumentException(
            "Кость '$boneName' не найдена."
        )

        if (target.parent == parentName) {
            return geometry
        }

        val bonesByName = geometry.bones.associateBy {
            it.name
        }

        if (parentName != null) {
            require(parentName != boneName) {
                "Кость не может быть родителем самой себя."
            }

            require(parentName in bonesByName) {
                "Родительская кость '$parentName' не найдена."
            }

            /*
             * Поднимаемся от предполагаемого родителя вверх.
             * Если встречаем изменяемую кость, значит,
             * назначение создаст цикл.
             */
            val visited = mutableSetOf<String>()
            var currentName: String? = parentName

            while (currentName != null) {
                require(visited.add(currentName)) {
                    "В исходной иерархии уже обнаружен цикл."
                }

                require(currentName != boneName) {
                    "Нельзя назначить потомка '$parentName' родителем '$boneName'."
                }

                currentName = bonesByName[currentName]?.parent
            }
        }

        return geometry.copy(
            bones = geometry.bones.map { bone ->
                if (bone.name == boneName) {
                    bone.copy(
                        parent = parentName
                    )
                } else {
                    bone
                }
            }
        )
    }

    /**
     * Удаляет пустую конечную кость.
     *
     * Для безопасного удаления кость должна:
     * - существовать;
     * - не содержать кубов;
     * - не иметь дочерних костей.
     *
     * Это намеренно консервативная операция.
     * Удаление ветвей с кубами и потомками будет добавлено
     * отдельно, когда появится UI с подтверждением удаления
     * и выбором способа обработки дочерних костей.
     */
    fun removeBone(
        geometry: Geometry,
        boneName: String
    ): Geometry {
        validateGeometry(geometry)

        val target = geometry.bones.firstOrNull {
            it.name == boneName
        } ?: throw IllegalArgumentException(
            "Кость '$boneName' не найдена."
        )

        val children = geometry.bones.filter {
            it.parent == boneName
        }

        require(children.isEmpty()) {
            "Нельзя удалить кость '$boneName': у неё есть дочерние кости."
        }

        require(target.cubes.isEmpty()) {
            "Нельзя удалить кость '$boneName': сначала перемести или удали её кубы."
        }

        return geometry.copy(
            bones = geometry.bones.filterNot {
                it.name == boneName
            }
        )
    }

    /**
     * Проверяет базовую целостность иерархии.
     *
     * Метод также защищает операции редактора от некорректной
     * геометрии, созданной не через GeckoGeometryLoader.
     */
    private fun validateGeometry(
        geometry: Geometry
    ) {
        require(geometry.bones.size <= GeckoGeometryLoader.MAX_BONES) {
            "Геометрия превышает максимальное количество костей."
        }

        val names = geometry.bones.map {
            it.name
        }

        require(names.size == names.toSet().size) {
            "Геометрия содержит повторяющиеся имена костей."
        }

        val bonesByName = geometry.bones.associateBy {
            it.name
        }

        for (bone in geometry.bones) {
            validateName(bone.name)

            validateVector(
                value = bone.pivot,
                label = "Pivot кости '${bone.name}'"
            )

            val parentName = bone.parent ?: continue

            require(parentName in bonesByName) {
                "Кость '${bone.name}' ссылается на отсутствующего родителя '$parentName'."
            }

            require(parentName != bone.name) {
                "Кость '${bone.name}' не может быть родителем самой себя."
            }
        }

        /*
         * Проверяем циклы во всех цепочках родителей.
         */
        for (bone in geometry.bones) {
            val visited = mutableSetOf<String>()
            var currentName: String? = bone.name

            while (currentName != null) {
                require(visited.add(currentName)) {
                    "Обнаружен цикл в иерархии костей: '$currentName'."
                }

                currentName = bonesByName[currentName]?.parent
            }
        }
    }

    private fun validateName(
        name: String
    ) {
        require(name.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(name.length <= MAX_NAME_LENGTH) {
            "Имя кости превышает допустимую длину $MAX_NAME_LENGTH символов."
        }
    }

    private fun validateVector(
        value: Vec3,
        label: String
    ) {
        require(
            value.x.isFinite() &&
                    value.y.isFinite() &&
                    value.z.isFinite()
        ) {
            "$label содержит NaN или Infinity."
        }

        require(
            abs(value.x) <= MAX_COORDINATE_ABS &&
                    abs(value.y) <= MAX_COORDINATE_ABS &&
                    abs(value.z) <= MAX_COORDINATE_ABS
        ) {
            "$label выходит за допустимый диапазон."
        }
    }
}
