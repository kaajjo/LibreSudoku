package com.kaajjo.libresudoku.core.parser

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import java.io.InputStream

/**
 * Imports original clues from OpenSudoku v4, skipping solutions and game history
 */
internal object OpenSudokuV4Parser {
    private val json = Json { ignoreUnknownKeys = true }

    @OptIn(ExperimentalSerializationApi::class)
    fun toBoards(input: InputStream): FileImportResult {
        val export = try {
            json.decodeFromStream<Export>(input)
        } catch (_: IllegalArgumentException) {
            return FileImportResult.Failure
        }
        if (export.format != "opensudoku" || export.version != JsonPrimitive(4)) {
            return FileImportResult.Failure
        }

        val boards = export.folders.flatMap { folder ->
            folder.puzzles.mapNotNull { puzzle ->
                puzzle.givens?.takeIf { it.length == 81 && it.all { digit -> digit in '0'..'9' } }
            }
        }
        return FileImportResult.fromBoards(boards)
    }

    @Serializable
    private class Export(val format: String, val version: JsonPrimitive, val folders: List<Folder>)

    @Serializable
    private class Folder(val puzzles: List<Puzzle>)

    @Serializable
    private class Puzzle(val givens: String? = null)
}
