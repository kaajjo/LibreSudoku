package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.GameResult
import com.kaajjo.libresudoku.data.database.model.RecentGame
import com.kaajjo.libresudoku.data.database.model.Record
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.coroutines.flow.Flow

private const val VISIBLE_WINS = """
    FROM saved_game s JOIN board b ON b.uid = s.board_uid
    WHERE s.status = :won AND s.record_hidden = 0
      AND (:difficulty IS NULL OR b.difficulty = :difficulty)
      AND (:type IS NULL OR b.type = :type)
"""

@Dao
abstract class SavedGameDao {
    @Query("SELECT * FROM saved_game ORDER BY start_order")
    abstract suspend fun getAll(): List<SavedGame>

    @Query("SELECT status, streak_interrupted AS streakInterrupted FROM saved_game ORDER BY start_order")
    abstract fun getResults(): Flow<List<GameResult>>

    @Query("SELECT * FROM saved_game WHERE board_uid = :uid")
    abstract suspend fun get(uid: Long): SavedGame?

    @Query("SELECT * FROM saved_game JOIN board ON board_uid = board.uid ORDER BY start_order DESC")
    abstract fun getSavedWithBoards(): Flow<Map<SavedGame, SudokuBoard>>

    @Query(
        """SELECT b.uid, s.current_board AS currentBoard, b.type, b.difficulty, s.timer, s.last_played AS lastPlayed
           FROM saved_game s JOIN board b ON s.board_uid = b.uid
           WHERE s.status = :status AND (:inFoldersOnly = 0 OR b.folder_id IS NOT NULL)
           ORDER BY s.last_played DESC, s.start_order DESC LIMIT :limit"""
    )
    abstract fun getLastPlayable(
        limit: Int,
        inFoldersOnly: Boolean = false,
        status: GameStatus = GameStatus.IN_PROGRESS
    ): Flow<List<RecentGame>>

    @Query(
        "SELECT s.board_uid AS boardUid, b.type, b.difficulty, s.finished_at AS date, s.timer AS time " +
            VISIBLE_WINS + " ORDER BY s.timer, s.start_order LIMIT :limit"
    )
    abstract fun getRecords(
        difficulty: GameDifficulty?,
        type: GameType?,
        limit: Int,
        won: GameStatus = GameStatus.WON
    ): Flow<List<Record>>

    @Query(
        "SELECT MIN(s.timer) AS best, CAST(AVG(s.timer) AS INTEGER) AS average " +
            VISIBLE_WINS + " GROUP BY s.status"
    )
    abstract fun getRecordTimes(
        difficulty: GameDifficulty?,
        type: GameType?,
        won: GameStatus = GameStatus.WON
    ): Flow<RecordTimes?>

    @Query("UPDATE saved_game SET record_hidden = 1 WHERE board_uid = :uid AND status = :won")
    abstract suspend fun hideRecord(uid: Long, won: GameStatus = GameStatus.WON)

    @Query("UPDATE saved_game SET streak_interrupted = 1 WHERE status = :status AND streak_interrupted = 0")
    protected abstract suspend fun interruptStreak(status: GameStatus)

    @Query("SELECT COALESCE(MAX(start_order), 0) + 1 FROM saved_game WHERE start_order > 0")
    protected abstract suspend fun nextStartOrder(): Long

    /**
     * Starts or advances a game without reopening a finished game on a late autosave
     *
     * @param game snapshot from the game screen
     */
    @Transaction
    open suspend fun save(game: SavedGame) {
        val previous = get(game.uid)
        if (previous == null) {
            interruptStreak(GameStatus.IN_PROGRESS)
            insert(game.copy(startOrder = nextStartOrder()))
        } else if (!previous.status.isFinished) {
            update(
                game.copy(
                    startedAt = previous.startedAt,
                    startOrder = previous.startOrder,
                    streakInterrupted = previous.streakInterrupted
                )
            )
        }
    }

    @Insert
    protected abstract suspend fun insert(savedGame: SavedGame)

    @Update
    protected abstract suspend fun update(savedGame: SavedGame)

    /**
     * Imports the original order and streak participation without starting new games
     *
     * @param savedGames saved games in a backup
     */
    @Insert
    abstract suspend fun restore(savedGames: List<SavedGame>)
}
