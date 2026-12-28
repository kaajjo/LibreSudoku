package com.kaajjo.libresudoku.domain.repository

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.data.database.model.GameResult
import com.kaajjo.libresudoku.data.database.model.RecentGame
import com.kaajjo.libresudoku.data.database.model.Record
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import kotlinx.coroutines.flow.Flow

interface SavedGameRepository {
    /**
     * Observes all outcomes, including interrupted games
     *
     * @return game results in start order
     */
    fun getResults(): Flow<List<GameResult>>

    suspend fun get(uid: Long): SavedGame?

    /**
     * Reads saved moves and checks their positions against the puzzle
     *
     * @param uid board ID
     * @param clues grid of original givens
     * @return moves in creation order, or an empty list for missing or invalid data
     */
    suspend fun moves(uid: Long, clues: List<List<Cell>>): List<MoveNode>

    fun getWithBoards(): Flow<Map<SavedGame, SudokuBoard>>

    fun getLastPlayable(limit: Int, inFoldersOnly: Boolean = false): Flow<List<RecentGame>>

    /**
     * Ranks visible wins by elapsed time, breaking ties by game start order
     *
     * @param difficulty optional difficulty filter
     * @param type optional variant filter
     * @param limit maximum entries
     * @return records in ascending time order
     */
    fun getRecords(difficulty: GameDifficulty?, type: GameType?, limit: Int): Flow<List<Record>>

    /**
     * Includes all matching visible wins, even those outside the leaderboard limit
     *
     * @param difficulty optional difficulty filter
     * @param type optional variant filter
     * @return fastest and average times, or null if no records match
     */
    fun getRecordTimes(difficulty: GameDifficulty?, type: GameType?): Flow<RecordTimes?>

    /**
     * Excludes a win from records and time statistics while keeping it in the win rate and streaks
     *
     * @param uid board identifier
     */
    suspend fun hideRecord(uid: Long)

    /**
     * The first save marks other unfinished games as breaks in the win streak
     *
     * @param game progress to save
     * @param history history changes for this position
     */
    suspend fun save(game: SavedGame, history: HistoryUpdate)
}
