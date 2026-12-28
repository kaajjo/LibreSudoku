package com.kaajjo.libresudoku.data.database.repository

import androidx.room.withTransaction
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.AppDatabase
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import java.time.Duration
import java.time.ZonedDateTime

class BoardRepositoryImpl(private val appDatabase: AppDatabase) : BoardRepository {
    private val dao = appDatabase.boardDao()

    override suspend fun getAllInFolder(folderUid: Long) = dao.getAllInFolder(folderUid)

    override fun getInFolderWithSaved(folderUid: Long) = dao.getInFolderWithSaved(folderUid)

    override suspend fun get(uid: Long) = dao.get(uid)

    override suspend fun findPuzzleMatches(type: GameType, givens: String) = dao.findPuzzleMatches(type, givens)

    override suspend fun insertInNewFolder(boards: List<SudokuBoard>, folder: Folder) =
        dao.insertInNewFolder(boards, folder)

    override suspend fun insert(boards: List<SudokuBoard>) = dao.insert(boards)

    override suspend fun insert(board: SudokuBoard) = dao.insert(board)

    override suspend fun insertWithProgress(board: SudokuBoard, progress: GameState): Long =
        appDatabase.withTransaction {
            val uid = dao.insert(board.copy(uid = 0, folderId = null))
            val parser = SudokuParser()
            val now = ZonedDateTime.now()
            appDatabase.savedGameDao().save(
                SavedGame(
                    uid = uid,
                    currentBoard = parser.boardToString(progress.board),
                    notes = parser.notesToString(progress.notes),
                    timer = Duration.ZERO,
                    lastPlayed = now,
                    startedAt = now
                )
            )
            uid
        }

    override suspend fun removeFromFolder(folderUid: Long, ids: List<Long>) = dao.removeFromFolder(folderUid, ids)

    override suspend fun move(source: Long, destination: Long, ids: List<Long>) = dao.move(source, destination, ids)

    override suspend fun update(board: SudokuBoard) = dao.update(board)
}
