package com.kaajjo.libresudoku.core.generator.rating

sealed interface Blockage {
    data class NoCandidates(val cell: Int) : Blockage
    data class NoPosition(val unit: Int, val value: Int) : Blockage
}

/** A placement in a previously consistent position has just made it impossible to finish */
internal fun LogicalState.blockageAfter(cell: Int): Blockage? {
    for (peer in topology.peers[cell]) {
        if (board[peer] == 0 && masks[peer] == 0) return Blockage.NoCandidates(peer)
    }
    fun hasPlace(unit: Int, value: Int) =
        topology.units[unit].any { board[it] == value || has(it, value) }

    for (unit in topology.cellUnits[cell]) {
        for (value in 1..n) {
            if (!hasPlace(unit, value)) return Blockage.NoPosition(unit, value)
        }
    }
    // Outside these three groups only the entered digit could have lost a position
    val entered = board[cell]
    for (unit in topology.units.indices) {
        if (!hasPlace(unit, entered)) return Blockage.NoPosition(unit, entered)
    }
    return null
}

/** Only the assumption is eliminated. All intermediate placements belong to a hypothetical grid */
class ForcingChain internal constructor(
    override val boardSize: Int,
    val assumption: Candidate,
    steps: List<LogicalStep>,
    val blockage: Blockage
) : LogicalMove {
    val steps = frozen(steps)
    override val placements = emptyList<Candidate>()
    override val eliminations = listOf(assumption)
}

/** Optional last resort for hints. Scoring and generation keep their versioned technique order */
internal object ForcingChains {
    private const val MAX_SINGLES = 24

    fun find(state: LogicalState): ForcingChain? {
        val trial = LogicalState(state.topology, state.control)
        var shortest = MAX_SINGLES + 1
        var best: Candidate? = null
        // A single assumption is allowed. Stop immediately if a second choice would be needed
        for (count in 2..4) {
            for (cell in state.masks.indices) {
                if (population(state.masks[cell]) != count) continue
                for (value in values(state.masks[cell])) {
                    state.control.check()
                    trial.assume(state, cell, value)
                    var depth = 0
                    while (depth < shortest) {
                        if (trial.contradiction()) {
                            best = Candidate(cell, value)
                            shortest = depth
                            break
                        }
                        if (depth + 1 == shortest || BasicTechniques.applySingle(trial, hidden = true) == null) break
                        depth++
                    }
                }
            }
        }
        return best?.let { refute(state, it) }
    }

    fun refute(state: LogicalState, assumption: Candidate): ForcingChain? {
        val trial = LogicalState(state.topology, state.control)
        val steps = mutableListOf<LogicalStep>()
        trial.assume(state, assumption.cell, assumption.value)
        while (!trial.contradiction()) {
            if (steps.size == MAX_SINGLES) return null
            val forced = BasicTechniques.singles(trial, hidden = true) ?: return null
            trial.apply(forced)
            steps += forced
        }
        var proof = trial.proof(assumption, steps)
        // The normal scan order may visit unrelated singles. Omit a step only if every
        // subsequent placement is still forced and the contradiction can be reproduced
        for (skip in steps.lastIndex - 1 downTo 0) {
            state.control.check()
            trial.assume(state, assumption.cell, assumption.value)
            val kept = mutableListOf<LogicalStep>()
            for ((i, original) in proof.steps.withIndex()) {
                if (i == skip) continue
                val forced = BasicTechniques.singles(trial, hidden = true, focus = original.position) ?: break
                if (forced.placements != original.placements) break
                trial.apply(forced)
                kept += forced
                if (trial.contradiction()) {
                    proof = trial.proof(assumption, kept)
                    break
                }
            }
        }
        return proof
    }

    private fun LogicalState.assume(source: LogicalState, cell: Int, value: Int) {
        check(initialize(source.board))
        source.masks.copyInto(masks)
        applySingle(cell, value)
    }

    private fun LogicalState.proof(assumption: Candidate, steps: List<LogicalStep>): ForcingChain {
        val last = steps.lastOrNull()?.position ?: assumption.cell
        return ForcingChain(n, assumption, steps, checkNotNull(blockageAfter(last)))
    }
}
