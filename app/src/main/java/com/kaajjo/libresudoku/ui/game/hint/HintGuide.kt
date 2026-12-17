package com.kaajjo.libresudoku.ui.game.hint

import androidx.annotation.StringRes
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.Blockage
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.hint.CageCombinations
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.ui.components.board.BoardHint

internal data class HintFrame(val text: String, val board: BoardHint, @StringRes val title: Int? = null)

internal data class HintGuide(
    @StringRes val title: Int,
    val look: HintFrame,
    val reason: HintFrame,
    val move: HintFrame,
    @StringRes val action: Int,
    val details: HintDetails? = null
)

internal fun interface HintText {
    operator fun invoke(@StringRes id: Int, vararg args: Any): String
}

internal class HintGuideBuilder(
    type: GameType,
    private val grid: List<List<Cell>>,
    internal val text: HintText,
    private val notes: List<Note> = emptyList(),
    private val notesVisible: Boolean = true
) {
    private val n = type.size
    internal val topology = Topology.of(SudokuGeometry(n, type.sectionHeight, type.sectionWidth))

    internal fun value(cell: Int) = grid[cell / n][cell % n].value
    internal fun cell(index: Int) = "R${index / n + 1}C${index % n + 1}"
    internal fun cells(indices: List<Int>) = indices.joinToString(", ", transform = ::cell)
    internal fun digit(v: Int) = v.toString(16).uppercase()
    internal fun digits(values: List<Int>) = values.joinToString(", ", transform = ::digit)
    internal fun unit(index: Int): String {
        val label = when (index / n) {
            0 -> R.string.hint_in_row
            1 -> R.string.hint_in_column
            else -> R.string.hint_in_box
        }
        return text(label, index % n + 1)
    }

    private fun place(c: Candidate, board: BoardHint) = HintFrame(
        text(R.string.hint_place, digit(c.value), cell(c.cell)),
        board.copy(placement = c, focus = emptySet())
    )

    fun build(hint: SmartHint): HintGuide? = when (hint) {
        is SmartHint.Unavailable -> null
        is SmartHint.Correction -> correction(hint)
        is SmartHint.CageRemainder -> cage(hint)
        is SmartHint.Deduction -> deduction(hint)
    }

    private fun correction(hint: SmartHint.Correction): HintGuide {
        val (target, wrong) = hint.wrong
        val peer = hint.conflicts.firstOrNull()
        val region = when (val blocked = hint.blockage) {
            is Blockage.NoCandidates -> topology.sharedUnit(target, blocked.cell)
            is Blockage.NoPosition -> blocked.unit
            null -> peer?.let { topology.sharedUnit(target, it) } ?: topology.row[target]
        }
        val look = BoardHint(region = topology.units[region].toSet())
        hint.refutation?.let {
            val pages = forcingPages(it.chain, it.candidates, entered = true)
            return HintGuide(
                R.string.hint_forcing,
                HintFrame(text(R.string.hint_review, unit(region)), look),
                pages.last().copy(title = null),
                HintFrame(text(R.string.hint_clear, digit(wrong), cell(target)), BoardHint(mistake = target)),
                R.string.hint_erase,
                HintDetails(R.string.hint_follow, pages)
            )
        }
        val reason = when (val blocked = hint.blockage) {
            is Blockage.NoCandidates -> {
                val peers = topology.peers[blocked.cell]
                val occupied = peers.filter { value(it) != 0 }.distinctBy(::value)
                HintFrame(
                    text(R.string.hint_blocked_cell, digit(wrong), cell(target), cell(blocked.cell)),
                    BoardHint(
                        region = peers.toSet(), support = occupied.toSet() - target,
                        mistake = target, focus = setOf(blocked.cell)
                    )
                )
            }
            is Blockage.NoPosition -> {
                val empty = look.region.filter { value(it) == 0 }
                val occupied = empty.mapNotNull { c -> topology.peers[c].firstOrNull { value(it) == blocked.value } }
                HintFrame(
                    text(R.string.hint_blocked_group, digit(wrong), cell(target), digit(blocked.value), unit(region)),
                    look.copy(support = occupied.toSet() - target, mistake = target, blocked = empty.toSet())
                )
            }
            null -> {
                val explanation = if (peer == null) {
                    text(R.string.hint_mismatch, digit(wrong), cell(target))
                } else {
                    text(R.string.hint_duplicate, digit(wrong), cell(target), cell(peer))
                }
                HintFrame(explanation, look.copy(support = hint.conflicts.toSet(), mistake = target))
            }
        }
        val question = when (val blocked = hint.blockage) {
            is Blockage.NoPosition -> text(R.string.hint_missing_place, digit(blocked.value), unit(region))
            else -> text(R.string.hint_review, unit(region))
        }
        return HintGuide(
            R.string.hint_wrong_value_title,
            HintFrame(question, look),
            reason,
            HintFrame(text(R.string.hint_clear, digit(wrong), cell(target)), reason.board),
            R.string.hint_erase
        )
    }

    private fun cage(hint: SmartHint.CageRemainder): HintGuide {
        val target = hint.placement.cell
        val filled = hint.cells.filter { value(it) != 0 }
        val look = BoardHint(region = hint.cells.toSet())
        if (hint.pairCandidates.isNotEmpty()) {
            val partner = hint.cells.single { value(it) == 0 && it != target }
            val remaining = hint.sum - filled.sumOf(::value)
            fun options(index: Int) = digits(hint.pairCandidates.filter { it.cell == index }.map { it.value })
            val reason = look.copy(support = filled.toSet(), candidates = hint.pairCandidates.toSet())
            val other = Candidate(partner, remaining - hint.placement.value)
            return HintGuide(
                R.string.hint_cage_pair,
                HintFrame(text(R.string.hint_cage_pair_look, hint.sum), look),
                HintFrame(
                    text(
                        R.string.hint_cage_pair_reason, remaining,
                        cell(target), options(target), cell(partner), options(partner)
                    ),
                    reason
                ),
                HintFrame(
                    text(
                        R.string.hint_cage_pair_move, hint.placement.value, other.value,
                        remaining, digit(hint.placement.value), cell(target)
                    ),
                    reason.copy(placement = hint.placement, primary = setOf(other))
                ),
                R.string.hint_enter
            )
        }
        val reason = look.copy(support = filled.toSet(), focus = setOf(target))
        val explanation = if (filled.isEmpty()) text(R.string.hint_cage_one, hint.sum)
            else text(R.string.hint_cage_subtract, hint.sum, filled.sumOf(::value))
        return HintGuide(
            R.string.hint_cage,
            HintFrame(text(R.string.hint_cage_look, hint.sum), look),
            HintFrame(explanation, reason),
            place(hint.placement, reason),
            R.string.hint_enter
        )
    }

    private fun blockers(target: Int) = topology.peers[target].filter { value(it) != 0 }.distinctBy(::value)

    private fun blockedGroups(target: Int, witnesses: List<Int>): List<HintFrame> =
        witnesses.groupBy { topology.sharedUnit(target, it) }.toSortedMap().map { (u, group) ->
            HintFrame(
                text(R.string.hint_single_group, cell(target), digits(group.map(::value).sorted()), unit(u)),
                BoardHint(
                    focus = setOf(target), region = topology.units[u].toSet(), support = group.toSet()
                ),
                R.string.hint_blocked_title
            )
        }

    /** A local check can still help if the chosen techniques found no move */
    fun inspectCell(target: Int, hint: SmartHint, cage: CageCombinations? = null): List<HintFrame> {
        if (target !in 0 until n * n || value(target) != 0) return emptyList()
        when (hint) {
            is SmartHint.Correction, SmartHint.Unavailable.INVALID, SmartHint.Unavailable.CHECK_ENTRIES,
            SmartHint.Unavailable.COMPLETE -> return emptyList()
            else -> Unit
        }
        val witnesses = blockers(target)
        val possible = (1..n).toList() - witnesses.map(::value).toSet()
        val remaining = (hint as? SmartHint.Deduction)?.candidates?.get(target) ?: possible
        val earlier = possible - remaining.toSet()
        val explanation = if (earlier.isEmpty()) {
            text(R.string.hint_cell_candidates, cell(target), digits(remaining))
        } else {
            text(R.string.hint_cell_reduced, cell(target), digits(earlier), digits(remaining))
        }
        val result = HintFrame(
            explanation,
            BoardHint(
                focus = setOf(target),
                candidates = possible.map { Candidate(target, it) }.toSet(),
                primary = remaining.map { Candidate(target, it) }.toSet(),
                removals = earlier.map { Candidate(target, it) }.toSet(),
                isolatedDigit = possible.singleOrNull()
            ),
            R.string.hint_cell_title
        )
        val pages = blockedGroups(target, witnesses) + result
        if (cage == null || cage.target != target) return pages
        return pages + inspectSum(cage, result.board.primary)
    }

    private fun inspectSum(cage: CageCombinations, before: Set<Candidate>): HintFrame {
        val target = cage.target
        val valid = cage.examples.keys.map { Candidate(target, it) }.toSet()
        val last = cage.examples.values.first().isEmpty()
        val explanation = if (last) {
            text(
                R.string.hint_cage_last, cage.total, cage.total - cage.remaining,
                cage.remaining, cell(target), digit(cage.remaining)
            )
        } else {
            val sums = cage.examples.entries.joinToString("\n") { (v, others) ->
                val parts = (listOf(v) + others).joinToString(" + ")
                val expression = "$parts = ${cage.remaining}"
                if (n > 9) "${digit(v)} → $expression" else expression
            }
            text(
                if (valid.size == 1) R.string.hint_cage_only else R.string.hint_cage_choices,
                cage.total, cage.remaining, cell(target), digits(cage.examples.keys.toList()), sums
            )
        }
        return HintFrame(
            explanation,
            BoardHint(
                region = cage.cells.toSet(),
                focus = setOf(target),
                candidates = cage.candidates + before,
                primary = valid,
                removals = before - valid,
                isolatedDigit = cage.remaining.takeIf { last && before.size == 1 }
            ),
            R.string.hint_cage
        )
    }

    private fun single(hint: SmartHint.Deduction, step: LogicalStep): HintGuide {
        val result = checkNotNull(hint.placement)
        val (target, v) = result
        val location = cell(target)
        val peers = topology.peers[target]
        val look: HintFrame
        val reason: HintFrame
        val title: Int
        var details = emptyList<HintFrame>()
        when (step.technique) {
            Technique.FULL_HOUSE -> {
                title = R.string.hint_full_house_group_title
                val u = step.units.single()
                val region = topology.units[u].toSet()
                look = HintFrame(text(R.string.hint_last_look, unit(u)), BoardHint(region = region))
                val present = region.map(::value).filter { it > 0 }.sorted()
                reason = HintFrame(
                    text(R.string.hint_last_reason, digits(present)),
                    look.board.copy(focus = setOf(target))
                )
            }
            Technique.SINGLE -> {
                title = R.string.hint_naked_single_title
                look = HintFrame(text(R.string.hint_single_look, location), BoardHint(focus = setOf(target)))
                val blockers = blockers(target)
                val excluded = hint.priorEliminations.filter { it.cell == target }.map { it.value }
                val explanation = if (excluded.isEmpty()) {
                    text(R.string.hint_single_reason, digits(blockers.map(::value).sorted()))
                } else {
                    text(R.string.hint_single_reduced, location, digits(excluded))
                }
                reason = HintFrame(explanation, look.board.copy(region = peers.toSet(), support = blockers.toSet()))
                details = blockedGroups(target, blockers)
            }
            else -> {
                title = R.string.hint_hidden_single_title
                val u = step.units.single()
                val region = topology.units[u].toSet()
                look = HintFrame(text(R.string.hint_hidden_look, digit(v), unit(u)), BoardHint(region = region))
                val others = region.filter { value(it) == 0 && it != target }
                val blockedBy = linkedMapOf<Pair<Int, Int>, MutableList<Int>>()
                for (other in others) {
                    val witness = topology.peers[other].firstOrNull { value(it) == v } ?: continue
                    val shared = topology.sharedUnit(witness, other)
                    blockedBy.getOrPut(witness to shared) { mutableListOf() } += other
                }
                val blockers = blockedBy.keys.map { it.first }.toSet()
                val previous = hint.priorEliminations
                val excluded = others.filter { c -> Candidate(c, v) in previous }
                val why = when {
                    others.isEmpty() -> text(R.string.hint_last_look, unit(u))
                    excluded.isEmpty() -> text(R.string.hint_hidden_reason, digit(v))
                    else -> text(R.string.hint_hidden_reduced, digit(v), cells(excluded))
                }
                reason = HintFrame(why, look.board.copy(support = blockers, blocked = others.toSet()))
                details = blockedBy.map { (key, ruledOut) ->
                    val (witness, shared) = key
                    HintFrame(
                        text(R.string.hint_hidden_group, digit(v), cells(ruledOut), unit(shared), cell(witness)),
                        BoardHint(
                            region = topology.units[shared].toSet(),
                            support = setOf(witness),
                            blocked = ruledOut.toSet()
                        ),
                        R.string.hint_blocked_title
                    )
                }
            }
        }
        return HintGuide(
            title, look, reason, place(result, reason.board), R.string.hint_enter,
            details.takeIf { it.isNotEmpty() }?.let { HintDetails(R.string.hint_check_groups, it) }
        )
    }

    private fun deduction(hint: SmartHint.Deduction): HintGuide {
        val step = when (val proof = hint.step) {
            is ForcingChain -> return forcingGuide(hint, proof, elimination(hint, BoardHint()))
            is LogicalStep -> proof
        }
        if (hint.placement != null && step.technique != Technique.AIC) return single(hint, step)
        val pattern = pattern(step)
        val evidence = evidence(hint, step)
        val marks = pattern.region.flatMap { c -> hint.candidates[c].map { Candidate(c, it) } }.toSet()
        val look = HintFrame(
            pattern.look,
            BoardHint(region = pattern.region, candidates = marks, isolatedDigit = evidence.isolatedDigit)
        )
        val reason = HintFrame(pattern.reason, evidence.copy(region = pattern.region))
        val move = hint.placement?.let { place(it, reason.board) } ?: elimination(hint, reason.board)
        return HintGuide(
            pattern.title, look, reason, move,
            if (hint.placement == null) R.string.hint_update_notes else R.string.hint_enter,
            patternDetails(hint, step, reason.board)
        )
    }

    fun review(hint: SmartHint.Deduction, index: Int): HintFrame {
        val prior = hint.earlier(index)
        val step = when (val proof = prior.step) {
            is ForcingChain -> return forcingReview(prior, proof)
            is LogicalStep -> proof
        }
        val pattern = pattern(step)
        val evidence = evidence(prior, step).copy(region = pattern.region)
        val result = elimination(prior, evidence, reviewing = true)
        return result.copy(title = pattern.title, text = pattern.reason + "\n\n" + result.text)
    }

    private fun elimination(hint: SmartHint.Deduction, board: BoardHint, reviewing: Boolean = false): HintFrame {
        val changes = hint.removals.groupBy({ it.value }, { it.cell }).entries
            .groupBy({ it.value.sorted() }, { it.key })
        val message = if (reviewing) R.string.hint_ruled_out else R.string.hint_remove_from
        val detail = changes.entries.joinToString("\n") { (targets, values) ->
            text(message, digits(values.sorted()), cells(targets))
        }
        val affected = hint.removals.map { it.cell }.toSet()
        val explanation = if (reviewing) detail else notePreview(hint, detail, affected)
        val step = hint.step
        val candidates = affected.flatMap { c -> hint.candidates[c].map { Candidate(c, it) } }
        if (step is ForcingChain) {
            return HintFrame(
                explanation,
                BoardHint(
                    candidates = hint.removals.toSet(), focus = affected,
                    isolatedDigit = step.assumption.value, removals = hint.removals.toSet()
                )
            )
        }
        check(step is LogicalStep)
        val endpoints = eliminationWitnesses(step, board)
        if (endpoints.isNotEmpty() && !reviewing) {
            return HintFrame(
                explanation,
                BoardHint(
                    candidates = endpoints + hint.removals,
                    isolatedDigit = endpoints.first().value,
                    primary = endpoints.intersect(board.primary),
                    secondary = endpoints.intersect(board.secondary),
                    focus = affected,
                    removals = hint.removals.toSet(),
                    links = weakLinks(endpoints, hint.removals)
                )
            )
        }
        val lines = when (step.technique) {
            Technique.X_WING, Technique.SWORDFISH, Technique.JELLYFISH ->
                step.units.drop(step.units.size / 2).flatMap { topology.units[it].toList() }.toSet()
            Technique.FINNED_X_WING -> topology.units[step.units.last()].toSet()
            else -> board.region
        }
        val links = when {
            reviewing -> board.links
            step.technique == Technique.COLOR_TRAP && affected.size <= 3 -> hint.removals.flatMap { target ->
                val pair = listOf(board.primary, board.secondary).map { marks ->
                    marks.first { topology.sees(it.cell, target.cell) }
                }
                weakLinks(pair, listOf(target))
            }
            else -> emptyList()
        }
        return HintFrame(
            explanation,
            board.copy(
                region = if (reviewing) board.region else lines,
                candidates = board.candidates + candidates,
                removals = hint.removals.toSet(),
                focus = affected,
                links = links
            )
        )
    }

    private fun notePreview(hint: SmartHint.Deduction, instruction: String, affected: Set<Int>): String {
        val after = hint.updateNotes(notes)
        val preview = when {
            affected.size <= 3 -> {
                val byCell = after.groupBy({ it.row * n + it.col }, { it.value })
                val lines = affected.sorted().joinToString("\n") { index ->
                    text(R.string.hint_note_line, cell(index), digits(byCell.getValue(index).sorted()))
                }
                text(R.string.hint_new_notes, instruction, lines)
            }
            !notes.toSet().containsAll(after) -> text(R.string.hint_fill_notes, instruction)
            else -> text(R.string.hint_eliminate, instruction)
        }
        return if (notesVisible) preview else preview + "\n" + text(R.string.hint_hidden_notes)
    }

    /** At least one of these candidates must hold, so their common peers lose the digit */
    private fun eliminationWitnesses(step: LogicalStep, board: BoardHint): Set<Candidate> {
        val support = step.supportCells
        val digit = step.eliminations.first().value
        return when (step.technique) {
            Technique.XY_WING, Technique.XYZ_WING -> support
                .drop(if (step.technique == Technique.XY_WING) 1 else 0)
                .map { Candidate(it, digit) }.toSet()
            Technique.W_WING -> setOf(Candidate(support.first(), digit), Candidate(support.last(), digit))
            Technique.ALS_XZ -> board.candidates.filter { it.value == digit }.toSet()
            Technique.X_CHAIN, Technique.XY_CHAIN, Technique.AIC, Technique.TWO_STRING_KITE, Technique.SKYSCRAPER -> {
                val a = step.links.first().from
                val b = step.links.last().to
                if (a == b) emptySet() else setOf(a, b)
            }
            else -> emptySet()
        }
    }

    private fun evidence(hint: SmartHint.Deduction, step: LogicalStep): BoardHint {
        val primary = mutableSetOf<Candidate>()
        val secondary = mutableSetOf<Candidate>()
        val support = step.supportCells
        val candidates = support.flatMap { c -> hint.candidates[c].map { Candidate(c, it) } }.toSet()
        when {
            step.colors.isNotEmpty() -> step.colors.forEach {
                if (it.color == 0) primary += it.candidate else secondary += it.candidate
            }
            step.technique == Technique.ALS_XZ -> {
                val a = support.take(step.supportSplit)
                candidates.forEach { if (it.cell in a) primary += it else secondary += it }
            }
            step.technique == Technique.FINNED_X_WING -> {
                val covers = step.units.slice(2..3)
                for (cell in support) {
                    val candidate = Candidate(cell, step.value)
                    if (covers.any { cell in topology.units[it] }) primary += candidate else secondary += candidate
                }
            }
            step.technique == Technique.W_WING -> {
                primary += step.links.single().from
                primary += step.links.single().to
                secondary += candidates.filter { it.cell == support.first() || it.cell == support.last() }
            }
            step.technique == Technique.XY_WING || step.technique == Technique.XYZ_WING -> {
                val common = step.eliminations.first().value
                candidates.forEach { if (it.value == common) secondary += it else primary += it }
            }
            step.technique == Technique.EMPTY_RECTANGLE -> {
                primary += support.dropLast(2).map { Candidate(it, step.value) }
                secondary += support.takeLast(2).map { Candidate(it, step.value) }
            }
            step.links.isNotEmpty() -> {
                for (link in step.links) {
                    primary += link.from
                    primary += link.to
                }
                secondary += step.links.first().from
                secondary += step.links.last().to
                primary.removeAll(secondary)
            }
            else -> primary += candidates.filter { it.value in step.symbols }
        }
        val conflict = if (step.technique == Technique.COLOR_WRAP) {
            val shared = topology.units[step.units.single()]
            step.eliminations.map { it.cell }.filter { it in shared }.take(2).toSet()
        } else emptySet()
        return BoardHint(
            support = support.toSet(), focus = conflict, candidates = candidates, primary = primary, secondary = secondary,
            links = step.links, isolatedDigit = step.symbols.singleOrNull()
        )
    }

    private data class Pattern(@StringRes val title: Int, val look: String, val reason: String, val region: Set<Int>)

    private fun pattern(step: LogicalStep): Pattern {
        val units = step.units
        val support = step.supportCells
        val v = digit(step.value)
        val symbols = digits(step.symbols)
        val first = cell(support.first())
        val last = cell(support.last())
        fun region(units: List<Int>) = units.flatMap { topology.units[it].toList() }.toSet()

        fun subset(title: Int, hidden: Boolean): Pattern {
            val reason = if (hidden) R.string.hint_hidden_subset else R.string.hint_naked_subset
            return Pattern(title, text(R.string.hint_subset_look, unit(units.single()), support.size),
                text(reason, cells(support), symbols), region(units))
        }

        fun fish(title: Int, finned: Boolean = false): Pattern {
            val k = if (finned) 2 else units.size / 2
            val bases = units.take(k)
            val covers = units.drop(k).take(k)
            val rows = bases.first() < n
            fun numbers(lines: List<Int>) = lines.joinToString(", ") { (it % n + 1).toString() }
            val look = text(if (rows) R.string.hint_fish_rows else R.string.hint_fish_columns, v, numbers(bases))
            val reason = when {
                finned -> text(R.string.hint_fin, v, unit(units.last()))
                rows -> text(R.string.hint_fish_vertical, v, numbers(covers))
                else -> text(R.string.hint_fish_horizontal, v, numbers(covers))
            }
            return Pattern(title, look, reason, region(bases))
        }

        fun chain(title: Int): Pattern {
            val start = step.links.first().from
            val end = step.links.last().to
            val symbol = digit(start.value)
            val why = when {
                start != end -> text(R.string.hint_chain_ends, first, cell(end.cell), symbol)
                step.placements.isEmpty() -> text(R.string.hint_chain_false, first, symbol)
                else -> text(R.string.hint_chain_true, first, symbol)
            }
            return Pattern(title, text(R.string.hint_chain_look, first, symbol), why, support.toSet())
        }

        val t = step.technique
        return when (t) {
            Technique.FULL_HOUSE, Technique.SINGLE, Technique.HIDDEN_SINGLE_ROW,
            Technique.HIDDEN_SINGLE_COLUMN, Technique.HIDDEN_SINGLE_SECTION -> error("Expected an elimination or chain")
            Technique.NAKED_PAIR_ROW, Technique.NAKED_PAIR_COLUMN, Technique.NAKED_PAIR_SECTION ->
                subset(R.string.hint_naked_pair, false)
            Technique.HIDDEN_PAIR_ROW, Technique.HIDDEN_PAIR_COLUMN, Technique.HIDDEN_PAIR_SECTION ->
                subset(R.string.hint_hidden_pair, true)
            Technique.NAKED_TRIPLE -> subset(R.string.hint_naked_triple, false)
            Technique.HIDDEN_TRIPLE -> subset(R.string.hint_hidden_triple, true)
            Technique.NAKED_QUAD -> subset(R.string.hint_naked_quad, false)
            Technique.HIDDEN_QUAD -> subset(R.string.hint_hidden_quad, true)
            Technique.POINTING_PAIR_TRIPLE_ROW, Technique.POINTING_PAIR_TRIPLE_COLUMN,
            Technique.ROW_BOX, Technique.COLUMN_BOX -> Pattern(
                if (units.first() >= 2 * n) R.string.hint_pointing else R.string.hint_claiming,
                text(R.string.hint_locked_look, v, unit(units.first())),
                text(R.string.hint_locked_reason, cells(support), unit(units.last()), v, unit(units.first())),
                region(units.take(1))
            )
            Technique.X_WING -> fish(R.string.hint_x_wing)
            Technique.SWORDFISH -> fish(R.string.hint_swordfish)
            Technique.JELLYFISH -> fish(R.string.hint_jellyfish)
            Technique.FINNED_X_WING -> fish(R.string.hint_finned_x_wing, true)
            Technique.XY_WING, Technique.XYZ_WING -> {
                val xy = t == Technique.XY_WING
                Pattern(
                    if (xy) R.string.hint_xy_wing else R.string.hint_xyz_wing,
                    text(R.string.hint_wing_look, first, cell(support[1]), last),
                    text(if (xy) R.string.hint_xy_reason else R.string.hint_xyz_reason,
                        first, digit(step.eliminations.first().value), cell(support[1]), last),
                    support.toSet()
                )
            }
            Technique.W_WING -> Pattern(
                R.string.hint_w_wing, text(R.string.hint_w_look, first, last),
                text(R.string.hint_w_reason, v, cell(support[1]), cell(support[2]), digit(step.symbols.last())),
                support.toSet()
            )
            Technique.SKYSCRAPER, Technique.TWO_STRING_KITE -> Pattern(
                if (t == Technique.SKYSCRAPER) R.string.hint_skyscraper else R.string.hint_kite,
                text(R.string.hint_short_look, v, unit(units[0]), unit(units[1])),
                text(R.string.hint_short_reason, cell(support[1]), cell(support[2]), v, first, last),
                region(units)
            )
            Technique.EMPTY_RECTANGLE -> Pattern(
                R.string.hint_rectangle,
                text(R.string.hint_locked_look, v, unit(units.first())),
                text(R.string.hint_rectangle_reason, v, cell(support[support.lastIndex - 1]), last),
                region(units.take(1))
            )
            Technique.COLOR_WRAP, Technique.COLOR_TRAP -> Pattern(
                if (t == Technique.COLOR_WRAP) R.string.hint_color_wrap else R.string.hint_color_trap,
                text(R.string.hint_color_look, v),
                if (t == Technique.COLOR_WRAP) text(R.string.hint_wrap_reason, unit(units.first()), v)
                else text(R.string.hint_trap_reason, v),
                support.toSet()
            )
            Technique.X_CHAIN -> chain(R.string.hint_x_chain)
            Technique.XY_CHAIN -> chain(R.string.hint_xy_chain)
            Technique.AIC -> chain(R.string.hint_aic)
            Technique.ALS_XZ -> Pattern(
                R.string.hint_als,
                text(R.string.hint_als_look, cells(support.take(step.supportSplit)), cells(support.drop(step.supportSplit))),
                text(R.string.hint_als_reason, v, digit(step.symbols.last())),
                support.toSet()
            )
        }
    }
}
