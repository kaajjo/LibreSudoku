package com.kaajjo.libresudoku.sudokuparser

import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.utils.BoardParseException
import com.kaajjo.libresudoku.core.utils.SudokuParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class SudokuParserValidationTest(
    private val type: GameType,
    private val digits: String,
    private val invalidDigits: String
) {
    private val parser = SudokuParser()
    private val length = type.size * type.size

    @Test
    fun acceptsAllDigitsAndEmptySeparators() {
        for (symbols in listOf(digits, digits.lowercase())) {
            val input = "0.-_".padEnd(length - type.size, '.') + symbols
            val board = parser.parseBoard(input, type)

            assertTrue(board.dropLast(1).flatten().all { it.value == 0 })
            assertEquals((1..type.size).toList(), board.last().map { it.value })
        }
    }

    @Test
    fun rejectsOutOfRangeDigitsAndInvalidCharacters() {
        for (symbol in invalidDigits + invalidDigits.lowercase() + "G? ") {
            assertThrows("Unexpectedly accepted '$symbol'", BoardParseException::class.java) {
                parser.parseBoard("0".repeat(length - 1) + symbol, type)
            }
        }
    }

    @Test
    fun rejectsWrongLength() {
        for (size in listOf(0, length - 1, length + 1)) {
            assertThrows(BoardParseException::class.java) {
                parser.parseBoard("0".repeat(size), type)
            }
        }
    }

    @Test
    fun respectsCustomSeparatorAndLockedFlag() {
        val board = parser.parseBoard("*".repeat(length), type, locked = true, emptySeparator = '*')
        assertTrue(board.flatten().all { it.value == 0 && it.locked })
        assertThrows(BoardParseException::class.java) {
            parser.parseBoard(".".repeat(length), type, emptySeparator = '*')
        }
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = listOf(
            arrayOf(GameType.Default6x6, "123456", "789ABCDEF"),
            arrayOf(GameType.Default9x9, "123456789", "ABCDEF"),
            arrayOf(GameType.Default12x12, "123456789ABC", "DEF")
        )
    }
}
