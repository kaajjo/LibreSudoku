package com.kaajjo.libresudoku.core.history

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note

/**
 * Immutable board snapshot. Each cell uses four bits for its value and twelve for notes
 * Clue locks come from the puzzle and errors depend on the current checking preference
 */
class Position private constructor(val size: Int, private val bytes: ByteArray) {
    val indices get() = 0 until size * size

    fun value(cell: Int): Int = (bytes[cell * 2].toInt() and 0xff) ushr 4

    fun mask(cell: Int): Int =
        ((bytes[cell * 2].toInt() and 0xf) shl 8) or (bytes[cell * 2 + 1].toInt() and 0xff)

    fun board(clues: List<List<Cell>>) = List(size) { row ->
        List(size) { col ->
            Cell(row, col, value(row * size + col), locked = clues[row][col].value != 0)
        }
    }

    fun notes(): List<Note> {
        val result = mutableListOf<Note>()
        for (cell in indices) {
            var bits = mask(cell)
            while (bits != 0) {
                result += Note(cell / size, cell % size, bits.countTrailingZeroBits() + 1)
                bits = bits and (bits - 1)
            }
        }
        return result
    }

    fun differences(other: Position): List<Int> {
        require(size == other.size)
        return indices.filter { value(it) != other.value(it) || mask(it) != other.mask(it) }
    }

    fun encode(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?) = other is Position && bytes.contentEquals(other.bytes)

    override fun hashCode() = bytes.contentHashCode()

    companion object {
        fun capture(board: List<List<Cell>>, notes: List<Note>): Position {
            val size = board.size
            require(size in 1..12)
            val bytes = ByteArray(size * size * 2)
            for (row in board) for (cell in row) {
                bytes[(cell.row * size + cell.col) * 2] = (cell.value shl 4).toByte()
            }
            for (note in notes) {
                val index = (note.row * size + note.col) * 2
                val bit = 1 shl (note.value - 1)
                bytes[index] = (bytes[index].toInt() or (bit ushr 8)).toByte()
                bytes[index + 1] = (bytes[index + 1].toInt() or bit).toByte()
            }
            return Position(size, bytes)
        }

        /** Reject invalid digits, note masks and changes to givens in restored histories */
        fun decode(bytes: ByteArray, clues: List<List<Cell>>): Position {
            val size = clues.size
            require(size in 1..12 && bytes.size == size * size * 2)
            val position = Position(size, bytes.copyOf())
            for (i in position.indices) {
                val given = clues[i / size][i % size].value
                require(position.value(i) <= size && position.mask(i) < (1 shl size))
                require(given == 0 || position.value(i) == given)
            }
            return position
        }
    }
}
