package com.kaajjo.libresudoku.generation

import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.qqwing.QQWingController
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSolveTest {
    @Test
    fun editorCountsSolutionsAndNeverReturnsAStaleAnswer() {
        val solver = QQWingController()
        val type = GameType.Default6x6
        val unique = parseBoardString(PUZZLE_6X6, type)
        val expected = parseBoardString(SOLUTION_6X6, type)
        val first = solver.solve(unique, type)
        assertArrayEquals(expected, first)
        assertEquals(1, solver.solutionCount)

        val ambiguous = parseBoardString(NON_UNIQUE_6X6, type)
        val answer = solver.solve(ambiguous, type)
        assertValidSolvedBoard(answer, type)
        assertSolutionKeepsGivens(ambiguous, answer)
        assertEquals(2, solver.solutionCount)
        assertFalse(solver.isImpossible)

        for (invalid in listOf(
            null,
            IntArray(35),
            IntArray(36) { 1 },
            IntArray(36) { 7 },
            parseBoardString(UNSOLVABLE_6X6, type)
        )) {
            assertArrayEquals(IntArray(36), solver.solve(invalid, type))
            assertEquals(0, solver.solutionCount)
            assertTrue(solver.isImpossible)
        }
        assertArrayEquals(expected, first)
        assertArrayEquals(expected, solver.solve(unique, type))
        assertFalse(solver.isImpossible)
        assertArrayEquals(parseBoardString(PUZZLE_6X6, type), unique)
    }

    @Test
    fun savedBoardsWithoutSolutionsUseTheCorrectGeometry() {
        val solver = QQWingController()
        for (type in GameType.entries.filter { it != GameType.Unspecified }) {
            val n = type.size
            val full = IntArray(n * n) {
                val row = it / n
                (row * type.sectionWidth + row / type.sectionHeight + it % n) % n + 1
            }
            val puzzle = full.copyOf()
            for (i in 0 until n) puzzle[i * n + i] = 0
            assertArrayEquals(full, solver.solve(puzzle, type))
            assertEquals(1, solver.solutionCount)
        }
    }
}
