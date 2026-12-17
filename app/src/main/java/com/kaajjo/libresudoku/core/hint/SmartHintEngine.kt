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
        if (wrong.isNotEmpty()) {
            if (!settings.checkWrongValue) return Unavailable.CHECK_ENTRIES
            val cell = focus?.takeIf { it in wrong } ?: wrong.first()
            val conflicts = topology.peers[cell].filter { input[it] == input[cell] }
            // With several mistakes a blocked cell may have more than one cause
            val blockage = if (wrong.size == 1 && conflicts.isEmpty() && state.initialize(input)) {
                findBlockage(state, cell)
            } else null
            return SmartHint.Correction(Candidate(cell, input[cell]), conflicts, blockage)
        }

        if (!state.initialize(input)) return Unavailable.INVALID
        if (state.remaining == 0) return Unavailable.COMPLETE
        return try {
            val killerCages = when (type) {
                GameType.Killer6x6, GameType.Killer9x9, GameType.Killer12x12 -> cages
                else -> emptyList()
            }
            findDeduction(state, settings, focus, killerCages, notes, answer)
        } catch (_: EvaluationBudgetExceeded) {
            Unavailable.LIMIT
        }
    }

    private fun findBlockage(state: LogicalState, cell: Int): SmartHint.Blockage? {
        val topology = state.topology
        for (peer in topology.peers[cell]) {
            if (state.board[peer] == 0 && state.masks[peer] == 0) return SmartHint.Blockage.NoCandidates(peer)
        }
        fun hasPlace(unit: Int, value: Int) =
            topology.units[unit].any { state.board[it] == value || state.has(it, value) }

        for (unit in topology.cellUnits[cell]) {
            for (value in 1..state.n) {
                if (!hasPlace(unit, value)) return SmartHint.Blockage.NoPosition(unit, value)
            }
        }
        // Outside these three groups only the entered digit could have lost a position
        val wrong = state.board[cell]
        for (unit in topology.units.indices) {
            if (!hasPlace(unit, wrong)) return SmartHint.Blockage.NoPosition(unit, wrong)
        }
        return null
    }

    private fun findDeduction(
        state: LogicalState,
        settings: HintSettings,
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

        val cage = cageRemainder(state, cages, settings, focus, answer)
        val previous = mutableListOf<LogicalStep>()
        while (true) {
            state.control.check()
            if (state.contradiction()) return Unavailable.INVALID
            val preferred = focus?.let { single(it) }
            if (preferred == null && cage != null && cage.placement.cell == focus) return cage
            val step = preferred ?: single(null) ?: run {
                if (cage != null) return cage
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
            previous += step
            state.apply(step)
        }
    }

    private fun LogicalStep.alreadyMarked(state: LogicalState, marks: IntArray) =
        eliminations.all { (cell, value) ->
            marks[cell] and state.masks[cell] != 0 && marks[cell] and bit(value) == 0
        }

    private fun cageRemainder(
        state: LogicalState,
        cages: List<Cage>,
        settings: HintSettings,
        focus: Int?,
        answer: IntArray
    ): SmartHint.CageRemainder? {
        var fallback: SmartHint.CageRemainder? = null
        val n = state.n
        for (cage in cages) {
            state.control.check()
            if (cage.cells.size !in 1..n) continue
            if (cage.cells.any { it.row !in 0 until n || it.col !in 0 until n }) continue
            val cells = cage.cells.map { it.row * n + it.col }
            val empty = cells.filter { state.board[it] == 0 }
            if (empty.size !in 1..2 || cells.distinct().size != cells.size) continue
            val target = focus?.takeIf { it in empty } ?: empty.first()
            val used = cells.map { state.board[it] }.filter { it != 0 }
            val remaining = cage.sum - used.sum()
            val hint = when {
                empty.size == 1 && settings.fullHouse ->
                    SmartHint.CageRemainder(cells, cage.sum, Candidate(target, remaining))
                empty.size == 2 && settings.level != HintLevel.SINGLES -> {
                    val partner = empty.single { it != target }
                    fun options(cell: Int) = values(state.masks[cell]).filterNot { it in used }
                    val first = options(target)
                    val second = options(partner)
                    val digit = first.singleOrNull { it != remaining - it && remaining - it in second } ?: continue
                    val candidates = first.map { Candidate(target, it) } + second.map { Candidate(partner, it) }
                    SmartHint.CageRemainder(cells, cage.sum, Candidate(target, digit), candidates)
                }
                else -> continue
            }
            // Validate the deduction only after solving from the visible sum and grid
            if (hint.placement.value != answer[target] || cells.sumOf { answer[it] } != cage.sum ||
                cells.distinctBy { answer[it] }.size != cells.size
            ) continue
            if (target == focus) return hint
            if (fallback == null || (fallback.pairCandidates.isNotEmpty() && empty.size == 1)) fallback = hint
        }
        return fallback
    }
}
