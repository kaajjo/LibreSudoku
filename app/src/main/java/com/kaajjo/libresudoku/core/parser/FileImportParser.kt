package com.kaajjo.libresudoku.core.parser

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal fun readPuzzleFile(input: InputStream): FileImportResult {
    return try {
        input.buffered().use { stream ->
            stream.mark(2)
            val gzip = stream.read() == 0x1f && stream.read() == 0x8b
            stream.reset()
            if (gzip) {
                return GZIPInputStream(stream).use(OpenSudokuV4Parser::toBoards)
            }

            if (stream.startsWithJsonObject()) {
                return OpenSudokuV4Parser.toBoards(stream)
            }

            val content = stream.bufferedReader().readText()
            when {
                content.contains("<opensudoku") -> OpenSudokuParser().toBoards(content)
                content.contains("<onegravitysudoku") -> GsudokuParser().toBoards(content)
                else -> SdmParser().toBoards(content)
            }
        }
    } catch (_: IOException) {
        FileImportResult.Failure
    }
}

// Skip the optional UTF-8 BOM and leading whitespace, leaving the first content byte unread.
private fun BufferedInputStream.startsWithJsonObject(): Boolean {
    mark(3)
    if (read() != 0xef || read() != 0xbb || read() != 0xbf) reset()
    var first: Int
    do {
        mark(1)
        first = read()
    } while (first in 0..127 && first.toChar().isWhitespace())
    reset()
    return first == '{'.code
}

interface FileImportParser {
    /**
     *  Extracts 9x9 initial boards
     */
    fun toBoards(content: String): FileImportResult
}

sealed interface FileImportResult {
    data class Success(val boards: List<String>) : FileImportResult {
        init {
            require(boards.isNotEmpty())
        }
    }

    data object Failure : FileImportResult

    companion object {
        internal fun fromBoards(boards: List<String>): FileImportResult =
            if (boards.isEmpty()) Failure else Success(boards.toList())
    }
}

/**
 * Normalizes supported empty cells and rejects characters the board reader cannot handle
 */
fun parseClassicBoard(data: String?): String? {
    val board = data?.trim() ?: return null
    return board.takeIf { it.length == 81 && it.all { char -> char in '0'..'9' || char == '.' } }
        ?.replace('.', '0')
}
