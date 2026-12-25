package com.kaajjo.libresudoku.ui.explore_folder

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.qqwing.QQWingController
import com.kaajjo.libresudoku.ui.components.generation.GenerationSession
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.observeWinStreak
import com.kaajjo.libresudoku.navArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ExploreFolderViewModel @Inject constructor(
    private val boardRepository: BoardRepository,
    folderRepository: FolderRepository,
    savedGameRepository: SavedGameRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val folderUid = savedStateHandle.navArgs<ExploreFolderScreenNavArgs>().folderUid

    val folder = folderRepository.get(folderUid)
    val games = boardRepository.getInFolderWithSaved(folderUid)
    internal val winStreak = savedGameRepository.observeWinStreak()

    var gameUidToPlay: Long? by mutableStateOf(null)
    var readyToPlay by mutableStateOf(false)

    var inSelectionMode by mutableStateOf(false)
    var selectedBoardsList by mutableStateOf(emptyList<SudokuBoard>())

    val folders = folderRepository.getAll()

    val generation = GenerationSession(viewModelScope, onError = { exception ->
        Log.e(TAG, "Unable to generate or save Sudoku puzzles for a folder", exception)
    })

    fun prepareSudokuToPlay(board: SudokuBoard) {
        gameUidToPlay = board.uid
        if (board.solvedBoard == "") {
            viewModelScope.launch {
                val qqWingController = QQWingController()
                val sudokuParser = SudokuParser()
                val boardToSolve = board.initialBoard.map { it.digitToInt(13) }.toIntArray()

                val solved = qqWingController.solve(boardToSolve, board.type)

                if (qqWingController.solutionCount == 1) {
                    boardRepository.update(
                        board.copy(solvedBoard = sudokuParser.boardToString(solved))
                    )
                    readyToPlay = true
                }
            }
        } else {
            readyToPlay = true
        }
    }

    fun addToSelection(board: SudokuBoard) {
        var currentSelected = selectedBoardsList
        currentSelected = if (!currentSelected.contains(board)) {
            currentSelected + board
        } else {
            currentSelected - board
        }
        selectedBoardsList = currentSelected
    }

    fun addAllToSelection(boards: List<SudokuBoard>) {
        selectedBoardsList = boards
    }

    fun removeFromFolder(ids: List<Long>) {
        viewModelScope.launch {
            boardRepository.removeFromFolder(folderUid, ids)
            selectedBoardsList = emptyList()
            inSelectionMode = false
        }
    }

    fun moveBoards(destination: Long) {
        val ids = selectedBoardsList.map { it.uid }
        viewModelScope.launch {
            boardRepository.move(folderUid, destination, ids)
            selectedBoardsList = emptyList()
        }
    }

    fun generateSudoku(type: GameType, difficulty: GameDifficulty, numberToGenerate: Int) {
        generation.start(type, difficulty, numberToGenerate) { result ->
            val parser = SudokuParser()
            Log.d("BOARD", parser.boardToString(result.puzzle))
            val board = SudokuBoard(
                uid = 0L,
                type = type,
                difficulty = result.difficulty,
                initialBoard = parser.boardToString(result.puzzle),
                solvedBoard = parser.boardToString(result.solution),
                killerCages = result.killerCages?.let(parser::killerSudokuCagesToString),
                folderId = folderUid,
                ratingMetadata = result.ratingMetadata
            )
            withContext(Dispatchers.IO) { boardRepository.insert(board) }
        }
    }

    private companion object {
        const val TAG = "ExploreFolderVM"
    }
}
