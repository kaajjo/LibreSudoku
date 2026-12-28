package com.kaajjo.libresudoku.data.backup

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.LegacySavedGame
import com.kaajjo.libresudoku.data.backup.serializer.ZonedDateTimeLongSerializer
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

const val BACKUP_SCHEME_VERSION = 4

typealias BackupData = BackupFile<SavedGameBackup>

/**
 * Backup envelope with version-specific saved games
 *
 * @param T saved game format
 * @property appVersionName application version
 * @property appVersionCode application build number
 * @property backupSchemeVersion file format version
 * @property createdAt export date
 * @property boards puzzles
 * @property folders puzzle folders
 * @property savedGames progress and outcomes
 * @property settings optional preferences
 */
@Serializable
data class BackupFile<T>(
    val appVersionName: String,
    val appVersionCode: Int,
    val backupSchemeVersion: Int = BACKUP_SCHEME_VERSION,
    @Serializable(with = ZonedDateTimeLongSerializer::class)
    val createdAt: ZonedDateTime,
    val boards: List<SudokuBoard>,
    val folders: List<Folder> = emptyList(),
    val savedGames: List<T>,
    val settings: SettingsBackup? = null
) {
    companion object {
        /**
         * Regex for auto backups
         */
        val regexAuto = """LibreSudoku-AutoBackup-\d+-\d+-\d+--\d+-\d+-\d+.json""".toRegex()

        /**
         * Filename for manual backups
         */
        val nameManual: String
            get() = "LibreSudoku-Backup-${
                ZonedDateTime.now()
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm-ss"))

            }"

        /**
         * Filename for auto backups
         */
        val nameAuto: String
            get() = "LibreSudoku-AutoBackup-${
            ZonedDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm-ss"))
        }"
    }
}

/**
 * Decodes the current backup format and upgrades older versions in memory
 *
 * @param source backup JSON
 * @return backup with normalized game states
 */
internal fun decodeBackup(source: String): BackupData {
    val json = Json { ignoreUnknownKeys = true }
    val root = json.parseToJsonElement(source).jsonObject
    val version = root["backupSchemeVersion"]?.jsonPrimitive?.int ?: 1
    if (version in 3..BACKUP_SCHEME_VERSION) {
        return json.decodeFromJsonElement<BackupData>(root).copy(backupSchemeVersion = BACKUP_SCHEME_VERSION)
    }
    check(version == 1 || version == 2) { "Unsupported backup version $version" }
    val records = root["records"]?.let {
        json.decodeFromJsonElement<List<LegacyRecord>>(it).associateBy { record -> record.boardUid }
    }.orEmpty()
    val backup = if (version == 1) {
        json.decodeFromJsonElement<BackupFile<LegacySavedGame>>(root).migrate(records.keys)
    } else {
        json.decodeFromJsonElement<BackupData>(root)
    }
    return backup.mergeRecords(records)
}

/**
 * Published result from a backup that stored records separately
 *
 * @property boardUid board identifier
 * @property time elapsed seconds
 * @property date completion time in epoch seconds
 */
@Serializable
private data class LegacyRecord(@SerialName("board_uid") val boardUid: Long, val time: Long, val date: Long)

private fun BackupFile<LegacySavedGame>.migrate(wins: Set<Long>): BackupData {
    val solutions = boards.associate { it.uid to it.solvedBoard }
    val ordered = savedGames.sortedWith(
        compareBy<LegacySavedGame> { it.startedAt ?: it.finishedAt ?: it.lastPlayed }.thenBy { it.uid }
    )
    return BackupData(
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        createdAt = createdAt,
        boards = boards,
        folders = folders,
        savedGames = ordered.mapIndexed { index, game ->
            game.migrate(
                solution = solutions.getValue(game.uid),
                hasRecord = game.uid in wins,
                startOrder = index + 1L,
                latest = index == ordered.lastIndex
            )
        },
        settings = settings
    )
}

private fun BackupData.mergeRecords(records: Map<Long, LegacyRecord>): BackupData {
    val games = savedGames.map { game ->
        val record = records[game.uid]
        when {
            game.status != GameStatus.WON -> game
            record == null -> game.copy(recordHidden = true)
            else -> game.copy(timer = record.time, finishedAt = record.date)
        }
    }
    // Match the database migration for records written without a saved position.
    val savedIds = savedGames.mapTo(mutableSetOf()) { it.uid }
    val missing = boards.mapNotNull { board ->
        val record = records[board.uid] ?: return@mapNotNull null
        if (board.uid in savedIds) return@mapNotNull null
        SavedGameBackup(
            uid = board.uid,
            currentBoard = board.solvedBoard.ifEmpty { board.initialBoard },
            notes = "",
            timer = record.time,
            status = GameStatus.WON,
            mistakes = 0,
            startOrder = -board.uid,
            streakInterrupted = false,
            lastPlayed = record.date,
            startedAt = null,
            finishedAt = record.date
        )
    }
    return copy(backupSchemeVersion = BACKUP_SCHEME_VERSION, savedGames = games + missing)
}
