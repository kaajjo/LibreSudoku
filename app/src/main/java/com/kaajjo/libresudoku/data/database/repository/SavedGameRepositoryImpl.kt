package com.kaajjo.libresudoku.data.database.repository

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.dao.SavedGameDao
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository

class SavedGameRepositoryImpl(private val dao: SavedGameDao) : SavedGameRepository {
    override fun getResults() = dao.getResults()

    override suspend fun get(uid: Long) = dao.get(uid)

    override fun getWithBoards() = dao.getSavedWithBoards()

    override fun getLastPlayable(limit: Int, inFoldersOnly: Boolean) = dao.getLastPlayable(limit, inFoldersOnly)

    override fun getRecords(difficulty: GameDifficulty?, type: GameType?, limit: Int) =
        dao.getRecords(difficulty, type, limit)

    override fun getRecordTimes(difficulty: GameDifficulty?, type: GameType?) =
        dao.getRecordTimes(difficulty, type)

    override suspend fun hideRecord(uid: Long) = dao.hideRecord(uid)

    override suspend fun save(game: SavedGame) = dao.save(game)
}
