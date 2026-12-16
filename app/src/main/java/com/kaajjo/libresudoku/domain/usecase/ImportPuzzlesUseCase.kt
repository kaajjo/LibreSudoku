package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Imports classic 9×9 puzzles into the selected folder
 * If `folderUid` is null, creates a folder using `folderName` or the puzzle count as its name
 */
class ImportPuzzlesUseCase @Inject constructor(
    private val folderRepository: FolderRepository,
    private val boardRepository: BoardRepository
) {
    suspend operator fun invoke(
        puzzles: List<String>,
        difficulty: GameDifficulty,
        folderUid: Long?,
        folderName: String?
    ) {
        val destination = folderUid ?: folderRepository.insert(
            Folder(
                uid = 0,
                name = folderName ?: puzzles.size.toString(),
                createdAt = ZonedDateTime.now()
            )
        )
        val boards = puzzles.map { puzzle ->
            SudokuBoard(
                uid = 0,
                initialBoard = puzzle,
                solvedBoard = "",
                difficulty = difficulty,
                type = GameType.Default9x9,
                folderId = destination
            )
        }
        boardRepository.insert(boards)
    }
}
