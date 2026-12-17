package com.kaajjo.libresudoku.ui.game.hint

import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.BasicTechniques
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.hint.SmartHintEngine
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.utils.SudokuParser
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
                if (hint.placement == null) {
                    for (line in guide.move.board.links) {
                        assertTrue(line.from in evidence.candidates)
                        assertTrue(line.to in guide.move.board.removals)
                        assertEquals(line.from.value, line.to.value)
                        assertTrue(state.topology.sees(line.from.cell, line.to.cell))
                    }
                }
                if (step.links.size > 1 && step.colors.isEmpty()) {
                    assertEquals(step.links, guide.details.map { it.board.links.single() })
                }
                if (step.technique in setOf(Technique.XY_WING, Technique.XYZ_WING, Technique.W_WING)) {
                    val common = step.eliminations.first().value
                    val count = if (step.technique == Technique.XYZ_WING) 3 else 2
                    assertEquals(count, guide.details.size)
                    for (detail in guide.details) {
                        assertEquals(R.string.hint_case_title, detail.title)
                        val overlay = detail.board
                        val premise = overlay.secondary.single()
                        assertTrue(premise in evidence.candidates)
                        assertTrue(overlay.candidates.all { it in evidence.candidates })
                        if (premise.value == common) {
                            assertEquals(Technique.XYZ_WING, step.technique)
                        } else {
                            val ruledOut = overlay.removals.single()
                            assertEquals(premise.value, ruledOut.value)
                            assertTrue(state.topology.sees(premise.cell, ruledOut.cell))
                            assertEquals(Candidate(ruledOut.cell, common), overlay.primary.single())
                        }
                    }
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

    @Test
    fun earlierDeductionsReplayTheOriginalCandidatesAndDoNotChangeTheCurrentMove() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val board = parser.parseBoard("640382701230900840000540030004003580508009013302058067403290600026800304057634120", type)
        val solution = parser.parseBoard("649382751235917846871546239794163582568729413312458967483291675126875394957634128", type)
        val engine = SmartHintEngine()
        val builder = HintGuideBuilder(type, board, strings("values"))
        var notes = emptyList<Note>()
        val prior = mutableListOf<SmartHint.Deduction>()
        var hint = engine.find(type, board, solution) as SmartHint.Deduction
        while (hint.step.technique != Technique.XY_CHAIN) {
            check(hint.placement == null && prior.size < 30)
            prior += hint
            notes = hint.updateNotes(notes)
            hint = engine.find(type, board, solution, notes) as SmartHint.Deduction
        }
        val original = checkNotNull(builder.build(hint))
        assertTrue(prior.size > 1)
        assertEquals(prior.size, hint.priorSteps.size)
        for ((index, previous) in prior.withIndex()) {
            val restored = hint.earlier(index)
            assertEquals(previous.step.signature(), restored.step.signature())
            assertEquals(previous.candidates, restored.candidates)
            assertEquals(previous.priorEliminations, restored.priorEliminations)
            val review = builder.review(hint, index)
            val expected = checkNotNull(builder.build(previous))
            assertEquals(expected.title, review.title)
            assertTrue(review.text.startsWith(expected.reason.text))
            assertEquals(previous.removals.toSet(), review.board.removals)
            assertTrue(review.board.candidates.containsAll(previous.removals))
        }
        assertEquals(original, builder.build(hint))
        assertEquals(11, original.details.size)
        assertEquals(setOf(Candidate(35, 9)), original.move.board.removals)
        val manual = notes.filterNot { it.row == 3 && it.col == 8 } + Note(3, 8, 9)
        val hidden = HintGuideBuilder(type, board, strings("values"), manual, notesVisible = false)
        val preview = checkNotNull(hidden.build(hint)).move.text
        assertTrue(preview.contains("R4C9 → 2"))
        assertTrue(preview.contains("Notes are hidden"))
        assertFalse(original.move.text.contains("Notes are hidden"))
        assertTrue(Note(3, 8, 9) in manual)
        assertEquals(listOf(Note(3, 8, 2)), hint.updateNotes(manual).filter { it.row == 3 && it.col == 8 })
        assertEquals(listOf(Note(3, 8, 2)), hint.updateNotes(notes).filter { it.row == 3 && it.col == 8 })
    }

    @Test
    fun singleDetailsExplainEveryMarkedCellWithAVisibleWitness() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val puzzle = parser.parseBoard("904001000000580009007000018000000070010020800070690000000000941600109000400000030", type)
        val solved = parser.parseBoard("984761352132584769567932418249815673316427895875693124728356941653149287491278536", type)
        val hint = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Deduction
        val guide = checkNotNull(HintGuideBuilder(type, puzzle, strings("values-ru-rRU")).build(hint))
        assertEquals(Technique.HIDDEN_SINGLE_SECTION, hint.step.technique)
        assertEquals(guide.reason.board.blocked, guide.details.flatMap { it.board.blocked }.toSet())
        assertTrue(guide.details.isNotEmpty())
        for (frame in guide.details) {
            val witness = frame.board.support.single()
            assertEquals(hint.placement?.value, puzzle[witness / 9][witness % 9].value)
            assertTrue(frame.board.region.containsAll(frame.board.blocked + witness))
            assertTrue(frame.board.placement == null)
        }

        puzzle[0][1].value = 2
        val error = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Correction
        assertTrue(error.conflicts.isEmpty())
        assertEquals(8, (error.blockage as SmartHint.Blockage.NoPosition).value)
        val blocked = checkNotNull(HintGuideBuilder(type, puzzle, strings("values-ru-rRU")).build(error))
        assertEquals(null, blocked.look.board.mistake)
        assertEquals(1, blocked.reason.board.mistake)
        assertTrue(blocked.reason.board.support.isNotEmpty())
        assertEquals(
            blocked.reason.board.region.filter { puzzle[it / 9][it % 9].value == 0 }.toSet(),
            blocked.reason.board.blocked
        )
        assertTrue(blocked.move.board.placement == null)
    }

    @Test
    fun incorrectEntryCanBlockEveryCandidateInANeighbourWithoutDuplicatingANumber() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val puzzle = parser.parseBoard("017000092032001054004392000103480000200900531500120460000049213490236000320000906", type)
        val solved = parser.parseBoard("817654392932871654654392187163485729248967531579123468786549213491236875325718946", type)
        puzzle[1][6].value = 7
        val error = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Correction
        assertEquals(SmartHint.Blockage.NoCandidates(33), error.blockage)
        assertTrue(error.conflicts.isEmpty())
        val guide = checkNotNull(HintGuideBuilder(type, puzzle, strings("values")).build(error))
        assertEquals(setOf(33), guide.reason.board.focus)
        assertEquals(15, guide.reason.board.mistake)
        assertEquals((1..9).toSet(), (guide.reason.board.support + 15).map { puzzle[it / 9][it % 9].value }.toSet())
        assertEquals(R.string.hint_erase, guide.action)
    }

    private fun strings(directory: String): HintText {
        val file = File("src/main/res/$directory/strings.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        val templates = (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { it.getAttribute("name").startsWith("hint_") }
            .associate { element ->
                val id = R.string::class.java.getField(element.getAttribute("name")).getInt(null)
                id to element.textContent.replace("\\n", "\n")
            }
        return HintText { id, args -> templates.getValue(id).format(*args) }
    }
}
