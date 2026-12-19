package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.PuzzleMatch
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.coroutines.flow.Flow

@Dao
interface BoardDao {
    @Query("SELECT * FROM board")
    fun getAll(): Flow<List<SudokuBoard>>

    @Query("SELECT * FROM board WHERE difficulty == :gameDifficulty")
    fun getAll(gameDifficulty: GameDifficulty): Flow<List<SudokuBoard>>

    @Query("SELECT * FROM board WHERE folder_id == :folderUid")
    fun getAllInFolder(folderUid: Long): Flow<List<SudokuBoard>>

    @Query("SELECT * FROM board WHERE folder_id == :folderUid")
    fun getAllInFolderList(folderUid: Long): List<SudokuBoard>

    @Query("SELECT * FROM board")
    fun getAllList(): List<SudokuBoard>

    @Query(
        "SELECT * FROM board " +
                "LEFT OUTER JOIN saved_game ON board.uid = saved_game.board_uid " +
                "ORDER BY uid DESC"
    )
    fun getBoardsWithSavedGames(): Flow<Map<SudokuBoard, SavedGame?>>

    @Query(
        "SELECT * FROM board " +
                "LEFT OUTER JOIN saved_game ON board.uid = saved_game.board_uid " +
                "WHERE difficulty == :difficulty " +
                "ORDER BY uid DESC"
    )
    fun getBoardsWithSavedGames(difficulty: GameDifficulty): Flow<Map<SudokuBoard, SavedGame?>>


    @Query("SELECT * FROM board WHERE folder_id == :uid")
    fun getBoardsInFolderFlow(uid: Long): Flow<List<SudokuBoard>>

    @Query(
        "SELECT * FROM board " +
                "LEFT OUTER JOIN saved_game ON board.uid = saved_game.board_uid " +
                "WHERE folder_id == :folderUid " +
                "ORDER BY uid DESC"
    )
    fun getInFolderWithSaved(folderUid: Long): Flow<Map<SudokuBoard, SavedGame?>>

    @Query("SELECT * FROM board WHERE folder_id == :uid")
    fun getBoardsInFolder(uid: Long): List<SudokuBoard>


    @Query("SELECT * FROM board WHERE uid == :uid")
    suspend fun get(uid: Long): SudokuBoard

    @Query(
        "SELECT b.uid, b.folder_id AS folderId, b.killer_cages AS killerCages, " +
                "IFNULL(s.can_continue, 0) AS canContinue FROM board b " +
                "LEFT JOIN saved_game s ON b.uid = s.board_uid " +
                "WHERE b.type = :type AND b.initial_board = :givens COLLATE NOCASE " +
                "ORDER BY s.last_played DESC"
    )
    suspend fun findPuzzleMatches(type: GameType, givens: String): List<PuzzleMatch>

    @Insert
    suspend fun insertFolder(folder: Folder): Long

    @Transaction
    suspend fun insertInNewFolder(board: SudokuBoard, folder: Folder): Long {
        val folderId = insertFolder(folder)
        insert(board.copy(folderId = folderId))
        return folderId
    }

    @Insert
    suspend fun insert(boards: List<SudokuBoard>): List<Long>

    @Insert
    suspend fun insert(board: SudokuBoard): Long

    @Delete
    suspend fun delete(board: SudokuBoard)

    @Delete
    suspend fun delete(boards: List<SudokuBoard>)

    @Update
    suspend fun update(board: SudokuBoard)

    @Update
    suspend fun update(boards: List<SudokuBoard>)
}
