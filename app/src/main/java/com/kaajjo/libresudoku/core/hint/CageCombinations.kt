package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import com.kaajjo.libresudoku.core.generator.rating.Topology
import com.kaajjo.libresudoku.core.generator.rating.bit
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

internal fun Cage.indices(n: Int): List<Int>? {
    if (cells.size !in 1..n || cells.any { it.row !in 0 until n || it.col !in 0 until n }) return null
    return cells.map { it.row * n + it.col }.takeIf { it.distinct().size == it.size }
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
    val cage = cages.singleOrNull { group ->
        group.cells.any { it.row == selected.row && it.col == selected.col }
    } ?: return null
    val indices = cage.indices(n) ?: return null
    val empty = indices.filter { value(it) == 0 }
    val filled = indices.map(::value).filter { it > 0 }
    val remaining = cage.sum - filled.sum()
    val topology = Topology.of(SudokuGeometry(n, type.sectionHeight, type.sectionWidth))
    val proof = hint as? SmartHint.Deduction
    val choices = empty.associateWith { cell ->
        val legal = proof?.candidates?.get(cell) ?: (1..n).filter { v ->
            topology.peers[cell].none { value(it) == v }
        }
        legal.filterNot { it in filled }
    }

    // Two assignments using the same digits leave exactly the same choices for the rest
    // of the cage. There are at most 2^n distinct masks, even for an entire row
    var masks = setOf(0)
    for (cell in empty - target) {
        checkpoint()
        val next = mutableSetOf<Int>()
        for (mask in masks) {
            for (v in choices.getValue(cell)) {
                if (mask and bit(v) == 0) next += mask or bit(v)
            }
        }
        masks = next
    }
    val examples = sortedMapOf<Int, List<Int>>()
    for (mask in masks) {
        val others = values(mask)
        val v = remaining - others.sum()
        if (v in choices.getValue(target) && mask and bit(v) == 0 && v !in examples) {
            examples[v] = others
        }
    }
    // A corrupt cage must not rule out the answer. Values stored inside Cage.cells are never read
    val answer = indices.map { solution[it / n][it % n].value }
    if (answer.distinct().size != indices.size || answer.sum() != cage.sum ||
        solution[selected.row][selected.col].value !in examples
    ) return null
    val marks = choices.flatMap { (cell, options) -> options.map { Candidate(cell, it) } }.toSet()
    return CageCombinations(target, indices, cage.sum, remaining, marks, examples)
}
