package com.kaajjo.libresudoku.ui.game.hint

import androidx.annotation.StringRes
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LinkKind
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.ui.components.board.BoardHint

internal data class HintFrame(val text: String, val board: BoardHint)

internal data class HintGuide(
    @StringRes val title: Int,
    val look: HintFrame,
    val reason: HintFrame,
    val move: HintFrame,
    @StringRes val action: Int,
    val links: List<HintFrame> = emptyList()
)

internal fun interface HintText {
    operator fun invoke(@StringRes id: Int, vararg args: Any): String
}

internal class HintGuideBuilder(
    type: GameType,
    private val grid: List<List<Cell>>,
    private val text: HintText
) {
    private val n = type.size
    private val topology = Topology.of(SudokuGeometry(n, type.sectionHeight, type.sectionWidth))

    private fun value(cell: Int) = grid[cell / n][cell % n].value
    private fun cell(index: Int) = "R${index / n + 1}C${index % n + 1}"
    private fun cells(indices: List<Int>) = indices.joinToString(", ", transform = ::cell)
    private fun digit(v: Int) = v.toString(16).uppercase()
    private fun digits(values: List<Int>) = values.joinToString(", ", transform = ::digit)
    private fun unit(index: Int): String {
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
        val region = peer?.let { topology.sharedUnit(target, it) } ?: topology.row[target]
        val look = BoardHint(region = topology.units[region].toSet())
        val reason = look.copy(support = hint.conflicts.toSet(), mistake = target)
        val explanation = if (peer == null) {
            text(R.string.hint_mismatch, digit(wrong), cell(target))
        } else {
            text(R.string.hint_duplicate, digit(wrong), cell(target), cell(peer))
        }
        return HintGuide(
            R.string.hint_wrong_value_title,
            HintFrame(text(R.string.hint_review, unit(region)), look),
            HintFrame(explanation, reason),
            HintFrame(text(R.string.hint_clear, digit(wrong), cell(target)), reason),
            R.string.hint_erase
        )
    }

    private fun cage(hint: SmartHint.CageRemainder): HintGuide {
        val target = hint.placement.cell
        val filled = hint.cells.filter { it != target }
        val look = BoardHint(region = hint.cells.toSet())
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

    private fun single(hint: SmartHint.Deduction): HintGuide {
        val step = hint.step
        val result = checkNotNull(hint.placement)
        val (target, v) = result
        val location = cell(target)
        val peers = topology.peers[target]
        val look: HintFrame
        val reason: HintFrame
        val title: Int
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
                val blockers = peers.filter { value(it) != 0 }.distinctBy(::value)
                val excluded = hint.priorEliminations.filter { it.cell == target }.map { it.value }
                val explanation = if (excluded.isEmpty()) {
                    text(R.string.hint_single_reason, digits(blockers.map(::value).sorted()))
                } else {
                    text(R.string.hint_single_reduced, location, digits(excluded))
                }
                reason = HintFrame(explanation, look.board.copy(region = peers.toSet(), support = blockers.toSet()))
            }
            else -> {
                title = R.string.hint_hidden_single_title
                val u = step.units.single()
                val region = topology.units[u].toSet()
                look = HintFrame(text(R.string.hint_hidden_look, digit(v), unit(u)), BoardHint(region = region))
                val others = region.filter { value(it) == 0 && it != target }
                val blockers = others.mapNotNull { c -> topology.peers[c].firstOrNull { value(it) == v } }.toSet()
                val excluded = others.filter { c -> Candidate(c, v) in hint.priorEliminations }
                val why = when {
                    others.isEmpty() -> text(R.string.hint_last_look, unit(u))
                    excluded.isEmpty() -> text(R.string.hint_hidden_reason, digit(v))
                    else -> text(R.string.hint_hidden_reduced, digit(v), cells(excluded))
                }
                reason = HintFrame(why, look.board.copy(support = blockers, blocked = others.toSet()))
            }
        }
        return HintGuide(title, look, reason, place(result, reason.board), R.string.hint_enter)
    }

    private fun deduction(hint: SmartHint.Deduction): HintGuide {
        val step = hint.step
        if (hint.placement != null && step.technique != Technique.AIC) return single(hint)
        val pattern = pattern(step)
        val evidence = evidence(hint)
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
            chainLinks(step)
        )
    }

    private fun elimination(hint: SmartHint.Deduction, board: BoardHint): HintFrame {
        val changes = hint.removals.groupBy({ it.value }, { it.cell })
        val detail = changes.entries.joinToString("\n") { (v, targets) ->
            text(R.string.hint_remove_from, digit(v), cells(targets))
        }
        val affected = hint.removals.map { it.cell }.toSet()
        val candidates = affected.flatMap { c -> hint.candidates[c].map { Candidate(c, it) } }
        return HintFrame(
            text(R.string.hint_eliminate, detail),
            board.copy(
                candidates = board.candidates + candidates,
                removals = hint.removals.toSet(),
                focus = affected,
                links = emptyList()
            )
        )
    }

    private fun evidence(hint: SmartHint.Deduction): BoardHint {
        val step = hint.step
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
        return BoardHint(
            support = support.toSet(), candidates = candidates, primary = primary, secondary = secondary,
            links = step.links, isolatedDigit = step.symbols.singleOrNull()
        )
    }

    private fun chainLinks(step: LogicalStep): List<HintFrame> {
        if (step.links.size < 2 || step.colors.isNotEmpty()) return emptyList()
        return step.links.map { link ->
            val from = link.from
            val to = link.to
            val strong = link.kind == LinkKind.STRONG
            val line = if (link.unit == -1) {
                val id = if (strong) R.string.hint_cell_strong else R.string.hint_cell_weak
                text(id, cell(from.cell), digit(from.value), digit(to.value))
            } else {
                val id = if (strong) R.string.hint_unit_strong else R.string.hint_unit_weak
                text(id, unit(link.unit), digit(from.value), cell(from.cell), cell(to.cell))
            }
            val marked = setOf(from, to)
            HintFrame(line, BoardHint(
                region = if (link.unit == -1) setOf(from.cell) else topology.units[link.unit].toSet(),
                candidates = marked,
                isolatedDigit = from.value.takeIf { it == to.value },
                primary = setOf(if (strong) to else from),
                removals = setOf(if (strong) from else to),
                links = listOf(link)
            ))
        }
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
                text(R.string.hint_locked_reason, cells(support), unit(units.last()), v),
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
