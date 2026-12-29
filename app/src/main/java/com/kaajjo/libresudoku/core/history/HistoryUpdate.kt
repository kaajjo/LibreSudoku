package com.kaajjo.libresudoku.core.history

/**
 * Changes captured with one board save, including moves between identical positions
 *
 * @property currentId move to resume when the game reopens
 * @property changed nodes to insert or replace
 * @property removed IDs of pruned moves
 * @property reset whether to clear the stored tree before writing changes
 */
data class HistoryUpdate(
    val currentId: Int,
    val changed: List<MoveNode>,
    val removed: Set<Int>,
    val reset: Boolean
) {
    /**
     * Combines a failed save with the next one unless a restart supersedes it
     *
     * @param next later changes from the save queue
     * @return changes still needed to persist the latest position
     */
    fun followedBy(next: HistoryUpdate): HistoryUpdate {
        if (next.reset) return next
        val rows = changed.associateByTo(linkedMapOf()) { it.id }
        rows.keys.removeAll(next.removed)
        for (node in next.changed) rows[node.id] = node
        return HistoryUpdate(next.currentId, rows.values.toList(), (removed + next.removed) - rows.keys, reset)
    }
}
