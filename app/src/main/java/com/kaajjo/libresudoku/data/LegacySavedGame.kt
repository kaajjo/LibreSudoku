package com.kaajjo.libresudoku.data

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.backup.SavedGameBackup
import kotlinx.serialization.Serializable

/**
 * Legacy fields shared by database version 7 and backup version 1
 *
 * @property uid board identifier
 * @property currentBoard saved player entries
 * @property notes pencil marks
 * @property timer elapsed seconds
 * @property mistakes counted mistakes
 * @property completed also set when starting another game
 * @property giveUp voluntary surrender or mistake limit
 * @property canContinue whether the game could be resumed
 * @property lastPlayed last activity in epoch seconds
 * @property startedAt first play in epoch seconds
 * @property finishedAt end of play in epoch seconds
 */
@Serializable
internal data class LegacySavedGame(
    val uid: Long,
    val currentBoard: String,
    val notes: String,
    val timer: Long,
    val mistakes: Int = 0,
    val completed: Boolean = false,
    val giveUp: Boolean = false,
    val canContinue: Boolean = true,
    val lastPlayed: Long? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null
) {
    /**
     * Recovers a playable game even if loading it previously produced a false win
     *
     * @param solution stored solution, possibly unknown
     * @param hasRecord whether a winning move was recorded
     * @param startOrder reconstructed position in play history
     * @param latest whether this was the last game started
     * @return normalized save with a single status
     */
    fun migrate(solution: String, hasRecord: Boolean, startOrder: Long, latest: Boolean): SavedGameBackup {
        val incomplete = currentBoard.any { it in SudokuParser.EMPTY_SEPARATORS } ||
            (solution.isNotBlank() && '0' !in solution && !solution.equals(currentBoard, ignoreCase = true))
        val status = when {
            giveUp -> GameStatus.LOST
            canContinue || !completed -> GameStatus.IN_PROGRESS
            incomplete && !hasRecord -> GameStatus.IN_PROGRESS
            else -> GameStatus.WON
        }
        return SavedGameBackup(
            uid = uid,
            currentBoard = currentBoard,
            notes = notes,
            timer = timer,
            status = status,
            mistakes = mistakes,
            startOrder = startOrder,
            streakInterrupted = status == GameStatus.IN_PROGRESS && (completed || !latest),
            lastPlayed = lastPlayed,
            startedAt = startedAt,
            finishedAt = finishedAt.takeIf { status.isFinished }
        )
    }
}
