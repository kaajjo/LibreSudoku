package com.kaajjo.libresudoku.core.history

/** Names are persisted with the move, independently of the display language */
enum class MoveKind { START, INPUT, COMPUTE_NOTES, CLEAR_NOTES, REVEAL, CORRECTION, DEDUCTION }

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

/** Read-only snapshot for browsing. Iteration order is creation order, even after pruning */
class HistoryTree internal constructor(val nodes: Map<Int, MoveNode>, val currentId: Int) {
    val children = nodes.values.groupBy({ it.parent }, { it.id })

    fun pathTo(id: Int): List<Int> =
        generateSequence(id) { nodes.getValue(it).parent }.toList().asReversed()

    fun firstMistake(id: Int, solution: Position): Int? = pathTo(id).firstOrNull { step ->
        val position = nodes.getValue(step).position
        position.indices.any { position.value(it) != 0 && position.value(it) != solution.value(it) }
    }
}

/** An immutable batch for the ordered save queue, including cursor-only changes */
data class HistoryUpdate(
    val currentId: Int,
    val changed: List<MoveNode>,
    val removed: Set<Int>,
    val reset: Boolean
) {
    /** Carry unsaved nodes forward after a failed transaction, respecting a later restart */
    fun followedBy(next: HistoryUpdate): HistoryUpdate {
        if (next.reset) return next
        val rows = changed.associateByTo(linkedMapOf()) { it.id }
        rows.keys.removeAll(next.removed)
        for (node in next.changed) rows[node.id] = node
        return HistoryUpdate(next.currentId, rows.values.toList(), (removed + next.removed) - rows.keys, reset)
    }
}

/**
 * Owned by the game ViewModel. Moves have stable IDs, including when a different branch
 * is removed. Only the path to the selected move changes the preferred redo direction
 */
class GameHistory private constructor(
    private val nodes: MutableMap<Int, MoveNode>,
    private var currentId: Int,
    private var reset: Boolean
) {
    constructor(start: Position) : this(linkedMapOf(0 to MoveNode(0, null, start, MoveKind.START)), 0, true)

    private var nextId = nodes.keys.max() + 1
    private val changed = mutableSetOf<Int>().apply { if (reset) add(0) }
    private val removed = mutableSetOf<Int>()
    private var savedCursor = currentId

    val current get() = nodes.getValue(currentId)
    val hasChanges get() = reset || changed.isNotEmpty() || removed.isNotEmpty() || savedCursor != currentId

    fun snapshot() = HistoryTree(nodes.toMap(), currentId)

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

    fun record(position: Position, kind: MoveKind = MoveKind.INPUT, technique: String? = null) {
        if (position == current.position) return
        val node = MoveNode(nextId++, currentId, position, kind, technique)
        put(current.copy(preferredChild = node.id))
        put(node)
        currentId = node.id
    }

    fun undo(): Position? {
        currentId = current.parent ?: return null
        return current.position
    }

    fun redo(): Position? {
        currentId = current.preferredChild ?: return null
        return current.position
    }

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

    fun bookmark(id: Int, name: String?) {
        val node = nodes[id] ?: return
        val title = name?.trim()?.take(MoveNode.BOOKMARK_LIMIT)?.ifEmpty { null }
        if (title != node.bookmark) put(node.copy(bookmark = title))
    }

    /** Parent IDs precede child IDs, so even a very deep subtree needs only one pass */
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
        /** A missing or mismatched tree must never prevent resuming the saved board */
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
