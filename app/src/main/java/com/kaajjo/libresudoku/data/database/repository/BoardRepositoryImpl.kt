package com.kaajjo.libresudoku.data.database.repository

import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.dao.BoardDao
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository

class BoardRepositoryImpl(private val dao: BoardDao) : BoardRepository {
    override suspend fun getAllInFolder(folderUid: Long) = dao.getAllInFolder(folderUid)

    override fun getInFolderWithSaved(folderUid: Long) = dao.getInFolderWithSaved(folderUid)

    override suspend fun get(uid: Long) = dao.get(uid)

    override suspend fun findPuzzleMatches(type: GameType, givens: String) = dao.findPuzzleMatches(type, givens)

    override suspend fun insertInNewFolder(boards: List<SudokuBoard>, folder: Folder) =
        dao.insertInNewFolder(boards, folder)

    override suspend fun insert(boards: List<SudokuBoard>) = dao.insert(boards)

    override suspend fun insert(board: SudokuBoard) = dao.insert(board)

    override suspend fun removeFromFolder(folderUid: Long, ids: List<Long>) = dao.removeFromFolder(folderUid, ids)

    override suspend fun move(source: Long, destination: Long, ids: List<Long>) = dao.move(source, destination, ids)

    override suspend fun update(board: SudokuBoard) = dao.update(board)
}
