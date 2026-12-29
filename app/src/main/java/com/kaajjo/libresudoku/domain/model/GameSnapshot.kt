package com.kaajjo.libresudoku.domain.model

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import kotlin.time.Duration

/**
 * Captured state of one game before an asynchronous save
 *
 * @property boardUid original puzzle identifier
 * @property gameBoard player entries and givens
 * @property notes pencil marks
 * @property duration elapsed play time
 * @property mistakesCount counted mistakes
 * @property status current state or final outcome
 * @property history changes to commit atomically with the board
 * @property hintsUsed regular hints used across all branches
 * @property mistakesMade all flagged entries, including those outside the mistake limit
 * @property notesTaken notes added manually across all branches
 */
data class GameSnapshot(
    val boardUid: Long,
    val gameBoard: List<List<Cell>>,
    val notes: List<Note>,
    val duration: Duration,
    val mistakesCount: Int,
    val status: GameStatus,
    val history: HistoryUpdate,
    val hintsUsed: Int,
    val mistakesMade: Int,
    val notesTaken: Int
)
