package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.dlx.ClueRemovalCheck
import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.dlx.DlxSearchBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.random.Random

class ClueRemovalCheckTest {
    @Test
    fun fullCountsAgreeAfterEveryRemovalAndPassReset() {
        for (geometry in listOf(
            SudokuGeometry(6, 2, 3),
            SudokuGeometry(6, 3, 2),
            SudokuGeometry(9, 3, 3),
            SudokuGeometry(12, 3, 4),
            SudokuGeometry(12, 4, 3)
        )) {
            val topology = Topology.of(geometry)
            var exchanges = 0
            var searches = 0
            repeat(4) { seed ->
                val rng = Random(773000 + seed)
                val engine = DlxEngine(geometry.size, geometry.boxHeight, geometry.boxWidth, rng)
                assertEquals(1, engine.solve(IntArray(topology.cells), 1))
                val solution = engine.solvedBoard
                val check = ClueRemovalCheck(topology, solution, engine.layout, 2_000_000L) {}
                repeat(2) { pass ->
                    check.reset()
                    val board = solution.copyOf()
                    for (cell in board.indices.shuffled(rng)) {
                        board[cell] = 0
                        val count = engine.solve(board, 2, saveFirstSolution = false)
                        val accepted = check.remove(cell)
                        assertEquals("$geometry/$seed/$pass/$cell", if (accepted) 1 else 2, count)
                        if (check.nodes > 0) searches++
                        if (!accepted) {
                            if (check.nodes == 0L) exchanges++
                            board[cell] = solution[cell]
                        }
                    }
                    val result = IndependentOracle(geometry).solve(board, limit = 2)
                    assertArrayEquals(solution, result.single())
                }
            }
            assertTrue("$geometry never rejected an exchange", exchanges > 0)
            assertTrue("$geometry never needed an exact search", searches > 0)
        }
    }

    @Test
    fun cancellationInsideCoverSearchLeavesTheClueAvailableForRetry() {
        val rng = Random(773000)
        val topology = Topology.of(SudokuGeometry(12, 3, 4))
        val engine = DlxEngine(12, 3, 4, rng)
        assertEquals(1, engine.solve(IntArray(topology.cells), 1))
        val solution = engine.solvedBoard
        val order = solution.indices.shuffled(rng)
        var calls = 0
        val reference = ClueRemovalCheck(topology, solution, engine.layout, 2_000_000L) { calls++ }
        var cancelAt = -1
        val interrupted = ClueRemovalCheck(topology, solution, engine.layout, 2_000_000L) {
            if (--cancelAt == 0) throw CancellationException()
        }
        var cancelled = false
        for (cell in order) {
            calls = 0
            val accepted = reference.remove(cell)
            if (!cancelled && reference.nodes > 128) {
                cancelAt = calls
                assertThrows(CancellationException::class.java) { interrupted.remove(cell) }
                cancelled = true
            }
            assertEquals(accepted, interrupted.remove(cell))
            assertEquals(reference.nodes, interrupted.nodes)
            assertEquals(reference.singlesOnly, interrupted.singlesOnly)
        }
        assertTrue(cancelled)

        val limited = ClueRemovalCheck(topology, solution, engine.layout, 128L) {}
        val error = assertThrows(DlxSearchBudgetExceeded::class.java) {
            for (cell in order) limited.remove(cell)
        }
        assertEquals(128L, error.nodes)
    }
}
