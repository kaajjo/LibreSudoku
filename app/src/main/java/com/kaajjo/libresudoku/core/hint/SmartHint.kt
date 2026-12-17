package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.Blockage
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.ForcingChain
import com.kaajjo.libresudoku.core.generator.rating.LogicalMove

sealed interface SmartHint {
    data class Correction(
        val wrong: Candidate,
        val conflicts: List<Int>,
        val blockage: Blockage? = null,
        val refutation: Refutation? = null
    ) : SmartHint

    class Refutation(val chain: ForcingChain, val candidates: List<List<Int>>)

    data class CageRemainder(
        val cells: List<Int>,
        val sum: Int,
        val placement: Candidate,
        val pairCandidates: List<Candidate> = emptyList()
    ) : SmartHint

    class Deduction(
        val step: LogicalMove,
        val candidates: List<List<Int>>,
        val priorSteps: List<LogicalMove>
    ) : SmartHint {
        val placement = step.placements.singleOrNull()
        val priorEliminations get() = priorSteps.flatMap { it.eliminations }

        // Peer propagation belongs to normal number input and its auto-erase preference
        val removals = if (placement == null) step.eliminations else emptyList()

        /** Restore the candidates just before an earlier elimination, without saving a board per step */
        fun earlier(index: Int): Deduction {
            val earlier = priorSteps[index]
            val restored = candidates.toMutableList()
            for (i in index..priorSteps.lastIndex) {
                for ((cell, value) in priorSteps[i].eliminations) {
                    restored[cell] = (restored[cell] + value).sorted()
                }
            }
            return Deduction(earlier, restored, priorSteps.take(index))
        }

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
