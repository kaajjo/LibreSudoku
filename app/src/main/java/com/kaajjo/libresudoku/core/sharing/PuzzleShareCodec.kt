package com.kaajjo.libresudoku.core.sharing

import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.solver.SolveResult
import com.kaajjo.libresudoku.core.solver.SudokuSolver
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.CRC32

class PuzzleCheckLimitException : RuntimeException("Puzzle check budget exhausted")

/**
 * V1 packs givens in row-major order, most significant bit first, with zero padding
 * to a byte boundary. Killer adds right/down links after each digit and a byte per
 * cage sum in order of first cell. CRC32 covers the URI prefix and raw content
 */
object PuzzleShareCodec {
    // k12 prefix + unpadded Base64URL of 108 grid bytes, up to 144 sums and 4 CRC bytes
    const val MAX_URI_LENGTH = 364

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

    fun encode(board: SudokuBoard, checkpoint: () -> Unit = {}): String {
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
        val bytes = ByteArray(variant.gridBytes + (cages?.sums?.size ?: 0) + Int.SIZE_BYTES)
        val data = ByteBuffer.wrap(bytes)
        for (index in givens.indices) {
            val cell = if (cages == null) givens[index] else (givens[index] shl 2) or cages.links[index]
            val offset = index * variant.width
            val start = offset / 8
            // A cell spans at most two bytes, including the last cell before sums or CRC
            val bits = cell shl (16 - offset % 8 - variant.width)
            data.putShort(start, (data.getShort(start).toInt() or bits).toShort())
        }
        cages?.sums?.copyInto(bytes, variant.gridBytes)
        data.putInt(bytes.size - Int.SIZE_BYTES, checksum(variant.prefix, bytes))
        return variant.prefix + encoder.encodeToString(bytes)
    }

    fun decode(uri: String, checkpoint: () -> Unit = {}): SudokuBoard {
        require(uri.length <= MAX_URI_LENGTH)
        val variant = requireNotNull(variants.find { uri.startsWith(it.prefix) })
        val payload = uri.substring(variant.prefix.length)
        val bytes = Base64.getUrlDecoder().decode(payload)
        val sumCount = bytes.size - variant.gridBytes - Int.SIZE_BYTES
        require(if (variant.killer) sumCount in 1..variant.cellCount else sumCount == 0)
        require(encoder.encodeToString(bytes) == payload)
        val data = ByteBuffer.wrap(bytes)
        require(data.getInt(bytes.size - Int.SIZE_BYTES) == checksum(variant.prefix, bytes))
        val padding = variant.gridBytes * 8 - variant.cellCount * variant.width
        require(bytes[variant.gridBytes - 1].toInt() and ((1 shl padding) - 1) == 0)

        val links = IntArray(variant.cellCount)
        val givens = IntArray(variant.cellCount) { index ->
            val offset = index * variant.width
            val bits = data.getShort(offset / 8).toInt() ushr (16 - offset % 8 - variant.width)
            if (variant.killer) links[index] = bits and 3
            (bits ushr (variant.width - 4)) and 15
        }
        val check = withDeadline(checkpoint)
        val solution = solve(variant, givens, check)
        val cages = if (variant.killer) {
            val sums = bytes.copyOfRange(variant.gridBytes, variant.gridBytes + sumCount)
            SharedCages(links, sums).toBoard(variant.type.size, solution)
        } else null
        val difficulty = try {
            ClassicDifficultyAdapter().evaluateKnownUnique(variant.classic, givens, check).difficulty
        } catch (_: EvaluationBudgetExceeded) {
            null
        } catch (_: PuzzleCheckLimitException) {
            // Uniqueness has already been checked, a rating is optional
            null
        }
        return SudokuBoard(
            uid = 0,
            initialBoard = parser.boardToString(givens),
            solvedBoard = parser.boardToString(solution),
            difficulty = difficulty ?: GameDifficulty.Unspecified,
            type = variant.type,
            killerCages = cages?.let(parser::killerSudokuCagesToString)
        )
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
