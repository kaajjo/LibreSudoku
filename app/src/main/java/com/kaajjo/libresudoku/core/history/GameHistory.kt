package com.kaajjo.libresudoku.core.history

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
     * @param technique technique used for the deduction, if any
     */
    fun record(position: Position, kind: MoveKind = MoveKind.INPUT, technique: HistoryTechnique? = null) {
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
