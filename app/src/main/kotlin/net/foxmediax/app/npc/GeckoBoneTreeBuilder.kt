
package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone

/**
 * Подготавливает иерархию костей для отображения в виде дерева.
 *
 * Сохраняет порядок костей в исходной геометрии.
 * Поддерживает сворачивание ветвей и защиту от циклических ссылок.
 */
object GeckoBoneTreeBuilder {

    data class Entry(
        val bone: Bone,
        val depth: Int,
        val hasChildren: Boolean
    )

    private data class PendingBone(
        val bone: Bone,
        val depth: Int
    )

    /**
     * Строит плоский список видимых строк дерева.
     *
     * collapsedBoneNames содержит имена костей, ветви которых
     * необходимо свернуть. Сама свёрнутая кость остаётся видимой,
     * её потомки скрываются.
     *
     * Некорректные циклические связи не вызывают бесконечный обход.
     */
    fun flatten(
        bones: List<Bone>,
        collapsedBoneNames: Set<String> = emptySet()
    ): List<Entry> {
        if (bones.isEmpty()) {
            return emptyList()
        }

        val bonesByName = bones.associateBy {
            it.name
        }

        /*
         * Список детей формируется в порядке исходного массива.
         */
        val childrenByParent = linkedMapOf<String, MutableList<Bone>>()

        bones.forEach { bone ->
            val parentName = bone.parent ?: return@forEach

            childrenByParent
                .getOrPut(parentName) {
                    mutableListOf()
                }
                .add(bone)
        }

        /*
         * Сначала явно вычисляем всех потомков свёрнутых костей.
         *
         * Это отделяет логику скрытия ветвей от визуального обхода:
         * при построении результата скрытые элементы уже известны.
         */
        val hiddenDescendants = mutableSetOf<String>()

        collapsedBoneNames.forEach { collapsedName ->
            if (collapsedName !in bonesByName) {
                return@forEach
            }

            val visitedFromCollapsed = mutableSetOf(collapsedName)
            val pendingNames = mutableListOf<String>()

            childrenByParent[collapsedName]
                .orEmpty()
                .asReversed()
                .forEach { child ->
                    pendingNames.add(child.name)
                }

            while (pendingNames.isNotEmpty()) {
                val currentName = pendingNames.removeAt(
                    pendingNames.lastIndex
                )

                /*
                 * Не обходим одну и ту же кость повторно.
                 * Это также останавливает циклы в некорректной модели.
                 */
                if (!visitedFromCollapsed.add(currentName)) {
                    continue
                }

                hiddenDescendants.add(currentName)

                childrenByParent[currentName]
                    .orEmpty()
                    .asReversed()
                    .forEach { child ->
                        pendingNames.add(child.name)
                    }
            }
        }

        val result = mutableListOf<Entry>()
        val visited = mutableSetOf<String>()

        /*
         * Итеративный обход вместо рекурсии.
         *
         * Дети добавляются в обратном порядке, поскольку стек
         * извлекает последний добавленный элемент первым.
         * Благодаря этому исходный порядок костей сохраняется.
         */
        fun appendForest(
            startBones: List<Bone>
        ) {
            val pending = mutableListOf<PendingBone>()

            startBones
                .asReversed()
                .forEach { bone ->
                    pending.add(
                        PendingBone(
                            bone = bone,
                            depth = 0
                        )
                    )
                }

            while (pending.isNotEmpty()) {
                val item = pending.removeAt(
                    pending.lastIndex
                )

                val bone = item.bone

                /*
                 * Потомки свёрнутых ветвей не попадают в результат.
                 */
                if (bone.name in hiddenDescendants) {
                    continue
                }

                /*
                 * Защита от циклов и повторного появления кости.
                 */
                if (!visited.add(bone.name)) {
                    continue
                }

                val children = childrenByParent[bone.name]
                    .orEmpty()

                result.add(
                    Entry(
                        bone = bone,
                        depth = item.depth,
                        hasChildren = children.isNotEmpty()
                    )
                )

                /*
                 * Свёрнутая кость сама отображается,
                 * но её дети не добавляются в стек.
                 */
                if (bone.name in collapsedBoneNames) {
                    continue
                }

                children
                    .asReversed()
                    .forEach { child ->
                        pending.add(
                            PendingBone(
                                bone = child,
                                depth = item.depth + 1
                            )
                        )
                    }
            }
        }

        /*
         * Обычные корневые кости и кости с неизвестным родителем.
         * Последние отображаются на верхнем уровне как защитная мера.
         */
        val roots = bones.filter { bone ->
            bone.parent == null ||
                    bone.parent !in bonesByName
        }

        appendForest(roots)

        /*
         * Обрабатываем оставшиеся элементы.
         *
         * Этот проход нужен для некорректных циклических структур,
         * в которых не существует ни одной корневой кости.
         */
        val unvisitedBones = bones.filter { bone ->
            bone.name !in visited &&
                    bone.name !in hiddenDescendants
        }

        appendForest(unvisitedBones)

        return result
    }

    /**
     * Проверяет, является ли candidateName потомком ancestorName.
     *
     * Используется при выборе нового родителя, чтобы не предлагать
     * кости, назначение которых создало бы цикл.
     */
    fun isDescendant(
        candidateName: String,
        ancestorName: String,
        bones: List<Bone>
    ): Boolean {
        if (candidateName == ancestorName) {
            return false
        }

        val bonesByName = bones.associateBy {
            it.name
        }

        val visited = mutableSetOf<String>()
        var currentName = bonesByName[candidateName]?.parent

        while (currentName != null) {
            if (!visited.add(currentName)) {
                return false
            }

            if (currentName == ancestorName) {
                return true
            }

            currentName = bonesByName[currentName]?.parent
        }

        return false
    }
}
