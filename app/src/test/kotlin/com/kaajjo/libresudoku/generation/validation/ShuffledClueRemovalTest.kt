package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.ClassicGenerationProfiles
import com.kaajjo.libresudoku.core.generator.RemovalOrder
import com.kaajjo.libresudoku.core.generator.dlx.ClueRemovalCheck
import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.dlx.DlxGenerator
import com.kaajjo.libresudoku.core.generator.dlx.DlxSearchBudgetExceeded
import com.kaajjo.libresudoku.core.generator.dlx.ShuffledClueRemoval
import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.LogicTier
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffledClueRemovalTest {
    private val geometry = SudokuGeometry(6, 2, 3)
    private val topology = Topology.of(geometry)

    @Test
    fun sixBySixAlternativeCheckAgreesWithDlxOnAcceptedAndRejectedRemovals() {
        var rejected = 0
        repeat(30) { seed ->
            val rng = Random(773000 + seed)
            val engine = DlxEngine(6, 2, 3, rng)
            assertEquals(1, engine.solve(IntArray(36), 1))
            val board = engine.solvedBoard
            val check = ClueRemovalCheck(topology, board, engine.layout, 2_000_000L) {}
            for (cell in board.indices.shuffled(rng)) {
                val value = board[cell]
                board[cell] = 0
                val ambiguous = engine.hasAlternativeAfterRemoval(board, cell, value)
                assertEquals(ambiguous, !check.remove(cell))
                if (ambiguous) {
                    rejected++
                    board[cell] = value
                }
            }
        }
        assertTrue(rejected in 1 until 30 * 36)
    }

    @Test
    fun alternativeCheckEnforcesItsOwnNodeLimitAndCancellation() {
        val rng = Random(773000)
        val engine = DlxEngine(6, 2, 3, rng)
        assertEquals(1, engine.solve(IntArray(36), 1))
        val board = engine.solvedBoard
        val order = board.indices.shuffled(rng)
        val limited = ClueRemovalCheck(topology, board, engine.layout, 1) {}
        val error = assertThrows(DlxSearchBudgetExceeded::class.java) {
            for (cell in order) limited.remove(cell)
        }
        assertEquals(1L, error.nodes)
        val cancelled = ClueRemovalCheck(topology, board, engine.layout, 2_000_000L) { throw CancellationException() }
        assertThrows(CancellationException::class.java) {
            for (cell in order) cancelled.remove(cell)
        }
    }

    @Test
    fun cancellationDuringRemovalStopsThePass() {
        var removing = false
        var checkpoints = 0
        val removal = ShuffledClueRemoval(geometry, 36, RemovalOrder.CHOICE_TWO, Random(42), 2_000_000L) {
            if (removing && ++checkpoints == 5) throw CancellationException()
        }
        removing = true
        assertThrows(CancellationException::class.java) { removal.next(skipSingles = true) }
    }

    @Test
    fun skipSinglesOnlyDiscardsSinglesOutsideTheRequestedDifficulty() {
        val rater = ClassicDifficultyAdapter(captureSteps = true)
        val cases = listOf(
            GameType.Default6x6 to GameDifficulty.Challenge,
            GameType.Default9x9 to GameDifficulty.Moderate,
            GameType.Default9x9 to GameDifficulty.Hard,
            GameType.Default9x9 to GameDifficulty.Challenge
        )
        for ((type, difficulty) in cases) {
            val profile = ClassicGenerationProfiles.forType(type)
            val plan = profile.plan(difficulty, killerBase = false)
            var skipped = 0
            var matched = 0
            repeat(60) { seed ->
                fun search() = DlxGenerator.Search(type, plan, profile.topK, Random(seed), 2_000_000L) {}
                val reference = search()
                val filtered = search()
                // Follow both streams across two full solutions, including skipped passes.
                repeat(12) { pass ->
                    val label = "$type $difficulty seed=$seed pass=$pass"
                    val candidate = checkNotNull(reference.next(skipSingles = false)) { label }
                    val result = filtered.next(skipSingles = true)
                    val assessment = rater.evaluateKnownUnique(type, candidate.puzzle)
                    if (result == null) {
                        skipped++
                        val rating = assessment.rating
                        assertTrue(label, rating is LogicalRating.Rated && rating.report.tier == LogicTier.SINGLES)
                        assertNotEquals(label, difficulty, assessment.difficulty)
                    } else {
                        assertArrayEquals(label, candidate.puzzle, result.puzzle)
                        assertArrayEquals(label, candidate.solution, result.solution)
                        if (assessment.difficulty == difficulty) matched++
                    }
                }
            }
            assertTrue("$type $difficulty never skipped a puzzle", skipped > 0)
            assertTrue("$type $difficulty never retained a match", matched > 0)
        }
    }

    @Test
    fun eachPassStartsFromTheFullSolutionAndConsumesItsSlotEvenForSingles() {
        val removal = ShuffledClueRemoval(geometry, 1, RemovalOrder.CHOICE_TWO, Random(42), 2_000_000L) {}
        val first = checkNotNull(removal.next(skipSingles = false))
        repeat(4) {
            val next = checkNotNull(removal.next(skipSingles = false))
            assertEquals(1, next.emptyCells)
            assertArrayEquals(first.solution, next.solution)
        }
        assertTrue(removal.hasNext)
        assertNull(removal.next(skipSingles = true))
        assertFalse(removal.hasNext)
        assertThrows(IllegalStateException::class.java) { removal.next(skipSingles = false) }
    }
}
