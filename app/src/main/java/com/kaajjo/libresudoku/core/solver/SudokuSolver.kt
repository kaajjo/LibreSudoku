package com.kaajjo.libresudoku.core.solver

import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.dlx.DlxSearchBudgetExceeded
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.random.Random

object SudokuSolver {
    /**
     * Checks the classical givens, including the base of a LibreSudoku Killer board.
     * Each explicit retry searches in a different order with the same node limit.
     *
     * @param board Row-major givens with zero for empty cells
     * @param attempt Zero for the initial check, incremented on retry
     */
    suspend fun solve(board: IntArray, type: GameType, attempt: Int = 0): SolveResult {
        val input = board.copyOf()
        return withContext(Dispatchers.Default) {
            solveBlocking(input, type, attempt) { ensureActive() }
        }
    }

    // The share codec already runs on a worker and supplies its own deadline
    internal fun solveBlocking(
        board: IntArray,
        type: GameType,
        attempt: Int = 0,
        maxSearchNodes: Long = DlxEngine.DEFAULT_NODE_LIMIT,
        checkpoint: () -> Unit
    ): SolveResult {
        require(attempt >= 0 && maxSearchNodes > 0)
        val base = ClassicGameTypes.baseType(type)
        val engine = if (attempt == 0) {
            DlxEngine.forSolving(base.size, base.sectionHeight, base.sectionWidth, checkpoint)
        } else {
            DlxEngine(base.size, base.sectionHeight, base.sectionWidth, Random(attempt), checkpoint)
        }
        val count = try {
            engine.solve(board, maxSolutions = 2, checkpoint = checkpoint, maxSearchNodes = maxSearchNodes)
        } catch (_: IllegalArgumentException) {
            return SolveResult.Impossible
        } catch (_: DlxSearchBudgetExceeded) {
            return SolveResult.BudgetExceeded
        }
        return if (count == 0) SolveResult.Impossible else SolveResult.Success(engine.solvedBoard, count)
    }
}
