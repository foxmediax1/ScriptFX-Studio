package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry

/**
 * Безопасное удаление пустых веток иерархии GeckoLib.
 *
 * Ветка включает выбранную кость и всех её потомков.
 * Удаление разрешено только тогда, когда:
 * - вся иерархия корректна;
 * - в ветке нет кубов;
 * - после удаления в модели останется хотя бы одна кость.
 *
 * Метод не изменяет исходную геометрию.
 */
object GeckoGeometryEmptyBranchEditor {

    private const val MAX_NAME_LENGTH = 256

    /**
     * Возвращает имена выбранной кости и всех её потомков.
     *
     * Результат сохраняет исходный порядок костей в списке.
     */
    fun branchBoneNames(
        bones: List<Bone>,
        rootBoneName: String
    ): List<String> {
        validateHierarchy(bones)

        require(bones.any { it.name == rootBoneName }) {
            "Кость '$rootBoneName' не найдена."
        }

        val childrenByParent = linkedMapOf<String, MutableList<Bone>>()

        bones.forEach { bone ->
            val parentName = bone.parent ?: return@forEach

            childrenByParent
                .getOrPut(parentName) { mutableListOf() }
                .add(bone)
        }

        val branchNames = linkedSetOf<String>()
        val pending = mutableListOf(rootBoneName)

        while (pending.isNotEmpty()) {
            val currentName = pending.removeAt(pending.lastIndex)

            if (!branchNames.add(currentName)) {
                continue
            }

            val children = childrenByParent[currentName].orEmpty()

            children.asReversed().forEach { child ->
                pending.add(child.name)
            }
        }

        return bones
            .asSequence()
            .filter { it.name in branchNames }
            .map { it.name }
            .toList()
    }

    /**
     * Проверяет, доступно ли безопасное удаление ветки.
     *
     * Метод предназначен для использования в UI.
     * При некорректной иерархии возвращает false.
     */
    fun canRemoveEmptyBranch(
        bones: List<Bone>,
        rootBoneName: String
    ): Boolean {
        return try {
            val branchNames = branchBoneNames(
                bones = bones,
                rootBoneName = rootBoneName
            ).toSet()

            if (branchNames.isEmpty()) {
                return false
            }

            if (branchNames.size >= bones.size) {
                return false
            }

            bones
                .asSequence()
                .filter { it.name in branchNames }
                .all { it.cubes.isEmpty() }
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /**
     * Удаляет выбранную кость вместе со всеми потомками.
     *
     * Любая кость ветки с кубами блокирует операцию.
     * Остальные кости и их связи остаются без изменений.
     */
    fun removeEmptyBranch(
        geometry: Geometry,
        rootBoneName: String
    ): Geometry {
        val branchNames = branchBoneNames(
            bones = geometry.bones,
            rootBoneName = rootBoneName
        ).toSet()

        require(branchNames.size < geometry.bones.size) {
            "Нельзя удалить последнюю ветку модели. " +
                    "Сначала создай другую корневую кость."
        }

        val boneWithCubes = geometry.bones.firstOrNull { bone ->
            bone.name in branchNames && bone.cubes.isNotEmpty()
        }

        require(boneWithCubes == null) {
            val cubeCount = boneWithCubes?.cubes?.size ?: 0

            "Нельзя удалить ветку '$rootBoneName': " +
                    "кость '${boneWithCubes?.name}' содержит " +
                    "$cubeCount кубов."
        }

        val updatedBones = geometry.bones.filterNot { bone ->
            bone.name in branchNames
        }

        require(updatedBones.isNotEmpty()) {
            "После удаления модель должна содержать хотя бы одну кость."
        }

        return geometry.copy(
            bones = updatedBones
        )
    }

    private fun validateHierarchy(
        bones: List<Bone>
    ) {
        require(bones.size <= GeckoGeometryLoader.MAX_BONES) {
            "Геометрия превышает максимальное количество костей."
        }

        val names = bones.map { it.name }

        require(names.size == names.toSet().size) {
            "Геометрия содержит повторяющиеся имена костей."
        }

        val bonesByName = bones.associateBy { it.name }

        bones.forEach { bone ->
            require(bone.name.isNotBlank()) {
                "Имя кости не может быть пустым."
            }

            require(bone.name.length <= MAX_NAME_LENGTH) {
                "Имя кости '${bone.name}' слишком длинное."
            }

            val parentName = bone.parent ?: return@forEach

            require(parentName != bone.name) {
                "Кость '${bone.name}' не может быть родителем самой себя."
            }

            require(parentName in bonesByName) {
                "У кости '${bone.name}' отсутствует родитель '$parentName'."
            }
        }

        /*
         * Проверяем циклы во всех цепочках родителей.
         * Используем общий набор уже проверенных костей,
         * чтобы не обходить одни и те же цепочки повторно.
         */
        val resolved = mutableSetOf<String>()

        bones.forEach { bone ->
            val path = mutableSetOf<String>()
            var currentName: String? = bone.name

            while (
                currentName != null &&
                currentName !in resolved
            ) {
                require(path.add(currentName)) {
                    "Обнаружен цикл в иерархии костей: '$currentName'."
                }

                currentName = bonesByName[currentName]?.parent
            }

            resolved.addAll(path)
        }
    }
}