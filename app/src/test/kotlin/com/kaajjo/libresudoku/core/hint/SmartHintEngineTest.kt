package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.rating.Blockage
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationControl
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.ForcingChains
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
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
        assertEquals((hint.step as LogicalStep).signature(), (partial.step as LogicalStep).signature())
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
        val first = hint.step as LogicalStep
        assertNotEquals(first.signature(), (next.step as LogicalStep).signature())
        assertTrue(next.priorEliminations.containsAll(hint.removals))
        val replay = engine.find(type, board, solution) as SmartHint.Deduction
        assertEquals(first.signature(), (replay.step as LogicalStep).signature())
    }

    @Test
    fun selectedSingleTakesPriorityAndSettingsAreRespected() {
        val grid = solution.map { row -> row.map { it.copy() } }
        grid[0][0].value = 0
        grid[8][7].value = 0
        val selected = grid[8][7]
        val focused = engine.find(type, grid, solution, selected = selected) as SmartHint.Deduction
        assertEquals(Candidate(79, solution[8][7].value), focused.placement)
        val step = focused.step as LogicalStep
        assertEquals(Technique.FULL_HOUSE, step.technique)
        assertEquals(listOf(8), step.units)
        val settings = HintSettings(fullHouse = false, nakedSingle = false)
        val hidden = engine.find(type, grid, solution, settings = settings) as SmartHint.Deduction
        assertEquals(Technique.HIDDEN_SINGLE_SECTION, (hidden.step as LogicalStep).technique)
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
        val step = (hint as SmartHint.Deduction).step as CageStep
        assertEquals(listOf(0, 1), step.cells)
        assertEquals(10, step.total)
        assertEquals(Candidate(1, 3), hint.placement)
    }

    @Test
    fun killerPairRequiresOneOrderAndCanTargetEitherCell() {
        val puzzle = SudokuParser().parseBoard("984001000100584709007900418049010070016427890070690104708000941600149087491000030", type)
        val solved = SudokuParser().parseBoard("984761352132584769567932418249815673316427895875693124728356941653149287491278536", type)
        val cages = listOf(Cage(sum = 17, cells = listOf(Cell(0, 2), Cell(0, 3, 6), Cell(0, 4, 7))))
        val hint = engine.find(GameType.Killer9x9, puzzle, solved, cages = cages) as SmartHint.Deduction
        assertEquals(Candidate(3, 7), hint.placement)
        val step = hint.step as CageStep
        assertEquals(listOf(2, 3, 7), step.candidates.filter { it.cell == 3 }.map { it.value })
        assertEquals(listOf(3, 6, 7), step.candidates.filter { it.cell == 4 }.map { it.value })
        val focused = engine.find(
            GameType.Killer9x9, puzzle, solved, selected = puzzle[0][4], cages = cages
        ) as SmartHint.Deduction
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
    fun forcingChainsShareTheOperationBudgetAndLeaveCandidatesIntactOnCancellation() {
        val topology = Topology.of(SudokuGeometry(9, 3, 3))
        fun position(control: EvaluationControl) = LogicalState(topology, control).also {
            check(it.initialize(IntArray(81)))
            it.masks[0] = bit(1) or bit(2)
        }
        val bounded = position(EvaluationControl(EvaluationLimits(maxOperations = 1)) {})
        assertThrows(EvaluationBudgetExceeded::class.java) { ForcingChains.find(bounded) }
        assertEquals(bit(1) or bit(2), bounded.masks[0])
        val cancelled = position(EvaluationControl(EvaluationLimits()) { throw CancellationException() })
        assertThrows(CancellationException::class.java) { ForcingChains.find(cancelled) }
        assertEquals(bit(1) or bit(2), cancelled.masks[0])
        assertTrue(cancelled.board.all { it == 0 })
    }

    @Test
    fun playThroughCorpusWithFreshRequestsAndNoInitialPencilMarks() = playThroughCorpus(killer = false)

    @Test
    fun playThroughKillerCorpusWithFreshRequestsAndNoInitialPencilMarks() = playThroughCorpus(killer = true)

    private fun playThroughCorpus(killer: Boolean) {
        var completed = 0
        var contradictions = 0
        var cageSteps = 0
        var largeCages = 0
        var placements = 0
        var eliminations = 0
        for (case in corpusCases()) {
            val (n, h, w) = case.geometry
            val variant = GameType.entries.single { it.size == n && it.isKiller == killer }
            val solver = DlxEngine.forSolving(n, h, w)
            check(solver.solve(case.puzzle, 1) == 1)
            fun grid(input: IntArray) = List(n) { r -> List(n) { c -> Cell(r, c, input[r * n + c]) } }
            val puzzle = grid(case.puzzle)
            val solved = grid(solver.solvedBoard)
            // Vary the cage sizes and keep the same partition on every run
            val cages = if (killer) {
                solved.flatMapIndexed { index, row -> row.chunked(3 + (case.seed + index).mod(3)) }
                    .mapIndexed { id, cells -> Cage(id, cells.sumOf { it.value }, cells) }
            } else emptyList()
            var notes = emptyList<Note>()
            var moves = 0
            while (true) {
                val focus = if (killer) puzzle.firstNotNullOfOrNull { row -> row.find { it.value == 0 } } else null
                val hint = engine.find(variant, puzzle, solved, notes, selected = focus, cages = cages)
                if (hint == Unavailable.COMPLETE) {
                    assertEquals(solved, puzzle)
                    completed++
                    break
                }
                check(hint is SmartHint.Deduction && ++moves < n * n * n) {
                    "Unexpected hint $hint for $n/${case.seed} after $moves steps"
                }
                val proof = hint.step
                if (proof is CageStep) {
                    val empty = proof.cells.filter { puzzle[it / n][it % n].value == 0 }
                    for (cell in empty) assertTrue(Candidate(cell, solver.solvedBoard[cell]) in proof.viable)
                    assertTrue(empty.map { solver.solvedBoard[it] }.sorted() in proof.combinations)
                    cageSteps++
                    if (empty.size > 2) largeCages++
                }
                if (proof is ForcingChain) {
                    verifyContradiction(Topology.of(case.geometry), puzzle, hint, proof)
                    contradictions++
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
        if (killer) {
            assertTrue(largeCages > 0)
            println("Killer hints solved $completed boards with $cageSteps cage steps, $largeCages with at least three empty cells")
        } else {
            assertTrue(contradictions > 0)
            println("Smart hints solved $completed boards with $placements placements and $eliminations eliminations, including $contradictions forcing chains")
        }
    }

    // Replay the proof with plain sets, independently of the rater's indexes and single detectors
    private fun verifyContradiction(
        topology: Topology,
        board: List<List<Cell>>,
        hint: SmartHint.Deduction,
        proof: ForcingChain
    ) {
        val values = board.flatten().map { it.value }.toMutableList()
        val candidates = hint.candidates.map { it.toMutableSet() }
        fun place(p: Candidate) {
            assertEquals(0, values[p.cell])
            assertTrue(p.value in candidates[p.cell])
            values[p.cell] = p.value
            candidates[p.cell].clear()
            for (peer in topology.peers[p.cell]) candidates[peer].remove(p.value)
        }
        assertNull(hint.placement)
        assertEquals(listOf(proof.assumption), hint.removals)
        place(proof.assumption)
        for (step in proof.steps) {
            val forced = step.placements.single()
            val group = step.units.singleOrNull()
            if (group == null) {
                assertEquals(setOf(forced.value), candidates[forced.cell])
            } else {
                assertEquals(listOf(forced.cell), topology.units[group].filter { forced.value in candidates[it] })
            }
            place(forced)
        }
        when (val end = proof.blockage) {
            is Blockage.NoCandidates -> {
                assertEquals(0, values[end.cell])
                assertTrue(candidates[end.cell].isEmpty())
            }
            is Blockage.NoPosition -> assertTrue(topology.units[end.unit].none {
                values[it] == end.value || end.value in candidates[it]
            })
        }
    }

    private companion object {
        const val PUZZLE = "700500090900300008100709050800023000600078300371050800060000100200095400008030000"
        const val SOLUTION = "732584691956312748184769253845123967629478315371956824563247189217895436498631572"
    }
}
