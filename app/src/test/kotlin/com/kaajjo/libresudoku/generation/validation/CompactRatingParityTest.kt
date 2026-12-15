package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.QqWingLogicalRater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CompactRatingParityTest {
    @Test
    fun compactAndCapturedPassesMatchIncludingStallsAndWorkBudgets() {
        val rater = QqWingLogicalRater()
        for (case in corpusCases()) {
            for (simple in listOf(false, true)) {
                val label = "${case.geometry.size}/${case.seed}, simple=$simple"
                var compactChecks = 0
                var tracedChecks = 0
                val compact = rater.rate(case.puzzle, case.geometry, simple, false) { compactChecks++ }
                val traced = rater.rate(case.puzzle, case.geometry, simple, true) { tracedChecks++ }
                assertEquals(label, traced.javaClass, compact.javaClass)
                assertEquals(
                    label,
                    (traced as? LogicalRating.Rated)?.lowerTiersStalled,
                    (compact as? LogicalRating.Rated)?.lowerTiersStalled
                )
                val a = checkNotNull(reportOf(traced))
                val b = checkNotNull(reportOf(compact))
                assertTrue(label, b.steps.isEmpty())
                assertEquals(label, a.tier, b.tier)
                assertEquals(label, a.techniqueFloor, b.techniqueFloor)
                assertEquals(label, a.effortScore, b.effortScore)
                assertEquals(label, a.counts(), b.counts())
                assertEquals(label, a.operations, b.operations)
                assertEquals(label, tracedChecks, compactChecks)
                assertArrayEquals(label, a.solutionSnapshot(), b.solutionSnapshot())
                assertArrayEquals(label, a.candidateMasksSnapshot(), b.candidateMasksSnapshot())
            }
        }
    }

    @Test
    fun observersStillReceiveEveryMoveWithoutRetention() {
        val case = corpusCases().first { it.expectedTier == "CHAINS" }
        var moves = 0L
        val rating = QqWingLogicalRater().rateObserved(
            case.puzzle,
            case.geometry,
            false,
            false,
            {}
        ) { _, step, board, masks ->
            moves++
            for (p in step.placements) {
                assertEquals(p.value, board[p.cell])
                assertEquals(0, masks[p.cell])
            }
        }
        assertEquals(case.expectedAllPassMoves, moves)
        assertTrue((rating as LogicalRating.Rated).report.steps.isEmpty())
    }

    @Test
    fun compactModeRespectsTheExactOperationLimit() {
        val case = corpusCases().first { it.expectedTier == "CHAINS" }
        val trace = QqWingLogicalRater().rate(case.puzzle, case.geometry, captureSteps = true)
        val count = (trace as LogicalRating.Rated).report.operations

        fun rate(limit: Long) = QqWingLogicalRater(EvaluationLimits(maxOperations = limit))
            .rate(case.puzzle, case.geometry)
        assertTrue(rate(count) is LogicalRating.Rated)
        try {
            rate(count - 1)
            fail("Expected EvaluationBudgetExceeded")
        } catch (e: EvaluationBudgetExceeded) {
            assertEquals(count - 1, e.operations)
        }
    }
}
