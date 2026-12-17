package com.kaajjo.libresudoku.ui.game.hint

import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.generator.rating.Blockage
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.ui.components.board.BoardHint

internal fun HintGuideBuilder.forcingGuide(hint: SmartHint.Deduction, proof: ForcingChain, move: HintFrame): HintGuide {
    val target = proof.assumption.cell
    val candidates = hint.candidates[target].map { Candidate(target, it) }.toSet()
    val pages = forcingPages(proof, hint.candidates)
    return HintGuide(
        R.string.hint_forcing,
        HintFrame(
            text(R.string.hint_forcing_look, cell(target)),
            BoardHint(focus = setOf(target), candidates = candidates)
        ),
        pages.last().copy(title = null),
        move,
        R.string.hint_update_notes,
        HintDetails(R.string.hint_follow, pages)
    )
}

internal fun HintGuideBuilder.forcingReview(hint: SmartHint.Deduction, proof: ForcingChain): HintFrame {
    val pages = forcingPages(proof, hint.candidates)
    val conclusion = pages.last()
    return HintFrame(
        pages.joinToString("\n\n") { it.text },
        conclusion.board.copy(removals = setOf(proof.assumption)),
        R.string.hint_forcing
    )
}

internal fun HintGuideBuilder.forcingPages(
    proof: ForcingChain,
    candidates: List<List<Int>>,
    entered: Boolean = false
): List<HintFrame> {
    val assumed = proof.assumption
    val start = cell(assumed.cell)
    val v = digit(assumed.value)
    val pages = mutableListOf<HintFrame>()
    val placed = linkedSetOf(assumed)

    fun overlay() = BoardHint(
        hypothetical = true,
        candidates = if (entered) placed - assumed else placed.toSet(),
        secondary = if (entered) emptySet() else setOf(assumed),
        mistake = assumed.cell.takeIf { entered }
    )

    fun otherEmptyCells(region: Set<Int>) = region.filter { index ->
        value(index) == 0 && placed.none { it.cell == index }
    }.toSet()

    pages += HintFrame(
        text(if (entered) R.string.hint_forcing_keep else R.string.hint_forcing_start, start, v),
        overlay(),
        R.string.hint_case_title
    )
    for (step in proof.steps) {
        val forced = step.placements.single()
        placed += forced
        val current = overlay().copy(primary = setOf(forced), focus = setOf(forced.cell))
        val group = step.units.singleOrNull()
        if (group == null) {
            val peers = topology.peers[forced.cell]
            val before = candidates[forced.cell]
            val causes = placed.filter { it.cell in peers && it.value in before }
            val reason = when (causes.size) {
                0 -> text(R.string.hint_forcing_only, cell(forced.cell), digit(forced.value))
                1 -> text(
                    R.string.hint_forcing_peer, cell(forced.cell), digits(before),
                    digit(causes.single().value), cell(causes.single().cell), digit(forced.value)
                )
                else -> text(
                    R.string.hint_forcing_peers, cell(forced.cell), digits(before),
                    cells(causes.map { it.cell }), digit(forced.value)
                )
            }
            pages += HintFrame(
                reason,
                current.copy(
                    region = peers.toSet(),
                    support = causes.map { it.cell }.toSet()
                ),
                R.string.hint_naked_single_title
            )
        } else {
            val region = topology.units[group].toSet()
            val before = region.filter { forced.value in candidates[it] }
            val why = if (before.size <= 1) {
                text(R.string.hint_forcing_position, digit(forced.value), unit(group), cell(forced.cell))
            } else {
                text(R.string.hint_forcing_places, digit(forced.value), unit(group), cells(before), cell(forced.cell))
            }
            pages += HintFrame(
                why,
                current.copy(region = region, blocked = otherEmptyCells(region)),
                if (step.technique == Technique.FULL_HOUSE) R.string.hint_full_house_group_title
                else R.string.hint_hidden_single_title
            )
        }
    }

    pages += when (val blocked = proof.blockage) {
        is Blockage.NoCandidates -> HintFrame(
            text(R.string.hint_forcing_cell, v, start, cell(blocked.cell)),
            overlay().copy(region = topology.peers[blocked.cell].toSet(), focus = setOf(blocked.cell)),
            R.string.hint_forcing_end
        )
        is Blockage.NoPosition -> {
            val region = topology.units[blocked.unit].toSet()
            HintFrame(
                text(R.string.hint_forcing_group, v, start, digit(blocked.value), unit(blocked.unit)),
                overlay().copy(region = region, blocked = otherEmptyCells(region)),
                R.string.hint_forcing_end
            )
        }
    }
    return pages
}
