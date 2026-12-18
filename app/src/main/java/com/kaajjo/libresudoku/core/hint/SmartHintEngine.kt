package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.BasicTechniques
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationControl
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.ForcingChains
import com.kaajjo.libresudoku.core.generator.rating.LogicTier
import com.kaajjo.libresudoku.core.generator.rating.LogicalMove
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.QqWingLogicalRater
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.blockageAfter
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.hint.SmartHint.Unavailable
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType

class SmartHintEngine(private val limits: EvaluationLimits = EvaluationLimits()) {
    private val rater = QqWingLogicalRater(limits)

    fun find(
        type: GameType,
        board: List<List<Cell>>,
        solution: List<List<Cell>>,
        notes: List<Note> = emptyList(),
        settings: HintSettings = HintSettings(),
        selected: Cell? = null,
        cages: List<Cage> = emptyList(),
        checkpoint: () -> Unit = {}
    ): SmartHint {
        checkpoint()
        val n = type.size
        if (type == GameType.Unspecified || board.size != n || solution.size != n ||
            board.any { it.size != n } || solution.any { it.size != n }
        ) return Unavailable.INVALID

        val topology = Topology.of(SudokuGeometry(n, type.sectionHeight, type.sectionWidth))
        val state = LogicalState(topology, EvaluationControl(limits, checkpoint))
        val input = IntArray(n * n) { board[it / n][it % n].value }
        val answer = IntArray(n * n) { solution[it / n][it % n].value }
        val focus = selected?.takeIf { it.row in 0 until n && it.col in 0 until n }
            ?.let { it.row * n + it.col }

        // A bad save or conflicting clue must never lead to a suggestion to erase a given
        if (input.any { it !in 0..n } || answer.any { it == 0 } || !state.initialize(answer)) return Unavailable.INVALID
        val wrong = input.indices.filter { input[it] != 0 && input[it] != answer[it] }
        if (input.indices.any { board[it / n][it % n].locked && input[it] != answer[it] }) {
            return Unavailable.INVALID
        }
        val killerCages = if (type.isKiller) cages.verifiedCages(n, answer::get) else emptyList()
        if (wrong.isNotEmpty()) {
            if (!settings.checkWrongValue) return Unavailable.CHECK_ENTRIES
            val cell = focus?.takeIf { it in wrong } ?: wrong.first()
            val entry = Candidate(cell, input[cell])
            val conflicts = topology.peers[cell].filter { input[it] == input[cell] }
            // With several mistakes a blocked cell may have more than one cause
            if (wrong.size > 1 || conflicts.isNotEmpty() || !state.initialize(input)) {
                return SmartHint.Correction(entry, conflicts)
            }
            val blockage = state.blockageAfter(cell)
            return try {
                val cage = killerCages.firstOrNull { cell in it.cells }?.conflict(state, entry)
                if (cage != null) return SmartHint.Correction(entry, conflicts, cage = cage)
                val refutation = if (blockage == null && settings.allowForcingChains) {
                    input[cell] = 0
                    check(state.initialize(input))
                    ForcingChains.refute(state, entry)?.let { SmartHint.Refutation(it, state.masks.map(::values)) }
                } else null
                SmartHint.Correction(entry, conflicts, blockage, refutation)
            } catch (_: EvaluationBudgetExceeded) {
                SmartHint.Correction(entry, conflicts, blockage)
            }
        }

        if (!state.initialize(input)) return Unavailable.INVALID
        if (state.remaining == 0) return Unavailable.COMPLETE
        return try {
            findDeduction(state, settings, focus, killerCages, notes, answer)
        } catch (_: EvaluationBudgetExceeded) {
            Unavailable.LIMIT
        }
    }

    private fun findDeduction(
        state: LogicalState,
        settings: HintSettings,
        focus: Int?,
        cages: List<CageRegion>,
        notes: List<Note>,
        answer: IntArray
    ): SmartHint {
        val n = state.n
        val marks = IntArray(n * n)
        for (note in notes) {
            if (note.row !in 0 until n || note.col !in 0 until n || note.value !in 1..n) continue
            val index = note.row * n + note.col
            marks[index] = marks[index] or bit(note.value)
        }
        val tier = when (settings.level) {
            HintLevel.SINGLES -> LogicTier.SINGLES
            HintLevel.BASIC -> LogicTier.BASIC
            HintLevel.ADVANCED -> LogicTier.ADVANCED
            HintLevel.CHAINS -> LogicTier.CHAINS
        }

        fun single(cell: Int?) = BasicTechniques.singles(
            state, settings.hiddenSingle, settings.fullHouse, settings.nakedSingle, cell
        )

        val groups = cages.mapNotNull { group ->
            val count = group.cells.count { state.board[it] == 0 }
            when {
                count == 0 -> null
                count == 1 && !settings.fullHouse -> null
                count > 1 && settings.level == HintLevel.SINGLES -> null
                else -> group to count
            }
        }.sortedBy { it.second }.map { it.first }
        val previous = mutableListOf<LogicalMove>()
        while (true) {
            state.control.check()
            if (state.contradiction()) return Unavailable.INVALID
            val single = focus?.let { single(it) } ?: single(null)
            val cage = when {
                groups.isEmpty() -> null
                single == null -> cageMove(state, groups, focus)
                focus != null && single.position != focus -> cageMove(state, groups, focus, focusedOnly = true)
                else -> null
            }
            val step = cage ?: single ?: rater.afterSingles(state, tier) ?: run {
                if (!settings.allowForcingChains) return Unavailable.FILTERED
                ForcingChains.find(state) ?: return Unavailable.STALLED
            }
            if (step.placements.any { answer[it.cell] != it.value } ||
                step.eliminations.any { answer[it.cell] == it.value }
            ) return Unavailable.INVALID

            // Rebuild proof from the grid on every request, including after undo or a reload.
            // A missing pencil mark alone can never eliminate a candidate
            if (step.placements.isNotEmpty() || !step.alreadyMarked(state, marks)) {
                return SmartHint.Deduction(step, state.masks.map(::values), previous)
            }
            previous += step
            state.apply(step)
        }
    }

    private fun LogicalMove.alreadyMarked(state: LogicalState, marks: IntArray) =
        eliminations.all { (cell, value) ->
            marks[cell] and state.masks[cell] != 0 && marks[cell] and bit(value) == 0
        }

    private fun cageMove(
        state: LogicalState,
        groups: List<CageRegion>,
        focus: Int?,
        focusedOnly: Boolean = false
    ): CageStep? {
        var placement: CageStep? = null
        var elimination: CageStep? = null
        for (group in groups) {
            val selected = focus != null && focus in group.cells && state.board[focus] == 0
            if (!selected && (focusedOnly || placement != null)) continue
            val result = group.analyze(state.n, state.control, state.board::get, state.masks::get)
            if (result.combinations.isEmpty()) continue
            val forced = result.examples.mapNotNull { (cell, options) ->
                options.keys.singleOrNull()?.let { Candidate(cell, it) }
            }
            val preferred = forced.firstOrNull { it.cell == focus }
            if (preferred != null) return result.step(state, preferred)
            if (focusedOnly) continue
            if (forced.isNotEmpty()) {
                if (placement == null) placement = result.step(state, forced.first())
                if (focus == null) return placement
            } else if (elimination == null || selected) {
                val removal = result.step(state, null) ?: continue
                if (elimination == null || removal.eliminations.any { it.cell == focus }) elimination = removal
            }
        }
        return placement ?: elimination
    }
}
