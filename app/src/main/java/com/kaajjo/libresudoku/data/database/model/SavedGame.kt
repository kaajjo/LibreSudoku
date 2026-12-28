package com.kaajjo.libresudoku.data.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.ForeignKey.Companion.CASCADE
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kaajjo.libresudoku.core.GameStatus
import java.time.Duration
import java.time.ZonedDateTime

/**
 * The single playthrough of a puzzle
 *
 * @property uid board identifier
 * @property currentBoard player entries and givens
 * @property notes pencil marks
 * @property timer elapsed play time
 * @property status current state or final outcome
 * @property mistakes counted mistakes
 * @property startOrder play order, negative for old records with no saved position
 * @property streakInterrupted another game started before this one finished
 * @property lastPlayed last activity
 * @property startedAt first play, if known
 * @property finishedAt time of the final move, if known
 * @property recordHidden whether the player removed this win from the records list
 * @property currentMove active history node, null for games saved before move tracking
 * @property hintsUsed regular hints used across all branches
 * @property mistakesMade all flagged entries, including those outside the mistake limit
 * @property notesTaken notes added manually across all branches
 */
@Entity(
    tableName = "saved_game",
    indices = [
        Index("start_order"),
        Index("status", "last_played", "start_order"),
        Index("status", "record_hidden", "timer", "start_order")
    ],
    foreignKeys = [ForeignKey(
        onDelete = CASCADE,
        entity = SudokuBoard::class,
        parentColumns = arrayOf("uid"),
        childColumns = arrayOf("board_uid")
    )]
)
data class SavedGame(
    @PrimaryKey
    @ColumnInfo(name = "board_uid") val uid: Long,
    @ColumnInfo(name = "current_board") val currentBoard: String,
    @ColumnInfo(name = "notes") val notes: String,
    @ColumnInfo(name = "timer") val timer: Duration,
    @ColumnInfo(name = "status") val status: GameStatus = GameStatus.IN_PROGRESS,
    @ColumnInfo(name = "mistakes", defaultValue = "0") val mistakes: Int = 0,
    @ColumnInfo(name = "start_order") val startOrder: Long = 0,
    @ColumnInfo(name = "streak_interrupted", defaultValue = "0") val streakInterrupted: Boolean = false,
    @ColumnInfo(name = "last_played") val lastPlayed: ZonedDateTime? = null,
    @ColumnInfo(name = "started_at") val startedAt: ZonedDateTime? = null,
    @ColumnInfo(name = "finished_at") val finishedAt: ZonedDateTime? = null,
    @ColumnInfo(name = "record_hidden", defaultValue = "0") val recordHidden: Boolean = false,
    @ColumnInfo(name = "current_move") val currentMove: Int? = null,
    @ColumnInfo(name = "hints_used", defaultValue = "0") val hintsUsed: Int = 0,
    @ColumnInfo(name = "mistakes_made", defaultValue = "0") val mistakesMade: Int = 0,
    @ColumnInfo(name = "notes_taken", defaultValue = "0") val notesTaken: Int = 0,
)
