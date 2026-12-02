package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry

/**
 * История изменений геометрии NPC.
 *
 * Поддерживает:
 * - Undo / Redo;
 * - ограничение количества записей;
 * - объединение последовательных изменений одного манипулятора;
 * - очистку Redo после нового изменения;
 * - защиту от восстановления при несовпадении текущего состояния.
 */
class GeckoGeometryHistory(
    private val maxEntries: Int = 100,
    private val mergeWindowNanos: Long = 500_000_000L
) {

    private data class HistoryEntry(
        val before: Geometry,
        var after: Geometry,
        val mergeKey: String?,
        var updatedAtNanos: Long
    )

    private val undoEntries = mutableListOf<HistoryEntry>()
    private val redoEntries = mutableListOf<HistoryEntry>()

    val canUndo: Boolean
        get() = undoEntries.isNotEmpty()

    val canRedo: Boolean
        get() = redoEntries.isNotEmpty()

    val undoCount: Int
        get() = undoEntries.size

    val redoCount: Int
        get() = redoEntries.size

    init {
        require(maxEntries > 0) {
            "maxEntries должен быть больше нуля."
        }

        require(mergeWindowNanos >= 0L) {
            "mergeWindowNanos не может быть отрицательным."
        }
    }

    /**
     * Записывает изменение геометрии.
     *
     * Если mergeKey совпадает с последней записью и изменения
     * произошли в пределах mergeWindowNanos, они объединяются.
     *
     * Это позволяет не создавать отдельную запись Undo
     * для каждого кадра перетаскивания манипулятора.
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

        // Новое действие отменяет возможность Redo.
        redoEntries.clear()

        val lastEntry = undoEntries.lastOrNull()

        if (
            mergeKey != null &&
            lastEntry != null &&
            lastEntry.mergeKey == mergeKey &&
            lastEntry.after == before &&
            isWithinMergeWindow(
                previousTime = lastEntry.updatedAtNanos,
                currentTime = nowNanos
            )
        ) {
            lastEntry.after = after
            lastEntry.updatedAtNanos = nowNanos

            // Если пользователь вернул объект в исходное положение,
            // объединённая операция больше не нужна.
            if (lastEntry.before == lastEntry.after) {
                undoEntries.removeAt(undoEntries.lastIndex)
            }

            return
        }

        undoEntries.add(
            HistoryEntry(
                before = before,
                after = after,
                mergeKey = mergeKey,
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
    fun undo(current: Geometry): Geometry? {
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
    fun redo(current: Geometry): Geometry? {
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
     * Полностью очищает историю Undo и Redo.
     */
    fun clear() {
        undoEntries.clear()
        redoEntries.clear()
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