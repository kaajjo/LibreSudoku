package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import javax.inject.Inject

/**
 * Restores the same move tree for active games and finished game reviews
 *
 * @param repository source of saved moves
 */
class LoadGameHistoryUseCase @Inject constructor(
    private val repository: SavedGameRepository
) {
    /**
     * Uses the current position as the root when saved moves are absent or inconsistent
     *
     * @param saved game record, or null before the first save
     * @param clues original puzzle used to validate the moves
     * @param board current board with player entries
     * @param notes current pencil marks
     * @return history positioned at the saved move
     */
    suspend operator fun invoke(
        saved: SavedGame?,
        clues: List<List<Cell>>,
        board: List<List<Cell>>,
        notes: List<Note>
    ): GameHistory {
        val current = Position.capture(board, notes)
        if (saved?.currentMove == null) return GameHistory(current)
        return GameHistory.restore(current, saved.currentMove, repository.moves(saved.uid, clues))
    }
}
