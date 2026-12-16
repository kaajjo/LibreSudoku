package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.Topology

/**
 * Exact search on the cells left after singles. A branch only needs to repair
 * constraints whose original row has been eliminated. Once all four columns
 * of every such row are covered, the untouched rows complete the grid
 *
 * @param topology Units and cell positions for the puzzle
 * @param layout Exact cover columns and row indices for the same geometry
 * @param known Single-bit digit mask for each cell of the known solution
 * @param nodeLimit Maximum search nodes per removal
 * @param checkpoint Cancellation and deadline check
 */
internal class AlternativeCoverSearch(
    private val topology: Topology,
    layout: DlxEngine.Layout,
    private val known: IntArray,
    private val nodeLimit: Long,
    private val checkpoint: () -> Unit
) {
    private val n = topology.n
    private val columns = layout.columns
    private val bits = layout.bits
    private val entries = layout.nodes
    private val masks = IntArray(4 * topology.cells)
    private val original = BooleanArray(columns.size)
    private val displaced = IntArray(topology.cells)
    private val removed = IntArray(topology.cells * n)
    private val queue = IntArray(masks.size + 1)
    private var displacedCount = 0
    private var removedCount = 0
    private var queued = 0
    var nodes = 0L
        private set

    init {
        for (cell in known.indices) original[firstNode(cell, known[cell])] = true
    }

    private fun firstNode(cell: Int, choices: Int): Int = (cell * n + choices.countTrailingZeroBits()) * 4

    fun exists(cell: Int, empty: IntArray, count: Int, free: IntArray): Boolean {
        nodes = 0
        visit()
        masks.fill(0)
        for (i in 0 until count) {
            val position = empty[i]
            val units = topology.cellUnits[position]
            var options = free[units[0]] and free[units[1]] and free[units[2]]
            while (options != 0) {
                addRow(firstNode(position, options))
                options = options and (options - 1)
            }
        }

        // Every other completion must change the clue just removed
        val first = firstNode(cell, known[cell])
        queued = 0
        removedCount = 0
        displacedCount = 1
        displaced[0] = first
        for (node in first..first + 3) if (!drop(node)) return false
        return search()
    }

    private fun visit() {
        if (nodes >= nodeLimit) throw DlxSearchBudgetExceeded(nodes)
        if (nodes and 127L == 0L) checkpoint()
        nodes++
    }

    private fun addRow(first: Int) {
        for (node in first..first + 3) {
            val column = columns[node]
            masks[column] = masks[column] or bits[node]
        }
    }

    private fun drop(node: Int): Boolean {
        val column = columns[node]
        val mask = masks[column] xor bits[node]
        masks[column] = mask
        if (mask == 0) return false
        if (mask and (mask - 1) == 0) {
            // Each column becomes a singleton at most once down a branch
            queue[queued++] = entries[column * n + mask.countTrailingZeroBits()] and -4
        }
        return true
    }

    private fun cover(selected: Int): Boolean {
        val column = columns[selected]
        var conflicts = masks[column] xor bits[selected]
        masks[column] = 0
        while (conflicts != 0) {
            val node = entries[column * n + conflicts.countTrailingZeroBits()]
            val first = node and -4
            removed[removedCount++] = first
            if (original[first]) displaced[displacedCount++] = first
            conflicts = conflicts and (conflicts - 1)
            // Update all three entries even on failure. Rollback restores complete rows
            if (!(drop(node xor 1) and drop(node xor 2) and drop(node xor 3))) {
                masks[column] = conflicts
                return false
            }
        }
        return true
    }

    private fun search(): Boolean {
        while (queued > 0) {
            val first = queue[--queued]
            if (masks[columns[first]] == 0) continue // Two singles can force the same row
            visit()
            removed[removedCount++] = first
            for (node in first..first + 3) if (!cover(node)) return false
        }

        var best = -1
        var fewest = n + 1
        scan@ for (i in displacedCount - 1 downTo 0) {
            val first = displaced[i]
            for (node in first..first + 3) {
                val column = columns[node]
                val count = masks[column].countOneBits()
                if (count in 2 until fewest) {
                    fewest = count
                    best = column
                    if (count == 2) break@scan
                }
            }
        }
        if (best < 0) return true

        val start = removedCount
        val changed = displacedCount
        var options = masks[best]
        while (options != 0) {
            queue[0] = entries[best * n + options.countTrailingZeroBits()] and -4
            queued = 1
            if (search()) return true
            while (removedCount > start) addRow(removed[--removedCount])
            displacedCount = changed
            options = options and (options - 1)
        }
        return false
    }
}
