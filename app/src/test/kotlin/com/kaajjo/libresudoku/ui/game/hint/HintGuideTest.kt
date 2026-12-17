package com.kaajjo.libresudoku.ui.game.hint

import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.generator.rating.BasicTechniques
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.generation.validation.findTechnique
import com.kaajjo.libresudoku.generation.validation.fixtures
import com.kaajjo.libresudoku.generation.validation.fresh
import com.kaajjo.libresudoku.generation.validation.restrictDigit
import com.kaajjo.libresudoku.generation.validation.set
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class HintGuideTest {
    private val grid = List(9) { row -> List(9) { col -> Cell(row, col) } }

    @Test
    fun renderAllTechniquesWithRealEvidenceInBothLanguages() {
        val guides = listOf("values", "values-ru-rRU").map { directory ->
            HintGuideBuilder(GameType.Default9x9, grid, strings(directory))
        }
        val covered = mutableSetOf<Technique>()
        fun checkStep(state: LogicalState, step: LogicalStep) {
            covered += step.technique
            val hint = SmartHint.Deduction(step, state.masks.map(::values), emptyList())
            for (builder in guides) {
                val guide = checkNotNull(builder.build(hint))
                assertTrue(guide.look.board.region.isNotEmpty() || guide.look.board.focus.isNotEmpty())
                assertEquals(null, guide.look.board.placement)
                assertTrue(guide.look.board.removals.isEmpty())
                assertTrue(guide.reason.text.isNotBlank())
                val evidence = guide.reason.board
                assertTrue(evidence.candidates.containsAll(evidence.primary + evidence.secondary))
                assertTrue(evidence.links.all { it.from in evidence.candidates && it.to in evidence.candidates })
                assertEquals(hint.placement, guide.move.board.placement)
                assertEquals(hint.removals.toSet(), guide.move.board.removals)
                assertTrue(guide.move.board.candidates.containsAll(hint.removals))
                if (step.links.size > 1 && step.colors.isEmpty()) {
                    assertEquals(step.links, guide.links.map { it.board.links.single() })
                }
            }
        }
        for ((_, technique, state) in fixtures()) {
            checkStep(state, checkNotNull(findTechnique(state, technique)))
        }
        for (u in listOf(0, 9, 18)) {
            val state = fresh()
            val pair = intArrayOf(0, state.topology.units[u].last())
            for (cell in pair) set(state, cell, 1, 2)
            checkStep(state, checkNotNull(BasicTechniques.subset(state, 2, false)))

            val hidden = fresh()
            for (digit in 1..2) restrictDigit(hidden, u, digit, pair)
            checkStep(hidden, checkNotNull(BasicTechniques.subset(hidden, 2, true)))

            val single = fresh()
            restrictDigit(single, u, 1, intArrayOf(0))
            checkStep(single, checkNotNull(BasicTechniques.singles(single, true)))
        }
        for ((u, keep) in listOf(0 to 1, 9 to 9, 18 to 1, 18 to 9)) {
            val state = fresh()
            restrictDigit(state, u, 1, intArrayOf(0, keep))
            checkStep(state, checkNotNull(BasicTechniques.locked(state)))
        }
        val naked = fresh()
        set(naked, 0, 2)
        checkStep(naked, checkNotNull(BasicTechniques.singles(naked, true)))
        val last = fresh()
        check(last.initialize(IntArray(81) { if (it in 1..8) it else 0 }))
        checkStep(last, checkNotNull(BasicTechniques.singles(last, true)))
        assertEquals(Technique.entries.toSet(), covered)
    }

    @Test
    fun twelveByTwelveUsesBoardSymbolsAndOneBasedCoordinates() {
        val board = List(12) { row -> List(12) { col -> Cell(row, col) } }
        val builder = HintGuideBuilder(GameType.Default12x12, board, strings("values-ru-rRU"))
        val hint = SmartHint.CageRemainder(listOf(143), 12, Candidate(143, 12))
        val guide = checkNotNull(builder.build(hint))
        assertEquals("Поставьте C в R12C12.", guide.move.text)
        assertFalse(guide.look.text.contains("R12C12"))
    }

    private fun strings(directory: String): HintText {
        val file = File("src/main/res/$directory/hints.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        val templates = (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as Element
            val id = R.string::class.java.getField(element.getAttribute("name")).getInt(null)
            id to element.textContent
        }
        return HintText { id, args -> templates.getValue(id).format(*args) }
    }
}
