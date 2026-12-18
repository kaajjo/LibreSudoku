package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.Record
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.RecordRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.toJavaDuration

data class GameSnapshot(
    val board: SudokuBoard,
    val gameBoard: List<List<Cell>>,
    val notes: List<Note>,
    val duration: Duration,
    val mistakesCount: Int,
    val endGame: Boolean,
    val giveUp: Boolean
)

/**
 * Saves the current game and records a win only on the move that ends the game
 * Subsequent saves of the completed game must pass `finishing = false` to avoid duplicate records
 */
class SaveGameUseCase @Inject constructor(
    private val savedGameRepository: SavedGameRepository,
    private val recordRepository: RecordRepository
) {
    private val parser = SudokuParser()

    suspend operator fun invoke(snapshot: GameSnapshot, finishing: Boolean) {
        val board = snapshot.board
        val existing = savedGameRepository.get(board.uid)
        val now = ZonedDateTime.now()
        val saved = SavedGame(
            uid = board.uid,
            currentBoard = parser.boardToString(snapshot.gameBoard),
            notes = parser.notesToString(snapshot.notes),
            timer = snapshot.duration.toJavaDuration(),
            mistakes = snapshot.mistakesCount,
            completed = snapshot.endGame,
            giveUp = snapshot.giveUp,
            canContinue = !snapshot.endGame,
            lastPlayed = now,
            startedAt = existing?.startedAt ?: now,
            finishedAt = if (snapshot.endGame) existing?.finishedAt ?: now else null
        )
        if (existing == null) savedGameRepository.insert(saved) else savedGameRepository.update(saved)
        if (finishing && snapshot.endGame && !snapshot.giveUp) {
            recordRepository.insert(
                Record(
                    board_uid = board.uid, type = board.type, difficulty = board.difficulty,
                    date = now, time = saved.timer
                )
            )
        }
    }
}
