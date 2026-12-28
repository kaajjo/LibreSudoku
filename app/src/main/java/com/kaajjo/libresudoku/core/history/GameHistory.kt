package com.kaajjo.libresudoku.core.history

/**
 * Action stored by name so its label follows the app language
 */
enum class MoveKind {
    /**
     * First known position, including progress restored without a move tree
     */
    START,

    /**
     * Manual edit and any notes removed automatically by that edit
     */
    INPUT,

    /**
     * Replace notes with candidates computed from the board
     */
    COMPUTE_NOTES,

    /**
     * Remove all pencil marks in one move
     */
    CLEAR_NOTES,

    /**
     * Reveal a digit from the solution with a time penalty
     */
    REVEAL,

    /**
     * Remove an incorrect entry identified by a smart hint
     */
    CORRECTION,

    /**
     * Apply a logical placement or candidate elimination
     */
    DEDUCTION
}

/**
 * One position in a game and the action that produced it
 *
 * @property id stable move identifier within the game
 * @property parent preceding move, or null at the root
 * @property position board and notes after the action
 * @property kind source of the change
 * @property technique language-independent key for an applied deduction
 * @property preferredChild continuation used by redo, or null at a leaf
 * @property bookmark optional name given to this position by the player
 */
data class MoveNode(
    val id: Int,
    val parent: Int?,
    val position: Position,
    val kind: MoveKind,
    val technique: String? = null,
    val preferredChild: Int? = null,
    val bookmark: String? = null
) {
    companion object {
        const val BOOKMARK_LIMIT = 48
    }
}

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

/**
 * Tracks moves and the preferred redo path through each fork
 *
 * @property current move selected for play
 * @property hasChanges whether changes are waiting to enter the save queue
 */
class GameHistory private constructor(
    private val nodes: MutableMap<Int, MoveNode>,
    private var currentId: Int,
    private var reset: Boolean
) {
    /**
     * Starts a tree with no earlier moves
     *
     * @param start first known position
     */
    constructor(start: Position) : this(linkedMapOf(0 to MoveNode(0, null, start, MoveKind.START)), 0, true)

    private var nextId = nodes.keys.max() + 1
    private val changed = mutableSetOf<Int>().apply { if (reset) add(0) }
    private val removed = mutableSetOf<Int>()
    private var savedCursor = currentId

    val current get() = nodes.getValue(currentId)
    val hasChanges get() = reset || changed.isNotEmpty() || removed.isNotEmpty() || savedCursor != currentId

    /**
     * Captures the tree for browsing without exposing later edits
     *
     * @return moves and active position at the time of the call
     */
    fun snapshot() = HistoryTree(nodes.toMap(), currentId)

    /**
     * Collects pending changes and clears their tracking for the next save
     *
     * @return batch the caller must retain until the save succeeds
     */
    fun takeUpdate(): HistoryUpdate {
        val update = HistoryUpdate(currentId, changed.map(nodes::getValue), removed.toSet(), reset)
        reset = false
        changed.clear()
        removed.clear()
        savedCursor = currentId
        return update
    }

    private fun put(node: MoveNode) {
        nodes[node.id] = node
        changed += node.id
    }

    /**
     * Adds a child when the position changes and keeps existing continuations
     *
     * @param position board and notes after the action
     * @param kind action that changed the position
     * @param technique key of the applied deduction, if any
     */
    fun record(position: Position, kind: MoveKind = MoveKind.INPUT, technique: String? = null) {
        if (position == current.position) return
        val node = MoveNode(nextId++, currentId, position, kind, technique)
        put(current.copy(preferredChild = node.id))
        put(node)
        currentId = node.id
    }

    /**
     * Moves to the parent without removing the current branch
     *
     * @return previous position, or null at the root
     */
    fun undo(): Position? {
        currentId = current.parent ?: return null
        return current.position
    }

    /**
     * Follows the preferred child at the current fork
     *
     * @return next position, or null if no continuation is available
     */
    fun redo(): Position? {
        currentId = current.preferredChild ?: return null
        return current.position
    }

    /**
     * Switches to a move and makes its path the preferred route for redo
     *
     * @param id move to resume
     * @return selected position, or null for an unknown ID
     */
    fun select(id: Int): Position? {
        var child = nodes[id] ?: return null
        while (true) {
            val parent = nodes[child.parent] ?: break
            if (parent.preferredChild != child.id) put(parent.copy(preferredChild = child.id))
            child = parent
        }
        currentId = id
        return current.position
    }

    /**
     * Names a position without adding a move
     *
     * @param id move to label
     * @param name bookmark text, with null or blank clearing the label
     */
    fun bookmark(id: Int, name: String?) {
        val node = nodes[id] ?: return
        val title = name?.trim()?.take(MoveNode.BOOKMARK_LIMIT)?.ifEmpty { null }
        if (title != node.bookmark) put(node.copy(bookmark = title))
    }

    /**
     * Removes an inactive branch in one pass over the moves in creation order
     *
     * @param id first move to remove
     */
    fun prune(id: Int) {
        val parent = nodes[nodes[id]?.parent] ?: return
        val branch = mutableSetOf(id)
        for (node in nodes.values) if (node.parent in branch) branch += node.id
        if (currentId in branch) return
        nodes.keys.removeAll(branch)
        removed += branch
        changed.removeAll(branch)
        if (parent.preferredChild == id) {
            put(parent.copy(preferredChild = nodes.values.lastOrNull { it.parent == parent.id }?.id))
        }
    }

    companion object {
        /**
         * Rebuilds a tree only if its active position matches the saved game
         *
         * @param saved board and notes from the game record
         * @param currentId stored move ID, or null for a game without history
         * @param moves stored nodes in increasing ID order
         * @return restored tree or a new tree rooted at [saved]
         */
        fun restore(saved: Position, currentId: Int?, moves: List<MoveNode>): GameHistory {
            if (currentId == null || moves.isEmpty()) return GameHistory(saved)
            val index = linkedMapOf<Int, MoveNode>()
            for ((i, move) in moves.withIndex()) {
                val validRoot = index.isEmpty() && move.id == 0 && move.parent == null && move.kind == MoveKind.START
                val validChild = move.parent in index && move.kind != MoveKind.START && move.id > moves[i - 1].id
                if ((!validRoot && !validChild) || move.id !in 0 until Int.MAX_VALUE ||
                    move.position.size != saved.size ||
                    (move.bookmark?.length ?: 0) > MoveNode.BOOKMARK_LIMIT
                ) return GameHistory(saved)
                index[move.id] = move
            }
            if (index[currentId]?.position != saved) return GameHistory(saved)
            for (node in moves) {
                if (node.preferredChild != null && index[node.preferredChild]?.parent != node.id) {
                    return GameHistory(saved)
                }
            }
            return GameHistory(index, currentId, false)
        }
    }
}
