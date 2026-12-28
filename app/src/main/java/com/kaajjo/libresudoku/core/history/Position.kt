package com.kaajjo.libresudoku.core.history

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note

/**
 * Immutable snapshot using four bits per digit and twelve bits per note mask
 *
 * Clue locks come from the puzzle and errors depend on the current checking preference
 *
 * @property size number of cells per row
 * @property indices zero-based cell indices in row order
 */
class Position private constructor(val size: Int, private val bytes: ByteArray) {
    val indices get() = 0 until size * size

    /**
     * Reads a digit from the snapshot
     *
     * @param cell zero-based cell index in row order
     * @return entered or given digit, or zero for an empty cell
     */
    fun value(cell: Int): Int = (bytes[cell * 2].toInt() and 0xff) ushr 4

    /**
     * Reads the pencil marks for one cell
     *
     * @param cell zero-based cell index in row order
     * @return bit mask with bit zero representing digit one
     */
    fun mask(cell: Int): Int =
        ((bytes[cell * 2].toInt() and 0xf) shl 8) or (bytes[cell * 2 + 1].toInt() and 0xff)

    /**
     * Recreates editable cells and locks the original givens
     *
     * @param clues puzzle with zeroes in the originally empty cells
     * @return fresh board without mistake flags
     */
    fun board(clues: List<List<Cell>>) = List(size) { row ->
        List(size) { col ->
            Cell(row, col, value(row * size + col), locked = clues[row][col].value != 0)
        }
    }

    /**
     * Expands the stored candidate masks
     *
     * @return notes ordered by row, column and digit
     */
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

    /**
     * Compares digits and pencil marks on two boards of the same size
     *
     * @param other position to compare against
     * @return indices of differing cells in row order
     */
    fun differences(other: Position): List<Int> {
        require(size == other.size)
        return indices.filter { value(it) != other.value(it) || mask(it) != other.mask(it) }
    }

    /**
     * Copies the packed cells for storage
     *
     * @return two bytes per cell in row order
     */
    fun encode(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?) = other is Position && bytes.contentEquals(other.bytes)

    override fun hashCode() = bytes.contentHashCode()

    companion object {
        /**
         * Packs a position without retaining mutable cell references
         *
         * @param board current grid including givens
         * @param notes pencil marks in any order
         * @return snapshot independent of later edits
         */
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

        /**
         * Checks the board size, digits, note masks and original givens before restoring a move
         *
         * @param bytes packed cells produced by [encode]
         * @param clues original puzzle used to validate the position
         * @return validated snapshot with its own copy of the data
         * @throws IllegalArgumentException if the data is incompatible with the puzzle
         */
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
