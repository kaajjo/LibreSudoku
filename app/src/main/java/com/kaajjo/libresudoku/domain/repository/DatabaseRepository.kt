package com.kaajjo.libresudoku.domain.repository

import com.kaajjo.libresudoku.data.backup.BackupData

interface DatabaseRepository {
    /**
     * Reads all puzzle data in a single transaction
     *
     * @return backup before optional settings are attached
     */
    suspend fun snapshot(): BackupData

    /**
     * Clears play history while preserving folders and their puzzles
     */
    suspend fun clearHistory()

    /**
     * Replaces the database contents in one transaction
     *
     * @param backup decoded backup using the current game format
     */
    suspend fun restore(backup: BackupData)
}
