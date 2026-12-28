package com.kaajjo.libresudoku.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.data.database.model.GameMove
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

    /**
     * Loads the entire tree for one saved game
     *
     * @param uid board ID
     * @return move rows in increasing ID order
     */
    @Query("SELECT * FROM game_move WHERE board_uid = :uid ORDER BY id")
    abstract suspend fun moves(uid: Long): List<GameMove>

    /**
     * Inserts new moves and replaces existing rows with matching board and move IDs
     *
     * @param moves rows to write
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putMoves(moves: List<GameMove>)

    /**
     * Clears the tree when a game restarts
     *
     * @param uid board ID
     */
    @Query("DELETE FROM game_move WHERE board_uid = :uid")
    protected abstract suspend fun clearMoves(uid: Long)

    /**
     * Deletes pruned moves from one game
     *
     * @param uid board ID
     * @param ids move IDs in this batch
     */
    @Query("DELETE FROM game_move WHERE board_uid = :uid AND id IN (:ids)")
    protected abstract suspend fun deleteMoves(uid: Long, ids: List<Int>)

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
     * @param history move changes captured with this snapshot
     */
    @Transaction
    open suspend fun save(game: SavedGame, history: HistoryUpdate? = null) {
        val previous = get(game.uid)
        if (previous?.status?.isFinished == true) return
        val saved = game.copy(currentMove = history?.currentId)
        if (previous == null) {
            interruptStreak(GameStatus.IN_PROGRESS)
            insert(saved.copy(startOrder = nextStartOrder()))
        } else {
            update(
                saved.copy(
                    startedAt = previous.startedAt,
                    startOrder = previous.startOrder,
                    streakInterrupted = previous.streakInterrupted
                )
            )
        }
        if (history == null) return
        if (history.reset) clearMoves(game.uid)
        else history.removed.chunked(900).forEach { deleteMoves(game.uid, it) }
        if (history.changed.isNotEmpty()) putMoves(history.changed.map { GameMove.from(game.uid, it) })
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
