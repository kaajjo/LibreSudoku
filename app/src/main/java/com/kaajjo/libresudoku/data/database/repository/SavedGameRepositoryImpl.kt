package com.kaajjo.libresudoku.data.database.repository

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.data.database.dao.SavedGameDao
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SavedGameRepositoryImpl(private val dao: SavedGameDao) : SavedGameRepository {
    override fun getResults() = dao.getResults()

    override suspend fun get(uid: Long) = dao.get(uid)

    override suspend fun moves(uid: Long, clues: List<List<Cell>>) = withContext(Dispatchers.Default) {
        val rows = dao.moves(uid)
        try {
            rows.map { it.toNode(clues) }
        } catch (_: IllegalArgumentException) {
            // The saved board remains playable even if the move format is invalid
            emptyList()
        }
    }

    override fun getWithBoards() = dao.getSavedWithBoards()

    override fun getLastPlayable(limit: Int, inFoldersOnly: Boolean) = dao.getLastPlayable(limit, inFoldersOnly)

    override fun getRecords(difficulty: GameDifficulty?, type: GameType?, limit: Int) =
        dao.getRecords(difficulty, type, limit)

    override fun getRecordTimes(difficulty: GameDifficulty?, type: GameType?) =
        dao.getRecordTimes(difficulty, type)

    override suspend fun hideRecord(uid: Long) = dao.hideRecord(uid)

    override suspend fun save(game: SavedGame, history: HistoryUpdate) = dao.save(game, history)
}
