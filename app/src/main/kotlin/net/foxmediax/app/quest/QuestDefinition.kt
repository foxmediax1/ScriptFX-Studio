
package net.foxmediax.app.quest

import kotlinx.serialization.Serializable
import java.util.ArrayDeque

/**
 * Одна цель квеста.
 *
 * x и y — координаты узла на рабочем поле Studio.
 * Они совпадают с форматом QuestObjective в ScriptFX Mod.
 */
@Serializable
data class QuestObjective(
    var id: String = "",
    var text: String = "",
    var target: Int = 1,
    var x: Float = 40f,
    var y: Float = 40f
)

/**
 * Направленная зависимость:
 *
 * from -> to
 *
 * Цель to становится доступна после выполнения всех
 * родительских целей, которые ведут в неё.
 */
@Serializable
data class QuestEdge(
    var from: String = "",
    var to: String = ""
)

/**
 * Определение квеста ScriptFX.
 *
 * Формат файла полностью совместим с QuestDefinition
 * из ScriptFX Mod:
 *
 * {
 *   "id": "forest_intro",
 *   "title": "Начало пути",
 *   "description": "...",
 *   "objectives": [],
 *   "edges": []
 * }
 */
@Serializable
data class QuestDefinition(
    var id: String = "",
    var title: String = "",
    var description: String = "",
    var objectives: MutableList<QuestObjective> = mutableListOf(),
    var edges: MutableList<QuestEdge> = mutableListOf()
) {

    /**
     * Проверяет определение перед сохранением или экспортом.
     */
    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!ID_PATTERN.matches(id)) {
            issues +=
                "ID квеста должен содержать строчные латинские буквы, цифры, дефис и подчёркивание."
        }

        if (title.isBlank()) {
            issues += "Название квеста не может быть пустым."
        }

        if (title.length > MAX_TITLE_LENGTH) {
            issues +=
                "Название квеста не должно превышать $MAX_TITLE_LENGTH символов."
        }

        if (description.length > MAX_DESCRIPTION_LENGTH) {
            issues +=
                "Описание квеста не должно превышать $MAX_DESCRIPTION_LENGTH символов."
        }

        if (objectives.isEmpty()) {
            issues += "В квесте должна быть хотя бы одна цель."
        }

        if (objectives.size > MAX_OBJECTIVES) {
            issues +=
                "Квест не может содержать больше $MAX_OBJECTIVES целей."
        }

        if (edges.size > MAX_EDGES) {
            issues +=
                "Квест не может содержать больше $MAX_EDGES связей."
        }

        val validObjectiveIds = mutableSetOf<String>()

        objectives.forEachIndexed { index, objective ->
            val prefix = "Цель ${index + 1}"

            if (!ID_PATTERN.matches(objective.id)) {
                issues +=
                    "$prefix: ID должен содержать строчные латинские буквы, цифры, дефис и подчёркивание."
            } else if (!validObjectiveIds.add(objective.id)) {
                issues +=
                    "$prefix: ID '${objective.id}' уже используется."
            }

            if (objective.text.isBlank()) {
                issues += "$prefix: текст цели не может быть пустым."
            }

            if (objective.text.length > MAX_OBJECTIVE_TEXT_LENGTH) {
                issues +=
                    "$prefix: текст не должен превышать $MAX_OBJECTIVE_TEXT_LENGTH символов."
            }

            if (objective.target !in 1..MAX_OBJECTIVE_TARGET) {
                issues +=
                    "$prefix: количество должно находиться в диапазоне от 1 до $MAX_OBJECTIVE_TARGET."
            }

            if (
                !objective.x.isFinite() ||
                objective.x !in -MAX_GRAPH_COORDINATE..MAX_GRAPH_COORDINATE
            ) {
                issues += "$prefix: некорректная координата X."
            }

            if (
                !objective.y.isFinite() ||
                objective.y !in -MAX_GRAPH_COORDINATE..MAX_GRAPH_COORDINATE
            ) {
                issues += "$prefix: некорректная координата Y."
            }
        }

        val objectiveIdSet = objectives
            .map { it.id }
            .filter { ID_PATTERN.matches(it) }
            .toSet()

        val uniqueEdges = mutableSetOf<Pair<String, String>>()

        edges.forEachIndexed { index, edge ->
            val prefix = "Связь ${index + 1}"

            if (edge.from !in objectiveIdSet) {
                issues +=
                    "$prefix: исходная цель '${edge.from}' не существует."
            }

            if (edge.to !in objectiveIdSet) {
                issues +=
                    "$prefix: целевая цель '${edge.to}' не существует."
            }

            if (edge.from == edge.to) {
                issues +=
                    "$prefix: цель не может ссылаться сама на себя."
            }

            if (!uniqueEdges.add(edge.from to edge.to)) {
                issues +=
                    "$prefix: связь '${edge.from}' -> '${edge.to}' уже существует."
            }
        }

        if (containsCycle(objectiveIdSet, edges)) {
            issues +=
                "В графе квеста обнаружен цикл. Зависимости целей должны образовывать направленный ациклический граф."
        }

        return issues
    }

    /**
     * Проверяет граф алгоритмом Кана.
     *
     * Циклы запрещены: при циклических зависимостях
     * цели могут навсегда стать недоступными.
     */
    private fun containsCycle(
        objectiveIds: Set<String>,
        sourceEdges: List<QuestEdge>
    ): Boolean {
        if (objectiveIds.isEmpty()) {
            return false
        }

        val adjacency = objectiveIds.associateWith {
            mutableListOf<String>()
        }

        val indegree = objectiveIds.associateWith {
            0
        }.toMutableMap()

        sourceEdges.forEach { edge ->
            if (
                edge.from !in objectiveIds ||
                edge.to !in objectiveIds ||
                edge.from == edge.to
            ) {
                return@forEach
            }

            val outgoing = adjacency[edge.from]
                ?: return@forEach

            // Повторная связь не должна увеличивать indegree.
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

        return visited != objectiveIds.size
    }

    companion object {
        const val MAX_TITLE_LENGTH = 128
        const val MAX_DESCRIPTION_LENGTH = 4096
        const val MAX_OBJECTIVE_TEXT_LENGTH = 512
        const val MAX_OBJECTIVES = 256
        const val MAX_EDGES = 4096
        const val MAX_OBJECTIVE_TARGET = 1_000_000
        const val MAX_GRAPH_COORDINATE = 100_000f

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

        private val WINDOWS_RESERVED_NAMES = setOf(
            "con",
            "prn",
            "aux",
            "nul",
            "com1",
            "com2",
            "com3",
            "com4",
            "com5",
            "com6",
            "com7",
            "com8",
            "com9",
            "lpt1",
            "lpt2",
            "lpt3",
            "lpt4",
            "lpt5",
            "lpt6",
            "lpt7",
            "lpt8",
            "lpt9"
        )

        /**
         * Проверяет, допустим ли ID как имя файла квеста.
         */
        fun isValidId(value: String): Boolean {
            return ID_PATTERN.matches(value) &&
                    value.lowercase() !in WINDOWS_RESERVED_NAMES
        }

        /**
         * Создаёт новый квест с одной стартовой целью.
         */
        fun create(
            id: String,
            title: String = id
        ): QuestDefinition =
            QuestDefinition(
                id = id,
                title = title,
                description = "",
                objectives = mutableListOf(
                    QuestObjective(
                        id = "start",
                        text = "Новая цель",
                        target = 1,
                        x = 40f,
                        y = 40f
                    )
                ),
                edges = mutableListOf()
            )
    }
}
