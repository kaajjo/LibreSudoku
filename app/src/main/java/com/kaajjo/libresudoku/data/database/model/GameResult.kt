package com.kaajjo.libresudoku.data.database.model

import com.kaajjo.libresudoku.core.GameStatus

/**
 * Fields needed for streaks and win rates, without board contents or notes
 *
 * @property status current state or outcome
 * @property streakInterrupted another game started before this one finished
 */
data class GameResult(
    val status: GameStatus,
    val streakInterrupted: Boolean
)
