package net.foxmediax.app.hud

import kotlin.math.round

enum class HudElementAlignment {
    LEFT,
    CENTER_X,
    RIGHT,
    TOP,
    CENTER_Y,
    BOTTOM
}

data class HudElementDuplicateResult(
    val definition: HudDefinition,
    val duplicatedElement: HudElement
)

object HudElementLayoutEditor {

    const val MIN_GRID_SIZE = 1
    const val MAX_GRID_SIZE = 256

    const val DEFAULT_DUPLICATE_OFFSET = 16f

    private const val MAX_ID_ATTEMPTS = 10_000

    /**
     * Округляет координаты элемента до ближайшего шага сетки.
     * Размер и остальные параметры элемента не изменяются.
     */
    fun snapPosition(
        element: HudElement,
        gridSize: Int
    ): HudElement {
        require(gridSize in MIN_GRID_SIZE..MAX_GRID_SIZE) {
            "Шаг сетки должен находиться в диапазоне " +
                    "$MIN_GRID_SIZE..$MAX_GRID_SIZE."
        }

        require(element.x.isFinite() && element.y.isFinite()) {
            "Координаты элемента должны быть конечными числами."
        }

        val step = gridSize.toFloat()

        return element.copy(
            x = snapCoordinate(element.x, step),
            y = snapCoordinate(element.y, step)
        )
    }

    /**
     * Выравнивает элемент относительно другого элемента.
     *
     * Меняется только одна координата:
     * LEFT / CENTER_X / RIGHT — X.
     * TOP / CENTER_Y / BOTTOM — Y.
     */
    fun align(
        element: HudElement,
        reference: HudElement,
        alignment: HudElementAlignment
    ): HudElement {
        require(element.id != reference.id) {
            "Нельзя выравнивать элемент относительно самого себя."
        }

        require(
            element.x.isFinite() &&
                    element.y.isFinite() &&
                    element.w.isFinite() &&
                    element.h.isFinite() &&
                    reference.x.isFinite() &&
                    reference.y.isFinite() &&
                    reference.w.isFinite() &&
                    reference.h.isFinite()
        ) {
            "Параметры элементов должны быть конечными числами."
        }

        val updated = when (alignment) {
            HudElementAlignment.LEFT -> {
                element.copy(x = reference.x)
            }

            HudElementAlignment.CENTER_X -> {
                element.copy(
                    x = reference.x +
                            (reference.w - element.w) / 2f
                )
            }

            HudElementAlignment.RIGHT -> {
                element.copy(
                    x = reference.x +
                            reference.w -
                            element.w
                )
            }

            HudElementAlignment.TOP -> {
                element.copy(y = reference.y)
            }

            HudElementAlignment.CENTER_Y -> {
                element.copy(
                    y = reference.y +
                            (reference.h - element.h) / 2f
                )
            }

            HudElementAlignment.BOTTOM -> {
                element.copy(
                    y = reference.y +
                            reference.h -
                            element.h
                )
            }
        }

        return updated.copy(
            x = clampPosition(updated.x),
            y = clampPosition(updated.y)
        )
    }

    /**
     * Создаёт независимую копию элемента.
     *
     * Автоматически назначает уникальный ID.
     * Изображение и остальные свойства сохраняются.
     * Новая копия смещается относительно оригинала.
     */
    fun duplicate(
        definition: HudDefinition,
        elementId: String,
        offset: Float = DEFAULT_DUPLICATE_OFFSET
    ): HudElementDuplicateResult {
        require(offset.isFinite() && offset >= 0f) {
            "Смещение копии должно быть неотрицательным конечным числом."
        }

        require(
            definition.elements.size <
                    HudDefinition.MAX_ELEMENTS
        ) {
            "Достигнут максимальный размер списка элементов HUD."
        }

        val original = definition.elements.firstOrNull {
            it.id == elementId
        } ?: throw IllegalArgumentException(
            "Элемент '$elementId' не найден."
        )

        val newId = createUniqueDuplicateId(
            originalId = original.id,
            existingIds = definition.elements
                .mapTo(mutableSetOf()) { it.id }
        )

        val duplicated = original.copy(
            id = newId,
            x = clampPosition(original.x + offset),
            y = clampPosition(original.y + offset)
        )

        val updatedDefinition = definition.copy(
            elements = definition.elements + duplicated
        )

        return HudElementDuplicateResult(
            definition = updatedDefinition,
            duplicatedElement = duplicated
        )
    }

    private fun createUniqueDuplicateId(
        originalId: String,
        existingIds: Set<String>
    ): String {
        val stem = originalId.take(38)

        for (index in 1..MAX_ID_ATTEMPTS) {
            val candidate = if (index == 1) {
                "${stem}_copy"
            } else {
                "${stem}_copy_$index"
            }

            if (
                candidate !in existingIds &&
                HudDefinition.isValidElementId(candidate)
            ) {
                return candidate
            }
        }

        throw IllegalStateException(
            "Не удалось создать уникальный ID копии элемента."
        )
    }

    private fun snapCoordinate(
        value: Float,
        step: Float
    ): Float {
        return clampPosition(
            round(value / step) * step
        )
    }

    private fun clampPosition(
        value: Float
    ): Float {
        return value.coerceIn(
            -HudDefinition.MAX_POSITION,
            HudDefinition.MAX_POSITION
        )
    }
}