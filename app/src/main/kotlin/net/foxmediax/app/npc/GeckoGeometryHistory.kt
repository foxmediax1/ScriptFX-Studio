package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry

/**
 * История изменений геометрии NPC.
 *
 * Поддерживает:
 * - Undo / Redo;
 * - ограничение количества записей;
 * - автоматическое объединение коротких последовательных изменений;
 * - явные группы изменений для длительных операций;
 * - очистку Redo после нового изменения;
 * - защиту от восстановления при несовпадении текущего состояния.
 *
 * Явная группа имеет приоритет над mergeKey отдельной записи:
 * пока группа активна, все последовательные изменения геометрии
 * относятся к ней независимо от переданного mergeKey.
 */
class GeckoGeometryHistory(
    private val maxEntries: Int = 100,
    private val mergeWindowNanos: Long = 500_000_000L
) {

    private data class MergeGroup(
        val id: Long,
        val mergeKey: String
    )

    private data class HistoryEntry(
        val before: Geometry,
        var after: Geometry,
        val mergeKey: String?,
        val mergeGroupId: Long?,
        var updatedAtNanos: Long
    )

    private val undoEntries = mutableListOf<HistoryEntry>()
    private val redoEntries = mutableListOf<HistoryEntry>()

    private var activeMergeGroup: MergeGroup? = null
    private var nextMergeGroupId = 1L

    val canUndo: Boolean
        get() = undoEntries.isNotEmpty()

    val canRedo: Boolean
        get() = redoEntries.isNotEmpty()

    val undoCount: Int
        get() = undoEntries.size

    val redoCount: Int
        get() = redoEntries.size

    /**
     * Ключ активной явной группы или null,
     * если сейчас нет открытой группы.
     */
    val activeMergeKey: String?
        get() = activeMergeGroup?.mergeKey

    val hasActiveMergeGroup: Boolean
        get() = activeMergeGroup != null

    init {
        require(maxEntries > 0) {
            "maxEntries должен быть больше нуля."
        }

        require(mergeWindowNanos >= 0L) {
            "mergeWindowNanos не может быть отрицательным."
        }
    }

    /**
     * Начинает новую явную группу изменений.
     *
     * Каждая новая группа получает уникальный ID.
     * Поэтому отдельные жесты не объединяются даже при
     * одинаковом mergeKey и минимальном интервале времени.
     *
     * Если другая группа была активна, она закрывается.
     */
    fun beginMergeGroup(
        mergeKey: String
    ) {
        require(mergeKey.isNotBlank()) {
            "mergeKey не может быть пустым."
        }

        activeMergeGroup = MergeGroup(
            id = nextMergeGroupId++,
            mergeKey = mergeKey
        )
    }

    /**
     * Завершает текущую явную группу изменений.
     *
     * Если передан mergeKey, группа будет закрыта только
     * при совпадении ключа.
     */
    fun endMergeGroup(
        mergeKey: String? = null
    ) {
        val activeGroup = activeMergeGroup
            ?: return

        if (
            mergeKey == null ||
            activeGroup.mergeKey == mergeKey
        ) {
            activeMergeGroup = null
        }
    }

    /**
     * Записывает изменение геометрии.
     *
     * Режимы объединения:
     *
     * 1. Явная группа:
     *    все записи объединяются до endMergeGroup().
     *    Переданный mergeKey не может закрыть или изменить
     *    уже начатую группу.
     *
     * 2. Автоматическая группа:
     *    одинаковый mergeKey и интервал не больше
     *    mergeWindowNanos.
     *
     * Явная группа имеет приоритет над автоматической.
     */
    fun record(
        before: Geometry,
        after: Geometry,
        mergeKey: String? = null,
        nowNanos: Long = System.nanoTime()
    ) {
        if (before == after) {
            return
        }

        // Любое новое изменение отменяет возможность Redo.
        redoEntries.clear()

        val currentGroup = activeMergeGroup

        /*
         * Внутри явной группы используем её собственный ключ.
         *
         * Это важно для интерактивных операций: например,
         * при UV-ресайзе конкретный набор изменившихся кубов
         * может отличаться от набора кубов в начале жеста.
         *
         * Активная группа при этом должна оставаться одной
         * операцией Undo/Redo.
         */
        val effectiveMergeKey = currentGroup?.mergeKey ?: mergeKey
        val mergeGroupId = currentGroup?.id

        val lastEntry = undoEntries.lastOrNull()

        val canMergeIntoExplicitGroup =
            mergeGroupId != null &&
                    lastEntry != null &&
                    lastEntry.mergeGroupId == mergeGroupId &&
                    lastEntry.after == before

        val canMergeAutomatically =
            mergeGroupId == null &&
                    effectiveMergeKey != null &&
                    lastEntry != null &&
                    lastEntry.mergeGroupId == null &&
                    lastEntry.mergeKey == effectiveMergeKey &&
                    lastEntry.after == before &&
                    isWithinMergeWindow(
                        previousTime = lastEntry.updatedAtNanos,
                        currentTime = nowNanos
                    )

        if (
            canMergeIntoExplicitGroup ||
            canMergeAutomatically
        ) {
            val entry = lastEntry
                ?: return

            entry.after = after
            entry.updatedAtNanos = nowNanos

            // Возврат к исходному состоянию отменяет запись.
            if (entry.before == entry.after) {
                undoEntries.removeAt(undoEntries.lastIndex)
            }

            return
        }

        undoEntries.add(
            HistoryEntry(
                before = before,
                after = after,
                mergeKey = effectiveMergeKey,
                mergeGroupId = mergeGroupId,
                updatedAtNanos = nowNanos
            )
        )

        trimUndoEntries()
    }

    /**
     * Отменяет последнее изменение.
     *
     * Возвращает предыдущую геометрию или null,
     * если отменять нечего либо состояние не совпадает
     * с ожидаемым.
     */
    fun undo(
        current: Geometry
    ): Geometry? {
        // Undo не должен продолжать активную группу.
        endMergeGroup()

        val entry = undoEntries.lastOrNull()
            ?: return null

        if (current != entry.after) {
            clear()
            return null
        }

        undoEntries.removeAt(undoEntries.lastIndex)
        redoEntries.add(entry)

        return entry.before
    }

    /**
     * Повторяет отменённое изменение.
     *
     * Возвращает следующую геометрию или null,
     * если повторять нечего либо состояние не совпадает
     * с ожидаемым.
     */
    fun redo(
        current: Geometry
    ): Geometry? {
        // Redo также закрывает незавершённую группу.
        endMergeGroup()

        val entry = redoEntries.lastOrNull()
            ?: return null

        if (current != entry.before) {
            clear()
            return null
        }

        redoEntries.removeAt(redoEntries.lastIndex)

        undoEntries.add(entry)
        trimUndoEntries()

        return entry.after
    }

    /**
     * Полностью очищает историю Undo и Redo
     * и закрывает текущую группу изменений.
     */
    fun clear() {
        undoEntries.clear()
        redoEntries.clear()
        activeMergeGroup = null
    }

    private fun isWithinMergeWindow(
        previousTime: Long,
        currentTime: Long
    ): Boolean {
        if (currentTime < previousTime) {
            return false
        }

        return currentTime - previousTime <= mergeWindowNanos
    }

    private fun trimUndoEntries() {
        while (undoEntries.size > maxEntries) {
            undoEntries.removeAt(0)
        }
    }
}