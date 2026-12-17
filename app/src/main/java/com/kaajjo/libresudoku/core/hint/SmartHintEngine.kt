package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.BasicTechniques
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationControl
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.LogicTier
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.LogicalStep
import com.kaajjo.libresudoku.core.generator.rating.QqWingLogicalRater
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.hint.SmartHint.Unavailable
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.qqwing.advanced_hint.AdvancedHintSettings
import com.kaajjo.libresudoku.core.qqwing.advanced_hint.HintLevel

class SmartHintEngine(private val limits: EvaluationLimits = EvaluationLimits()) {
    private val rater = QqWingLogicalRater(limits)

    fun find(
        type: GameType,
        board: List<List<Cell>>,
        solution: List<List<Cell>>,
        notes: List<Note> = emptyList(),
        settings: AdvancedHintSettings = AdvancedHintSettings(),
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
        if (answer.any { it == 0 } || !state.initialize(answer)) return Unavailable.INVALID
        val wrong = input.indices.filter { input[it] != 0 && input[it] != answer[it] }
        if (input.indices.any { board[it / n][it % n].locked && input[it] != answer[it] }) {
            return Unavailable.INVALID
        }
        if (wrong.isNotEmpty()) {
            if (!settings.checkWrongValue) return Unavailable.CHECK_ENTRIES
            val cell = focus?.takeIf { it in wrong } ?: wrong.first()
            val conflicts = topology.peers[cell].filter { input[it] == input[cell] }
            return SmartHint.Correction(Candidate(cell, input[cell]), conflicts)
        }

        if (!state.initialize(input)) return Unavailable.INVALID
        if (state.remaining == 0) return Unavailable.COMPLETE
        return try {
            findDeduction(state, settings, focus, cages, notes, answer)
        } catch (_: EvaluationBudgetExceeded) {
            Unavailable.LIMIT
        }
    }

    private fun findDeduction(
        state: LogicalState,
        settings: AdvancedHintSettings,
        focus: Int?,
        cages: List<Cage>,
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

        val previous = mutableListOf<Candidate>()
        while (true) {
            state.control.check()
            if (state.contradiction()) return Unavailable.INVALID
            val preferred = focus?.let { single(it) }
            val step = preferred ?: single(null) ?: run {
                if (settings.fullHouse) {
                    cageRemainder(state, cages, answer)?.let { return it }
                }
                rater.afterSingles(state, tier)
            }
            if (step == null) {
                val restricted = tier != LogicTier.CHAINS || !settings.fullHouse ||
                    !settings.nakedSingle || !settings.hiddenSingle
                return if (restricted) Unavailable.FILTERED else Unavailable.STALLED
            }
            if (step.placements.any { answer[it.cell] != it.value } ||
                step.eliminations.any { answer[it.cell] == it.value }
            ) return Unavailable.INVALID

            // Rebuild proof from the grid on every request, including after undo or a reload.
            // A missing pencil mark alone can never eliminate a candidate
            if (step.placements.isNotEmpty() || !step.alreadyMarked(state, marks)) {
                return SmartHint.Deduction(step, state.masks.map(::values), previous)
            }
            previous += step.eliminations
            state.apply(step)
        }
    }

    private fun LogicalStep.alreadyMarked(state: LogicalState, marks: IntArray) =
        eliminations.all { (cell, value) ->
            marks[cell] and state.masks[cell] != 0 && marks[cell] and bit(value) == 0
        }

    private fun cageRemainder(state: LogicalState, cages: List<Cage>, answer: IntArray): SmartHint? {
        for (cage in cages) {
            val n = state.n
            if (cage.cells.any { it.row !in 0 until n || it.col !in 0 until n }) continue
            val cells = cage.cells.map { it.row * n + it.col }
            val empty = cells.singleOrNull { state.board[it] == 0 } ?: continue
            val value = cage.sum - cells.sumOf { state.board[it] }
            if (value != answer[empty] || cells.distinct().size != cells.size) continue
            return SmartHint.CageRemainder(cells, cage.sum, Candidate(empty, value))
        }
        return null
    }
}
