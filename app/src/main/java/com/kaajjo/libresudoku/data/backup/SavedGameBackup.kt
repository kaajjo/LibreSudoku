package com.kaajjo.libresudoku.data.backup

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.database.model.SavedGame
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Saved game in backup versions 2 and 3
 *
 * @property uid board identifier
 * @property currentBoard saved player entries
 * @property notes pencil marks
 * @property timer elapsed seconds
 * @property status game state or outcome
 * @property mistakes counted mistakes
 * @property startOrder position in play history
 * @property streakInterrupted another game started before this one finished
 * @property lastPlayed last activity in epoch seconds
 * @property startedAt first play in epoch seconds
 * @property finishedAt end of play in epoch seconds
 * @property recordHidden win excluded from the leaderboard
 */
@Serializable
data class SavedGameBackup(
    val uid: Long,
    val currentBoard: String,
    val notes: String,
    val timer: Long,
    val status: GameStatus,
    val mistakes: Int,
    val startOrder: Long,
    val streakInterrupted: Boolean,
    val lastPlayed: Long?,
    val startedAt: Long?,
    val finishedAt: Long?,
    val recordHidden: Boolean = false
) {
    /**
     * Restores the saved progress and original streak participation
     *
     * @return game ready for insertion
     */
    fun toSavedGame(): SavedGame = SavedGame(
        uid = uid,
        currentBoard = currentBoard,
        notes = notes,
        timer = Duration.ofSeconds(timer),
        status = status,
        mistakes = mistakes,
        startOrder = startOrder,
        streakInterrupted = streakInterrupted,
        lastPlayed = lastPlayed?.toDateTime(),
        startedAt = startedAt?.toDateTime(),
        finishedAt = finishedAt?.toDateTime(),
        recordHidden = recordHidden
    )

    private fun Long.toDateTime(): ZonedDateTime = Instant.ofEpochSecond(this).atZone(ZoneId.systemDefault())
}

/**
 * Encodes a game independently of Room's column names
 *
 * @return saved progress for backup version 3
 */
internal fun SavedGame.toBackup(): SavedGameBackup = SavedGameBackup(
    uid = uid,
    currentBoard = currentBoard,
    notes = notes,
    timer = timer.seconds,
    status = status,
    mistakes = mistakes,
    startOrder = startOrder,
    streakInterrupted = streakInterrupted,
    lastPlayed = lastPlayed?.toEpochSecond(),
    startedAt = startedAt?.toEpochSecond(),
    finishedAt = finishedAt?.toEpochSecond(),
    recordHidden = recordHidden
)
