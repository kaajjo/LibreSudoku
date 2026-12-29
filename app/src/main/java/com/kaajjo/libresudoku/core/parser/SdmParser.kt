package com.kaajjo.libresudoku.core.parser

import com.kaajjo.libresudoku.data.database.model.SudokuBoard

/**
 * .sdm - is a very simple format.
 * Each line is a single puzzle.
 * Empty cells can be represented by a zero or a dot
 * Example: 000605000003020800045090270500000001062000540400000007098060450006040700000203000
 */
class SdmParser : FileImportParser {
    override fun toBoards(content: String): FileImportResult = FileImportResult.fromBoards(
        content.removePrefix("\uFEFF").lineSequence().mapNotNull(::parseClassicBoard).toList()
    )

    /**
     * Exports one puzzle per line
     *
     * @param boards puzzles in export order
     * @return SDM text or an empty string for an empty folder
     */
    fun boardsToSdm(boards: List<SudokuBoard>): String =
        boards.joinToString("\n") { it.initialBoard }
}
