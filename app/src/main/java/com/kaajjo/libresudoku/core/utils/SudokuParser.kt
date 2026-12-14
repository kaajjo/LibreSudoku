package com.kaajjo.libresudoku.core.utils

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SudokuParser {
    private val radix = 13

    fun parseBoard(
        board: String,
        gameType: GameType,
        locked: Boolean = false,
        emptySeparator: Char? = null
    ): MutableList<MutableList<Cell>> {
        val size = gameType.size
        if (board.length != size * size) {
            throw BoardParseException("Expected ${size * size} cells, got ${board.length}")
        }

        val separators = emptySeparator?.let { listOf(it) } ?: EMPTY_SEPARATORS
        return MutableList(size) { row ->
            MutableList(size) { col ->
                val index = row * size + col
                val char = board[index]
                val value = if (char in separators) {
                    0
                } else {
                    char.digitToIntOrNull(size + 1)
                        ?: throw BoardParseException("Invalid digit at index $index for $gameType")
                }
                Cell(row, col, value, locked = locked)
            }
        }
    }

    /**
     * Converts sudoku board to string
     * @param boardList Sudoku board
     * @param emptySeparator Text written for empty cells instead of their numeric zero value.
     * @return Sudoku in string
     */
    fun boardToString(boardList: List<List<Cell>>, emptySeparator: Char = '0'): String {
        var boardString = ""
        boardList.forEach { cells ->
            cells.forEach { cell ->
                boardString += if (cell.value <= 9) {
                    if (cell.value != 0) {
                        cell.value.toString()
                    } else {
                        emptySeparator
                    }
                } else {
                    cell.value.toString(radix)
                }
            }
        }
        return boardString
    }

    fun boardToString(board: IntArray, emptySeparator: Char = '0'): String {
        var boardString = ""
        board.forEach {
            boardString += if(it != 0) it.toString(radix) else emptySeparator
        }
        return boardString
    }

    fun parseNotes(notesString: String): List<Note> {
        val notes = mutableListOf<Note>()
        var i = 0
        while (i < notesString.length) {
            println(i.toString())
            val index = notesString.indexOf(';', i)
            val toParse = notesString.substring(i..index)
            val row = boardDigitToInt(toParse[0])
            val col = boardDigitToInt(toParse[2])
            val value = boardDigitToInt(toParse[4])
            notes.add(Note(row, col, value))
            i += index - i + 1
        }
        return notes
    }

    fun notesToString(notes: List<Note>): String {
        var notesString = ""
        // row,col,number;row,col,number....row,col,number;
        // e.g 0,3,1;0,3,5;7,7,5;
        notes.forEach {
            notesString +=
                "${it.row.toString(radix)},${it.col.toString(radix)},${it.value.toString(radix)};"
        }
        return notesString
    }

    private fun boardDigitToInt(char: Char): Int {
        return char.digitToInt(radix)
    }

    fun killerSudokuCagesToString(cages: List<Cage>): String {
        val json = Json {
            encodeDefaults = true
        }
        return json.encodeToString(cages)
    }

    fun parseKillerSudokuCages(cagesString: String): List<Cage> {
        val json = Json { ignoreUnknownKeys = true }
        return json.decodeFromString<List<Cage>>(cagesString)
    }

    companion object {
        val EMPTY_SEPARATORS = listOf('0', '.', '-', '_')
    }
}

class BoardParseException(message: String) : Exception(message)
