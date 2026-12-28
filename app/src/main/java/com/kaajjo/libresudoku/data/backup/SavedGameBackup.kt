package com.kaajjo.libresudoku.data.backup

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.database.model.GameMove
import com.kaajjo.libresudoku.data.database.model.SavedGame
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Saved game in backup versions 2 through 4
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
 * @property currentMove active branch position in version 4
 * @property moves snapshots and bookmarks in creation order
 * @property hintsUsed regular hints used across all branches
 * @property mistakesMade all flagged entries, including those outside the mistake limit
 * @property notesTaken notes added manually across all branches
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
    val recordHidden: Boolean = false,
    val currentMove: Int? = null,
    val moves: List<MoveBackup> = emptyList(),
    val hintsUsed: Int = 0,
    val mistakesMade: Int = 0,
    val notesTaken: Int = 0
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
        recordHidden = recordHidden,
        currentMove = currentMove,
        hintsUsed = hintsUsed,
        mistakesMade = mistakesMade,
        notesTaken = notesTaken
    )

    private fun Long.toDateTime(): ZonedDateTime = Instant.ofEpochSecond(this).atZone(ZoneId.systemDefault())
}

/**
 * Encodes a game independently of Room's column names
 *
 * @param moves history rows in creation order, if available
 * @return saved progress including any recorded moves
 */
internal fun SavedGame.toBackup(moves: List<GameMove> = emptyList()): SavedGameBackup = SavedGameBackup(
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
    recordHidden = recordHidden,
    currentMove = currentMove,
    moves = moves.map(MoveBackup::from),
    hintsUsed = hintsUsed,
    mistakesMade = mistakesMade,
    notesTaken = notesTaken
)
