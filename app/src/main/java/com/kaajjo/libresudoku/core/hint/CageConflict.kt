package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LogicalState

class CageConflict internal constructor(
    val cells: List<Int>,
    val total: Int,
    val reason: Reason
) {
    sealed interface Reason {
        data class Duplicate(val other: Int) : Reason
        data object WrongTotal : Reason
        data class OutsideRange(val bound: List<Int>) : Reason
        data class LastBlocked(val cell: Int, val blocker: Int) : Reason
        data class NoAssignment(val candidates: Set<Candidate>) : Reason
    }
}

internal fun CageRegion.conflict(state: LogicalState, entry: Candidate): CageConflict? {
    fun conflict(reason: CageConflict.Reason) = CageConflict(cells, total, reason)

    val duplicate = cells.firstOrNull { it != entry.cell && state.board[it] == entry.value }
    if (duplicate != null) return conflict(CageConflict.Reason.Duplicate(duplicate))

    val filled = cells.map(state.board::get).filter { it != 0 }
    val count = cells.size - filled.size
    val remaining = total - filled.sum()
    if (count == 0) return if (remaining == 0) null else conflict(CageConflict.Reason.WrongTotal)

    val unused = (1..state.n).filterNot { it in filled }
    val minimum = unused.take(count)
    val maximum = unused.takeLast(count)
    if (remaining < minimum.sum()) return conflict(CageConflict.Reason.OutsideRange(minimum))
    if (remaining > maximum.sum()) return conflict(CageConflict.Reason.OutsideRange(maximum))

    if (count == 1) {
        val last = cells.single { state.board[it] == 0 }
        val blocker = cells.firstOrNull { state.board[it] == remaining }
            ?: state.topology.peers[last].firstOrNull { state.board[it] == remaining }
            ?: return null
        return conflict(CageConflict.Reason.LastBlocked(last, blocker))
    }

    val result = analyze(state.n, state.control, state.board::get, state.masks::get)
    if (result.combinations.isNotEmpty()) return null
    return conflict(CageConflict.Reason.NoAssignment(result.candidates()))
}
