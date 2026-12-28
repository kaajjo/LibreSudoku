package com.kaajjo.libresudoku.domain.repository

import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.PuzzleMatch
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.coroutines.flow.Flow

interface BoardRepository {
    suspend fun getAllInFolder(folderUid: Long): List<SudokuBoard>

    fun getInFolderWithSaved(folderUid: Long): Flow<Map<SudokuBoard, SavedGame?>>

    suspend fun get(uid: Long): SudokuBoard

    /**
     * Matches the variant and givens only, leaving cage comparison to the caller
     *
     * @param type Sudoku variant
     * @param givens initial clues
     * @return candidates for cage and progress checks
     */
    suspend fun findPuzzleMatches(type: GameType, givens: String): List<PuzzleMatch>

    /**
     * Creates the folder and inserts all puzzles in a single transaction
     *
     * @param boards imported puzzles
     * @param folder destination to create
     * @return new folder identifier
     */
    suspend fun insertInNewFolder(boards: List<SudokuBoard>, folder: Folder): Long

    suspend fun insert(boards: List<SudokuBoard>): List<Long>

    suspend fun insert(board: SudokuBoard): Long

    /**
     * Inserts a new board and its progress in a single transaction
     *
     * @param board original puzzle, copied without its ID or folder
     * @param progress current entries and notes
     * @return new board identifier
     */
    suspend fun insertWithProgress(board: SudokuBoard, progress: GameState): Long

    /**
     * Removes selected puzzles while preserving any play history
     *
     * @param folderUid source folder
     * @param ids selected board identifiers
     */
    suspend fun removeFromFolder(folderUid: Long, ids: List<Long>)

    suspend fun move(source: Long, destination: Long, ids: List<Long>)

    suspend fun update(board: SudokuBoard)
}
