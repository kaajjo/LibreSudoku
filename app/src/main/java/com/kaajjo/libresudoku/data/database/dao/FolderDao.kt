package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.FolderWithCount
import kotlinx.coroutines.flow.Flow

@Dao
abstract class FolderDao {
    @Query("SELECT * FROM Folder")
    abstract suspend fun getAll(): List<Folder>

    @Query("SELECT * FROM Folder ORDER BY uid")
    abstract fun observeAll(): Flow<List<Folder>>

    @Query(
        """SELECT f.*, COUNT(b.uid) AS puzzleCount FROM Folder f
           LEFT JOIN board b ON b.folder_id = f.uid GROUP BY f.uid ORDER BY f.uid"""
    )
    abstract fun getWithCounts(): Flow<List<FolderWithCount>>

    @Query("SELECT * FROM Folder WHERE uid = :uid")
    abstract fun get(uid: Long): Flow<Folder>

    @Insert
    abstract suspend fun insert(folder: Folder): Long

    @Insert
    abstract suspend fun insert(folders: List<Folder>)

    @Update
    abstract suspend fun update(folder: Folder)

    @Query(
        """UPDATE board SET folder_id = NULL WHERE folder_id = :uid
           AND EXISTS (SELECT 1 FROM saved_game WHERE board_uid = board.uid)"""
    )
    protected abstract suspend fun detachPlayedBoards(uid: Long)

    @Query("DELETE FROM Folder WHERE uid = :uid")
    protected abstract suspend fun deleteFolder(uid: Long)

    /**
     * Detaches played puzzles before the cascade deletes unused ones
     *
     * @param uid folder identifier
     */
    @Transaction
    open suspend fun delete(uid: Long) {
        detachPlayedBoards(uid)
        deleteFolder(uid)
    }
}
