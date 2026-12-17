package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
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
                val viable = mutableMapOf<Int, MutableSet<List<Int>>>()
                fun enumerate(chosen: List<Int>) {
                    if (chosen.size == options.size) {
                        if (chosen.sum() == remaining) {
                            viable.getOrPut(chosen.first()) { mutableSetOf() } += chosen.drop(1).sorted()
                        }
                        return
                    }
                    for (v in options[chosen.size]) if (v !in chosen) enumerate(chosen + v)
                }
                enumerate(emptyList())
                val result = checkNotNull(inspectCage(variant, grid, solved, listOf(group), target, filtered))
                assertEquals(viable.keys, result.examples.keys)
                for ((v, example) in result.examples) assertTrue(example in viable.getValue(v))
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
