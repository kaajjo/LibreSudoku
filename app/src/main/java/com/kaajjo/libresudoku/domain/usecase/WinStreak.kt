package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.database.model.GameResult
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Win streaks in the order games were started
 *
 * @property current consecutive wins since the last loss or interruption
 * @property best longest run of consecutive wins
 * @property hasActiveGame whether starting a game would interrupt another run
 */
internal data class WinStreak(val current: Int, val best: Int, val hasActiveGame: Boolean)

/**
 * Counts an interrupted game as a single break even after it is resumed and won
 *
 * @param games results in start order
 * @return streak totals and the current game's participation
 */
internal fun winStreak(games: List<GameResult>): WinStreak {
    var current = 0
    var best = 0
    var active = false
    for (game in games) {
        when {
            game.streakInterrupted -> current = 0
            game.status == GameStatus.IN_PROGRESS -> active = true
            game.status == GameStatus.WON -> {
                current++
                best = maxOf(best, current)
            }
            else -> current = 0
        }
    }
    return WinStreak(current, best, active)
}

/**
 * Checks the full history when the player requests a new game
 *
 * @return streak independent of the recent games display limit
 */
internal fun SavedGameRepository.observeWinStreak(): Flow<WinStreak> =
    getResults().map(::winStreak).flowOn(Dispatchers.Default)
