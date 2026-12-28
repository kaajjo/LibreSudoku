package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.toJavaDuration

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
 */
data class GameSnapshot(
    val boardUid: Long,
    val gameBoard: List<List<Cell>>,
    val notes: List<Note>,
    val duration: Duration,
    val mistakesCount: Int,
    val status: GameStatus,
    val history: HistoryUpdate
)

/**
 * Serializes a snapshot for persistence
 */
class SaveGameUseCase @Inject constructor(
    private val savedGameRepository: SavedGameRepository
) {
    private val parser = SudokuParser()

    /**
     * Saves the captured position and outcome
     *
     * @param snapshot game state at the time of the request
     */
    suspend operator fun invoke(snapshot: GameSnapshot) {
        val now = ZonedDateTime.now()
        val saved = SavedGame(
            uid = snapshot.boardUid,
            currentBoard = parser.boardToString(snapshot.gameBoard),
            notes = parser.notesToString(snapshot.notes),
            timer = snapshot.duration.toJavaDuration(),
            mistakes = snapshot.mistakesCount,
            status = snapshot.status,
            lastPlayed = now,
            startedAt = now,
            finishedAt = now.takeIf { snapshot.status.isFinished }
        )
        savedGameRepository.save(saved, snapshot.history)
    }
}
