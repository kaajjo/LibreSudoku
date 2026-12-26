package com.kaajjo.libresudoku.core.generator

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlin.random.Random

class CageGenerator(
    private val board: List<List<Cell>>,
    type: GameType
) {
    private val size = type.size
    private val unused = IntArray(size * size) { it }
    private val position = IntArray(unused.size) { it }
    private var remaining = unused.size
    private val neighbors = IntArray(4)

    // Keep the free cells in a dense prefix for uniform sampling and constant-time removal
    private fun take(index: Int): Cell {
        val last = unused[--remaining]
        unused[position[index]] = last
        position[last] = position[index]
        position[index] = -1
        return board[index / size][index % size]
    }

    private fun findNeighbors(cell: Cell): Int {
        val index = cell.row * size + cell.col
        var count = 0
        if (cell.row > 0 && position[index - size] >= 0) neighbors[count++] = index - size
        if (cell.col > 0 && position[index - 1] >= 0) neighbors[count++] = index - 1
        if (cell.col + 1 < size && position[index + 1] >= 0) neighbors[count++] = index + 1
        if (cell.row + 1 < size && position[index + size] >= 0) neighbors[count++] = index + size
        return count
    }

    fun generate(minSize: Int = 2, maxSize: Int = 6): List<Cage> {
        val cages = mutableListOf<Cage>()
        val frontier = ArrayList<Cell>()
        val byPosition = compareBy<Cell> { it.row }.thenBy { it.col }
        while (remaining > 0) {
            val start = unused[Random.nextInt(remaining)]
            val target = Random.nextInt(minSize, maxSize + 1)
            val cells = mutableListOf(take(start))
            while (cells.size < target) {
                frontier.clear()
                frontier.addAll(cells)
                var count = 0
                while (frontier.isNotEmpty() && count == 0) {
                    count = findNeighbors(frontier.removeAt(Random.nextInt(frontier.size)))
                }
                // Preserve the original sampling with replacement and its chance of a short cage
                var next = -1
                repeat(count) {
                    val index = neighbors[Random.nextInt(count)]
                    val value = board[index / size][index % size].value
                    if (cells.none { it.value == value }) next = index
                }
                if (next < 0) break
                cells += take(next)
            }
            cells.sortWith(byPosition)
            cages += Cage(cages.size, cells.sumOf { it.value }, cells)
        }
        return cages
    }
}
