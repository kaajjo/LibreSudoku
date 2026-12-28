package com.kaajjo.libresudoku.core.sharing

import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.generation.NON_UNIQUE_6X6
import com.kaajjo.libresudoku.generation.SEARCH_LIMIT_12X12
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.CancellationException
import java.util.zip.CRC32

class PuzzleShareCodecTest {
    private val codec = PuzzleShareCodec
    private val parser = SudokuParser()
    private val classic = "libresudoku://p/1/c6/AjRWQGEjIwVhVhA0NFYCYSNAQoVj1A"
    private val killer = "libresudoku://p/1/k6/DJOQWYSAaEKMKMCUaEWYGAOQOQWYCIaEKMSAjFS2-w"
    private val withSums = "libresudoku://p/1/k6/DJOQWYSAaEKMKMCUaEWYGAOQOQWYCIaEKMSADAcLBwUFCQcLAwcHCwMHBQmOdvAn"
    private val withProgress = "libresudoku://p/1/c6/0jRWTmEjIwVhVhA0NFYCYSNAaEBUJXM1"

    @Test
    fun keepsV1LinksStable() {
        assertEquals(classic, codec.encode(fixture(GameType.Default6x6)))
        assertEquals(killer, codec.encode(fixture(GameType.Killer6x6)))
        assertEquals(codec.decode(withSums), codec.decode(killer))
        val (board, progress) = codec.decode(withProgress)
        assertEquals(classic, codec.encode(board))
        assertEquals(withProgress, codec.encode(board, progress))
        assertEquals(6, progress!!.board[0][0].value)
        assertEquals(listOf(Note(1, 1, 1), Note(1, 1, 6)), progress.notes)
    }

    @Test
    fun roundTripsAllVariantsWithoutLocalState() {
        for (type in GameType.entries - GameType.Unspecified) {
            val board = fixture(type)
            val uri = codec.encode(board)
            val (imported, progress) = codec.decode(uri)
            assertNull(progress)
            assertEquals(0L, imported.uid)
            assertNull(imported.folderId)
            assertEquals(type, imported.type)
            assertEquals(GameDifficulty.Easy, imported.difficulty)
            assertEquals(board.initialBoard, imported.initialBoard)
            assertEquals(board.solvedBoard, imported.solvedBoard)
            assertEquals(board.killerCages, imported.killerCages)
            assertEquals(uri, codec.encode(imported))
            assertEquals(uri, codec.encode(board.copy(
                initialBoard = board.initialBoard.uppercase().replace('0', '.'),
                solvedBoard = "",
                uid = 15,
                folderId = null,
                difficulty = GameDifficulty.Custom
            )))
        }
    }

    @Test
    fun preservesWrongEntriesAndMultiByteNoteMasksAcrossVariants() {
        for (type in GameType.entries - GameType.Unspecified) {
            val board = fixture(type)
            val cells = parser.parseBoard(board.initialBoard, type)
            val n = type.size
            cells[0][0].value = n
            cells[0][0].error = true
            cells[2][2].value = board.solvedBoard[2 * n + 2].digitToInt(13)
            val notes = listOf(Note(1, 1, 1), Note(1, 1, n), Note(n - 1, n - 1, n))
            val uri = codec.encode(board, GameState(cells, notes.reversed()))
            val (original, decoded) = codec.decode(uri)
            assertEquals(board.initialBoard, original.initialBoard)
            assertEquals(board.solvedBoard, original.solvedBoard)
            assertEquals(board.killerCages, original.killerCages)
            val position = requireNotNull(decoded)
            assertEquals(parser.boardToString(cells), parser.boardToString(position.board))
            assertEquals(notes, position.notes)
            position.board.flatten().forEach { cell ->
                assertEquals(cell.row != cell.col, cell.locked)
                assertEquals(false, cell.error)
            }
            assertEquals(uri, codec.encode(original, position))
        }
    }

    @Test
    fun notesOnlyAndUntouchedPuzzlesNeedNoExtraFlags() {
        val board = fixture(GameType.Default9x9)
        val cells = parser.parseBoard(board.initialBoard, board.type)
        assertEquals(codec.encode(board), codec.encode(board, GameState(cells, emptyList())))
        val notes = listOf(Note(8, 8, 9))
        val uri = codec.encode(board, GameState(cells, notes))
        assertEquals(notes, codec.decode(uri).progress!!.notes)
        invalid(rewrite(uri) { it[42] = (it[42].toInt() or 1).toByte() })
    }

    @Test
    fun ignoresCageOrderIdsAndCellState() {
        val board = fixture(GameType.Killer6x6)
        val changed = parser.parseKillerSudokuCages(board.killerCages!!).reversed().map { cage ->
            cage.copy(
                id = 100 + cage.id,
                cells = cage.cells.reversed().map { it.copy(value = 0, error = true, locked = true) }
            )
        }
        assertEquals(killer, codec.encode(board.copy(killerCages = parser.killerSudokuCagesToString(changed))))
    }

    @Test
    fun omitsAll144KillerSumsAndChecksUnusedBitsForOddSizes() {
        val board = fixture(GameType.Killer12x12, singletons = true)
        val uri = codec.encode(board)
        assertEquals(172, uri.length)
        assertEquals(board.killerCages, codec.decode(uri).board.killerCages)
        for (type in listOf(GameType.Default9x9, GameType.Killer9x9)) {
            val padded = codec.encode(fixture(type))
            val finalByte = if (type == GameType.Default9x9) 40 else 60
            invalid(rewrite(padded) { it[finalByte] = (it[finalByte].toInt() or 1).toByte() })
        }
    }

    @Test
    fun rejectsInvalidAndNoncanonicalUris() {
        listOf(
            "", classic.drop(1), classic.dropLast(1), classic + "==", classic + "#", classic + "?",
            classic.replace("/1/", "/2/"), classic.replace("c6/", "c7/"),
            classic.replace("c6/", "k6/"), classic.replace("AjR", "AjS"),
            classic.dropLast(1) + "B", classic + "A".repeat(PuzzleShareCodec.MAX_URI_LENGTH)
        ).forEach(::invalid)
    }

    @Test
    fun rejectsBadGivensAndCagesEvenWithMatchingChecksum() {
        invalid(rewrite(classic) { it.fill(0) })
        invalid(rewrite(classic) { it[0] = 0x72 })
        invalid(rewrite(classic) { it[0] = 0x22 })
        invalid(rewrite(withSums) { it[27]++ })
        invalid(rewrite(killer) { it[0] = 4 }) // Missing an internal edge in a 2x2 cage
        invalid(rewrite(killer) { it[26]++ }) // Link off the bottom
        invalid(rewrite(killer) { it[26] = (it[26] + 2).toByte() }) // Link off the right
    }

    @Test
    fun rejectsInvalidMarkersEntriesMasksAndLengthsEvenWithMatchingChecksum() {
        invalid(rewrite(classic) { it[0] = 0xf2.toByte() })
        invalid(rewrite(classic) { it[0] = 0xd2.toByte() })
        invalid(rewrite(withProgress) { it[18] = 0x08 })
        invalid(rewrite(withProgress) { it[18] = 0x78 })
        invalid(rewrite(withProgress) { it[18] = 0x60; it[19] = 0 })
        invalid(rewrite(withProgress) { it[0] = 2; it[3] = 0x40 })
        invalid(rewrite(withProgress) { it[19]++ })
    }

    @Test
    fun rejectsChangedCluesAndNotesOnFilledCells() {
        val board = fixture(GameType.Default6x6)
        val cells = parser.parseBoard(board.initialBoard, board.type)
        cells[0][1].value = 1
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(board, GameState(cells, emptyList()))
        }
        cells[0][1].value = 2
        cells[0][0].value = 6
        for (note in listOf(Note(0, 0, 4), Note(0, 1, 3), Note(1, 1, 7), Note(-1, 1, 4))) {
            assertThrows(IllegalArgumentException::class.java) {
                codec.encode(board, GameState(cells, listOf(note)))
            }
        }
    }

    @Test
    fun rejectsInvalidLocalBoardsBeforeSharing() {
        val board = fixture(GameType.Killer6x6)
        val cages = parser.parseKillerSudokuCages(board.killerCages!!)
        val incomplete = parser.killerSudokuCagesToString(cages.drop(1))
        val repeated = parser.killerSudokuCagesToString(cages + cages.first())
        val classicBoard = fixture(GameType.Default6x6)
        for (invalid in listOf(
            board.copy(type = GameType.Unspecified),
            board.copy(killerCages = null),
            board.copy(killerCages = incomplete),
            board.copy(killerCages = repeated),
            classicBoard.copy(initialBoard = "0".repeat(36)),
            classicBoard.copy(initialBoard = classicBoard.solvedBoard),
            classicBoard.copy(initialBoard = "X".repeat(36))
        )) {
            assertThrows(IllegalArgumentException::class.java) { codec.encode(invalid) }
        }
    }

    @Test
    fun distinguishesIncompleteChecksFromMultipleSolutions() {
        assertThrows(PuzzleCheckLimitException::class.java) {
            codec.encode(fixture(GameType.Default12x12).copy(initialBoard = SEARCH_LIMIT_12X12))
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(fixture(GameType.Default6x6).copy(initialBoard = NON_UNIQUE_6X6))
        }
    }

    @Test
    fun propagatesSearchCancellation() {
        assertThrows(CancellationException::class.java) {
            codec.decode(classic) { throw CancellationException() }
        }
    }

    private fun invalid(uri: String) {
        assertThrows(IllegalArgumentException::class.java) { codec.decode(uri) }
    }

    private fun rewrite(uri: String, edit: (ByteArray) -> Unit): String {
        val prefix = uri.substringBeforeLast('/') + "/"
        val bytes = Base64.getUrlDecoder().decode(uri.substringAfterLast('/'))
        edit(bytes)
        val crc = CRC32().apply {
            update(prefix.toByteArray())
            update(bytes, 0, bytes.size - 4)
        }
        ByteBuffer.wrap(bytes).putInt(bytes.size - 4, crc.value.toInt())
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun fixture(type: GameType, singletons: Boolean = false): SudokuBoard {
        val n = type.size
        val cells = List(n * n) { i ->
            val row = i / n
            val col = i % n
            val shift = row * type.sectionWidth + row / type.sectionHeight
            Cell(row, col, (shift + col) % n + 1)
        }
        val cages = if (type.name.startsWith("Killer")) {
            cells.groupBy { cell ->
                when {
                    singletons -> cell.row * n + cell.col
                    cell.row < 2 && cell.col < 2 -> 0
                    else -> cell.row * n + cell.col / 2
                }
            }.values.mapIndexed { id, group -> Cage(id, group.sumOf { it.value }, group) }
        } else null
        return SudokuBoard(
            uid = 23,
            type = type,
            difficulty = GameDifficulty.Challenge,
            initialBoard = cells.joinToString("") { if (it.row == it.col) "0" else it.value.toString(13) },
            solvedBoard = cells.joinToString("") { it.value.toString(13) },
            folderId = 7,
            killerCages = cages?.let(parser::killerSudokuCagesToString)
        )
    }
}
