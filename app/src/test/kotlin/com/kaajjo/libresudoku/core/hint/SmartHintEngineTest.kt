package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.hint.SmartHint.Unavailable
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.generation.validation.corpusCases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException

class SmartHintEngineTest {
    private val type = GameType.Default9x9
    private val engine = SmartHintEngine()
    private val board = SudokuParser().parseBoard(PUZZLE, type)
    private val solution = SudokuParser().parseBoard(SOLUTION, type)

    @Test
    fun partialNotesDoNotInventSinglesOrChangeTheProof() {
        val hint = engine.find(type, board, solution) as SmartHint.Deduction
        assertNull(hint.placement)
        val note = hint.removals.first().let { Note(it.cell / 9, it.cell % 9, it.value) }
        val partial = engine.find(type, board, solution, listOf(note)) as SmartHint.Deduction
        assertEquals(hint.step.signature(), partial.step.signature())
        assertFalse(note in partial.updateNotes(listOf(note)))
        assertEquals(PUZZLE, SudokuParser().boardToString(board))
    }

    @Test
    fun eliminationChangesOnlyTargetsAndTheNextRequestProgresses() {
        val hint = engine.find(type, board, solution) as SmartHint.Deduction
        val unrelated = Note(0, 0, 1)
        val notes = hint.updateNotes(listOf(unrelated))
        assertTrue(unrelated in notes)
        for ((cell, digit) in hint.removals) {
            assertFalse(Note(cell / 9, cell % 9, digit) in notes)
            assertTrue(Note(cell / 9, cell % 9, SOLUTION[cell].digitToInt()) in notes)
        }
        val next = engine.find(type, board, solution, notes) as SmartHint.Deduction
        assertNotEquals(hint.step.signature(), next.step.signature())
        assertTrue(next.priorEliminations.containsAll(hint.removals))
        assertEquals(hint.step.signature(), (engine.find(type, board, solution) as SmartHint.Deduction).step.signature())
    }

    @Test
    fun selectedSingleTakesPriorityAndSettingsAreRespected() {
        val grid = solution.map { row -> row.map { it.copy() } }
        grid[0][0].value = 0
        grid[8][7].value = 0
        val selected = grid[8][7]
        val focused = engine.find(type, grid, solution, selected = selected) as SmartHint.Deduction
        assertEquals(Candidate(79, solution[8][7].value), focused.placement)
        assertEquals(Technique.FULL_HOUSE, focused.step.technique)
        assertEquals(listOf(8), focused.step.units)
        val settings = HintSettings(fullHouse = false, nakedSingle = false)
        val hidden = engine.find(type, grid, solution, settings = settings) as SmartHint.Deduction
        assertEquals(Technique.HIDDEN_SINGLE_SECTION, hidden.step.technique)
        assertEquals(Unavailable.FILTERED, engine.find(type, board, solution,
            settings = settings.copy(level = HintLevel.SINGLES)))
    }

    @Test
    fun wrongEntryIsNeverUsedAsEvidenceOrClearedIfLocked() {
        board[0][1].value = 7
        val correction = engine.find(type, board, solution) as SmartHint.Correction
        assertEquals(Candidate(1, 7), correction.wrong)
        assertTrue(0 in correction.conflicts)
        assertEquals(Unavailable.CHECK_ENTRIES, engine.find(type, board, solution,
            settings = HintSettings(checkWrongValue = false)))
        board[0][1].locked = true
        assertEquals(Unavailable.INVALID, engine.find(type, board, solution))
    }

    @Test
    fun noLocalProofIsClaimedForAnIsolatedMismatchOrSeveralMistakes() {
        val blank = SudokuParser().parseBoard("0".repeat(81), type)
        blank[0][0].value = 4
        val wrong = engine.find(type, blank, solution) as SmartHint.Correction
        assertNull(wrong.blockage)
        assertTrue(wrong.conflicts.isEmpty())
        blank[2][4].value = 8
        val selected = engine.find(type, blank, solution, selected = blank[2][4]) as SmartHint.Correction
        assertEquals(Candidate(22, 8), selected.wrong)
        assertNull(selected.blockage)
        blank[0][0].value = 10
        assertEquals(Unavailable.INVALID, engine.find(type, blank, solution))
    }

    @Test
    fun killerUsesVisibleSumAndGridInsteadOfEmbeddedCageValues() {
        val cage = Cage(sum = 10, cells = listOf(Cell(0, 0, 2), Cell(0, 1, 8)))
        val hint = engine.find(GameType.Killer9x9, board, solution, cages = listOf(cage))
        assertEquals(SmartHint.CageRemainder(listOf(0, 1), 10, Candidate(1, 3)), hint)
    }

    @Test
    fun killerPairRequiresOneOrderAndCanTargetEitherCell() {
        val puzzle = SudokuParser().parseBoard("984001000100584709007900418049010070016427890070690104708000941600149087491000030", type)
        val solved = SudokuParser().parseBoard("984761352132584769567932418249815673316427895875693124728356941653149287491278536", type)
        val cages = listOf(Cage(sum = 17, cells = listOf(Cell(0, 2), Cell(0, 3, 6), Cell(0, 4, 7))))
        val hint = engine.find(GameType.Killer9x9, puzzle, solved, cages = cages) as SmartHint.CageRemainder
        assertEquals(Candidate(3, 7), hint.placement)
        assertEquals(listOf(2, 3, 7), hint.pairCandidates.filter { it.cell == 3 }.map { it.value })
        assertEquals(listOf(3, 6, 7), hint.pairCandidates.filter { it.cell == 4 }.map { it.value })
        val focused = engine.find(
            GameType.Killer9x9, puzzle, solved, selected = puzzle[0][4], cages = cages
        ) as SmartHint.CageRemainder
        assertEquals(Candidate(4, 6), focused.placement)
        assertEquals(Unavailable.FILTERED, engine.find(
            GameType.Killer9x9, puzzle, solved, cages = cages, settings = HintSettings(level = HintLevel.SINGLES)
        ))
        assertTrue(engine.find(type, puzzle, solved, cages = cages) is SmartHint.Deduction)
    }

    @Test
    fun cageCandidatesCannotBeGuessedFromTheAnswerOrMissingNotes() {
        val blank = SudokuParser().parseBoard("0".repeat(81), type)
        val pair = Cage(sum = 10, cells = listOf(Cell(0, 0, 7), Cell(0, 1, 3)))
        val notes = listOf(Note(0, 0, 7), Note(0, 1, 3))
        val settings = HintSettings(level = HintLevel.BASIC)
        assertEquals(Unavailable.FILTERED, engine.find(
            GameType.Killer9x9, blank, solution, notes, settings, cages = listOf(pair)
        ))
        assertTrue(engine.find(
            GameType.Killer9x9, board, solution, cages = listOf(pair.copy(sum = 11))
        ) is SmartHint.Deduction)
    }

    @Test
    fun exhaustedSearchAndCancellationAreDistinct() {
        val bounded = SmartHintEngine(EvaluationLimits(maxOperations = 1))
        assertEquals(Unavailable.LIMIT, bounded.find(type, board, solution))
        var checks = 0
        assertThrows(CancellationException::class.java) {
            engine.find(type, board, solution) { if (++checks > 2) throw CancellationException() }
        }
        assertEquals(Unavailable.COMPLETE, engine.find(type, solution, solution))
        assertEquals(Unavailable.STALLED, engine.find(type, SudokuParser().parseBoard("0".repeat(81), type), solution))
    }

    @Test
    fun playThroughCorpusWithFreshRequestsAndNoInitialPencilMarks() {
        var completed = 0
        var stalled = 0
        var placements = 0
        var eliminations = 0
        for (case in corpusCases()) {
            val (n, h, w) = case.geometry
            val variant = when (n) {
                6 -> GameType.Default6x6
                9 -> GameType.Default9x9
                else -> GameType.Default12x12
            }
            val solver = DlxEngine.forSolving(n, h, w)
            check(solver.solve(case.puzzle, 1) == 1)
            fun grid(input: IntArray) = List(n) { r -> List(n) { c -> Cell(r, c, input[r * n + c]) } }
            val puzzle = grid(case.puzzle)
            val solved = grid(solver.solvedBoard)
            var notes = emptyList<Note>()
            var moves = 0
            while (true) {
                val hint = engine.find(variant, puzzle, solved, notes)
                if (hint == Unavailable.COMPLETE) {
                    assertEquals(solved, puzzle)
                    completed++
                    break
                }
                if (hint == Unavailable.STALLED && case.expectedTier == "BEYOND") {
                    stalled++
                    break
                }
                check(hint is SmartHint.Deduction && ++moves < n * n * n) {
                    "Unexpected hint $hint for $n/${case.seed} after $moves steps"
                }
                val move = hint.placement
                if (move == null) {
                    val updated = hint.updateNotes(notes)
                    assertNotEquals(notes, updated)
                    for ((cell, digit) in hint.removals) {
                        assertNotEquals(solver.solvedBoard[cell], digit)
                        assertFalse(Note(cell / n, cell % n, digit) in updated)
                        eliminations++
                    }
                    notes = updated
                } else {
                    val target = puzzle[move.cell / n][move.cell % n]
                    assertEquals(0, target.value)
                    assertEquals(solver.solvedBoard[move.cell], move.value)
                    placements++
                    target.value = move.value
                    notes = notes.filterNot { it.row == target.row && it.col == target.col }
                }
            }
        }
        println("Smart hints solved $completed boards and stalled on $stalled after $placements placements and $eliminations eliminations")
    }

    private companion object {
        const val PUZZLE = "700500090900300008100709050800023000600078300371050800060000100200095400008030000"
        const val SOLUTION = "732584691956312748184769253845123967629478315371956824563247189217895436498631572"
    }
}
