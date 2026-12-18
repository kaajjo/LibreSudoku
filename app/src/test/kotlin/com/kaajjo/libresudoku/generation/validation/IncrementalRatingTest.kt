package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.LogicTier
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.QqWingLogicalRater
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.population
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IncrementalRatingTest {
    @Test
    fun candidateIndexMatchesDirectScansAfterPlacementsAndEliminations() {
        val rater = QqWingLogicalRater()
        for (case in corpusCases().distinctBy { it.geometry to it.expectedTier }) {
            val s = fresh(case.geometry)
            check(s.initialize(case.puzzle))
            while (true) {
                check(!s.contradiction())
                checkIndex(s)
                if (s.remaining == 0) break
                val step = rater.nextStep(s, LogicTier.CHAINS) ?: break
                val placement = step.placements.singleOrNull()
                if (placement == null) s.apply(step) else s.applySingle(placement.cell, placement.value)
            }
        }
    }

    private fun checkIndex(s: LogicalState) {
        assertEquals(s.board.count { it == 0 }, s.remaining)
        assertEquals(s.masks.indexOfFirst { population(it) == 1 }, s.firstNakedSingle())
        for ((u, unit) in s.topology.units.withIndex()) {
            var empty = 0
            var hidden = 0
            for (p in unit.indices) {
                if (s.board[unit[p]] == 0) empty = empty or (1 shl p)
            }
            for (digit in 1..s.n) {
                var positions = 0
                for (p in unit.indices) {
                    if (s.has(unit[p], digit)) positions = positions or (1 shl p)
                }
                assertEquals(positions, s.positionMask(u, digit))
                if (population(positions) == 1) hidden = hidden or bit(digit)
            }
            assertEquals(empty, s.emptyPositions[u])
            assertEquals(hidden, s.hiddenSingles[u])
        }
    }

    @Test
    fun reusedMovePrefixPreservesTraceAndCheckpointsAtBudgetBoundaries() {
        val case = corpusCases().first { it.expectedTier == "CHAINS" }
        val rater = QqWingLogicalRater()
        val state = fresh(case.geometry)
        check(state.initialize(case.puzzle))
        val firstPass = rater.run(state, LogicTier.SINGLES, false).operations
        val expected = checkNotNull(reportOf(
            rater.rateObserved(case.puzzle, case.geometry, false, true, {}) { _, _, _, _ -> }
        ))
        val actual = checkNotNull(reportOf(rater.rate(case.puzzle, case.geometry, captureSteps = true)))
        assertEquals(expected.operations, actual.operations)
        assertEquals(expected.steps.map { it.signature() }, actual.steps.map { it.signature() })

        fun checkpoints(limit: Long, observed: Boolean): Int {
            val limited = QqWingLogicalRater(EvaluationLimits(maxOperations = limit))
            var calls = 0
            val failure = assertThrows(EvaluationBudgetExceeded::class.java) {
                if (observed) {
                    limited.rateObserved(case.puzzle, case.geometry, false, false, { calls++ }) { _, _, _, _ -> }
                } else {
                    limited.rate(case.puzzle, case.geometry) { calls++ }
                }
            }
            assertEquals(limit, failure.operations)
            return calls
        }
        for (limit in listOf(127L, 128L, 129L, firstPass, firstPass + 1, expected.operations - 1)) {
            assertEquals("limit=$limit", checkpoints(limit, true), checkpoints(limit, false))
        }
    }

    @Test
    fun xyChainUsesTheLastOf64PeersOnTheLargestGrid() {
        val s = fresh(SudokuGeometry(25, 5, 5))
        val a = 0
        val b = 12
        val c = 24 * 25 + 12
        val d = 24 * 25 + 5
        assertEquals(64, s.topology.peers[b].size)
        assertEquals(c, s.topology.peers[b].last())
        set(s, a, 1, 2)
        set(s, b, 2, 3)
        set(s, c, 3, 4)
        set(s, d, 4, 1)
        val step = checkNotNull(findTechnique(s, Technique.XY_CHAIN))
        assertEquals(listOf(a, b, c, d), step.supportCells)
        assertTrue(Candidate(5, 1) in step.eliminations)
    }
}
