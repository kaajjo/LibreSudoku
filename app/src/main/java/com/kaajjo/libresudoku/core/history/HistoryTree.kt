package com.kaajjo.libresudoku.core.history

/**
 * Read-only snapshot for previews and branch comparisons
 *
 * @property nodes moves indexed by ID in creation order
 * @property currentId played move, independent of the preview selection
 * @property children direct continuations grouped by parent ID
 */
class HistoryTree internal constructor(val nodes: Map<Int, MoveNode>, val currentId: Int) {
    val children = nodes.values.groupBy({ it.parent }, { it.id })

    /**
     * Traces a branch back to the start
     *
     * @param id last move to include
     * @return move IDs from the root through [id]
     */
    fun pathTo(id: Int): List<Int> =
        generateSequence(id) { nodes.getValue(it).parent }.toList().asReversed()

    /**
     * Finds the first wrong digit on this path even if a later move corrected it
     *
     * @param id last move to inspect
     * @param solution completed puzzle
     * @return earliest move with a wrong digit, or null if none was found
     */
    fun firstMistake(id: Int, solution: Position): Int? = pathTo(id).firstOrNull { step ->
        val position = nodes.getValue(step).position
        position.indices.any { position.value(it) != 0 && position.value(it) != solution.value(it) }
    }
}
