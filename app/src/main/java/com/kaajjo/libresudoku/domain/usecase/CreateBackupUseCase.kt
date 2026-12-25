package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.data.backup.SettingsBackup
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import com.kaajjo.libresudoku.domain.repository.DatabaseRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * Builds a JSON backup of boards, folders, saved games, records and optional settings
 * Returns `null` when `skipIfEmpty` is enabled and there are no boards
 */
class CreateBackupUseCase @Inject constructor(
    private val databaseRepository: DatabaseRepository,
    private val appSettingsManager: AppSettingsManager,
    private val themeSettingsManager: ThemeSettingsManager
) {
    private val json = Json { encodeDefaults = true }

    /**
     * Exports the current game data
     *
     * @param includeSettings include preferences in the file
     * @param skipIfEmpty skip export if there are no boards
     * @return backup JSON or null if skipped
     */
    suspend operator fun invoke(
        includeSettings: Boolean,
        skipIfEmpty: Boolean = false
    ): String? = withContext(Dispatchers.Default) {
        val snapshot = databaseRepository.snapshot()
        if (skipIfEmpty && snapshot.boards.isEmpty()) return@withContext null
        val settings = if (includeSettings) {
            SettingsBackup.getSettings(appSettingsManager, themeSettingsManager)
        } else null
        json.encodeToString(snapshot.copy(settings = settings))
    }
}
