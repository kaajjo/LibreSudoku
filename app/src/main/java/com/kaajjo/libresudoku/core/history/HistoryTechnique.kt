package com.kaajjo.libresudoku.core.history

import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.hint.SmartHint

/**
 * Technique used by an applied hint, independent of the display language
 *
 * @property key identifier shared by saved moves and backups
 */
sealed class HistoryTechnique(val key: String) {
    /**
     * A technique shared with the puzzle rater
     *
     * @property technique rule that produced the logical step
     */
    data class Logical(val technique: Technique) : HistoryTechnique(technique.name)

    /**
     * Deduction from the sum and possible combinations of a Killer cage
     */
    data object Cage : HistoryTechnique("CAGE")

    /**
     * Placement that determined the order of the last two digits in a cage
     */
    data object CagePair : HistoryTechnique("CAGE_PAIR")

    /**
     * Elimination proved by following an assumption to a contradiction
     */
    data object Forcing : HistoryTechnique("FORCING_CHAIN")

    /**
     * Key retained when a move comes from a version with an unfamiliar technique
     *
     * @property originalKey unmodified identifier for subsequent saves
     */
    data class Unknown(val originalKey: String) : HistoryTechnique(originalKey)

    companion object {
        /**
         * Identifies an applied hint while the original empty cells are still known
         *
         * @param hint deduction accepted by the player
         * @param before position before applying the hint
         * @return technique to record with the move
         */
        fun from(hint: SmartHint.Deduction, before: Position): HistoryTechnique = when (val proof = hint.step) {
            is LogicalStep -> Logical(proof.technique)
            is ForcingChain -> Forcing
            is CageStep -> if (hint.placement != null && proof.cells.count { before.value(it) == 0 } == 2) {
                CagePair
            } else {
                Cage
            }
        }

        /**
         * Decodes a stored technique without discarding unknown identifiers
         *
         * @param key identifier from the saved move
         * @return recorded technique or an [Unknown] value
         */
        fun fromKey(key: String): HistoryTechnique = when (key) {
            Cage.key -> Cage
            CagePair.key -> CagePair
            Forcing.key -> Forcing
            else -> Technique.entries.find { it.name == key }?.let(::Logical) ?: Unknown(key)
        }
    }
}
