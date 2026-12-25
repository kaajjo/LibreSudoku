package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.PuzzleMatch
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BoardDao {
    @Query("SELECT * FROM board")
    abstract suspend fun getAll(): List<SudokuBoard>

    @Query("SELECT * FROM board WHERE folder_id = :folderUid ORDER BY uid")
    abstract suspend fun getAllInFolder(folderUid: Long): List<SudokuBoard>

    @Query(
        """SELECT * FROM board LEFT JOIN saved_game ON board.uid = saved_game.board_uid
           WHERE folder_id = :folderUid ORDER BY board.uid DESC"""
    )
    abstract fun getInFolderWithSaved(folderUid: Long): Flow<Map<SudokuBoard, SavedGame?>>

    @Query("SELECT * FROM board WHERE uid = :uid")
    abstract suspend fun get(uid: Long): SudokuBoard

    @Query(
        """SELECT b.uid, b.folder_id AS folderId, b.killer_cages AS killerCages, s.status
           FROM board b LEFT JOIN saved_game s ON b.uid = s.board_uid
           WHERE b.type = :type AND b.initial_board = :givens COLLATE NOCASE
           ORDER BY s.last_played DESC, s.start_order DESC, b.uid DESC"""
    )
    abstract suspend fun findPuzzleMatches(type: GameType, givens: String): List<PuzzleMatch>

    @Insert
    protected abstract suspend fun insertFolder(folder: Folder): Long

    @Transaction
    open suspend fun insertInNewFolder(boards: List<SudokuBoard>, folder: Folder): Long {
        val folderId = insertFolder(folder)
        insert(boards.map { it.copy(folderId = folderId) })
        return folderId
    }

    @Insert
    abstract suspend fun insert(boards: List<SudokuBoard>): List<Long>

    @Insert
    abstract suspend fun insert(board: SudokuBoard): Long

    @Query(
        """DELETE FROM board WHERE folder_id = :folderUid AND uid IN (:ids)
           AND NOT EXISTS (SELECT 1 FROM saved_game WHERE board_uid = board.uid)"""
    )
    protected abstract suspend fun deleteUnplayed(folderUid: Long, ids: List<Long>)

    @Query("UPDATE board SET folder_id = :destination WHERE folder_id = :source AND uid IN (:ids)")
    protected abstract suspend fun moveBatch(source: Long, destination: Long?, ids: List<Long>)

    /**
     * Keeps played boards in history and permanently removes only unused puzzles
     *
     * @param folderUid source folder identifier
     * @param ids selected board identifiers
     */
    @Transaction
    open suspend fun removeFromFolder(folderUid: Long, ids: List<Long>) {
        ids.chunked(BATCH_SIZE).forEach { batch ->
            deleteUnplayed(folderUid, batch)
            moveBatch(folderUid, null, batch)
        }
    }

    /**
     * Moves only boards still in the source folder
     *
     * @param source original folder
     * @param destination target folder
     * @param ids selected board identifiers
     */
    @Transaction
    open suspend fun move(source: Long, destination: Long, ids: List<Long>) {
        ids.chunked(BATCH_SIZE).forEach { moveBatch(source, destination, it) }
    }

    @Update
    abstract suspend fun update(board: SudokuBoard)

    private companion object {
        // Leave room for folder IDs under the 999 parameter limit on older Android versions.
        const val BATCH_SIZE = 900
    }
}
