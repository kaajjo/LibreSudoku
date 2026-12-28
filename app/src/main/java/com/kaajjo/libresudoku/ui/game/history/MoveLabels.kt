package com.kaajjo.libresudoku.ui.game.history

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.components.board.digitLabel

/**
 * Labels a position in the move list
 *
 * @param id move ID, with zero marking the root
 * @return localized starting position or move number
 */
internal fun Resources.moveTitle(id: Int) = if (id == 0) getString(R.string.move_history_start)
    else getString(R.string.move_history_move, id)

internal val MoveNode.isHint get() =
    kind == MoveKind.REVEAL || kind == MoveKind.CORRECTION || kind == MoveKind.DEDUCTION

private const val CAGE = "CAGE"
private const val CAGE_PAIR = "CAGE_PAIR"
private const val FORCING_CHAIN = "FORCING_CHAIN"

/**
 * Identifies the technique using the position before the hint was applied
 *
 * @param before position shown in the hint walkthrough
 * @return language-independent technique key for storage
 */
internal fun SmartHint.Deduction.historyTechnique(before: Position): String = when (val proof = step) {
    is LogicalStep -> proof.technique.name
    is ForcingChain -> FORCING_CHAIN
    is CageStep -> if (placement != null && proof.cells.count { before.value(it) == 0 } == 2) CAGE_PAIR else CAGE
}

/**
 * Describes the action that produced a position, including any applied hint
 *
 * @param tree history containing the move and its parent
 * @param node move to describe
 * @return localized description of the change
 */
internal fun Resources.describeMove(tree: HistoryTree, node: MoveNode): String {
    val parent = node.parent ?: return getString(R.string.move_history_start)
    val before = tree.nodes.getValue(parent).position
    val after = node.position
    val changed = before.differences(after)
    fun cell(i: Int) = "R${i / after.size + 1}C${i % after.size + 1}"
    val entry = changed.firstOrNull { before.value(it) != after.value(it) }
    val action = when {
        entry != null && after.value(entry) != 0 -> "${cell(entry)} = ${digitLabel(after.value(entry))}"
        entry != null -> getString(R.string.move_history_erase, digitLabel(before.value(entry)), cell(entry))
        changed.size == 1 -> {
            val i = changed.single()
            val bits = before.mask(i) xor after.mask(i)
            val delta = (1..after.size).mapNotNull { digit ->
                val bit = 1 shl (digit - 1)
                if (bits and bit == 0) null
                else (if (after.mask(i) and bit == 0) "−" else "+") + digitLabel(digit)
            }.joinToString(" ")
            getString(R.string.move_history_note, delta, cell(i))
        }
        else -> getString(R.string.move_history_notes)
    }
    val hint = when (node.kind) {
        MoveKind.START, MoveKind.INPUT -> return action
        MoveKind.COMPUTE_NOTES -> return getString(R.string.move_history_compute)
        MoveKind.CLEAR_NOTES -> return getString(R.string.move_history_clear)
        MoveKind.REVEAL -> R.string.move_history_reveal
        MoveKind.CORRECTION -> R.string.move_history_correction
        MoveKind.DEDUCTION -> techniqueTitle(node.technique)
    }
    return getString(R.string.move_history_change, getString(hint), action)
}

@StringRes
private fun techniqueTitle(key: String?): Int {
    if (key == CAGE) return R.string.hint_cage
    if (key == CAGE_PAIR) return R.string.hint_cage_pair
    if (key == FORCING_CHAIN) return R.string.hint_forcing
    return when (Technique.entries.find { it.name == key }) {
        null -> R.string.hint_title
        Technique.SINGLE -> R.string.hint_naked_single_title
        Technique.FULL_HOUSE -> R.string.hint_full_house_group_title
        Technique.HIDDEN_SINGLE_ROW, Technique.HIDDEN_SINGLE_COLUMN,
        Technique.HIDDEN_SINGLE_SECTION -> R.string.hint_hidden_single_title
        Technique.NAKED_PAIR_ROW, Technique.NAKED_PAIR_COLUMN, Technique.NAKED_PAIR_SECTION -> R.string.hint_naked_pair
        Technique.HIDDEN_PAIR_ROW, Technique.HIDDEN_PAIR_COLUMN, Technique.HIDDEN_PAIR_SECTION -> R.string.hint_hidden_pair
        Technique.NAKED_TRIPLE -> R.string.hint_naked_triple
        Technique.HIDDEN_TRIPLE -> R.string.hint_hidden_triple
        Technique.NAKED_QUAD -> R.string.hint_naked_quad
        Technique.HIDDEN_QUAD -> R.string.hint_hidden_quad
        Technique.POINTING_PAIR_TRIPLE_ROW, Technique.POINTING_PAIR_TRIPLE_COLUMN -> R.string.hint_pointing
        Technique.ROW_BOX, Technique.COLUMN_BOX -> R.string.hint_claiming
        Technique.X_WING -> R.string.hint_x_wing
        Technique.SWORDFISH -> R.string.hint_swordfish
        Technique.JELLYFISH -> R.string.hint_jellyfish
        Technique.FINNED_X_WING -> R.string.hint_finned_x_wing
        Technique.XY_WING -> R.string.hint_xy_wing
        Technique.XYZ_WING -> R.string.hint_xyz_wing
        Technique.W_WING -> R.string.hint_w_wing
        Technique.SKYSCRAPER -> R.string.hint_skyscraper
        Technique.TWO_STRING_KITE -> R.string.hint_kite
        Technique.EMPTY_RECTANGLE -> R.string.hint_rectangle
        Technique.COLOR_WRAP -> R.string.hint_color_wrap
        Technique.COLOR_TRAP -> R.string.hint_color_trap
        Technique.X_CHAIN -> R.string.hint_x_chain
        Technique.XY_CHAIN -> R.string.hint_xy_chain
        Technique.AIC -> R.string.hint_aic
        Technique.ALS_XZ -> R.string.hint_als
    }
}
