package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Imports classic 9×9 puzzles into the selected folder
 * If `folderUid` is null, creates a folder using `folderName` or the puzzle count as its name
 */
class ImportPuzzlesUseCase @Inject constructor(
    private val boardRepository: BoardRepository
) {
    /**
     * Imports the entire batch in one transaction
     *
     * @param puzzles serialized puzzles
     * @param difficulty assigned difficulty
     * @param folderUid existing folder, if chosen
     * @param folderName name for a new folder
     */
    suspend operator fun invoke(
        puzzles: List<String>,
        difficulty: GameDifficulty,
        folderUid: Long?,
        folderName: String?
    ) {
        val boards = puzzles.map { puzzle ->
            SudokuBoard(
                uid = 0,
                initialBoard = puzzle,
                solvedBoard = "",
                difficulty = difficulty,
                type = GameType.Default9x9,
                folderId = folderUid
            )
        }
        if (folderUid != null) {
            boardRepository.insert(boards)
        } else {
            val folder = Folder(0, folderName ?: puzzles.size.toString(), ZonedDateTime.now())
            boardRepository.insertInNewFolder(boards, folder)
        }
    }
}
