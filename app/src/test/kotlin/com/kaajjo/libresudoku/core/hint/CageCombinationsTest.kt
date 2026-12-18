package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationControl
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.utils.SudokuParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.random.Random

class CageCombinationsTest {
    private val type = GameType.Killer9x9
    private val puzzle = SudokuParser().parseBoard(
        "984001000100584709007900418049010070016427890070690104708000941600149087491000030", type
    )
    private val solution = SudokuParser().parseBoard(
        "984761352132584769567932418249815673316427895875693124728356941653149287491278536", type
    )
    private val cage = Cage(sum = 17, cells = listOf(Cell(0, 2), Cell(0, 3, 6), Cell(0, 4, 7)))
    private val filtered = SmartHint.Unavailable.FILTERED

    @Test
    fun threeEmptyCellsWithSumSixForceOneEvenWithoutASelection() {
        val variant = GameType.Killer6x6
        val grid = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val solved = SudokuParser().parseBoard("123456456123234561561234345612612345", variant)
        grid[2][0].value = 2
        grid[4][0].value = 3
        val cages = listOf(Cage(sum = 6, cells = grid.first().take(3)))
        val engine = SmartHintEngine()
        val hint = engine.find(variant, grid, solved, cages = cages)
        val inspected = checkNotNull(inspectCage(variant, grid, solved, cages, grid[0][0], hint))
        assertEquals(mapOf(1 to listOf(2, 3)), inspected.examples)
        assertEquals(Candidate(0, 1), (hint as SmartHint.Deduction).placement)
        assertEquals(listOf(listOf(1, 2, 3)), (hint.step as CageStep).combinations)
        assertEquals(filtered, engine.find(variant, grid, solved, cages = cages, settings = HintSettings(level = HintLevel.SINGLES)))
        assertEquals(SmartHint.Unavailable.STALLED, engine.find(GameType.Default6x6, grid, solved, cages = cages))
        val selected = engine.find(variant, grid, solved, selected = grid[0][0], cages = cages,
            settings = HintSettings(level = HintLevel.BASIC)) as SmartHint.Deduction
        assertEquals(hint.placement, selected.placement)
        assertEquals(0, grid[0][0].value)
    }

    @Test
    fun cageEliminationsRespectPartialNotesAndCanBeReplayed() {
        val variant = GameType.Killer6x6
        val grid = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val solved = SudokuParser().parseBoard("123456456123234561561234345612612345", variant)
        val cages = listOf(Cage(sum = 6, cells = grid.first().take(3)))
        val engine = SmartHintEngine()
        val mark = Note(0, 1, 2)
        val other = Note(2, 2, 4)
        val notes = listOf(mark, other, Note(0, 0, 6))
        val hint = engine.find(variant, grid, solved, notes, cages = cages) as SmartHint.Deduction
        val expected = (0..2).flatMap { c -> (4..6).map { v -> Candidate(c, v) } }
        assertEquals(expected, hint.removals)
        assertNull(hint.placement)
        val after = hint.updateNotes(notes)
        assertEquals(listOf(mark), after.filter { it.col == 1 })
        assertTrue(other in after)
        assertEquals(listOf(1, 2, 3), after.filter { it.row == 0 && it.col == 0 }.map { it.value })
        val next = engine.find(variant, grid, solved, after, cages = cages) as SmartHint.Deduction
        assertTrue(next.priorSteps.first() is CageStep)
        assertEquals(hint.candidates, next.earlier(0).candidates)
        assertEquals(expected, next.earlier(0).removals)
        assertTrue(next.removals.none { it in expected })
        assertEquals(SmartHint.Unavailable.LIMIT, SmartHintEngine(EvaluationLimits(maxOperations = 60))
            .find(variant, grid, solved, cages = cages))
    }

    @Test
    fun cageCheckRespectsTheOtherCellAndIgnoresTheStoredCageValues() {
        fun check(c: Cage, target: Int) = inspectCage(type, puzzle, solution, listOf(c), puzzle[0][target], filtered)
        val result = checkNotNull(check(cage, 4))
        assertEquals(13, result.remaining)
        assertEquals(mapOf(6 to listOf(7)), result.examples)
        assertEquals(mapOf(7 to listOf(6)), check(cage, 3)?.examples)
        assertNull(check(cage, 2))
        assertNull(check(cage.copy(sum = 18), 4))
        assertNull(check(cage.copy(cells = cage.cells + Cell(-1, 0)), 4))
        assertNull(check(cage.copy(cells = cage.cells + Cell(0, 4)), 4))
        assertNull(inspectCage(type, puzzle, solution, listOf(cage, cage), puzzle[0][4], filtered))
        assertNull(inspectCage(type, puzzle, solution, listOf(cage), puzzle[0][4], SmartHint.Unavailable.CHECK_ENTRIES))
        assertNull(inspectCage(GameType.Default9x9, puzzle, solution, listOf(cage), puzzle[0][4], filtered))
        assertThrows(CancellationException::class.java) {
            inspectCage(type, puzzle, solution, listOf(cage), puzzle[0][4], filtered) { throw CancellationException() }
        }
        puzzle[0][3].value = 7
        assertEquals(mapOf(6 to emptyList<Int>()), check(cage, 4)?.examples)
    }

    @Test
    fun everyCombinationMatchesAnIndependentAssignmentOfTheOtherCells() {
        val random = Random(458)
        for (variant in listOf(GameType.Killer6x6, type, GameType.Killer12x12)) {
            val n = variant.size
            val h = variant.sectionHeight
            val w = variant.sectionWidth
            val solved = List(n) { r -> List(n) { c -> Cell(r, c, (r * w + r / h + c) % n + 1) } }
            repeat(40) {
                val cells = solved.flatten().shuffled(random).distinctBy { it.value }.take(random.nextInt(2, 6))
                val group = Cage(sum = cells.sumOf { it.value }, cells = cells.map { it.copy(value = 0) })
                val target = cells.first()
                val grid = solved.map { row -> row.map {
                    if (it == target || random.nextInt(100) < 70) it.copy(value = 0) else it.copy()
                } }
                val filled = grid.flatten().filter { it.value != 0 }
                val fixed = cells.filter { it in filled }.map { it.value }
                val remaining = group.sum - fixed.sum()
                val options = cells.filterNot { it in filled }.map { cell ->
                    val blocked = filled.filter {
                        it.row == cell.row || it.col == cell.col ||
                            (it.row / h == cell.row / h && it.col / w == cell.col / w)
                    }
                    (1..n).toList() - blocked.map { it.value }.toSet() - fixed.toSet()
                }
                val viable = List(options.size) { mutableMapOf<Int, MutableSet<List<Int>>>() }
                fun enumerate(chosen: List<Int>) {
                    if (chosen.size == options.size) {
                        if (chosen.sum() == remaining) {
                            for ((i, digit) in chosen.withIndex()) {
                                viable[i].getOrPut(digit) { mutableSetOf() } += (chosen - digit).sorted()
                            }
                        }
                        return
                    }
                    for (v in options[chosen.size]) if (v !in chosen) enumerate(chosen + v)
                }
                enumerate(emptyList())
                val result = checkNotNull(inspectCage(variant, grid, solved, listOf(group), target, filtered))
                assertEquals(viable.first().keys, result.examples.keys)
                for ((v, example) in result.examples) assertTrue(example in viable.first().getValue(v))
                val region = CageRegion(cells.map { it.row * n + it.col }, group.sum)
                val masks = cells.filterNot { it in filled }.map { it.row * n + it.col }.zip(options).toMap()
                val analysis = region.analyze(
                    n, EvaluationControl(EvaluationLimits()) {},
                    { grid[it / n][it % n].value },
                    { masks.getValue(it).fold(0) { m, v -> m or bit(v) } }
                )
                assertEquals(viable.size, analysis.examples.size)
                for ((i, examples) in analysis.examples.values.withIndex()) {
                    assertEquals(viable[i].keys, examples.keys)
                    for ((v, mask) in examples) assertTrue((values(mask) - v) in viable[i].getValue(v))
                }
            }
        }
    }

    @Test
    fun aWholeEmptyTwelveCellCageKeepsAllTwelveOptions() {
        val variant = GameType.Killer12x12
        val solved = List(12) { r -> List(12) { c -> Cell(r, c, (r * 4 + r / 3 + c) % 12 + 1) } }
        val grid = solved.map { row -> row.map { it.copy(value = 0) } }
        val group = Cage(sum = 78, cells = grid.first())
        val result = checkNotNull(inspectCage(variant, grid, solved, listOf(group), grid[0][4], filtered))
        assertEquals((1..12).toSet(), result.examples.keys)
        for ((digit, others) in result.examples) assertEquals((1..12).toList() - digit, others)
    }
}
