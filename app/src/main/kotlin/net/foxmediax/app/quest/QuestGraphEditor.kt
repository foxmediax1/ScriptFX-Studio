
package net.foxmediax.app.quest

import java.util.ArrayDeque

/**
 * Операции над графом целей квеста.
 *
 * Все методы возвращают новую копию QuestDefinition.
 * Исходное определение не изменяется.
 */
object QuestGraphEditor {

    fun addObjective(
        definition: QuestDefinition,
        objective: QuestObjective
    ): QuestDefinition? {
        if (!QuestDefinition.isValidId(objective.id)) {
            return null
        }

        if (definition.objectives.size >= QuestDefinition.MAX_OBJECTIVES) {
            return null
        }

        if (definition.objectives.any { it.id == objective.id }) {
            return null
        }

        if (
            objective.text.isBlank() ||
            objective.text.length > QuestDefinition.MAX_OBJECTIVE_TEXT_LENGTH ||
            objective.target !in 1..QuestDefinition.MAX_OBJECTIVE_TARGET ||
            !validCoordinate(objective.x) ||
            !validCoordinate(objective.y)
        ) {
            return null
        }

        return definition.copy(
            objectives = (
                    definition.objectives.map { it.copy() } +
                            objective.copy()
                    ).toMutableList(),
            edges = definition.edges.map { it.copy() }.toMutableList()
        )
    }

    fun moveObjective(
        definition: QuestDefinition,
        objectiveId: String,
        x: Float,
        y: Float
    ): QuestDefinition? {
        if (!validCoordinate(x) || !validCoordinate(y)) {
            return null
        }

        if (definition.objectives.none { it.id == objectiveId }) {
            return null
        }

        return definition.copy(
            objectives = definition.objectives.map { objective ->
                if (objective.id == objectiveId) {
                    objective.copy(x = x, y = y)
                } else {
                    objective.copy()
                }
            }.toMutableList(),
            edges = definition.edges.map { it.copy() }.toMutableList()
        )
    }

    fun replaceObjective(
        definition: QuestDefinition,
        objectiveId: String,
        replacement: QuestObjective
    ): QuestDefinition? {
        if (replacement.id != objectiveId) {
            return null
        }

        if (definition.objectives.none { it.id == objectiveId }) {
            return null
        }

        if (
            replacement.target !in 1..QuestDefinition.MAX_OBJECTIVE_TARGET ||
            replacement.text.length > QuestDefinition.MAX_OBJECTIVE_TEXT_LENGTH ||
            !validCoordinate(replacement.x) ||
            !validCoordinate(replacement.y)
        ) {
            return null
        }

        return definition.copy(
            objectives = definition.objectives.map { objective ->
                if (objective.id == objectiveId) {
                    replacement.copy()
                } else {
                    objective.copy()
                }
            }.toMutableList(),
            edges = definition.edges.map { it.copy() }.toMutableList()
        )
    }

    fun removeObjective(
        definition: QuestDefinition,
        objectiveId: String
    ): QuestDefinition? {
        if (definition.objectives.size <= 1) {
            return null
        }

        if (definition.objectives.none { it.id == objectiveId }) {
            return null
        }

        return definition.copy(
            objectives = definition.objectives
                .filterNot { it.id == objectiveId }
                .map { it.copy() }
                .toMutableList(),
            edges = definition.edges
                .filterNot {
                    it.from == objectiveId || it.to == objectiveId
                }
                .map { it.copy() }
                .toMutableList()
        )
    }

    /**
     * Создаёт направленную зависимость from -> to.
     *
     * Возвращает null при неизвестных узлах, повторной связи,
     * самоссылке или появлении цикла.
     */
    fun connect(
        definition: QuestDefinition,
        from: String,
        to: String
    ): QuestDefinition? {
        if (from == to) {
            return null
        }

        val ids = definition.objectives
            .map { it.id }
            .toSet()

        if (from !in ids || to !in ids) {
            return null
        }

        if (
            definition.edges.any {
                it.from == from && it.to == to
            }
        ) {
            return null
        }

        if (definition.edges.size >= QuestDefinition.MAX_EDGES) {
            return null
        }

        val candidate = definition.copy(
            objectives = definition.objectives
                .map { it.copy() }
                .toMutableList(),
            edges = (
                    definition.edges.map { it.copy() } +
                            QuestEdge(from, to)
                    ).toMutableList()
        )

        if (containsCycle(candidate)) {
            return null
        }

        return candidate
    }

    fun disconnect(
        definition: QuestDefinition,
        from: String,
        to: String
    ): QuestDefinition? {
        val exists = definition.edges.any {
            it.from == from && it.to == to
        }

        if (!exists) {
            return null
        }

        return definition.copy(
            objectives = definition.objectives
                .map { it.copy() }
                .toMutableList(),
            edges = definition.edges
                .filterNot {
                    it.from == from && it.to == to
                }
                .map { it.copy() }
                .toMutableList()
        )
    }

    private fun validCoordinate(
        value: Float
    ): Boolean =
        value.isFinite() &&
                value in -QuestDefinition.MAX_GRAPH_COORDINATE..
                QuestDefinition.MAX_GRAPH_COORDINATE

    private fun containsCycle(
        definition: QuestDefinition
    ): Boolean {
        val ids = definition.objectives
            .map { it.id }
            .toSet()

        val adjacency = ids.associateWith {
            mutableListOf<String>()
        }

        val indegree = ids.associateWith {
            0
        }.toMutableMap()

        definition.edges.forEach { edge ->
            if (
                edge.from !in ids ||
                edge.to !in ids ||
                edge.from == edge.to
            ) {
                return@forEach
            }

            val outgoing = adjacency[edge.from]
                ?: return@forEach

            if (edge.to in outgoing) {
                return@forEach
            }

            outgoing += edge.to
            indegree[edge.to] = (indegree[edge.to] ?: 0) + 1
        }

        val queue = ArrayDeque<String>()

        indegree.forEach { (id, degree) ->
            if (degree == 0) {
                queue.addLast(id)
            }
        }

        var visited = 0

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            visited++

            adjacency[current].orEmpty().forEach { next ->
                val nextDegree = (indegree[next] ?: 0) - 1
                indegree[next] = nextDegree

                if (nextDegree == 0) {
                    queue.addLast(next)
                }
            }
        }

        return visited != ids.size
    }
}
