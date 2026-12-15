package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit

/**
 * Sufficient test for removing one clue from a unique puzzle consistent with [solution]
 * If singles force the removed clue back, every completion also solves the old
 * puzzle. Otherwise the caller must still run an exact search for an alternative
 *
 * Scratch space belongs to one generation. No changes to the board or DLX matrix
 */
internal class ForcedClueCheck(private val topology: Topology, solution: IntArray) {
    private val known = IntArray(solution.size) { bit(solution[it]) }
    private val pending = IntArray(solution.size)
    private val missing = IntArray(topology.units.size)
    private val alternatives = IntArray(topology.units.size)

    private fun intersection(cell: Int, masks: IntArray): Int {
        val units = topology.cellUnits[cell]
        return masks[units[0]] and masks[units[1]] and masks[units[2]]
    }

    fun isForced(board: IntArray, removed: Int, checkpoint: () -> Unit): Boolean {
        // The known solution contains each digit once per unit. The missing
        // digits are precisely the solution digits of its unfilled cells
        missing.fill(0)
        var count = 0
        for (cell in board.indices) {
            if (board[cell] != 0) continue
            pending[count++] = cell
            for (u in topology.cellUnits[cell]) {
                missing[u] = missing[u] or known[cell]
            }
        }
        if (intersection(removed, missing) == known[removed]) return true

        while (true) {
            // Each digit has just one owner in a unit in the known solution
            // Mark digits that could go in a cell other than their owner
            alternatives.fill(0)
            for (i in 0 until count) {
                val cell = pending[i]
                val other = intersection(cell, missing) and known[cell].inv()
                for (u in topology.cellUnits[cell]) {
                    alternatives[u] = alternatives[u] or other
                }
            }

            var remaining = 0
            for (i in 0 until count) {
                val cell = pending[i]
                val digit = known[cell]
                val naked = intersection(cell, missing) == digit
                val hidden = intersection(cell, alternatives) and digit == 0
                if (naked || hidden) {
                    if (cell == removed) return true
                    // Filling a single can only shrink candidate sets. The next
                    // pass picks up any newly exposed hidden singles
                    for (u in topology.cellUnits[cell]) {
                        missing[u] = missing[u] and digit.inv()
                    }
                } else {
                    pending[remaining++] = cell
                }
            }
            if (remaining == count) return false
            count = remaining
            checkpoint()
        }
    }
}
