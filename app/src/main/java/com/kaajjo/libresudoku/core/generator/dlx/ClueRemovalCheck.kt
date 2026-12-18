package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit

/**
 * Tracks accepted removals until [reset] restores the full solution
 *
 * @param topology Units and cell positions for the puzzle
 * @param solution Complete grid of one-based digits in row-major order
 * @param layout Exact cover indices for the same geometry
 * @param nodeLimit Maximum search nodes per removal
 * @param checkpoint Cancellation and deadline check
 */
internal class ClueRemovalCheck(
    private val topology: Topology,
    solution: IntArray,
    private val layout: DlxEngine.Layout,
    private val nodeLimit: Long,
    private val checkpoint: () -> Unit
) {
    private val known = IntArray(solution.size) { bit(solution[it]) }
    private val units = topology.cellUnits
    private val holes = IntArray(solution.size)
    private var holeCount = 0
    private val missing = IntArray(topology.units.size)
    private val missingRows = IntArray(topology.n)
    private var exchanges: ClueExchanges? = null
    private var cover: AlternativeCoverSearch? = null

    private val pending = IntArray(solution.size)
    private val free = IntArray(topology.units.size)
    private val alternatives = IntArray(topology.units.size)
    private var unsolved = 0

    var nodes = 0L
        private set
    var singlesOnly = true
        private set

    fun reset() {
        holeCount = 0
        missing.fill(0)
        missingRows.fill(0)
        singlesOnly = true
        nodes = 0
    }

    /**
     * Removes a clue if the puzzle retains its unique solution
     *
     * @param cell Index of a clue still present in this pass
     * @return True if the clue was removed
     */
    fun remove(cell: Int): Boolean {
        nodes = 0
        val options = intersection(cell, missing)
        if (options != 0) {
            val swaps = exchanges ?: ClueExchanges(topology, known).also { exchanges = it }
            if (swaps.possible(cell, options, missing, missingRows)) return false
            if (!isForced(cell)) {
                if (hasAlternative(cell)) return false
                singlesOnly = false
            }
        }

        holes[holeCount++] = cell
        val digit = known[cell]
        for (u in units[cell]) missing[u] = missing[u] or digit
        val index = digit.countTrailingZeroBits()
        missingRows[index] = missingRows[index] or (1 shl topology.row[cell])
        return true
    }

    private fun intersection(cell: Int, masks: IntArray): Int {
        val u = units[cell]
        return masks[u[0]] and masks[u[1]] and masks[u[2]]
    }

    /**
     * If singles put the removed clue back, every completion also solves the old
     * puzzle. Otherwise keep the reduced state for the exact search
     *
     * @param removed Index of the clue temporarily omitted from the puzzle
     * @return True if singles alone restore the clue
     */
    fun isForced(removed: Int): Boolean {
        missing.copyInto(free)
        val digit = known[removed]
        for (u in units[removed]) free[u] = free[u] or digit

        // Each solution digit has one owner per unit. Test the removed clue
        // itself for a hidden single before copying the rest of the board
        scan@ for (u in units[removed]) {
            for (cell in topology.units[u]) {
                if (missing[u] and known[cell] != 0 && intersection(cell, free) and digit != 0) continue@scan
            }
            return true
        }

        holes.copyInto(pending, endIndex = holeCount)
        pending[holeCount] = removed
        var count = holeCount + 1
        while (true) {
            // Mark digits that could go in a cell other than their owner
            alternatives.fill(0)
            for (i in 0 until count) {
                val cell = pending[i]
                val other = intersection(cell, free) and known[cell].inv()
                for (u in units[cell]) alternatives[u] = alternatives[u] or other
            }

            var remaining = 0
            for (i in 0 until count) {
                val cell = pending[i]
                val value = known[cell]
                if (intersection(cell, free) == value || intersection(cell, alternatives) and value == 0) {
                    if (cell == removed) return true
                    for (u in units[cell]) free[u] = free[u] xor value
                } else {
                    pending[remaining++] = cell
                }
            }
            if (remaining == count) {
                unsolved = remaining
                return false
            }
            count = remaining
            checkpoint()
        }
    }

    private fun hasAlternative(removed: Int): Boolean {
        // Tracking unit constraints reduces the search tree enough to pay off on 12x12
        if (topology.n <= 9) return search(unsolved, removed)
        val solver = cover ?: AlternativeCoverSearch(topology, layout, known, nodeLimit, checkpoint).also {
            cover = it
        }
        val found = solver.exists(removed, pending, unsolved, free)
        nodes = solver.nodes
        return found
    }

    private fun search(count: Int, removed: Int): Boolean {
        if (nodes >= nodeLimit) throw DlxSearchBudgetExceeded(nodes)
        if (nodes and 127L == 0L) checkpoint()
        nodes++
        if (count == 0) return true

        var best = 0
        var fewest = topology.n + 1
        var options = 0
        for (i in 0 until count) {
            val cell = pending[i]
            var mask = intersection(cell, free)
            if (cell == removed) mask = mask and known[cell].inv()
            if (mask == 0) return false
            val size = mask.countOneBits()
            if (size < fewest) {
                best = i
                fewest = size
                options = mask
                if (size == 1) break
            }
        }

        // Recursion permutes only the prefix
        val cell = pending[best]
        pending[best] = pending[count - 1]
        pending[count - 1] = cell
        val original = known[cell]
        while (options != 0) {
            val digit = if (options and original != 0) original else options and -options
            options = options xor digit
            for (u in units[cell]) free[u] = free[u] xor digit
            if (search(count - 1, removed)) return true
            for (u in units[cell]) free[u] = free[u] xor digit
        }
        return false
    }
}
