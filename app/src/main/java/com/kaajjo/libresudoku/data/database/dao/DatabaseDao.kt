package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Query

@Dao
interface DatabaseDao {
    /**
     * Run before [clearSavedGames] so standalone boards can still be identified by their saves
     */
    @Query("DELETE FROM board WHERE folder_id IS NULL AND uid IN (SELECT board_uid FROM saved_game)")
    suspend fun clearStandaloneGames()

    @Query("DELETE FROM saved_game")
    suspend fun clearSavedGames()

    @Query("DELETE FROM board")
    suspend fun clearBoards()

    @Query("DELETE FROM Folder")
    suspend fun clearFolders()

    @Query("DELETE FROM sqlite_sequence WHERE name IN ('board', 'Folder')")
    suspend fun clearPrimaryKeyIndex()
}
