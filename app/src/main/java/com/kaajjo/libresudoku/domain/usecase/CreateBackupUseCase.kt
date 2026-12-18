package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.BuildConfig
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.backup.SettingsBackup
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.RecordRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Builds a JSON backup of boards, folders, saved games, records and optional settings
 * Returns `null` when `skipIfEmpty` is enabled and there are no boards
 */
class CreateBackupUseCase @Inject constructor(
    private val boardRepository: BoardRepository,
    private val folderRepository: FolderRepository,
    private val recordRepository: RecordRepository,
    private val savedGameRepository: SavedGameRepository,
    private val appSettingsManager: AppSettingsManager,
    private val themeSettingsManager: ThemeSettingsManager
) {
    private val json = Json { encodeDefaults = true }

    suspend operator fun invoke(
        includeSettings: Boolean,
        skipIfEmpty: Boolean = false
    ): String? = withContext(Dispatchers.Default) {
        val boards = boardRepository.getAll().first()
        if (skipIfEmpty && boards.isEmpty()) return@withContext null

        val backup = BackupData(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            createdAt = ZonedDateTime.now(),
            boards = boards,
            folders = folderRepository.getAll().first(),
            records = recordRepository.getAll().first(),
            savedGames = savedGameRepository.getAll().first(),
            settings = if (includeSettings) {
                SettingsBackup.getSettings(appSettingsManager, themeSettingsManager)
            } else null
        )
        json.encodeToString(backup)
    }
}
