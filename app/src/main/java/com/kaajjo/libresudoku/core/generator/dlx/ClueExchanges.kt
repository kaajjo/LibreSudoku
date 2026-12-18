package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.Topology

/**
 * Detects alternative solutions by swapping digits within a closed set of empty cells
 *
 * @param topology Row, column and box membership of each cell
 * @param known Single-bit digit mask for each cell of the known solution
 */
internal class ClueExchanges(private val topology: Topology, private val known: IntArray) {
    private val n = topology.n
    private val units = topology.cellUnits
    private val owner = IntArray(topology.units.size * n)
    private val cycles = IntArray(topology.cells * n)

    init {
        for (cell in known.indices) {
            for (unit in units[cell]) owner[unit * n + known[cell].countTrailingZeroBits()] = cell
        }
        for (a in 0 until n) {
            for (b in a + 1 until n) buildCycles(a, b)
        }
    }

    // One vertex per row, representing both a and b. Follow a to b in the
    // same column and box. Each map permutes rows, so closure in the forward
    // direction also includes every reverse edge
    private fun buildCycles(a: Int, b: Int) {
        var unseen = topology.fullMask
        while (unseen != 0) {
            var pending = unseen and -unseen
            var cycle = 0
            while (pending != 0) {
                val cell = owner[pending.countTrailingZeroBits() * n + a]
                cycle = cycle or (pending and -pending)
                for (i in 1..2) {
                    val other = owner[units[cell][i] * n + b]
                    pending = pending or (1 shl topology.row[other])
                }
                pending = pending and cycle.inv()
            }
            unseen = unseen and cycle.inv()
            var rows = cycle
            while (rows != 0) {
                val row = rows.countTrailingZeroBits()
                cycles[owner[row * n + a] * n + b] = cycle
                cycles[owner[row * n + b] * n + a] = cycle
                rows = rows and (rows - 1)
            }
        }
    }

    fun possible(cell: Int, choices: Int, missing: IntArray, missingRows: IntArray): Boolean {
        val rows = missingRows[known[cell].countTrailingZeroBits()] or (1 shl topology.row[cell])
        var options = choices
        while (options != 0) {
            val digit = options.countTrailingZeroBits()
            val cycle = cycles[cell * n + digit]
            if (cycle and rows and missingRows[digit] == cycle) return true
            if (swapLines(cell, digit, 0, missing) || swapLines(cell, digit, 1, missing)) return true
            options = options and (options - 1)
        }
        return false
    }

    // Swap entries of two rows in one band, or two columns in one stack.
    // The pair of entries in each crossing line stays in the same box
    private fun swapLines(cell: Int, digit: Int, axis: Int, missing: IntArray): Boolean {
        val first = units[cell][axis]
        val peer = owner[units[cell][1 - axis] * n + digit]
        if (topology.box[cell] != topology.box[peer]) return false
        val available = (missing[first] or known[cell]) and missing[units[peer][axis]]
        val offset = peer - cell
        var current = cell
        do {
            if (known[current] and available == 0) return false
            val replacement = known[current + offset].countTrailingZeroBits()
            current = owner[first * n + replacement]
        } while (current != cell)
        return true
    }
}
