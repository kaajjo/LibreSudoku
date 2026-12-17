package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep

sealed interface SmartHint {
    data class Correction(val wrong: Candidate, val conflicts: List<Int>) : SmartHint

    data class CageRemainder(
        val cells: List<Int>,
        val sum: Int,
        val placement: Candidate
    ) : SmartHint

    class Deduction(
        val step: LogicalStep,
        val candidates: List<List<Int>>,
        val priorEliminations: List<Candidate>
    ) : SmartHint {
        val placement = step.placements.singleOrNull()

        // Peer propagation belongs to normal number input and its auto-erase preference
        val removals = if (placement == null) step.eliminations else emptyList()

        fun updateNotes(notes: List<Note>): List<Note> {
            val n = step.boardSize
            val removed = removals.groupBy({ it.cell }, { it.value })
            val result = notes.filterNot { it.value in removed[it.row * n + it.col].orEmpty() }.toMutableList()
            for ((cell, digits) in removed) {
                val remaining = candidates[cell] - digits.toSet()
                if (result.none { it.row * n + it.col == cell && it.value in remaining }) {
                    remaining.forEach { result += Note(cell / n, cell % n, it) }
                }
            }
            return result
        }
    }

    enum class Unavailable : SmartHint { COMPLETE, INVALID, CHECK_ENTRIES, FILTERED, STALLED, LIMIT }
}
