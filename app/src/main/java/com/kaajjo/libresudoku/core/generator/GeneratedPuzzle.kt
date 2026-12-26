package com.kaajjo.libresudoku.core.generator

import com.kaajjo.libresudoku.core.generator.rating.RatingMetadata
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty

/**
 * Arrays are OWNED by the recipient.
 *
 * @param puzzle Row-major givens, with zero for empty cells.
 * @param solution Full solution in the same row-major order.
 * @param difficulty Category assigned to this puzzle by its evaluator.
 * @param solutionCount Count capped at two; two means at least two solutions.
 * @param ratingMetadata Completed logical assessment details, or null when unavailable.
 * @param killerCages Cages derived from the solution for a Killer variant; null for a classical puzzle.
 */
data class GeneratedPuzzle(
    val puzzle: IntArray,
    val solution: IntArray,
    val difficulty: GameDifficulty,
    /** Saturated at 2: 2 means "at least two", not an exact count. */
    val solutionCount: Int,
    val ratingMetadata: RatingMetadata? = null,
    val killerCages: List<Cage>? = null
)
