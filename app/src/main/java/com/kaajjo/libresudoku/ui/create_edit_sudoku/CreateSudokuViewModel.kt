package com.kaajjo.libresudoku.ui.create_edit_sudoku

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.solver.SudokuSolver
import com.kaajjo.libresudoku.core.utils.BoardParseException
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.core.utils.SudokuUtils
import com.kaajjo.libresudoku.core.utils.UndoRedoManager
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.navArgs
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.util.PuzzleError
import com.kaajjo.libresudoku.ui.util.uniqueSolutionOrElse
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal sealed interface EditorSaveState {
    data object Idle : EditorSaveState
    data object Saving : EditorSaveState
    data object Saved : EditorSaveState
    data class Failed(val error: PuzzleError, val attempt: Int) : EditorSaveState
}

@HiltViewModel
class CreateSudokuViewModel @Inject constructor(
    appSettingsManager: AppSettingsManager,
    private val boardRepository: BoardRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val _navArgs: CreateSudokuScreenNavArgs = savedStateHandle.navArgs()
    val gameUid = _navArgs.gameUid
    private val folderUid = _navArgs.folderUid

    init {
        if (gameUid != -1L) {
            viewModelScope.launch(Dispatchers.IO) {
                val board = boardRepository.get(gameUid)
                withContext(Dispatchers.Default) {
                    val sudokuParser = SudokuParser()
                    val parsedBoard = sudokuParser.parseBoard(
                        board = board.initialBoard,
                        gameType = board.type
                    )
                    withContext(Dispatchers.Main) {
                        replaceBoard(board.type, parsedBoard)
                        gameDifficulty = board.difficulty
                    }
                }
            }
        }
    }

    val highlightIdentical = appSettingsManager.highlightIdentical
    private val inputMethod = appSettingsManager.inputMethod
        .stateIn(
            viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = PreferencesConstants.DEFAULT_INPUT_METHOD
        )

    val funKeyboardOverNum = appSettingsManager.funKeyboardOverNumbers
    val controlPanelPosition = appSettingsManager.controlPanelPosition
    val controlPanelScale = appSettingsManager.controlPanelScale

    private val _saveState = MutableStateFlow<EditorSaveState>(EditorSaveState.Idle)
    internal val saveState = _saveState.asStateFlow()
    private val isSaving get() = saveState.value == EditorSaveState.Saving

    var gameType by mutableStateOf(GameType.Default9x9)
    var gameDifficulty by mutableStateOf(GameDifficulty.Easy)
    var gameBoard by mutableStateOf(List(gameType.size) { row ->
        List(gameType.size) { col ->
            Cell(
                row,
                col,
                0
            )
        }
    })
    var currCell by mutableStateOf(Cell(-1, -1, 0))

    var importStringValue by mutableStateOf("")
    var importTextFieldError by mutableStateOf(false)

    private val sudokuUtils = SudokuUtils()
    private var undoRedoManager = UndoRedoManager(GameState(gameBoard, emptyList()))

    private var overrideInputMethodDF = false
    var digitFirstNumber = -1

    private fun getBoardNoRef(): List<List<Cell>> =
        gameBoard.map { items -> items.map { item -> item.copy() } }

    fun processInput(cell: Cell): Boolean {
        if (isSaving) return false
        currCell =
            if (currCell.row == cell.row && currCell.col == cell.col && digitFirstNumber == 0) {
                Cell(-1, -1)
            } else {
                cell
            }

        return if (currCell.row >= 0 && currCell.col >= 0) {
            if ((inputMethod.value == 1 || overrideInputMethodDF) && digitFirstNumber > 0) {
                processNumberInput(digitFirstNumber)
                undoRedoManager.addState(GameState(getBoardNoRef(), emptyList()))
            }
            true
        } else {
            false
        }
    }

    fun processInputKeyboard(number: Int, longTap: Boolean = false) {
        if (isSaving) return
        if (!longTap) {
            if (inputMethod.value == 0) {
                overrideInputMethodDF = false
                digitFirstNumber = 0
                processNumberInput(number)
                undoRedoManager.addState(GameState(getBoardNoRef(), emptyList()))
            } else if (inputMethod.value == 1) {
                digitFirstNumber = if (digitFirstNumber == number) 0 else number
                currCell = Cell(-1, -1, digitFirstNumber)
            }
        } else {
            if (inputMethod.value == 0) {
                overrideInputMethodDF = true
                digitFirstNumber = if (digitFirstNumber == number) 0 else number
                currCell = Cell(-1, -1, digitFirstNumber)
            }
        }
    }


    private fun processNumberInput(number: Int) {
        if (currCell.row >= 0 && currCell.col >= 0) {
            gameBoard = setValueCell(
                if (gameBoard[currCell.row][currCell.col].value == number) 0 else number
            )
        }
    }

    private fun setValueCell(
        value: Int,
        row: Int = currCell.row,
        col: Int = currCell.col
    ): List<List<Cell>> {
        val new = getBoardNoRef()
        new[row][col].value = value

        if (currCell.row == row && currCell.col == col) {
            currCell = currCell.copy(value = new[row][col].value)
        }

        if (value == 0) {
            new[row][col].error = false
            currCell.error = false
            return new
        }

        new[row][col].error = !sudokuUtils.isValidCellDynamic(new, new[row][col], gameType)
        new.forEach { cells ->
            cells.forEach { cell ->
                if (cell.value != 0 && cell.error) {
                    cell.error = !sudokuUtils.isValidCellDynamic(new, cell, gameType)
                }
            }
        }

        return new
    }

    fun toolbarClick(item: ToolBarItem) {
        if (isSaving) return
        when (item) {
            ToolBarItem.Undo -> {
                if (undoRedoManager.canUndo()) {
                    gameBoard = undoRedoManager.undo().board
                    checkMistakes()
                }
            }

            ToolBarItem.Redo -> {
                if (undoRedoManager.canRedo()) {
                    undoRedoManager.redo()?.let {
                        gameBoard = it.board
                    }
                    checkMistakes()
                }
            }

            ToolBarItem.Remove -> {
                if (currCell.row >= 0 && currCell.col >= 0 && !currCell.locked) {
                    val prevValue = gameBoard[currCell.row][currCell.col].value
                    gameBoard = setValueCell(0)
                    if (prevValue != 0) {
                        undoRedoManager.addState(GameState(getBoardNoRef(), emptyList()))
                    }
                    checkMistakes()
                }
            }

            else -> {}
        }
    }

    fun changeGameType(gameType: GameType) {
        if (isSaving) return
        if (this.gameType != gameType) {
            val board = List(gameType.size) { row -> List(gameType.size) { col -> Cell(row, col) } }
            replaceBoard(gameType, board)
        }
    }

    fun setFromString(puzzle: String): Boolean {
        if (isSaving) return false
        val type = when (puzzle.length) {
            36 -> GameType.Default6x6
            81 -> GameType.Default9x9
            144 -> GameType.Default12x12
            else -> return false
        }
        val board = try {
            SudokuParser().parseBoard(puzzle, type)
        } catch (_: BoardParseException) {
            return false
        }
        replaceBoard(type, board)
        return true
    }

    private fun replaceBoard(type: GameType, board: List<List<Cell>>) {
        gameType = type
        gameBoard = board
        currCell = Cell(-1, -1)
        digitFirstNumber = -1
        overrideInputMethodDF = false
        undoRedoManager = UndoRedoManager(GameState(board, emptyList()))
    }

    fun dismissSaveError() {
        if (saveState.value is EditorSaveState.Failed) _saveState.value = EditorSaveState.Idle
    }

    fun saveGame() {
        val attempt = when (val state = saveState.value) {
            EditorSaveState.Idle -> 0
            is EditorSaveState.Failed -> when (state.error) {
                PuzzleError.CheckLimit -> state.attempt + 1
                PuzzleError.SaveFailed -> state.attempt
                else -> return
            }
            EditorSaveState.Saving, EditorSaveState.Saved -> return
        }
        _saveState.value = EditorSaveState.Saving
        val givens = gameBoard.flatten().map { it.value }.toIntArray()
        val type = gameType
        val difficulty = gameDifficulty
        viewModelScope.launch {
            try {
                val solution = SudokuSolver.solve(givens, type, attempt).uniqueSolutionOrElse {
                    _saveState.value = EditorSaveState.Failed(it, attempt)
                    return@launch
                }
                val parser = SudokuParser()
                saveToDb(parser.boardToString(givens), parser.boardToString(solution), type, difficulty)
                _saveState.value = EditorSaveState.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CreateSudokuViewModel", "Failed to save puzzle", e)
                _saveState.value = EditorSaveState.Failed(PuzzleError.SaveFailed, attempt)
            }
        }
    }

    private suspend fun saveToDb(initial: String, solved: String, type: GameType, difficulty: GameDifficulty) {
        if (gameUid != -1L) {
            val oldBoard = boardRepository.get(gameUid)
            boardRepository.update(
                oldBoard.copy(
                    initialBoard = initial,
                    solvedBoard = solved,
                    difficulty = difficulty,
                    type = type,
                    ratingMetadata = oldBoard.ratingMetadata?.takeIf {
                        oldBoard.initialBoard == initial && oldBoard.type == type
                    }
                )
            )
        } else {
            boardRepository.insert(
                SudokuBoard(
                    uid = 0,
                    initialBoard = initial,
                    solvedBoard = solved,
                    difficulty = difficulty,
                    type = type,
                    folderId = folderUid.takeUnless { it == -1L }
                )
            )
        }
    }

    fun changeGameDifficulty(gameDifficulty: GameDifficulty) {
        if (isSaving) return
        this.gameDifficulty = gameDifficulty
    }

    private fun checkMistakes() {
        val new = getBoardNoRef()
        for (i in new.indices) {
            for (j in new.indices) {
                if (new[i][j].value != 0) {
                    new[i][j].error = !sudokuUtils.isValidCellDynamic(
                        board = new,
                        cell = new[i][j],
                        type = gameType
                    )
                }
            }
        }
        gameBoard = new
    }
}
