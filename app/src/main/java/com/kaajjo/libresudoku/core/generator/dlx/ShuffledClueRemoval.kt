package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.qqwing.RemovalOrder
import kotlin.random.Random

/**
 * Each pass starts from the same solution with a new removal order
 */
internal class ShuffledClueRemoval(
    geometry: SudokuGeometry,
    private val target: Int,
    order: RemovalOrder,
    private val random: Random,
    private val nodeLimit: Long,
    private val checkpoint: () -> Unit
) {
    private val topology = Topology.of(geometry)
    private val engine = DlxEngine(geometry.size, geometry.boxHeight, geometry.boxWidth, random, checkpoint)
    private val solution: IntArray
    private val initialNodes: Long

    init {
        require(order != RemovalOrder.TOP_K)
        check(engine.solve(IntArray(topology.cells), 1, checkpoint, nodeLimit) == 1)
        solution = engine.solvedBoard
        initialNodes = engine.searchNodes
    }

    private val forced = ForcedClueCheck(topology, solution)
    private val alternative = if (geometry.size == 6) {
        SixBySixAlternativeCheck(topology, nodeLimit, checkpoint)
    } else {
        null
    }
    private val indices = IntArray(topology.cells) { it }
    private val board = IntArray(topology.cells)
    private val givens = if (order == RemovalOrder.CHOICE_TWO) IntArray(topology.units.size) else null
    private var passes = 0

    // Reusing the solution saves a full DLX solve on each retry. The six-pass cap
    // from the jvm benchmarks limits how many attempts we spend on one grid
    val hasNext: Boolean get() = passes < 6

    /**
     * A null result still consumes one attempt. Rejected clues remain necessary for the rest of this pass
     */
    fun next(skipSingles: Boolean): GeneratedPuzzle? {
        check(hasNext)
        passes++
        checkpoint()
        solution.copyInto(board)
        indices.shuffle(random)
        givens?.fill(topology.n)
        var holes = 0
        var checks = 0
        var nodes = initialNodes
        var singlesOnly = true

        for (i in indices.indices) {
            checkpoint()
            if (givens != null) chooseFromTwo(i, givens)
            val cell = indices[i]
            val value = board[cell]
            board[cell] = 0
            checks++

            if (!forced.isForced(board, cell, checkpoint)) {
                val ambiguous = alternative?.exists(board, cell, value)
                    ?: engine.hasAlternativeAfterRemoval(board, cell, value, checkpoint, nodeLimit)
                nodes += alternative?.nodes ?: engine.searchNodes
                if (ambiguous) {
                    board[cell] = value
                    continue
                }
                singlesOnly = false
            }

            if (givens != null) {
                for (unit in topology.cellUnits[cell]) {
                    givens[unit]--
                }
            }
            if (++holes == target) break
        }
        checkpoint()
        // If every accepted clue was forced, reversing the removals solves the puzzle by singles
        if (singlesOnly && skipSingles) return null
        return GeneratedPuzzle(board, solution, checks, nodes)
    }

    private fun chooseFromTwo(start: Int, counts: IntArray) {
        // Partial Fisher-Yates: the losing cell stays in the untested suffix
        var best = start
        var bestWeight = Int.MIN_VALUE
        for (i in start until minOf(start + 2, indices.size)) {
            swap(i, random.nextInt(i, indices.size))
            val units = topology.cellUnits[indices[i]]
            val weight = counts[units[0]] + counts[units[1]] - counts[units[2]]
            if (weight > bestWeight) {
                best = i
                bestWeight = weight
            }
        }
        swap(start, best)
    }

    private fun swap(i: Int, j: Int) {
        val cell = indices[i]
        indices[i] = indices[j]
        indices[j] = cell
    }
}
