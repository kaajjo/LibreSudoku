package com.kaajjo.libresudoku.data.database.model

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import java.time.Duration
import java.time.ZonedDateTime

/**
 * Lightweight position for the recent games lists
 *
 * @property uid board identifier
 * @property currentBoard player entries and givens
 * @property type Sudoku variant
 * @property difficulty puzzle difficulty
 * @property timer elapsed play time
 * @property lastPlayed latest activity, if known
 */
data class RecentGame(
    val uid: Long,
    val currentBoard: String,
    val type: GameType,
    val difficulty: GameDifficulty,
    val timer: Duration,
    val lastPlayed: ZonedDateTime?
)
