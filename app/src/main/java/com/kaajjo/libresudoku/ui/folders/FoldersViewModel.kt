package com.kaajjo.libresudoku.ui.folders

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.parser.SdmParser
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject

@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val boardRepository: BoardRepository,
    savedGameRepository: SavedGameRepository,
    private val folderRepository: FolderRepository
) : ViewModel() {
    val folders = folderRepository.getWithCounts()

    var selectedFolder: Folder? by mutableStateOf(null)

    private val _sudokuListToImport = MutableStateFlow(emptyList<String>())
    val sudokuListToImport = _sudokuListToImport.asStateFlow()

    val lastSavedGames = savedGameRepository.getLastPlayable(limit = 10, inFoldersOnly = true)

    fun createFolder(name: String) {
        viewModelScope.launch {
            folderRepository.insert(
                Folder(
                    uid = 0,
                    name = name.trim(),
                    createdAt = ZonedDateTime.now()
                )
            )
        }
    }

    fun renameFolder(newName: String) {
        selectedFolder?.let {
            viewModelScope.launch {
                folderRepository.update(
                    it.copy(name = newName.trim())
                )
            }
        }
    }

    fun deleteFolder() {
        selectedFolder?.let {
            viewModelScope.launch {
                folderRepository.delete(it.uid)
            }
        }
    }

    suspend fun generateFolderExportData(folderUid: Long): ByteArray {
        val gamesInFolder = boardRepository.getAllInFolder(folderUid)

        val sdmParser = SdmParser()
        return sdmParser.boardsToSdm(gamesInFolder).toByteArray()
    }
}