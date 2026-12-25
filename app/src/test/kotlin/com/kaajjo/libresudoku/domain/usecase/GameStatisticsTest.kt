package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.database.model.GameResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameStatisticsTest {
    private val won = GameResult(GameStatus.WON, false)
    private val active = GameResult(GameStatus.IN_PROGRESS, false)
    private val skipped = active.copy(streakInterrupted = true)

    @Test
    fun onlyFinishedGamesAffectTheWinRate() {
        assertNull(gameStatistics(emptyList()).winRate)
        assertNull(gameStatistics(listOf(skipped, active)).winRate)
        val losses = listOf(GameStatus.GIVEN_UP, GameStatus.MISTAKES_LIMIT_REACHED, GameStatus.LOST)
        for (loss in losses) {
            val result = gameStatistics(listOf(won, skipped, GameResult(loss, false), active))
            assertEquals(4, result.started)
            assertEquals(2, result.finished)
            assertEquals(1, result.won)
            assertEquals(50, result.winRate)
            assertEquals(WinStreak(0, 1, true), result.streak)
            assertEquals(0, gameStatistics(listOf(GameResult(loss, false))).winRate)
        }
    }

    @Test
    fun interruptedGameStillCountsAsAWinOrLossWhenFinished() {
        val before = gameStatistics(listOf(won, skipped, won, active))
        val win = gameStatistics(listOf(won, skipped.copy(status = GameStatus.WON), won, active))
        val loss = gameStatistics(listOf(won, skipped.copy(status = GameStatus.GIVEN_UP), won, active))
        assertEquals(100, before.winRate)
        assertEquals(2, before.finished)
        assertEquals(3, win.won)
        assertEquals(100, win.winRate)
        assertEquals(67, loss.winRate)
        assertEquals(WinStreak(1, 1, true), before.streak)
        assertEquals(before.streak, win.streak)
        assertEquals(before.streak, loss.streak)
    }
}
