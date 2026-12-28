package com.kaajjo.libresudoku.core.sharing

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.ClassicGameTypes
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.solver.SolveResult
import com.kaajjo.libresudoku.core.solver.SudokuSolver
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.CRC32

class PuzzleCheckLimitException : RuntimeException("Puzzle check budget exhausted")

/**
 * @property board Original puzzle with a verified solution
 * @property progress Editable position including the givens, or null for a fresh puzzle
 */
data class SharedPuzzle(val board: SudokuBoard, val progress: GameState?)

/**
 * V1 stores a 4-bit digit or marker per cell, followed by two cage links for Killer.
 * The second block holds a 4-bit entry or a size-bit note mask for each marked cell.
 * Both blocks are row-major, MSB first and zero-padded to whole bytes.
 * CRC32 covers the URI prefix and both blocks
 */
object PuzzleShareCodec {
    // k12 prefix + unpadded Base64URL of 108 grid bytes, up to 216 note bytes and 4 CRC bytes
    const val MAX_URI_LENGTH = 460
    private const val ENTRY = 13
    private const val NOTES = 14

    private class Variant(val type: GameType) {
        val classic = ClassicGameTypes.baseType(type)
        val killer = type != classic
        val prefix = "libresudoku://p/1/${if (killer) "k" else "c"}${type.size}/"
        val cellCount = type.size * type.size
        val width = if (killer) 6 else 4
        val gridBytes = (cellCount * width + 7) / 8
    }

    private val variants = listOf(
        Variant(GameType.Default6x6),
        Variant(GameType.Default9x9),
        Variant(GameType.Default12x12),
        Variant(GameType.Killer6x6),
        Variant(GameType.Killer9x9),
        Variant(GameType.Killer12x12)
    )
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val parser = SudokuParser()

    fun encode(board: SudokuBoard, progress: GameState? = null, checkpoint: () -> Unit = {}): String {
        val variant = requireNotNull(variants.find { it.type == board.type })
        require(board.initialBoard.length == variant.cellCount)
        val givens = IntArray(variant.cellCount) { index ->
            val char = board.initialBoard[index]
            if (char in SudokuParser.EMPTY_SEPARATORS) 0 else char.digitToInt(board.type.size + 1)
        }
        val solution = solve(variant, givens, withDeadline(checkpoint))
        val cages = if (variant.killer) {
            val source = parser.parseKillerSudokuCages(requireNotNull(board.killerCages))
            SharedCages.fromBoard(board.type.size, source, solution)
        } else {
            require(board.killerCages == null)
            null
        }
        val size = board.type.size
        val masks = IntArray(variant.cellCount)
        if (progress != null) {
            require(progress.board.size == size && progress.board.all { it.size == size })
            for ((row, col, value) in progress.notes) {
                require(row in 0 until size && col in 0 until size && value in 1..size)
                val index = row * size + col
                masks[index] = masks[index] or (1 shl (size - value))
            }
        }
        val grid = Bits(ByteArray(variant.gridBytes))
        val extra = Bits(ByteArray((variant.cellCount * size + 7) / 8))
        for (index in givens.indices) {
            val given = givens[index]
            val value = if (progress == null) given else progress.board[index / size][index % size].value
            require(value in 0..size && (given == 0 || given == value))
            require(value == 0 || masks[index] == 0)
            when {
                masks[index] != 0 -> {
                    grid.write(NOTES, 4)
                    extra.write(masks[index], size)
                }
                given == 0 && value != 0 -> {
                    grid.write(ENTRY, 4)
                    extra.write(value, 4)
                }
                else -> grid.write(given, 4)
            }
            if (cages != null) grid.write(cages.links[index], 2)
        }
        val bytes = ByteArray(variant.gridBytes + extra.byteCount + Int.SIZE_BYTES)
        grid.bytes.copyInto(bytes)
        extra.bytes.copyInto(bytes, variant.gridBytes, endIndex = extra.byteCount)
        ByteBuffer.wrap(bytes).putInt(bytes.size - Int.SIZE_BYTES, checksum(variant.prefix, bytes))
        return variant.prefix + encoder.encodeToString(bytes)
    }

    fun decode(uri: String, checkpoint: () -> Unit = {}): SharedPuzzle {
        require(uri.length <= MAX_URI_LENGTH)
        val variant = requireNotNull(variants.find { uri.startsWith(it.prefix) })
        val payload = uri.substring(variant.prefix.length)
        val bytes = Base64.getUrlDecoder().decode(payload)
        val end = bytes.size - Int.SIZE_BYTES
        require(end >= variant.gridBytes)
        require(encoder.encodeToString(bytes) == payload)
        require(ByteBuffer.wrap(bytes).getInt(end) == checksum(variant.prefix, bytes))
        val grid = Bits(bytes.copyOf(variant.gridBytes))
        val extra = Bits(bytes.copyOfRange(variant.gridBytes, end))
        val size = variant.type.size
        val links = IntArray(variant.cellCount)
        val givens = IntArray(variant.cellCount)
        val entries = IntArray(variant.cellCount)
        val notes = mutableListOf<Note>()
        for (index in givens.indices) {
            when (val digit = grid.read(4)) {
                in 0..size -> givens[index] = digit
                ENTRY -> {
                    entries[index] = extra.read(4)
                    require(entries[index] in 1..size)
                }
                NOTES -> {
                    val mask = extra.read(size)
                    require(mask != 0)
                    for (value in 1..size) {
                        if (mask and (1 shl (size - value)) != 0) {
                            notes += Note(index / size, index % size, value)
                        }
                    }
                }
                else -> throw IllegalArgumentException("Invalid cell marker")
            }
            if (variant.killer) links[index] = grid.read(2)
        }
        grid.requireEnd()
        val hasProgress = extra.byteCount != 0
        val legacySums = variant.killer && !hasProgress && extra.bytes.isNotEmpty()
        if (!legacySums) extra.requireEnd()
        val check = withDeadline(checkpoint)
        val solution = solve(variant, givens, check)
        val cages = if (variant.killer) {
            SharedCages(links).toBoard(size, solution).also { groups ->
                // Early V1 builds appended one sum per cage to the original puzzle
                if (legacySums) {
                    require(extra.bytes.size == groups.size)
                    require(groups.indices.all { extra.bytes[it].toInt() == groups[it].sum })
                }
            }
        } else null
        val difficulty = try {
            ClassicDifficultyAdapter().evaluateKnownUnique(variant.classic, givens, check).difficulty
        } catch (_: EvaluationBudgetExceeded) {
            null
        } catch (_: PuzzleCheckLimitException) {
            // Uniqueness has already been checked, a rating is optional
            null
        }
        val board = SudokuBoard(
            uid = 0,
            initialBoard = parser.boardToString(givens),
            solvedBoard = parser.boardToString(solution),
            difficulty = difficulty ?: GameDifficulty.Unspecified,
            type = variant.type,
            killerCages = cages?.let(parser::killerSudokuCagesToString)
        )
        val progress = if (hasProgress) {
            val cells = List(size) { row ->
                List(size) { col ->
                    val i = row * size + col
                    val given = givens[i]
                    Cell(row, col, if (given == 0) entries[i] else given, locked = given != 0)
                }
            }
            GameState(cells, notes)
        } else null
        return SharedPuzzle(board, progress)
    }

    private class Bits(val bytes: ByteArray) {
        private var position = 0
        val byteCount get() = (position + 7) / 8

        fun write(value: Int, width: Int) {
            for (shift in width - 1 downTo 0) {
                val index = position / 8
                val bit = (value ushr shift) and 1
                bytes[index] = (bytes[index].toInt() or (bit shl (7 - position % 8))).toByte()
                position++
            }
        }

        fun read(width: Int): Int {
            require(position + width <= bytes.size * 8)
            var value = 0
            repeat(width) {
                val bit = (bytes[position / 8].toInt() ushr (7 - position % 8)) and 1
                value = (value shl 1) or bit
                position++
            }
            return value
        }

        fun requireEnd() {
            require(byteCount == bytes.size && read(bytes.size * 8 - position) == 0)
        }
    }

    private fun checksum(prefix: String, bytes: ByteArray): Int = CRC32().apply {
        update(prefix.encodeToByteArray())
        update(bytes, 0, bytes.size - Int.SIZE_BYTES)
    }.value.toInt()

    private fun withDeadline(checkpoint: () -> Unit): () -> Unit {
        val started = System.nanoTime()
        return {
            checkpoint()
            if (System.nanoTime() - started > 3_000_000_000L) throw PuzzleCheckLimitException()
        }
    }

    // LibreSudoku's Killer boards have a unique classical base, even without the cages
    private fun solve(variant: Variant, givens: IntArray, check: () -> Unit): IntArray {
        require(0 in givens && givens.any { it != 0 })
        return when (val result = SudokuSolver.solveBlocking(givens, variant.type, checkpoint = check)) {
            is SolveResult.Success -> {
                require(result.solutionCount == 1)
                result.solution
            }
            SolveResult.Impossible -> throw IllegalArgumentException("Puzzle has no solution")
            SolveResult.BudgetExceeded -> throw PuzzleCheckLimitException()
        }
    }
}
