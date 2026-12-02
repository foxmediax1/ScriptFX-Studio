package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry

/**
 * История изменений геометрии NPC.
 *
 * Хранит неизменяемые снимки Geometry.
 * Поддерживает Undo, Redo и объединение последовательных
 * обновлений одного манипулятора.
 */
class NpcGeometryHistory(
    private val maxEntries: Int = 100,
    private val mergeWindowNanos: Long = 500_000_000L
) {

    private data class Change(
        val before: Geometry,
        var after: Geometry,
        val mergeKey: String?,
        var updatedAtNanos: Long
    )

    private val undoEntries = mutableListOf<Change>()
    private val redoEntries = mutableListOf<Change>()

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
            "Лимит истории должен быть больше нуля."
        }

        require(mergeWindowNanos >= 0L) {
            "Время объединения операций не может быть отрицательным."
        }
    }

    /**
     * Добавляет изменение геометрии.
     *
     * mergeKey используется для объединения последовательных
     * событий одного манипулятора в одну запись истории.
     *
     * Если два изменения имеют одинаковый mergeKey и между
     * ними прошло не больше mergeWindowNanos, они объединяются.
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

        val last = undoEntries.lastOrNull()

        val canMerge = mergeKey != null &&
                last != null &&
                last.mergeKey == mergeKey &&
                last.after == before &&
                nowNanos >= last.updatedAtNanos &&
                nowNanos - last.updatedAtNanos <= mergeWindowNanos

        if (canMerge) {
            last!!.after = after
            last.updatedAtNanos = nowNanos

            // Пользователь вернул геометрию к исходному состоянию.
            if (last.before == last.after) {
                undoEntries.removeAt(undoEntries.lastIndex)
            }
        } else {
            undoEntries += Change(
                before = before,
                after = after,
                mergeKey = mergeKey,
                updatedAtNanos = nowNanos
            )

            trimUndoHistory()
        }

        // Любое новое действие после Undo удаляет ветку Redo.
        redoEntries.clear()
    }

    /**
     * Отменяет последнее изменение.
     *
     * Возвращает предыдущую геометрию.
     */
    fun undo(
        current: Geometry
    ): Geometry? {
        val change = undoEntries.lastOrNull()
            ?: return null

        if (change.after != current) {
            // История больше не соответствует текущему состоянию.
            clear()
            return null
        }

        undoEntries.removeAt(undoEntries.lastIndex)
        redoEntries += change

        return change.before
    }

    /**
     * Повторяет отменённое изменение.
     *
     * Возвращает следующую геометрию.
     */
    fun redo(
        current: Geometry
    ): Geometry? {
        val change = redoEntries.lastOrNull()
            ?: return null

        if (change.before != current) {
            clear()
            return null
        }

        redoEntries.removeAt(redoEntries.lastIndex)
        undoEntries += change

        return change.after
    }

    /**
     * Полностью очищает историю.
     */
    fun clear() {
        undoEntries.clear()
        redoEntries.clear()
    }

    private fun trimUndoHistory() {
        while (undoEntries.size > maxEntries) {
            undoEntries.removeAt(0)
        }
    }
}