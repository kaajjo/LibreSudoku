package com.kaajjo.libresudoku.data.database.repository

import androidx.room.withTransaction
import com.kaajjo.libresudoku.BuildConfig
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.backup.toBackup
import com.kaajjo.libresudoku.data.database.AppDatabase
import com.kaajjo.libresudoku.domain.repository.DatabaseRepository
import java.time.ZonedDateTime

class DatabaseRepositoryImpl(
    private val appDatabase: AppDatabase
) : DatabaseRepository {
    override suspend fun snapshot(): BackupData = appDatabase.withTransaction {
        BackupData(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            createdAt = ZonedDateTime.now(),
            boards = appDatabase.boardDao().getAll(),
            folders = appDatabase.folderDao().getAll(),
            savedGames = appDatabase.savedGameDao().getAll().map { game ->
                val moves = if (game.currentMove != null) appDatabase.savedGameDao().moves(game.uid) else emptyList()
                game.toBackup(moves)
            }
        )
    }

    override suspend fun clearHistory() {
        appDatabase.withTransaction {
            val dao = appDatabase.databaseDao()
            dao.clearStandaloneGames()
            dao.clearSavedGames()
        }
    }

    override suspend fun restore(backup: BackupData) {
        appDatabase.withTransaction {
            val dao = appDatabase.databaseDao()
            dao.clearBoards()
            dao.clearFolders()
            dao.clearPrimaryKeyIndex()
            appDatabase.folderDao().insert(backup.folders)
            appDatabase.boardDao().insert(backup.boards)
            appDatabase.savedGameDao().restore(backup.savedGames.map { it.toSavedGame() })
            for (game in backup.savedGames) {
                if (game.moves.isNotEmpty()) appDatabase.savedGameDao().putMoves(game.moves.map { it.toMove(game.uid) })
            }
        }
    }
}
