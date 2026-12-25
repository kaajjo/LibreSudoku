package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.database.model.GameResult
import kotlin.math.roundToInt

/**
 * Overall results including wins removed from the leaderboard
 *
 * @property started number of playthroughs
 * @property finished wins, surrenders and losses
 * @property won solved puzzles
 * @property streak runs of consecutive wins in play order
 * @property winRate rounded percentage of finished games won, or null until one ends
 */
internal data class GameStatistics(
    val started: Int,
    val finished: Int,
    val won: Int,
    val streak: WinStreak
) {
    val winRate: Int? get() = if (finished > 0) (won * 100.0 / finished).roundToInt() else null
}

/**
 * Summarizes completed outcomes independently of record visibility
 *
 * @param results outcomes ordered by start
 * @return counts, win rate and streaks
 */
internal fun gameStatistics(results: List<GameResult>): GameStatistics = GameStatistics(
    started = results.size,
    finished = results.count { it.status.isFinished },
    won = results.count { it.status == GameStatus.WON },
    streak = winStreak(results)
)
