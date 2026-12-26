package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.RemovalOrder
import com.kaajjo.libresudoku.core.generator.RemovalPlan
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlin.random.Random

object DlxGenerator {
    /**
     * The controller counts each call to [next] as one generation attempt
     */
    internal class Search(
        private val type: GameType,
        private val plan: RemovalPlan,
        private val topK: Int,
        private val random: Random,
        private val nodeLimit: Long,
        private val checkpoint: () -> Unit
    ) {
        private var passes: ShuffledClueRemoval? = null

        private fun target(): Int {
            val range = plan.range
            return if (range.first == range.last) range.first else random.nextInt(range.first, range.last + 1)
        }

        fun next(skipSingles: Boolean): GeneratedGrid? {
            if (plan.order == RemovalOrder.TOP_K) {
                val puzzle = generateWithSolution(type, target(), random, topK, nodeLimit, checkpoint)
                return puzzle.takeUnless { skipSingles && it.provenBySingles }
            }
            // Choose a target once per full solution, even for a variable range
            val current = passes ?: ShuffledClueRemoval(
                ClassicGameTypes.geometryOf(type),
                target(),
                plan.order,
                random,
                nodeLimit,
                checkpoint
            )
            val candidate = current.next(skipSingles)
            passes = current.takeIf { it.hasNext }
            return candidate
        }

        fun discardSolution() {
            passes = null
        }
    }

    /**
     * Generates a unique classical puzzle.
     *
     * @param type Explicit classical variant defining the grid and rectangular box dimensions.
     * @param targetEmptyCells Nonnegative desired hole count; uniqueness may prevent reaching it.
     * @param random Random source owned by this request.
     * @param topK Positive candidate pool size for clue removal.
     */
    fun generate(type: GameType, targetEmptyCells: Int, random: Random = Random.Default, topK: Int = 4): IntArray =
        generateWithSolution(type, targetEmptyCells, random, topK).puzzle

    /**
     * Generates a unique classical puzzle together with its full solution.
     *
     * @param type Explicit classical variant defining the grid and rectangular box dimensions.
     * @param targetEmptyCells Nonnegative desired hole count; uniqueness may prevent reaching it.
     * @param random Random source owned by this request.
     * @param topK Positive candidate pool size for clue removal.
     * @param maxSearchNodesPerCheck Positive node budget per DLX search.
     * @param checkpoint Cooperative cancellation or deadline callback; exceptions propagate to the caller.
     */
    fun generateWithSolution(
        type: GameType,
        targetEmptyCells: Int,
        random: Random = Random.Default,
        topK: Int = 4,
        maxSearchNodesPerCheck: Long = DlxEngine.DEFAULT_NODE_LIMIT,
        checkpoint: () -> Unit = {}
    ): GeneratedGrid {
        return ClassicPuzzleGenerator.generate(
            ClassicGameTypes.geometryOf(type),
            targetEmptyCells,
            random,
            topK,
            maxSearchNodesPerCheck,
            checkpoint
        )
    }
}
