package com.kaajjo.libresudoku.domain.repository

import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.FolderWithCount
import kotlinx.coroutines.flow.Flow

interface FolderRepository {
    fun getAll(): Flow<List<Folder>>

    fun getWithCounts(): Flow<List<FolderWithCount>>

    fun get(uid: Long): Flow<Folder>

    suspend fun insert(folder: Folder): Long

    suspend fun update(folder: Folder)

    /**
     * Removes a folder while preserving its played puzzles
     *
     * @param uid folder identifier
     */
    suspend fun delete(uid: Long)
}
