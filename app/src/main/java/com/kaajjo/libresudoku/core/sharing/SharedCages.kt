package com.kaajjo.libresudoku.core.sharing

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.qqwing.Cage

internal class SharedCages(val links: IntArray, val sums: ByteArray) {
    fun toBoard(size: Int, solution: IntArray): List<Cage> {
        val owners = components(size, links)
        require(links.contentEquals(linksFor(size, owners)))
        val groups = owners.indices.groupBy { owners[it] }.values
        require(groups.size == sums.size)
        return groups.mapIndexed { id, indices ->
            val sum = sums[id].toInt()
            checkSum(indices, sum, solution)
            Cage(id, sum, indices.map { Cell(it / size, it % size, solution[it]) })
        }
    }

    companion object {
        private const val RIGHT = 2
        private const val DOWN = 1

        fun fromBoard(size: Int, cages: List<Cage>, solution: IntArray): SharedCages {
            val owners = IntArray(size * size) { -1 }
            cages.forEachIndexed { id, cage ->
                require(cage.cells.size in 1..size)
                val indices = cage.cells.map { cell ->
                    require(cell.row in 0 until size && cell.col in 0 until size)
                    val index = cell.row * size + cell.col
                    require(owners[index] == -1)
                    owners[index] = id
                    index
                }
                checkSum(indices, cage.sum, solution)
            }
            require(-1 !in owners)
            val links = linksFor(size, owners)
            // Disconnected cages would split into multiple groups on import
            require(components(size, links).distinct().size == cages.size)
            val order = owners.distinct()
            return SharedCages(links, ByteArray(order.size) { cages[order[it]].sum.toByte() })
        }

        private fun checkSum(indices: List<Int>, sum: Int, solution: IntArray) {
            val values = indices.map { solution[it] }
            require(values.distinct().size == values.size && values.sum() == sum)
        }

        private fun linksFor(size: Int, owners: IntArray) = IntArray(owners.size) { i ->
            var mask = 0
            if (i % size < size - 1 && owners[i] == owners[i + 1]) mask = mask or RIGHT
            if (i + size < owners.size && owners[i] == owners[i + size]) mask = mask or DOWN
            mask
        }

        private fun components(size: Int, links: IntArray): IntArray {
            val parents = IntArray(links.size) { it }
            fun root(index: Int): Int {
                var cell = index
                while (parents[cell] != cell) cell = parents[cell]
                return cell
            }
            links.forEachIndexed { index, mask ->
                if (mask and RIGHT != 0) {
                    require(index % size < size - 1)
                    parents[root(index + 1)] = root(index)
                }
                if (mask and DOWN != 0) {
                    require(index + size < links.size)
                    parents[root(index + size)] = root(index)
                }
            }
            return IntArray(links.size) { root(it) }
        }
    }
}
