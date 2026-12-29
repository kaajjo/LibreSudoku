package com.kaajjo.libresudoku.ui.gameshistory.savedgame

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.LoadGameHistoryUseCase
import com.kaajjo.libresudoku.navArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.pow

/**
 * Loads saved game details and opens finished games for read-only playback
 *
 * @param boardRepository original puzzle and solution
 * @param savedGameRepository saved position and outcome
 * @param loadGameHistory restores the move tree on demand
 * @param folderRepository folder containing the puzzle
 * @param appSettingsManager date formatting preferences
 * @param savedStateHandle navigation arguments identifying the game
 */
@HiltViewModel
class SavedGameViewModel
@Inject constructor(
    private val boardRepository: BoardRepository,
    private val savedGameRepository: SavedGameRepository,
    private val loadGameHistory: LoadGameHistoryUseCase,
    private val folderRepository: FolderRepository,
    appSettingsManager: AppSettingsManager,
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    val navArgs: SavedGameScreenNavArgs = savedStateHandle.navArgs()
    val boardUid = navArgs.gameUid

    val dateFormat = appSettingsManager.dateFormat

    var savedGame by mutableStateOf<SavedGame?>(null)
    var boardEntity by mutableStateOf<SudokuBoard?>(null)

    var parsedInitialBoard by mutableStateOf(emptyList<List<Cell>>())
    var parsedCurrentBoard by mutableStateOf(emptyList<List<Cell>>())
    var killerCages by mutableStateOf(emptyList<Cage>())
    var notes by mutableStateOf(emptyList<Note>())

    var exportDialog by mutableStateOf(false)

    var history by mutableStateOf<HistoryTree?>(null)
        private set

    /**
     * Loads the move tree of a finished game for read-only playback
     */
    fun openHistory() {
        val saved = savedGame ?: return
        if (!saved.status.isFinished || saved.currentMove == null || parsedCurrentBoard.isEmpty()) return
        viewModelScope.launch {
            history = loadGameHistory(saved, parsedInitialBoard, parsedCurrentBoard, notes).snapshot()
        }
    }

    /**
     * Closes the move viewer and releases its snapshot
     */
    fun closeHistory() {
        history = null
    }

    private val _gameFolder: MutableStateFlow<Folder?> = MutableStateFlow(null)
    val gameFolder = _gameFolder.asStateFlow()

    private val _gameProgressPercentage = MutableStateFlow(0)
    val gameProgressPercentage = _gameProgressPercentage.asStateFlow()

    /**
     * Reloads the puzzle, saved progress and folder shown on the details screen
     */
    fun updateGameDetails() {
        viewModelScope.launch(Dispatchers.IO) {
            boardEntity = boardRepository.get(boardUid)
            savedGame = savedGameRepository.get(boardUid)

            boardEntity?.let { boardEntity ->
                savedGame?.let { savedGame ->
                    withContext(Dispatchers.Default) {
                        val sudokuParser = SudokuParser()
                        parsedInitialBoard =
                            sudokuParser.parseBoard(
                                boardEntity.initialBoard,
                                boardEntity.type,
                                locked = true
                            )
                        parsedCurrentBoard =
                            sudokuParser.parseBoard(savedGame.currentBoard, boardEntity.type)
                                .onEach { cells ->
                                    cells.forEach { cell ->
                                        cell.locked =
                                            parsedInitialBoard[cell.row][cell.col].value != 0
                                    }
                                }
                        notes = sudokuParser.parseNotes(savedGame.notes)
                        if (boardEntity.killerCages != null) {
                            killerCages = sudokuParser.parseKillerSudokuCages(boardEntity.killerCages)
                        }
                    }
                }

                viewModelScope.launch {
                    boardEntity.folderId?.let { folderUid ->
                        val folder = folderRepository.get(folderUid)
                        folder.collectLatest {
                            _gameFolder.emit(it)
                        }
                    }
                }
            }
        }
    }

    /**
     * Updates the percentage of occupied cells, including the original givens
     */
    fun countProgressFilled() {
        viewModelScope.launch {
            var totalCells = 1
            var count = 0
            boardEntity?.let { board ->
                totalCells = (board.type.sectionWidth * board.type.sectionHeight)
                    .toDouble()
                    .pow(2.0)
                    .toInt()
                count =
                    totalCells - parsedCurrentBoard.sumOf { cells -> cells.count { cell -> cell.value == 0 } }
            }
            _gameProgressPercentage.emit((count.toFloat() / totalCells.toFloat() * 100f).toInt())
        }
    }
}
