package com.kaajjo.libresudoku.core.solver

sealed class SolveResult {
    /**
     * @param solution First solution as a row-major array of one-based values.
     * @param solutionCount Count capped at two; two means at least two solutions.
     */
    data class Success(val solution: IntArray, val solutionCount: Int) : SolveResult()

    /** Malformed givens or no valid completion */
    data object Impossible : SolveResult()

    /** Search stopped before solvability or uniqueness could be established */
    data object BudgetExceeded : SolveResult()
}
