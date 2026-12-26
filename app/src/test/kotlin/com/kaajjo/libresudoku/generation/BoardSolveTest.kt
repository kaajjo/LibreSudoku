package com.kaajjo.libresudoku.generation

import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.solver.SolveResult
import com.kaajjo.libresudoku.core.solver.SudokuSolver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardSolveTest {
    @Test
    fun returnsIndependentAnswersForUniqueAmbiguousAndImpossibleBoards() = runBlocking {
        val type = GameType.Default6x6
        val unique = parseBoardString(PUZZLE_6X6, type)
        val expected = parseBoardString(SOLUTION_6X6, type)
        val first = SudokuSolver.solve(unique, type) as SolveResult.Success
        assertArrayEquals(expected, first.solution)
        assertEquals(1, first.solutionCount)

        val ambiguous = parseBoardString(NON_UNIQUE_6X6, type)
        val answer = SudokuSolver.solve(ambiguous, type) as SolveResult.Success
        assertValidSolvedBoard(answer.solution, type)
        assertSolutionKeepsGivens(ambiguous, answer.solution)
        assertEquals(2, answer.solutionCount)

        for (invalid in listOf(
            IntArray(35),
            IntArray(37),
            IntArray(36) { 1 },
            IntArray(36) { 7 },
            IntArray(36) { -1 },
            parseBoardString(UNSOLVABLE_6X6, type)
        )) {
            assertEquals(SolveResult.Impossible, SudokuSolver.solve(invalid, type))
        }
        assertArrayEquals(expected, first.solution)
        assertArrayEquals(parseBoardString(PUZZLE_6X6, type), unique)
        val completed = SudokuSolver.solve(expected, type) as SolveResult.Success
        assertEquals(1, completed.solutionCount)
        assertArrayEquals(expected, completed.solution)
    }

    @Test
    fun savedBoardsWithoutSolutionsUseTheCorrectGeometry() = runBlocking {
        for (type in GameType.entries.filter { it != GameType.Unspecified }) {
            val n = type.size
            val full = IntArray(n * n) {
                val row = it / n
                (row * type.sectionWidth + row / type.sectionHeight + it % n) % n + 1
            }
            val puzzle = full.copyOf()
            for (i in 0 until n) puzzle[i * n + i] = 0
            val result = SudokuSolver.solve(puzzle, type) as SolveResult.Success
            assertArrayEquals(full, result.solution)
            assertEquals(1, result.solutionCount)
        }
    }

    @Test
    fun findingOneCompletionBeforeExhaustionDoesNotProveUniqueness() {
        val type = GameType.Default6x6
        val givens = parseBoardString(NON_UNIQUE_6X6, type)
        val engine = DlxEngine.forSolving(6, 2, 3)
        assertEquals(1, engine.solve(givens, maxSolutions = 1))
        val result = SudokuSolver.solveBlocking(givens, type, maxSearchNodes = engine.searchNodes) {}
        assertEquals(SolveResult.BudgetExceeded, result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unspecifiedTypeIsRejected() {
        SudokuSolver.solveBlocking(IntArray(1), GameType.Unspecified) {}
    }
}
