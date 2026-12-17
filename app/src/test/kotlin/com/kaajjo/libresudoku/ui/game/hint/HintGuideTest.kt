package com.kaajjo.libresudoku.ui.game.hint

import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.BasicTechniques
import com.kaajjo.libresudoku.core.generator.rating.Blockage
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.ForcingChains
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.QqWingLogicalRater
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.hint.SmartHintEngine
import com.kaajjo.libresudoku.core.hint.inspectCage
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.generation.validation.corpusCases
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
    fun fourInACageOfSixLeavesTooLittleForTwoDifferentDigits() {
        val type = GameType.Killer6x6
        val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val solution = SudokuParser().parseBoard("123456456123234561561234345612612345", type)
        board[2][0].value = 2
        board[4][0].value = 3
        board[0][0].value = 4
        val cages = listOf(Cage(sum = 6, cells = board.first().take(3)))
        val hint = SmartHintEngine().find(type, board, solution, cages = cages) as SmartHint.Correction
        assertTrue(hint.conflicts.isEmpty())
        assertEquals(null, hint.refutation)
        for (locale in listOf("values", "values-ru-rRU")) {
            val guide = checkNotNull(HintGuideBuilder(type, board, strings(locale)).build(hint))
            assertTrue(guide.reason.text, "6 − 4 = 2" in guide.reason.text)
            assertTrue(guide.reason.text, "1 + 2 = 3" in guide.reason.text)
            assertEquals(setOf(0, 1, 2), guide.look.board.region)
            assertEquals(0, guide.reason.board.mistake)
            assertEquals(R.string.hint_erase, guide.action)
        }
    }

    @Test
    fun cageErrorsHighlightTheRelevantCellsAndNeverPreviewAnAnswer() {
        val type = GameType.Killer6x6
        val solution = SudokuParser().parseBoard("123456456123234561561234345612612345", type)
        val engine = SmartHintEngine()
        for (locale in listOf("values", "values-ru-rRU")) {
            val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
            val builder = HintGuideBuilder(type, board, strings(locale))
            fun reason(total: Int, vararg cells: Int): HintFrame {
                val cage = Cage(sum = total, cells = cells.map { board[it / 6][it % 6] })
                val hint = engine.find(type, board, solution, cages = listOf(cage))
                val guide = checkNotNull(builder.build(hint))
                assertEquals(cells.toSet(), guide.look.board.region)
                assertEquals(null, guide.look.board.mistake)
                assertEquals(null, guide.move.board.placement)
                assertEquals(R.string.hint_erase, guide.action)
                return guide.reason
            }
            board[0][0].value = 3
            board[2][1].value = 3
            val duplicate = reason(10, 0, 6, 12, 13)
            assertEquals(setOf(13), duplicate.board.support)
            assertTrue("R1C1" in duplicate.text && "R3C2" in duplicate.text)
            board[2][1].value = 0
            board[0][0].value = 2
            board[5][1].value = 1
            val last = reason(3, 0, 1)
            assertEquals(setOf(31), last.board.support)
            assertEquals(setOf(1), last.board.focus)
            assertTrue("3 − 2 = 1" in last.text && "R6C2" in last.text)
            board[3][2].value = 1
            val impossible = reason(6, 0, 1, 2)
            assertTrue("6 − 2 = 4" in impossible.text)
            assertEquals(setOf(1, 2), impossible.board.candidates.map { it.cell }.toSet())
            board[0][0].value = 4
            board[0][1].value = 2
            board[0][2].value = 3
            assertTrue("4 + 2 + 3 = 9" in reason(6, 0, 1, 2).text)
            board[0].forEach { it.value = 0 }
            board[0][3].value = 1
            val maximum = reason(15, 3, 4, 5)
            assertTrue("15 − 1 = 14" in maximum.text && "5 + 6 = 11" in maximum.text)
        }
    }

    @Test
    fun cageStepsExplainForcedNumbersAndRememberEarlierEliminations() {
        val type = GameType.Killer6x6
        val empty = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val solution = SudokuParser().parseBoard("123456456123234561561234345612612345", type)
        val board = empty.map { row -> row.map { it.copy() } }
        board[2][0].value = 2
        board[4][0].value = 3
        val cages = listOf(Cage(sum = 6, cells = empty[0].take(3)))
        val engine = SmartHintEngine()
        val place = engine.find(type, board, solution, cages = cages)
        val exclude = engine.find(type, empty, solution, cages = cages) as SmartHint.Deduction
        val notes = exclude.updateNotes(emptyList())
        val next = engine.find(type, empty, solution, notes, cages = cages) as SmartHint.Deduction
        for (locale in listOf("values", "values-ru-rRU")) {
            val guide = checkNotNull(HintGuideBuilder(type, board, strings(locale)).build(place))
            assertEquals(setOf(0, 1, 2), guide.look.board.region)
            assertEquals(null, guide.look.board.placement)
            assertTrue("1 + 2 + 3 = 6" in guide.reason.text)
            assertTrue("2, 3" in guide.reason.text)
            assertEquals(setOf(0), guide.reason.board.focus)
            assertEquals(setOf(12, 24), guide.reason.board.support)
            assertEquals(Candidate(0, 1), guide.move.board.placement)
            assertEquals(R.string.hint_enter, guide.action)

            val builder = HintGuideBuilder(type, empty, strings(locale))
            val pencil = checkNotNull(builder.build(exclude))
            assertEquals(R.string.hint_update_notes, pencil.action)
            assertTrue(pencil.look.board.removals.isEmpty())
            assertEquals(exclude.removals.toSet(), pencil.move.board.removals)
            assertTrue("R1C2 → 1, 2, 3" in pencil.move.text)
            val review = builder.review(next, 0)
            assertEquals(exclude.removals.toSet(), review.board.removals)
            assertTrue("1 + 2 + 3 = 6" in review.text)
        }
    }

    @Test
    fun cageInspectionShowsTheDecimalSumAndUsesTheBoardAlphabetForCandidates() {
        val type = GameType.Killer12x12
        val solved = List(12) { r -> List(12) { c -> Cell(r, c, (r * 4 + r / 3 + c) % 12 + 1) } }
        val empty = solved.map { row -> row.map { it.copy(value = 0) } }
        val group = Cage(sum = 33, cells = empty[0].takeLast(3))
        val hint = SmartHint.Unavailable.FILTERED
        for (locale in listOf("values", "values-ru-rRU")) {
            val builder = HintGuideBuilder(type, empty, strings(locale))
            val cage = checkNotNull(inspectCage(type, empty, solved, listOf(group), empty[0][9], hint))
            val pages = builder.inspectCell(9, hint, cage)
            assertEquals(2, pages.size)
            val last = pages.last()
            assertTrue("A, B, C" in last.text)
            assertTrue("A → 10 + 11 + 12 = 33" in last.text)
            assertEquals((10..12).map { Candidate(9, it) }.toSet(), last.board.primary)
            assertEquals((1..9).map { Candidate(9, it) }.toSet(), last.board.removals)
            assertEquals(setOf(9, 10, 11), last.board.region)
            assertEquals(null, last.board.placement)
            val pair = empty.map { row -> row.map { it.copy() } }
            pair[0][11].value = 12
            pair[11][10].value = 10
            val options = checkNotNull(inspectCage(type, pair, solved, listOf(group), pair[0][9], hint))
            val forced = HintGuideBuilder(type, pair, strings(locale)).inspectCell(9, hint, options).last()
            assertTrue("A → 10 + 11 = 21" in forced.text)
            assertEquals(setOf(Candidate(9, 10)), forced.board.primary)
            val filled = empty.map { row -> row.map { it.copy() } }
            filled[0][10].value = 11
            filled[0][11].value = 12
            val check = checkNotNull(inspectCage(type, filled, solved, listOf(group), empty[0][9], hint))
            val frame = HintGuideBuilder(type, filled, strings(locale)).inspectCell(9, hint, check).last()
            assertTrue("33 − 23 = 10" in frame.text)
            assertEquals(setOf(Candidate(9, 10)), frame.board.primary)
        }
    }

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
                val details = guide.details?.pages.orEmpty()
                for (detail in details) {
                    val overlay = detail.board
                    assertTrue(detail.text.isNotBlank())
                    assertEquals(null, overlay.placement)
                    assertTrue(overlay.candidates.containsAll(overlay.primary + overlay.secondary + overlay.removals))
                    assertTrue(overlay.candidates.all { it in evidence.candidates })
                }
                if (step.links.size > 1 && step.colors.isEmpty()) {
                    assertEquals(step.links, details.map { it.board.links.single() })
                }
                if (step.colors.isNotEmpty()) {
                    assertEquals(step.links, details.map { it.board.links.single() })
                    for ((link, detail) in step.links.zip(details)) {
                        assertEquals(setOf(link.from, link.to), detail.board.candidates)
                        assertTrue(detail.board.primary.single() in evidence.primary)
                        assertTrue(detail.board.secondary.single() in evidence.secondary)
                        assertEquals(state.topology.units[link.unit].toSet(), detail.board.region)
                    }
                    if (step.technique == Technique.COLOR_WRAP) {
                        val (a, b) = evidence.focus.toList()
                        assertTrue(state.topology.sees(a, b))
                        assertTrue(hint.removals.map { it.cell }.containsAll(listOf(a, b)))
                    } else if (hint.removals.size <= 3) {
                        for (target in hint.removals) {
                            val witnesses = guide.move.board.links.filter { it.to == target }.map { it.from }
                            assertEquals(1, witnesses.count { it in evidence.primary })
                            assertEquals(1, witnesses.count { it in evidence.secondary })
                        }
                    }
                }
                if (step.technique in setOf(Technique.XY_WING, Technique.XYZ_WING, Technique.W_WING)) {
                    val common = step.eliminations.first().value
                    val count = if (step.technique == Technique.XYZ_WING) 3 else 2
                    assertEquals(count, details.size)
                    for (detail in details) {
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
    fun removingTheSharedDigitForcesBothAlmostLockedSetsToUseTheRestrictedDigit() {
        val state = fixtures().single { it.technique == Technique.ALS_XZ }.state
        val step = checkNotNull(findTechnique(state, Technique.ALS_XZ))
        val hint = SmartHint.Deduction(step, state.masks.map(::values), emptyList())
        val builder = HintGuideBuilder(GameType.Default9x9, grid, strings("values"))
        val guide = checkNotNull(builder.build(hint))
        val (x, z) = step.symbols
        val cases = checkNotNull(guide.details).pages.map { it.board }
        for (case in cases.take(2)) {
            assertTrue(case.removals.isNotEmpty())
            assertTrue(case.removals.all { it.value == z })
            val remaining = (case.candidates - case.removals).map { it.value }.toSet()
            assertTrue(x in remaining)
            assertEquals(case.support.size, remaining.size)
        }
        val restricted = cases.last()
        assertEquals(x, restricted.isolatedDigit)
        for (a in restricted.primary) for (b in restricted.secondary) {
            assertTrue(state.topology.sees(a.cell, b.cell))
            assertTrue(restricted.links.any { it.from == a && it.to == b })
        }
        val result = guide.move.board
        assertEquals(z, result.isolatedDigit)
        assertEquals(guide.reason.board.candidates.filter { it.value == z }.toSet(), result.primary + result.secondary)
        assertTrue(hint.removals.all { target ->
            (result.primary + result.secondary).all { state.topology.sees(it.cell, target.cell) }
        })
    }

    @Test
    fun bothOrientationsOfFishAndRectanglesExplainEveryElimination() {
        val builder = HintGuideBuilder(GameType.Default9x9, grid, strings("values"))
        val patterns = setOf(
            Technique.X_WING, Technique.FINNED_X_WING, Technique.SWORDFISH,
            Technique.JELLYFISH, Technique.EMPTY_RECTANGLE
        )
        for ((_, technique, state) in fixtures().filter { it.technique in patterns }) {
            val transposed = fresh()
            for (i in state.masks.indices) transposed.masks[i % 9 * 9 + i / 9] = state.masks[i]
            for (position in listOf(state, transposed)) {
                val step = checkNotNull(findTechnique(position, technique))
                val hint = SmartHint.Deduction(step, position.masks.map(::values), emptyList())
                val guide = checkNotNull(builder.build(hint))
                val cases = checkNotNull(guide.details).pages.map { it.board }
                assertTrue(cases.all { frame -> frame.removals.none { it in hint.removals } })
                val t = position.topology
                val targets = hint.removals.map { it.cell }
                when (technique) {
                    Technique.X_WING, Technique.FINNED_X_WING -> {
                        assertEquals(if (technique == Technique.X_WING) 2 else 3, cases.size)
                        val corners = cases.take(2).flatMap { it.primary }
                        assertEquals(4, corners.distinct().size)
                        assertEquals(guide.reason.board.primary, corners.toSet())
                        for (case in cases) {
                            assertEquals(guide.reason.board.secondary, case.secondary)
                            val occupied = (case.primary + case.secondary) - case.removals
                            assertTrue(targets.all { c -> occupied.any { t.sees(it.cell, c) } })
                        }
                        assertTrue(targets.all { it in guide.move.board.region })
                    }
                    Technique.EMPTY_RECTANGLE -> {
                        val (box, line) = cases
                        assertTrue(box.primary.isNotEmpty())
                        assertTrue(box.primary.all { t.sees(it.cell, targets.single()) })
                        assertTrue(t.sees(line.secondary.single().cell, targets.single()))
                        assertEquals(box.secondary, line.removals)
                        assertTrue(box.removals.containsAll(line.secondary))
                    }
                    else -> {
                        assertEquals(step.units.size / 2, cases.size)
                        assertEquals(guide.reason.board.primary, cases.flatMap { it.primary }.toSet())
                        assertTrue(targets.all { it in guide.move.board.region })
                    }
                }
                assertEquals(guide, builder.build(hint))
            }
        }
    }

    @Test
    fun twelveByTwelveUsesBoardSymbolsAndOneBasedCoordinates() {
        val board = List(12) { row -> List(12) { col -> Cell(row, col) } }
        val builder = HintGuideBuilder(GameType.Killer12x12, board, strings("values-ru-rRU"))
        val solved = List(12) { r -> List(12) { c -> Cell(r, c, (r * 4 + r / 3 + c + 1) % 12 + 1) } }
        val group = Cage(sum = 12, cells = listOf(Cell(11, 11)))
        val hint = SmartHintEngine().find(GameType.Killer12x12, board, solved, cages = listOf(group))
        val guide = checkNotNull(builder.build(hint))
        assertEquals("Поставьте C в R12C12.", guide.move.text)
        assertFalse(guide.look.text.contains("R12C12"))
    }

    @Test
    fun forcingChainKeepsEveryHypotheticalPlacementOutOfTheActualMove() {
        val case = corpusCases().first { it.expectedTier == "BEYOND" && it.seed == 43 }
        val rating = QqWingLogicalRater().rate(case.puzzle, case.geometry) as LogicalRating.BeyondSupported
        val state = fresh(case.geometry)
        val original = rating.report.solutionSnapshot()
        val masks = rating.report.candidateMasksSnapshot()
        check(state.initialize(original))
        masks.copyInto(state.masks)
        val proof = checkNotNull(ForcingChains.find(state))
        assertTrue(original.contentEquals(state.board))
        assertTrue(masks.contentEquals(state.masks))
        val hint = SmartHint.Deduction(proof, masks.map(::values), emptyList())
        val board = List(12) { row -> List(12) { col -> Cell(row, col, original[row * 12 + col]) } }
        for (locale in listOf("values", "values-ru-rRU")) {
            val builder = HintGuideBuilder(GameType.Default12x12, board, strings(locale))
            val guide = checkNotNull(builder.build(hint))
            val pages = checkNotNull(guide.details).pages
            assertEquals(proof.steps.size + 2, pages.size)
            assertTrue(guide.look.board.removals.isEmpty())
            assertEquals(setOf(proof.assumption), pages.first().board.candidates)
            val placed = mutableSetOf(proof.assumption)
            for ((i, step) in proof.steps.withIndex()) {
                val frame = pages[i + 1]
                placed += step.placements.single()
                assertEquals(placed, frame.board.candidates)
                assertEquals(step.placements.single(), frame.board.primary.single())
                assertTrue(frame.text.contains(builder.cell(step.position)))
            }
            assertTrue(pages.all { it.board.hypothetical && it.board.placement == null })
            assertEquals(placed, guide.reason.board.candidates)
            assertFalse(guide.move.board.hypothetical)
            assertEquals(setOf(proof.assumption), guide.move.board.removals)
            val affected = hint.updateNotes(emptyList()).map { it.row * 12 + it.col }.toSet()
            assertEquals(setOf(proof.assumption.cell), affected)
            assertTrue(guide.move.board.placement == null)
        }
    }

    @Test
    fun selectedCellExplainsVisibleConstraintsEvenWhenNoTechniqueIsAvailable() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val board = parser.parseBoard("700500090900300008100709050800023000600078300371050800060000100200095400008030000", type)
        val builder = HintGuideBuilder(type, board, strings("values"), notes = listOf(Note(0, 1, 7)))
        val target = 1
        val pages = builder.inspectCell(target, SmartHint.Unavailable.FILTERED)
        assertTrue(pages.size > 1)
        val excluded = mutableSetOf<Int>()
        for (page in pages.dropLast(1)) {
            assertEquals(setOf(target), page.board.focus)
            for (witness in page.board.support) {
                assertTrue(builder.topology.sees(target, witness))
                assertTrue(witness in page.board.region)
                assertTrue(excluded.add(board[witness / 9][witness % 9].value))
            }
        }
        val last = pages.last().board
        assertEquals((1..9).toSet() - excluded, last.primary.map { it.value }.toSet())
        assertTrue(last.primary.all { it.cell == target })
        assertTrue(pages.all { it.board.placement == null })
        assertTrue(builder.inspectCell(0, SmartHint.Unavailable.FILTERED).isEmpty())
        assertTrue(builder.inspectCell(-1, SmartHint.Unavailable.FILTERED).isEmpty())
        assertTrue(builder.inspectCell(target, SmartHint.Unavailable.CHECK_ENTRIES).isEmpty())
        assertTrue(builder.inspectCell(target, SmartHint.Correction(Candidate(5, 1), emptyList())).isEmpty())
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
        while ((hint.step as LogicalStep).technique != Technique.XY_CHAIN) {
            check(hint.placement == null && prior.size < 30)
            prior += hint
            notes = hint.updateNotes(notes)
            hint = engine.find(type, board, solution, notes) as SmartHint.Deduction
        }
        val original = checkNotNull(builder.build(hint))
        assertTrue(prior.size > 1)
        assertEquals(prior.size, hint.priorSteps.size)
        for (target in hint.priorEliminations.map { it.cell }.distinct()) {
            val inspected = builder.inspectCell(target, hint).last().board
            assertEquals(hint.priorEliminations.filter { it.cell == target }.toSet(), inspected.removals)
            assertEquals(hint.candidates[target], inspected.primary.map { it.value })
        }
        for ((index, previous) in prior.withIndex()) {
            val restored = hint.earlier(index)
            assertEquals((previous.step as LogicalStep).signature(), (restored.step as LogicalStep).signature())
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
        assertEquals(11, checkNotNull(original.details).pages.size)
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
        assertEquals(Technique.HIDDEN_SINGLE_SECTION, (hint.step as LogicalStep).technique)
        val details = checkNotNull(guide.details).pages
        assertEquals(guide.reason.board.blocked, details.flatMap { it.board.blocked }.toSet())
        assertTrue(details.isNotEmpty())
        for (frame in details) {
            val witness = frame.board.support.single()
            assertEquals(hint.placement?.value, puzzle[witness / 9][witness % 9].value)
            assertTrue(frame.board.region.containsAll(frame.board.blocked + witness))
            assertTrue(frame.board.placement == null)
        }

        puzzle[0][1].value = 2
        val error = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Correction
        assertTrue(error.conflicts.isEmpty())
        assertEquals(8, (error.blockage as Blockage.NoPosition).value)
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
    fun aPlausibleMistakeCanBeExplainedByFollowingItsForcedMoves() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val board = parser.parseBoard("904001000000580009007000018000000070010020800070690000000000941600109000400000030", type)
        val solved = parser.parseBoard("984761352132584769567932418249815673316427895875693124728356941653149287491278536", type)
        board[0][6].value = 6
        val engine = SmartHintEngine()
        val correction = engine.find(type, board, solved) as SmartHint.Correction
        assertTrue(correction.conflicts.isEmpty())
        assertEquals(null, correction.blockage)
        val refutation = checkNotNull(correction.refutation)
        assertEquals(correction.wrong, refutation.chain.assumption)
        assertTrue(refutation.chain.steps.isNotEmpty())
        for (locale in listOf("values", "values-ru-rRU")) {
            val guide = checkNotNull(HintGuideBuilder(type, board, strings(locale)).build(correction))
            val discussion = checkNotNull(guide.details).pages
            assertEquals(null, guide.look.board.mistake)
            assertTrue(discussion.all { it.board.mistake == 6 && correction.wrong !in it.board.candidates })
            assertEquals(6, guide.move.board.mistake)
            assertTrue(guide.move.board.candidates.isEmpty())
            assertEquals(R.string.hint_erase, guide.action)
        }
        val restricted = listOf(
            HintSettings(level = HintLevel.ADVANCED),
            HintSettings(fullHouse = false),
            HintSettings(nakedSingle = false),
            HintSettings(hiddenSingle = false)
        )
        for (settings in restricted) {
            val hint = engine.find(type, board, solved, settings = settings) as SmartHint.Correction
            assertEquals(null, hint.refutation)
        }
        assertTrue(HintSettings(checkWrongValue = false).allowForcingChains)
        assertEquals(6, board[0][6].value)
        board[0][8].value = 7
        assertEquals(null, (engine.find(type, board, solved) as SmartHint.Correction).refutation)
    }

    @Test
    fun incorrectEntryCanTakeTheLastPositionInADifferentColumn() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val puzzle = parser.parseBoard("017000092032001054004392000103480000200900531500120460000049213490236000320000906", type)
        val solved = parser.parseBoard("817654392932871654654392187163485729248967531579123468786549213491236875325718946", type)
        puzzle[0][4].value = 6
        val error = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Correction
        assertTrue(error.conflicts.isEmpty())
        assertEquals(Blockage.NoPosition(12, 6), error.blockage)
        val builder = HintGuideBuilder(type, puzzle, strings("values-ru-rRU"))
        val guide = checkNotNull(builder.build(error))
        assertEquals("Проверьте, осталось ли место для 6 в столбце 4.", guide.look.text)
        assertFalse(4 in guide.look.board.region)
        val board = guide.reason.board
        assertEquals(4, board.mistake)
        assertFalse(4 in board.support)
        assertTrue(board.blocked.isNotEmpty())
        for (target in board.blocked) {
            assertTrue((board.support + 4).any { builder.topology.sees(target, it) })
        }
    }

    @Test
    fun incorrectEntryCanBlockEveryCandidateInANeighbourWithoutDuplicatingANumber() {
        val type = GameType.Default9x9
        val parser = SudokuParser()
        val puzzle = parser.parseBoard("017000092032001054004392000103480000200900531500120460000049213490236000320000906", type)
        val solved = parser.parseBoard("817654392932871654654392187163485729248967531579123468786549213491236875325718946", type)
        puzzle[1][6].value = 7
        val error = SmartHintEngine().find(type, puzzle, solved) as SmartHint.Correction
        assertEquals(Blockage.NoCandidates(33), error.blockage)
        assertTrue(error.conflicts.isEmpty())
        val guide = checkNotNull(HintGuideBuilder(type, puzzle, strings("values")).build(error))
        assertEquals(setOf(33), guide.reason.board.focus)
        assertEquals(15, guide.reason.board.mistake)
        assertEquals((1..9).toSet(), (guide.reason.board.support + 15).map { puzzle[it / 9][it % 9].value }.toSet())
        assertEquals(R.string.hint_erase, guide.action)
    }

    @Test
    fun bothCatalogsSupplyEveryHintLabelAndUseTheSameArguments() {
        val english = catalog("values")
        val russian = catalog("values-ru-rRU")
        assertEquals(english.keys, russian.keys)
        val argument = Regex("""%(?:\d+\$)?[a-zA-Z]""")
        fun arguments(template: String) = argument.findAll(template).map { it.value }.toSet()
        for ((key, template) in english) {
            val translated = russian.getValue(key)
            assertTrue(key, template.isNotBlank() && translated.isNotBlank())
            assertEquals(key, arguments(template), arguments(translated))
        }
    }

    private fun catalog(directory: String): Map<String, String> {
        val file = File("src/main/res/$directory/strings.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { it.getAttribute("name").startsWith("hint_") }
            .associate { it.getAttribute("name") to it.textContent.replace("\\n", "\n") }
    }

    private fun strings(directory: String): HintText {
        val templates = catalog(directory).mapKeys { R.string::class.java.getField(it.key).getInt(null) }
        return HintText { id, args -> templates.getValue(id).format(*args) }
    }
}
