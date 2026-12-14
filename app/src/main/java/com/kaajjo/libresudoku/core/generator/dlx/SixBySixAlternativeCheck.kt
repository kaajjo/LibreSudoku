package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.population

/**
 * Exact alternative check for a single removal on a unique 6x6 board. A second
 * completion must change that clue. Exclude its old value and branch on the
 * smallest remaining domain
 */
internal class SixBySixAlternativeCheck(
    private val topology: Topology,
    private val nodeLimit: Long,
    private val checkpoint: () -> Unit
) {
    private val free = IntArray(topology.units.size)
    private val empty = IntArray(topology.cells)
    var nodes = 0L
        private set

    fun exists(board: IntArray, removed: Int, value: Int): Boolean {
        nodes = 0
        free.fill(topology.fullMask)
        var count = 0
        for (cell in board.indices) {
            if (board[cell] == 0) {
                empty[count++] = cell
            } else {
                val mask = bit(board[cell]).inv()
                for (unit in topology.cellUnits[cell]) {
                    free[unit] = free[unit] and mask
                }
            }
        }
        return search(count, removed, bit(value).inv())
    }

    private fun search(count: Int, removed: Int, allowed: Int): Boolean {
        if (nodes >= nodeLimit) throw DlxSearchBudgetExceeded(nodes)
        if (nodes and 127L == 0L) checkpoint()
        nodes++
        if (count == 0) return true

        var best = 0
        var fewest = topology.n + 1
        var options = 0
        for (i in 0 until count) {
            val cell = empty[i]
            val units = topology.cellUnits[cell]
            var mask = free[units[0]] and free[units[1]] and free[units[2]]
            if (cell == removed) mask = mask and allowed
            if (mask == 0) return false
            val size = population(mask)
            if (size < fewest) {
                best = i
                fewest = size
                options = mask
                if (size == 1) break
            }
        }

        // Recursion only permutes the prefix, so the chosen cell stays outside it
        val cell = empty[best]
        empty[best] = empty[count - 1]
        empty[count - 1] = cell
        val units = topology.cellUnits[cell]
        while (options != 0) {
            val digit = options and -options
            options = options xor digit
            for (unit in units) {
                free[unit] = free[unit] xor digit
            }
            if (search(count - 1, removed, allowed)) return true
            for (unit in units) {
                free[unit] = free[unit] xor digit
            }
        }
        return false
    }
}
