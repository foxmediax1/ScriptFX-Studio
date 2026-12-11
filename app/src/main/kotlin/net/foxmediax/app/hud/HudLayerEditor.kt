package net.foxmediax.app.hud

enum class HudLayerAction {
    BRING_TO_FRONT,
    MOVE_FORWARD,
    MOVE_BACKWARD,
    SEND_TO_BACK
}

/**
 * Управление порядком отрисовки элементов HUD.
 *
 * Runtime отрисовывает элементы последовательно:
 * первый элемент находится сзади, последний — спереди.
 */
object HudLayerEditor {

    fun move(
        definition: HudDefinition,
        elementId: String,
        action: HudLayerAction
    ): HudDefinition {
        val elements = definition.elements.toMutableList()

        val currentIndex = elements.indexOfFirst {
            it.id == elementId
        }

        require(currentIndex >= 0) {
            "Элемент '$elementId' не найден."
        }

        val lastIndex = elements.lastIndex

        val targetIndex = when (action) {
            HudLayerAction.BRING_TO_FRONT -> lastIndex

            HudLayerAction.MOVE_FORWARD ->
                (currentIndex + 1).coerceAtMost(lastIndex)

            HudLayerAction.MOVE_BACKWARD ->
                (currentIndex - 1).coerceAtLeast(0)

            HudLayerAction.SEND_TO_BACK -> 0
        }

        if (targetIndex == currentIndex) {
            return definition
        }

        val element = elements.removeAt(currentIndex)
        elements.add(targetIndex, element)

        return definition.copy(
            elements = elements
        )
    }

    fun layerIndex(
        definition: HudDefinition,
        elementId: String
    ): Int {
        return definition.elements.indexOfFirst {
            it.id == elementId
        }
    }

    fun isAtFront(
        definition: HudDefinition,
        elementId: String
    ): Boolean {
        return layerIndex(definition, elementId) ==
                definition.elements.lastIndex
    }

    fun isAtBack(
        definition: HudDefinition,
        elementId: String
    ): Boolean {
        return layerIndex(definition, elementId) == 0
    }
}