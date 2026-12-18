package com.kaajjo.libresudoku.generation

import com.kaajjo.libresudoku.core.generator.dlx.ClassicPuzzleGenerator
import com.kaajjo.libresudoku.core.generator.dlx.ClueRemovalCheck
import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.generation.validation.IndependentOracle
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class DlxRemovalRegressionTest {
    @Test
    fun rejectedRequestsClearOldAnswersWithoutDisruptingAnActiveSearch() {
        val engine = DlxEngine(4, 2, 2, Random(1))
        val board = IntArray(16)

        fun checkRejected(call: () -> Unit) {
            check(engine.solve(board, 1) == 1)
            assertThrows(IllegalArgumentException::class.java) { call() }
            check(engine.solutionCount == 0 && engine.searchNodes == 0L)
            check(engine.solvedBoard.all { it == 0 })
        }
        checkRejected { engine.solve(IntArray(15)) }
        checkRejected { engine.solve(board, 0) }
        checkRejected { engine.solve(board, maxSearchNodes = 0) }
        checkRejected { engine.hasAlternativeAfterRemoval(board, -1, 1) }
        checkRejected { engine.hasAlternativeAfterRemoval(board, 0, 5) }
        checkRejected { engine.hasAlternativeAfterRemoval(IntArray(15), 0, 1) }

        check(engine.solve(board, 1) == 1)
        val referenceNodes = engine.searchNodes
        var attempted = false
        check(
            engine.solve(board, 1, checkpoint = {
                if (engine.solutionCount == 1) {
                    val answer = engine.solvedBoard
                    assertThrows(IllegalStateException::class.java) { engine.solve(board) }
                    check(engine.solvedBoard.contentEquals(answer))
                    attempted = true
                }
            }) == 1
        )
        check(attempted && engine.searchNodes == referenceNodes)
    }

    @Test
    fun forcedRemovalDoesNotDoubleCountSearchNodes() {
        val geometry = SudokuGeometry(9, 3, 3)
        val full = ClassicPuzzleGenerator.generate(geometry, 0, Random(7))
        val one = ClassicPuzzleGenerator.generate(geometry, 1, Random(7))
        check(one.emptyCells == 1 && one.uniquenessChecks == 1)
        check(one.searchNodes == full.searchNodes)
        check(one.solution.contentEquals(full.solution))
    }

    @Test
    fun everySingleRemovalFromEveryUniqueClueSubsetOfOneFourByFourSolution() {
        val geometry = SudokuGeometry(4, 2, 2)
        val all = IndependentOracle(geometry).solve(limit = 289)
        check(all.size == 288)
        val solution = all.first()
        val layout = DlxEngine(4, 2, 2, Random(2)).layout
        val proof = ClueRemovalCheck(Topology.of(geometry), solution, layout, 2_000_000L) {}
        // Count all solutions agreeing on at least the givens in each mask
        val counts = IntArray(1 shl 16)
        for (grid in all) {
            var match = 0
            for (i in solution.indices) {
                if (grid[i] == solution[i]) match = match or (1 shl i)
            }
            counts[match]++
        }
        for (i in solution.indices) {
            val bit = 1 shl i
            for (mask in counts.indices) {
                if (mask and bit == 0) counts[mask] += counts[mask or bit]
            }
        }
        check(counts[0] == 288 && counts.last() == 1)

        var checked = 0
        var proven = 0
        var ambiguous = 0
        for (mask in counts.indices) {
            if (counts[mask] != 1) continue
            proof.reset()
            for (i in solution.indices) {
                if (mask and (1 shl i) == 0) check(proof.remove(i))
            }
            for (cell in solution.indices) {
                if (mask and (1 shl cell) == 0) continue
                val unique = counts[mask xor (1 shl cell)] == 1
                if (proof.isForced(cell)) {
                    check(unique) { "Incorrect shortcut for mask=$mask cell=$cell" }
                    proven++
                }
                checked++
                if (!unique) ambiguous++
            }
        }
        check(proven > 0 && ambiguous > 0)
        println("4x4 single removals=$checked, forced=$proven, ambiguous=$ambiguous")
    }
}
