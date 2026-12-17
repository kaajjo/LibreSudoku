package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.generator.rating.CageStep
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationControl
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.LogicalState
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
import com.kaajjo.libresudoku.core.generator.rating.firstValue
import com.kaajjo.libresudoku.core.generator.rating.values
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType

/** One example sum for each digit that still fits the selected cell */
class CageCombinations internal constructor(
    val target: Int,
    val cells: List<Int>,
    val total: Int,
    val remaining: Int,
    val candidates: Set<Candidate>,
    val examples: Map<Int, List<Int>>
)

internal val GameType.isKiller: Boolean
    get() = this == GameType.Killer6x6 || this == GameType.Killer9x9 || this == GameType.Killer12x12

internal class CageRegion(val cells: List<Int>, val total: Int)

/** Cages in a damaged save must not cause false deductions. Never read values from Cage.cells */
internal fun List<Cage>.verifiedCages(n: Int, answer: (Int) -> Int): List<CageRegion> {
    val counts = IntArray(n * n)
    val groups = mapNotNull { cage ->
        if (cage.cells.size !in 1..n || cage.cells.any { it.row !in 0 until n || it.col !in 0 until n }) {
            return@mapNotNull null
        }
        val cells = cage.cells.map { it.row * n + it.col }
        val solution = cells.map(answer)
        if (solution.distinct().size != cells.size || solution.sum() != cage.sum) return@mapNotNull null
        for (cell in cells) counts[cell]++
        CageRegion(cells, cage.sum)
    }
    return groups.filter { group -> group.cells.all { counts[it] == 1 } }
}

internal fun inspectCage(
    type: GameType,
    board: List<List<Cell>>,
    solution: List<List<Cell>>,
    cages: List<Cage>,
    selected: Cell,
    hint: SmartHint,
    checkpoint: () -> Unit = {}
): CageCombinations? {
    if (!type.isKiller || hint is SmartHint.Correction || hint == SmartHint.Unavailable.INVALID ||
        hint == SmartHint.Unavailable.CHECK_ENTRIES || hint == SmartHint.Unavailable.COMPLETE
    ) return null
    val n = type.size
    if (selected.row !in 0 until n || selected.col !in 0 until n) return null
    val target = selected.row * n + selected.col
    fun value(cell: Int) = board[cell / n][cell % n].value
    if (value(target) != 0) return null
    val cage = cages.verifiedCages(n) { solution[it / n][it % n].value }.firstOrNull { target in it.cells }
        ?: return null
    val topology = Topology.of(SudokuGeometry(n, type.sectionHeight, type.sectionWidth))
    val proof = hint as? SmartHint.Deduction
    val result = cage.analyze(n, EvaluationControl(EvaluationLimits(), checkpoint), ::value) { cell ->
        if (proof != null) {
            proof.candidates[cell].fold(0) { mask, v -> mask or bit(v) }
        } else {
            var legal = topology.fullMask
            for (peer in topology.peers[cell]) {
                val v = value(peer)
                if (v != 0) legal = legal and bit(v).inv()
            }
            legal
        }
    }
    val options = result.examples.getValue(target)
    if (solution[selected.row][selected.col].value !in options) return null
    return CageCombinations(
        target, cage.cells, cage.total, result.remaining, result.candidates(),
        options.mapValues { (v, mask) -> values(mask and bit(v).inv()) }.toSortedMap()
    )
}

internal class CageAnalysis(
    val region: CageRegion,
    val remaining: Int,
    val choices: Map<Int, Int>,
    val examples: Map<Int, Map<Int, Int>>,
    val combinations: Set<Int>
) {
    fun candidates() = choices.flatMap { (cell, mask) -> values(mask).map { Candidate(cell, it) } }.toSet()

    fun step(state: LogicalState, placement: Candidate?): CageStep? {
        val changes = if (placement == null) {
            choices.keys.flatMap { cell ->
                values(state.masks[cell]).filterNot { it in examples.getValue(cell) }.map { Candidate(cell, it) }
            }.ifEmpty { return null }
        } else {
            state.topology.peers[placement.cell].filter { state.has(it, placement.value) }
                .map { Candidate(it, placement.value) }
        }
        val viable = examples.flatMap { (cell, options) -> options.keys.map { Candidate(cell, it) } }.toSet()
        return CageStep(
            state.n, region.cells, region.total, remaining, candidates(), viable, combinations.map(::values),
            listOfNotNull(placement), changes
        )
    }
}

/** A mask records a set of digits, independent of the order in which the cells used them */
internal fun CageRegion.analyze(
    n: Int,
    control: EvaluationControl,
    value: (Int) -> Int,
    candidates: (Int) -> Int
): CageAnalysis {
    control.check()
    val fixed = cells.map(value).filter { it != 0 }
    val used = fixed.fold(0) { mask, v -> mask or bit(v) }
    val remaining = total - fixed.sum()
    val empty = cells.filter { value(it) == 0 }
    val choices = empty.associateWith { candidates(it) and used.inv() }
    val examples = empty.associateWith { mutableMapOf<Int, Int>() }
    val combinations = linkedSetOf<Int>()
    // Different assignments of the same prefix leave exactly the same choices for the suffix.
    // Keep one successful completion for each prefix and each cell/digit, at most 2^n prefixes
    val cache = if (empty.size > 2) IntArray(1 shl n) { -1 } else null
    fun visit(index: Int, mask: Int, left: Int): Int {
        control.tick()
        if (index == empty.size) {
            if (left != 0) return 0
            combinations += mask
            return mask
        }
        if (left <= 0) return 0
        if (cache != null && cache[mask] >= 0) return cache[mask]
        val cell = empty[index]
        var options = choices.getValue(cell) and mask.inv()
        var example = 0
        while (options != 0) {
            val digit = firstValue(options)
            options = options and (options - 1)
            if (digit > left) break
            val completed = visit(index + 1, mask or bit(digit), left - digit)
            if (completed != 0) {
                examples.getValue(cell).putIfAbsent(digit, completed)
                example = completed
            }
        }
        if (cache != null) cache[mask] = example
        return example
    }
    if (fixed.distinct().size == fixed.size) visit(0, 0, remaining)
    return CageAnalysis(this, remaining, choices, examples, combinations)
}
