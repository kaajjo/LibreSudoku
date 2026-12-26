package com.kaajjo.libresudoku.core.sharing

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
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
    private val killer = "libresudoku://p/1/k6/DJOQWYSAaEKMKMCUaEWYGAOQOQWYCIaEKMSADAcLBwUFCQcLAwcHCwMHBQmOdvAn"

    @Test
    fun keepsV1LinksStable() {
        assertEquals(classic, codec.encode(fixture(GameType.Default6x6)))
        assertEquals(killer, codec.encode(fixture(GameType.Killer6x6)))
        assertEquals("023456406123230561561034345602612340", codec.decode(killer).initialBoard)
    }

    @Test
    fun roundTripsAllVariantsWithoutLocalState() {
        for (type in GameType.entries - GameType.Unspecified) {
            val board = fixture(type)
            val uri = codec.encode(board)
            val imported = codec.decode(uri)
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
    fun acceptsLargestKillerAndChecksUnusedBitsForOddSizes() {
        val board = fixture(GameType.Killer12x12, singletons = true)
        val uri = codec.encode(board)
        assertEquals(PuzzleShareCodec.MAX_URI_LENGTH, uri.length)
        assertEquals(board.killerCages, codec.decode(uri).killerCages)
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
        invalid(rewrite(killer) { it[27]++ })
        invalid(rewrite(killer) { it[0] = 4 }) // Missing an internal edge in a 2x2 cage
        invalid(rewrite(killer) { it[26]++ }) // Link off the bottom
        invalid(rewrite(killer) { it[26] = (it[26] + 2).toByte() }) // Link off the right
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
