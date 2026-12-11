package net.foxmediax.app.hud

data class HudGroupBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float
        get() = right - left

    val height: Float
        get() = bottom - top

    val centerX: Float
        get() = (left + right) / 2f

    val centerY: Float
        get() = (top + bottom) / 2f
}

object HudGroupTransformEditor {

    const val MIN_SCALE_FACTOR = 0.1f
    const val MAX_SCALE_FACTOR = 10f

    /**
     * Возвращает общие границы группы.
     * Для пустой группы возвращает null.
     */
    fun bounds(
        definition: HudDefinition,
        group: HudGroup
    ): HudGroupBounds? {
        val members = resolveMembers(
            definition = definition,
            group = group,
            allowEmpty = true
        )

        if (members.isEmpty()) {
            return null
        }

        return calculateBounds(members)
    }

    /**
     * Перемещает все элементы группы на одинаковое расстояние.
     * Взаимные позиции и размеры элементов сохраняются.
     *
     * При выходе за допустимые координаты отклоняет
     * операцию целиком.
     */
    fun move(
        definition: HudDefinition,
        group: HudGroup,
        deltaX: Float,
        deltaY: Float
    ): HudDefinition {
        require(deltaX.isFinite() && deltaY.isFinite()) {
            "Смещение группы должно быть конечным числом."
        }

        val members = resolveMembers(
            definition = definition,
            group = group
        )

        if (deltaX == 0f && deltaY == 0f) {
            return definition
        }

        val updated = members.map { element ->
            val x = element.x + deltaX
            val y = element.y + deltaY

            validatePosition(x, "X")
            validatePosition(y, "Y")

            element.copy(
                x = x,
                y = y
            )
        }

        return replaceElements(
            definition = definition,
            updatedElements = updated
        )
    }

    /**
     * Выравнивает группу относительно отдельного элемента.
     * Меняется только положение группы, размеры участников
     * и их взаимное расположение остаются прежними.
     */
    fun alignToElement(
        definition: HudDefinition,
        group: HudGroup,
        referenceElementId: String,
        alignment: HudElementAlignment
    ): HudDefinition {
        val members = resolveMembers(
            definition = definition,
            group = group
        )

        val reference = definition.elements.firstOrNull {
            it.id == referenceElementId
        } ?: throw IllegalArgumentException(
            "Опорный элемент '$referenceElementId' не найден."
        )

        require(reference.id !in group.elementIds) {
            "Нельзя выравнивать группу относительно её собственного элемента."
        }

        validateElementGeometry(reference)

        val sourceBounds = calculateBounds(members)
        val referenceBounds = boundsOf(reference)

        val (deltaX, deltaY) = alignmentDelta(
            source = sourceBounds,
            target = referenceBounds,
            alignment = alignment
        )

        return move(
            definition = definition,
            group = group,
            deltaX = deltaX,
            deltaY = deltaY
        )
    }

    /**
     * Выравнивает одну группу относительно другой.
     * Группы не должны быть одинаковыми или иметь общих участников.
     */
    fun alignToGroup(
        definition: HudDefinition,
        group: HudGroup,
        referenceGroup: HudGroup,
        alignment: HudElementAlignment
    ): HudDefinition {
        require(group.id != referenceGroup.id) {
            "Нельзя выравнивать группу относительно самой себя."
        }

        require(
            group.elementIds.none {
                it in referenceGroup.elementIds
            }
        ) {
            "Группы не должны содержать общие элементы."
        }

        val members = resolveMembers(
            definition = definition,
            group = group
        )

        val referenceMembers = resolveMembers(
            definition = definition,
            group = referenceGroup
        )

        val sourceBounds = calculateBounds(members)
        val referenceBounds = calculateBounds(referenceMembers)

        val (deltaX, deltaY) = alignmentDelta(
            source = sourceBounds,
            target = referenceBounds,
            alignment = alignment
        )

        return move(
            definition = definition,
            group = group,
            deltaX = deltaX,
            deltaY = deltaY
        )
    }

    /**
     * Масштабирует группу относительно её центра.
     *
     * Масштабируются:
     * - координаты всех элементов;
     * - ширина и высота всех элементов;
     * - размер шрифта текстовых элементов.
     *
     * Если хотя бы один элемент выйдет за допустимые пределы,
     * операция будет отклонена целиком.
     */
    fun scale(
        definition: HudDefinition,
        group: HudGroup,
        factor: Float
    ): HudDefinition {
        require(
            factor.isFinite() &&
                    factor in MIN_SCALE_FACTOR..MAX_SCALE_FACTOR
        ) {
            "Масштаб должен находиться в диапазоне " +
                    "$MIN_SCALE_FACTOR..$MAX_SCALE_FACTOR."
        }

        val members = resolveMembers(
            definition = definition,
            group = group
        )

        if (factor == 1f) {
            return definition
        }

        val groupBounds = calculateBounds(members)

        val centerX = groupBounds.centerX
        val centerY = groupBounds.centerY

        val updated = members.map { element ->
            val x = centerX +
                    (element.x - centerX) * factor

            val y = centerY +
                    (element.y - centerY) * factor

            val width = element.w * factor
            val height = element.h * factor

            val fontSize = if (
                element.type == HudElementType.TEXT
            ) {
                element.fontSize * factor
            } else {
                element.fontSize
            }

            val transformed = element.copy(
                x = x,
                y = y,
                w = width,
                h = height,
                fontSize = fontSize
            )

            validateElementGeometry(transformed)

            transformed
        }

        return replaceElements(
            definition = definition,
            updatedElements = updated
        )
    }

    // =====================================================
    // MEMBER RESOLUTION
    // =====================================================

    private fun resolveMembers(
        definition: HudDefinition,
        group: HudGroup,
        allowEmpty: Boolean = false
    ): List<HudElement> {
        require(
            HudDefinition.isValidElementId(group.id)
        ) {
            "Недопустимый ID группы: '${group.id}'."
        }

        if (!allowEmpty) {
            require(group.elementIds.isNotEmpty()) {
                "Группа '${group.name}' не содержит элементов."
            }
        }

        require(
            group.elementIds.distinct().size ==
                    group.elementIds.size
        ) {
            "Группа содержит повторяющиеся ID элементов."
        }

        val elementsById = definition.elements.associateBy {
            it.id
        }

        val missing = group.elementIds.filterNot {
            elementsById.containsKey(it)
        }

        require(missing.isEmpty()) {
            "В группе есть отсутствующие элементы: " +
                    missing.joinToString(", ")
        }

        val members = group.elementIds.map {
            elementsById.getValue(it)
        }

        members.forEach(::validateElementGeometry)

        return members
    }

    // =====================================================
    // BOUNDS
    // =====================================================

    private fun calculateBounds(
        elements: List<HudElement>
    ): HudGroupBounds {
        require(elements.isNotEmpty()) {
            "Невозможно определить границы пустой группы."
        }

        return HudGroupBounds(
            left = elements.minOf { it.x },
            top = elements.minOf { it.y },
            right = elements.maxOf { it.x + it.w },
            bottom = elements.maxOf { it.y + it.h }
        )
    }

    private fun boundsOf(
        element: HudElement
    ): HudGroupBounds {
        return HudGroupBounds(
            left = element.x,
            top = element.y,
            right = element.x + element.w,
            bottom = element.y + element.h
        )
    }

    private fun alignmentDelta(
        source: HudGroupBounds,
        target: HudGroupBounds,
        alignment: HudElementAlignment
    ): Pair<Float, Float> {
        return when (alignment) {
            HudElementAlignment.LEFT ->
                (target.left - source.left) to 0f

            HudElementAlignment.CENTER_X ->
                (target.centerX - source.centerX) to 0f

            HudElementAlignment.RIGHT ->
                (target.right - source.right) to 0f

            HudElementAlignment.TOP ->
                0f to (target.top - source.top)

            HudElementAlignment.CENTER_Y ->
                0f to (target.centerY - source.centerY)

            HudElementAlignment.BOTTOM ->
                0f to (target.bottom - source.bottom)
        }
    }

    // =====================================================
    // VALIDATION
    // =====================================================

    private fun validateElementGeometry(
        element: HudElement
    ) {
        validatePosition(element.x, "X")
        validatePosition(element.y, "Y")

        validateSize(
            element.w,
            "ширина",
            requirePositive = element.type != HudElementType.TEXT
        )

        validateSize(
            element.h,
            "высота",
            requirePositive = element.type != HudElementType.TEXT
        )

        if (element.type == HudElementType.TEXT) {
            require(
                element.fontSize.isFinite() &&
                        element.fontSize in
                        HudDefinition.MIN_FONT_SIZE..
                        HudDefinition.MAX_FONT_SIZE
            ) {
                "Размер шрифта элемента '${element.id}' выходит за допустимые пределы."
            }
        }
    }

    private fun validatePosition(
        value: Float,
        label: String
    ) {
        require(
            value.isFinite() &&
                    value in -HudDefinition.MAX_POSITION..
                    HudDefinition.MAX_POSITION
        ) {
            "Координата $label выходит за допустимые пределы HUD."
        }
    }

    private fun validateSize(
        value: Float,
        label: String,
        requirePositive: Boolean
    ) {
        val minimum = if (requirePositive) {
            Float.MIN_VALUE
        } else {
            0f
        }

        require(
            value.isFinite() &&
                    value in minimum..HudDefinition.MAX_SIZE
        ) {
            "Размер элемента ($label) выходит за допустимые пределы HUD."
        }
    }

    // =====================================================
    // APPLY
    // =====================================================

    private fun replaceElements(
        definition: HudDefinition,
        updatedElements: List<HudElement>
    ): HudDefinition {
        val updatedById = updatedElements.associateBy {
            it.id
        }

        return definition.copy(
            elements = definition.elements.map { element ->
                updatedById[element.id] ?: element
            }
        )
    }
}