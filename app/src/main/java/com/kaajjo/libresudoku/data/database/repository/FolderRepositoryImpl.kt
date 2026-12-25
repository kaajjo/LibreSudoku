package com.kaajjo.libresudoku.data.database.repository

import com.kaajjo.libresudoku.data.database.dao.FolderDao
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.domain.repository.FolderRepository

class FolderRepositoryImpl(private val dao: FolderDao) : FolderRepository {
    override fun getAll() = dao.observeAll()

    override fun getWithCounts() = dao.getWithCounts()

    override fun get(uid: Long) = dao.get(uid)

    override suspend fun insert(folder: Folder) = dao.insert(folder)

    override suspend fun update(folder: Folder) = dao.update(folder)

    override suspend fun delete(uid: Long) = dao.delete(uid)
}
