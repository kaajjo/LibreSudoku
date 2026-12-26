package com.kaajjo.libresudoku.ui.util

import androidx.annotation.StringRes
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.solver.SolveResult

enum class PuzzleError(@StringRes val message: Int, val canRetry: Boolean = false) {
    NoSolution(R.string.no_solution_text),
    MultipleSolutions(R.string.multiple_solution_text),
    CheckLimit(R.string.puzzle_check_limit, canRetry = true),
    LoadFailed(R.string.game_load_error, canRetry = true),
    SaveFailed(R.string.generation_save_error_title, canRetry = true)
}

internal inline fun SolveResult.uniqueSolutionOrElse(onError: (PuzzleError) -> Nothing): IntArray =
    when (this) {
        is SolveResult.Success -> if (solutionCount == 1) solution else onError(PuzzleError.MultipleSolutions)
        SolveResult.Impossible -> onError(PuzzleError.NoSolution)
        SolveResult.BudgetExceeded -> onError(PuzzleError.CheckLimit)
    }
