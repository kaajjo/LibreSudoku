package com.kaajjo.libresudoku.data.database.model

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import java.time.Duration
import java.time.ZonedDateTime

/**
 * A visible win projected from the saved game and its board
 *
 * @property boardUid board identifier
 * @property type Sudoku variant
 * @property difficulty puzzle difficulty
 * @property date completion date, if known
 * @property time elapsed play time
 */
data class Record(
    val boardUid: Long,
    val type: GameType,
    val difficulty: GameDifficulty,
    val date: ZonedDateTime?,
    val time: Duration
)

/**
 * Times across all visible wins matching the filter
 *
 * @property best fastest solution in seconds
 * @property average average solution time in whole seconds
 */
data class RecordTimes(val best: Long, val average: Long)
