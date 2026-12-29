package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.domain.model.GameSnapshot
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.time.toJavaDuration

/**
 * Serializes a snapshot for persistence
 *
 * @param savedGameRepository stores the game and move changes together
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
            hintsUsed = snapshot.hintsUsed,
            mistakesMade = snapshot.mistakesMade,
            notesTaken = snapshot.notesTaken,
            status = snapshot.status,
            lastPlayed = now,
            startedAt = now,
            finishedAt = now.takeIf { snapshot.status.isFinished }
        )
        savedGameRepository.save(saved, snapshot.history)
    }
}
