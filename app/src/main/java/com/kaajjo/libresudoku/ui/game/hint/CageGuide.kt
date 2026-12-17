package com.kaajjo.libresudoku.ui.game.hint

import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.hint.CageConflict
import com.kaajjo.libresudoku.core.hint.CageConflict.Reason
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.ui.components.board.BoardHint

internal fun HintGuideBuilder.cageCorrection(entry: Candidate, conflict: CageConflict): HintGuide {
    val look = BoardHint(region = conflict.cells.toSet())
    val filled = conflict.cells.filter { value(it) != 0 }
    val empty = look.region - filled.toSet()
    val numbers = filled.map(::value)
    val left = conflict.total - numbers.sum()
    val subtraction = "${conflict.total} − ${numbers.sum()} = $left"
    val wrong = digit(entry.value)
    val target = cell(entry.cell)
    val board = look.copy(support = filled.toSet() - entry.cell, focus = empty, mistake = entry.cell)
    fun addition(values: List<Int>) = if (values.size == 1) values.single().toString()
        else values.joinToString(" + ") + " = " + values.sum()

    val reason = when (val issue = conflict.reason) {
        is Reason.Duplicate -> HintFrame(
            text(R.string.hint_cage_repeat, wrong, target, cell(issue.other)),
            board.copy(support = setOf(issue.other), focus = emptySet())
        )
        Reason.WrongTotal -> HintFrame(
            text(R.string.hint_cage_wrong_total, wrong, target, addition(numbers), conflict.total), board
        )
        is Reason.OutsideRange -> HintFrame(
            text(
                if (left < issue.bound.sum()) R.string.hint_cage_minimum else R.string.hint_cage_maximum,
                wrong, target, subtraction, addition(issue.bound)
            ),
            board
        )
        is Reason.LastBlocked -> HintFrame(
            text(R.string.hint_cage_last_blocked, cell(issue.cell), subtraction, digit(left), cell(issue.blocker)),
            board.copy(support = (board.support + issue.blocker) - entry.cell)
        )
        is Reason.NoAssignment -> HintFrame(
            text(R.string.hint_cage_impossible, wrong, target, subtraction),
            board.copy(candidates = issue.candidates)
        )
    }
    return HintGuide(
        R.string.hint_wrong_value_title,
        HintFrame(text(R.string.hint_cage_check, conflict.total), look),
        reason,
        HintFrame(text(R.string.hint_clear, wrong, target), look.copy(mistake = entry.cell)),
        R.string.hint_erase
    )
}

internal fun HintGuideBuilder.cageGuide(hint: SmartHint.Deduction, step: CageStep): HintGuide {
    val filled = step.cells.filter { value(it) != 0 }
    val empty = step.cells - filled.toSet()
    val look = BoardHint(region = step.cells.toSet())
    val placement = hint.placement
    if (placement != null && empty.size == 1) {
        val reason = look.copy(support = filled.toSet(), focus = setOf(placement.cell))
        val explanation = if (filled.isEmpty()) text(R.string.hint_cage_one, step.total)
            else text(R.string.hint_cage_subtract, step.total, filled.sumOf(::value))
        return HintGuide(
            R.string.hint_cage,
            HintFrame(text(R.string.hint_cage_look, step.total), look),
            HintFrame(explanation, reason),
            place(placement, reason),
            R.string.hint_enter
        )
    }
    if (placement != null && empty.size == 2) {
        val target = placement.cell
        val partner = empty.single { it != target }
        fun options(index: Int) = digits(step.candidates.filter { it.cell == index }.map { it.value })
        val reason = look.copy(support = filled.toSet(), candidates = step.candidates)
        val other = Candidate(partner, step.remaining - placement.value)
        return HintGuide(
            R.string.hint_cage_pair,
            HintFrame(text(R.string.hint_cage_pair_look, step.total), look),
            HintFrame(
                text(
                    R.string.hint_cage_pair_reason, step.remaining,
                    cell(target), options(target), cell(partner), options(partner)
                ),
                reason
            ),
            HintFrame(
                text(
                    R.string.hint_cage_pair_move, placement.value, other.value,
                    step.remaining, digit(placement.value), cell(target)
                ),
                reason.copy(placement = placement, primary = setOf(other))
            ),
            R.string.hint_enter
        )
    }

    val reason = cageReason(step, placement)
    val move = if (placement != null) place(placement, reason.board) else elimination(hint, reason.board)
    return HintGuide(
        R.string.hint_cage,
        HintFrame(text(R.string.hint_cage_sets_look, step.total), look),
        reason, move,
        if (placement != null) R.string.hint_enter else R.string.hint_update_notes
    )
}

internal fun HintGuideBuilder.cageReason(step: CageStep, placement: Candidate?): HintFrame {
    val options = step.combinations.flatten().toSet()
    val support = step.cells.filterTo(mutableSetOf()) { value(it) != 0 }
    val sums = step.combinations.joinToString("\n") { numbers ->
        numbers.joinToString(" + ") + " = " + step.remaining
    }
    val intro = if (step.remaining == step.total) "" else {
        "${step.total} − ${step.total - step.remaining} = ${step.remaining}\n"
    }
    val prompt = if (placement == null) {
        text(R.string.hint_cage_sets_exclude)
    } else {
        val possible = step.candidates.filter { it.cell == placement.cell }.map { it.value }
        val missing = options - possible.toSet()
        if (missing.isNotEmpty() && possible.count { it in options } == 1) {
            missing.mapNotNullTo(support) { v -> topology.peers[placement.cell].firstOrNull { value(it) == v } }
            text(R.string.hint_cage_sets_blocked, cell(placement.cell), digits(missing.sorted()))
        } else {
            text(R.string.hint_cage_sets_choose, cell(placement.cell))
        }
    }
    return HintFrame(
        intro + text(
            if (step.combinations.size == 1) R.string.hint_cage_one_set else R.string.hint_cage_sets_reason,
            sums, prompt
        ),
        BoardHint(
            region = step.cells.toSet(),
            support = support,
            candidates = step.candidates,
            primary = step.viable,
            focus = setOfNotNull(placement?.cell)
        )
    )
}
