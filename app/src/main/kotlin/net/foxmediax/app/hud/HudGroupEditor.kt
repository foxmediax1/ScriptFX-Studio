package net.foxmediax.app.hud

object HudGroupEditor {

    const val MAX_GROUPS = 128
    const val MAX_GROUP_NAME_LENGTH = 96

    private const val MAX_ID_ATTEMPTS = 10_000

    fun create(
        groups: List<HudGroup>,
        name: String,
        elementIds: Set<String>
    ): List<HudGroup> {
        val normalizedName = name.trim()

        require(normalizedName.isNotBlank()) {
            "Название группы не может быть пустым."
        }

        require(normalizedName.length <= MAX_GROUP_NAME_LENGTH) {
            "Название группы не должно превышать $MAX_GROUP_NAME_LENGTH символов."
        }

        require(groups.size < MAX_GROUPS) {
            "Достигнут максимальный размер списка групп."
        }

        require(
            groups.none {
                it.name.equals(normalizedName, ignoreCase = true)
            }
        ) {
            "Группа с таким названием уже существует."
        }

        require(elementIds.isNotEmpty()) {
            "Для создания группы выбери хотя бы один элемент."
        }

        elementIds.forEach { elementId ->
            require(HudDefinition.isValidElementId(elementId)) {
                "Недопустимый ID элемента: '$elementId'."
            }

            require(
                groups.none {
                    elementId in it.elementIds
                }
            ) {
                "Элемент '$elementId' уже входит в другую группу."
            }
        }

        val id = createUniqueId(groups)

        return groups + HudGroup(
            id = id,
            name = normalizedName,
            elementIds = elementIds.toList()
        )
    }

    fun rename(
        groups: List<HudGroup>,
        groupId: String,
        name: String
    ): List<HudGroup> {
        val normalizedName = name.trim()

        require(normalizedName.isNotBlank()) {
            "Название группы не может быть пустым."
        }

        require(normalizedName.length <= MAX_GROUP_NAME_LENGTH) {
            "Название группы не должно превышать $MAX_GROUP_NAME_LENGTH символов."
        }

        val group = groups.firstOrNull {
            it.id == groupId
        } ?: throw IllegalArgumentException(
            "Группа '$groupId' не найдена."
        )

        require(
            groups.none {
                it.id != groupId &&
                        it.name.equals(normalizedName, ignoreCase = true)
            }
        ) {
            "Группа с таким названием уже существует."
        }

        if (group.name == normalizedName) {
            return groups
        }

        return groups.map { item ->
            if (item.id == groupId) {
                item.copy(name = normalizedName)
            } else {
                item
            }
        }
    }

    fun setMembership(
        groups: List<HudGroup>,
        groupId: String,
        elementId: String,
        included: Boolean
    ): List<HudGroup> {
        require(HudDefinition.isValidElementId(elementId)) {
            "Недопустимый ID элемента: '$elementId'."
        }

        val target = groups.firstOrNull {
            it.id == groupId
        } ?: throw IllegalArgumentException(
            "Группа '$groupId' не найдена."
        )

        if (included) {
            val owner = groups.firstOrNull {
                it.id != groupId &&
                        elementId in it.elementIds
            }

            require(owner == null) {
                "Элемент '$elementId' уже входит в группу '${owner?.name}'."
            }

            if (elementId in target.elementIds) {
                return groups
            }

            return groups.map { group ->
                if (group.id == groupId) {
                    group.copy(
                        elementIds = group.elementIds + elementId
                    )
                } else {
                    group
                }
            }
        }

        if (elementId !in target.elementIds) {
            return groups
        }

        return groups.map { group ->
            if (group.id == groupId) {
                group.copy(
                    elementIds = group.elementIds.filterNot {
                        it == elementId
                    }
                )
            } else {
                group
            }
        }
    }

    fun removeElement(
        groups: List<HudGroup>,
        elementId: String
    ): List<HudGroup> {
        return groups.map { group ->
            if (elementId in group.elementIds) {
                group.copy(
                    elementIds = group.elementIds.filterNot {
                        it == elementId
                    }
                )
            } else {
                group
            }
        }
    }

    fun replaceElementId(
        groups: List<HudGroup>,
        oldId: String,
        newId: String
    ): List<HudGroup> {
        if (oldId == newId) {
            return groups
        }

        require(HudDefinition.isValidElementId(newId)) {
            "Недопустимый ID элемента: '$newId'."
        }

        require(
            groups.none {
                newId in it.elementIds
            }
        ) {
            "Элемент '$newId' уже входит в другую группу."
        }

        return groups.map { group ->
            if (oldId in group.elementIds) {
                group.copy(
                    elementIds = group.elementIds.map { id ->
                        if (id == oldId) newId else id
                    }
                )
            } else {
                group
            }
        }
    }

    fun delete(
        groups: List<HudGroup>,
        groupId: String
    ): List<HudGroup> {
        require(groups.any { it.id == groupId }) {
            "Группа '$groupId' не найдена."
        }

        return groups.filterNot {
            it.id == groupId
        }
    }

    fun validationIssues(
        groups: List<HudGroup>
    ): List<String> {
        val issues = mutableListOf<String>()

        if (groups.size > MAX_GROUPS) {
            issues += "Превышено максимальное количество групп."
        }

        val groupIds = mutableSetOf<String>()
        val groupNames = mutableSetOf<String>()
        val assignedElements = mutableSetOf<String>()

        groups.forEachIndexed { index, group ->
            val prefix = "Группа ${index + 1}"

            if (!HudDefinition.isValidElementId(group.id)) {
                issues += "$prefix: недопустимый ID '${group.id}'."
            }

            if (!groupIds.add(group.id)) {
                issues += "$prefix: ID группы повторяется."
            }

            val name = group.name.trim()

            if (name.isBlank()) {
                issues += "$prefix: название не может быть пустым."
            }

            if (name.length > MAX_GROUP_NAME_LENGTH) {
                issues += "$prefix: название слишком длинное."
            }

            if (!groupNames.add(name.lowercase())) {
                issues += "$prefix: название группы повторяется."
            }

            val localElements = mutableSetOf<String>()

            group.elementIds.forEach { elementId ->
                if (!HudDefinition.isValidElementId(elementId)) {
                    issues += "$prefix: недопустимый ID элемента '$elementId'."
                }

                if (!localElements.add(elementId)) {
                    issues += "$prefix: элемент '$elementId' указан повторно."
                }

                if (!assignedElements.add(elementId)) {
                    issues +=
                        "Элемент '$elementId' входит более чем в одну группу."
                }
            }
        }

        return issues
    }

    private fun createUniqueId(
        groups: List<HudGroup>
    ): String {
        val existing = groups.mapTo(mutableSetOf()) {
            it.id
        }

        for (index in 1..MAX_ID_ATTEMPTS) {
            val candidate = "group_$index"

            if (
                candidate !in existing &&
                HudDefinition.isValidElementId(candidate)
            ) {
                return candidate
            }
        }

        throw IllegalStateException(
            "Не удалось создать уникальный ID группы."
        )
    }
}