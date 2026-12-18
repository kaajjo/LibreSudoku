package com.kaajjo.libresudoku.generation

import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.dlx.DlxSearchBudgetExceeded
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random

class DlxSearchOrderTest {
    @Test
    fun seededSearchKeepsTheOriginalFirstSolutionAndNodeBudget() {
        // Recorded from the linked-list implementation. This seed requires backtracking
        val expected = "475281639368794125129365784614837952897652341532419867981546273243978516756123498"
        val board = IntArray(81)
        val rng = Random(0)
        val engine = DlxEngine(9, 3, 3, rng)
        val failure = assertThrows(DlxSearchBudgetExceeded::class.java) {
            engine.solve(board, 1, maxSearchNodes = 98)
        }
        assertEquals(98L, failure.nodes)
        assertEquals(1, engine.solve(board, 1, maxSearchNodes = 99))
        assertEquals(99L, engine.searchNodes)
        assertEquals(expected, engine.solvedBoard.joinToString(""))
        assertEquals(-802200569, rng.nextInt())
    }

    @Test
    fun deterministicSolversMatchSeedZeroAndKeepSearchStatePrivate() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val cases = listOf(2 to 3, 3 to 2, 3 to 3, 3 to 4, 4 to 3)
            val tasks = List(40) { i ->
                Callable {
                    val (h, w) = cases[i % cases.size]
                    val size = h * w
                    val board = IntArray(size * size)
                    val expected = DlxEngine(size, h, w, Random(0))
                    val actual = DlxEngine.forSolving(size, h, w)
                    for (pass in 0..2) {
                        assertEquals(expected.solve(board), actual.solve(board))
                        assertArrayEquals(expected.solvedBoard, actual.solvedBoard)
                        assertEquals(expected.searchNodes, actual.searchNodes)
                        val solution = expected.solvedBoard
                        for (cell in board.indices) {
                            if ((cell + i + pass) % 4 == 0) board[cell] = solution[cell]
                        }
                    }
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }
}
