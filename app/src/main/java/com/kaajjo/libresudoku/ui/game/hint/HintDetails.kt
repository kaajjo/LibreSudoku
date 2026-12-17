package com.kaajjo.libresudoku.ui.game.hint

import androidx.annotation.StringRes
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.InferenceLink
import com.kaajjo.libresudoku.core.generator.rating.LinkKind
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.ui.components.board.BoardHint

internal data class HintDetails(@StringRes val action: Int, val pages: List<HintFrame>)

internal fun HintGuideBuilder.patternDetails(
    hint: SmartHint.Deduction,
    step: LogicalStep,
    board: BoardHint
): HintDetails? {
    return when (step.technique) {
        Technique.XY_WING, Technique.XYZ_WING, Technique.W_WING ->
            HintDetails(R.string.hint_cases, wingCases(hint, step))
        Technique.X_WING, Technique.FINNED_X_WING ->
            HintDetails(R.string.hint_cases, xWingCases(step, board))
        Technique.SWORDFISH, Technique.JELLYFISH ->
            HintDetails(R.string.hint_check_groups, fishLines(step))
        Technique.EMPTY_RECTANGLE -> HintDetails(R.string.hint_cases, rectangleCases(step))
        Technique.COLOR_TRAP, Technique.COLOR_WRAP -> HintDetails(R.string.hint_check_pairs, colorPairs(step, board))
        Technique.ALS_XZ -> HintDetails(R.string.hint_check_groups, almostLockedSets(step, board))
        else -> chainLinks(step).takeIf { it.isNotEmpty() }?.let { HintDetails(R.string.hint_follow, it) }
    }
}

private fun HintGuideBuilder.xWingCases(step: LogicalStep, board: BoardHint): List<HintFrame> {
    val (first, second, coverA, coverB) = step.units
    val covers = topology.units[coverA].toSet() + topology.units[coverB].toSet()
    val corners = board.primary
    val fins = board.secondary
    val v = digit(step.value)
    val other = corners.filter { it.cell in topology.units[second] }
    val diagonals = corners.filter { it.cell in topology.units[first] }.map { start ->
        // Only the opposite corner survives in the second row or column
        val line = if (start.cell in topology.units[coverA]) coverA else coverB
        val blocked = other.single { it.cell in topology.units[line] }
        val forced = other.single { it != blocked }
        val why = text(R.string.hint_diagonal, v, cell(start.cell), cell(blocked.cell), unit(second), cell(forced.cell))
        HintFrame(
            if (fins.isEmpty()) why else text(R.string.hint_without_fin, v, cells(fins.map { it.cell }), why),
            BoardHint(
                region = covers,
                candidates = corners + fins,
                isolatedDigit = step.value,
                focus = setOf(start.cell),
                secondary = fins,
                primary = setOf(start, forced),
                removals = corners - start - forced + fins
            ),
            R.string.hint_case_title
        )
    }
    if (fins.isEmpty()) return diagonals
    val box = step.units.last()
    return diagonals + HintFrame(
        text(R.string.hint_with_fin, v, unit(box)),
        BoardHint(
            region = topology.units[box].toSet(),
            candidates = corners + fins,
            isolatedDigit = step.value,
            secondary = fins
        ),
        R.string.hint_case_title
    )
}

private fun HintGuideBuilder.fishLines(step: LogicalStep): List<HintFrame> {
    return step.units.take(step.units.size / 2).map { line ->
        val region = topology.units[line].toSet()
        val positions = step.supportCells.filter { it in region }
        val marks = positions.map { Candidate(it, step.value) }.toSet()
        HintFrame(
            text(R.string.hint_fish_line, digit(step.value), unit(line), cells(positions)),
            BoardHint(region = region, candidates = marks, isolatedDigit = step.value, primary = marks),
            if (step.technique == Technique.SWORDFISH) R.string.hint_swordfish else R.string.hint_jellyfish
        )
    }
}

private fun HintGuideBuilder.rectangleCases(step: LogicalStep): List<HintFrame> {
    val (box, row, column) = step.units
    val (p, q) = step.links.single()
    val blockedLine = if (p.cell in topology.units[row]) row else column
    val remainingLine = if (blockedLine == row) column else row
    val otherLine = topology.sharedUnit(q.cell, step.eliminations.single().cell)
    val inside = step.supportCells.dropLast(2).map { Candidate(it, step.value) }.toSet()
    val blocked = inside.filter { it.cell in topology.units[blockedLine] }.toSet()
    val v = digit(step.value)
    val pair = BoardHint(candidates = setOf(p, q), links = step.links, isolatedDigit = step.value)
    return listOf(
        HintFrame(
            text(R.string.hint_rectangle_box, v, cell(p.cell), unit(box), unit(remainingLine)),
            pair.copy(
                region = topology.units[box].toSet() + topology.units[remainingLine].toSet(),
                candidates = pair.candidates + inside,
                secondary = setOf(p),
                removals = blocked + q,
                primary = inside - blocked
            ),
            R.string.hint_case_title
        ),
        HintFrame(
            text(R.string.hint_rectangle_line, v, cell(q.cell), unit(otherLine)),
            pair.copy(
                region = topology.units[otherLine].toSet(),
                secondary = setOf(q),
                removals = setOf(p)
            ),
            R.string.hint_case_title
        )
    )
}

private fun HintGuideBuilder.wingCases(hint: SmartHint.Deduction, step: LogicalStep): List<HintFrame> {
    val support = step.supportCells

    fun forcedWing(assumption: Candidate, wing: Int): HintFrame {
        val shared = topology.sharedUnit(assumption.cell, wing)
        val blocked = Candidate(wing, assumption.value)
        val forced = Candidate(wing, step.eliminations.first().value)
        return HintFrame(
            text(
                R.string.hint_wing_case,
                cell(assumption.cell), digit(assumption.value), cell(wing), unit(shared), digit(forced.value)
            ),
            BoardHint(
                region = topology.units[shared].toSet(),
                candidates = setOf(assumption, blocked, forced),
                secondary = setOf(assumption),
                removals = setOf(blocked),
                primary = setOf(forced),
                links = listOf(InferenceLink(assumption, blocked, LinkKind.WEAK, shared))
            ),
            R.string.hint_case_title
        )
    }

    return when (step.technique) {
        Technique.XY_WING, Technique.XYZ_WING -> {
            val pivot = support.first()
            val common = step.eliminations.first().value
            hint.candidates[pivot].map { v ->
                val assumption = Candidate(pivot, v)
                if (v == common) {
                    HintFrame(
                        text(R.string.hint_xyz_case, cell(pivot), digit(common)),
                        BoardHint(
                            region = support.toSet(),
                            candidates = setOf(assumption),
                            secondary = setOf(assumption),
                            isolatedDigit = common
                        ),
                        R.string.hint_case_title
                    )
                } else {
                    val wing = support.drop(1).single { v in hint.candidates[it] }
                    forcedWing(assumption, wing)
                }
            }
        }
        Technique.W_WING -> {
            val link = step.links.single()
            listOf(forcedWing(link.from, support.first()), forcedWing(link.to, support.last()))
        }
        else -> emptyList()
    }
}

private fun HintGuideBuilder.colorPairs(step: LogicalStep, board: BoardHint): List<HintFrame> {
    // The coloring witness branches, so each pair keeps its original two shapes
    return step.links.map { link ->
        val pair = setOf(link.from, link.to)
        HintFrame(
            text(R.string.hint_color_pair, digit(step.value), unit(link.unit), cell(link.from.cell), cell(link.to.cell)),
            BoardHint(
                region = topology.units[link.unit].toSet(),
                candidates = pair,
                isolatedDigit = step.value,
                primary = pair.intersect(board.primary),
                secondary = pair.intersect(board.secondary),
                links = listOf(link)
            ),
            R.string.hint_color_pair_title
        )
    }
}

private fun HintGuideBuilder.almostLockedSets(step: LogicalStep, board: BoardHint): List<HintFrame> {
    val (x, z) = step.symbols
    val groups = listOf(board.primary, board.secondary)
    val locked = groups.mapIndexed { index, group ->
        val excluded = group.filter { it.value == z }.toSet()
        val remaining = (group - excluded).map { it.value }.distinct().sorted()
        val positions = group.map { it.cell }.distinct()
        HintFrame(
            text(R.string.hint_als_without, cells(positions), digit(z), digits(remaining)),
            BoardHint(
                region = topology.units[step.units[index]].toSet(),
                support = positions.toSet(),
                primary = group.intersect(board.primary),
                secondary = group.intersect(board.secondary),
                candidates = group,
                removals = excluded
            ),
            R.string.hint_als
        )
    }
    val (first, second) = groups.map { group -> group.filter { it.value == x }.toSet() }
    return locked + HintFrame(
        text(R.string.hint_als_link, digit(x), digit(z)),
        BoardHint(
            candidates = first + second,
            isolatedDigit = x,
            primary = first,
            secondary = second,
            links = weakLinks(first, second)
        ),
        R.string.hint_als
    )
}

internal fun HintGuideBuilder.weakLinks(from: Collection<Candidate>, to: Collection<Candidate>): List<InferenceLink> {
    if (from.size * to.size > 6) return emptyList()
    return to.flatMap { target ->
        from.map { source ->
            InferenceLink(source, target, LinkKind.WEAK, topology.sharedUnit(source.cell, target.cell))
        }
    }
}

private fun HintGuideBuilder.chainLinks(step: LogicalStep): List<HintFrame> {
    if (step.links.size < 2) return emptyList()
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
