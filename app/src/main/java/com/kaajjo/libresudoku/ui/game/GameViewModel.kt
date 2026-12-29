package com.kaajjo.libresudoku.ui.game

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.hint.SmartHintEngine
import com.kaajjo.libresudoku.core.hint.inspectCage
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.HistoryTechnique
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.core.solver.SudokuSolver
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.core.utils.SudokuUtils
import com.kaajjo.libresudoku.core.utils.toFormattedString
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.model.GameSnapshot
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.SaveGameUseCase
import com.kaajjo.libresudoku.navArgs
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.game.models.GameSettings
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiSideEffect
import com.kaajjo.libresudoku.ui.game.models.GameUiState
import com.kaajjo.libresudoku.ui.game.models.HintSession
import com.kaajjo.libresudoku.ui.util.PuzzleError
import com.kaajjo.libresudoku.ui.util.uniqueSolutionOrElse
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class GameViewModel @Inject constructor(
    private val savedGameRepository: SavedGameRepository,
    private val appSettingsManager: AppSettingsManager,
    private val boardRepository: BoardRepository,
    savedStateHandle: SavedStateHandle,
    private val saveGame: SaveGameUseCase,
    private val timeSource: TimeSource
) : ViewModel() {
    private val _uiState = MutableStateFlow(GameUiState())
    val uiState = _uiState.asStateFlow()

    private val effectChannel = Channel<GameUiSideEffect>(Channel.BUFFERED)
    val effect = effectChannel.receiveAsFlow()

    private val state get() = _uiState.value
    private val navArgs: GameScreenNavArgs = savedStateHandle.navArgs()
    private val sudokuUtils = SudokuUtils()
    private val hintEngine = SmartHintEngine()
    private val parser = SudokuParser()
    private val settingsReady = CompletableDeferred<Unit>()
    private var boardEntity: SudokuBoard? = null
    private var initialBoard: List<List<Cell>> = emptyList()
    private lateinit var history: GameHistory
    private var accumulatedDuration = Duration.ZERO
    private var startedAt: TimeMark? = null
    private var timerJob: Job? = null
    private var hintJob: Job? = null
    private var loadJob: Job? = null
    private var solveAttempt = 0
    private var screenResumed = false
    private var playRequested = true
    private var overrideInputMethodDF = false

    private data class SaveRequest(
        val snapshot: GameSnapshot,
        val completed: CompletableDeferred<Unit> = CompletableDeferred()
    )

    private val saves = Channel<SaveRequest>(Channel.UNLIMITED)

    init {
        viewModelScope.launch {
            var pending: HistoryUpdate? = null
            for (request in saves) {
                val snapshot = request.snapshot
                val changes = pending?.followedBy(snapshot.history) ?: snapshot.history
                try {
                    saveGame(snapshot.copy(history = changes))
                    pending = null
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    pending = changes
                    produceSideEffect(GameUiSideEffect.SaveFailed)
                } finally {
                    request.completed.complete(Unit)
                }
            }
        }
        viewModelScope.launch {
            combine(
                appSettingsManager.firstGame.setting { copy(firstGame = it) },
                appSettingsManager.keepScreenOn.setting { copy(keepScreenOn = it) },
                appSettingsManager.remainingUse.setting { copy(remainingUse = it) },
                appSettingsManager.timerEnabled.setting { copy(timerEnabled = it) },
                appSettingsManager.highlightIdentical.setting { copy(identicalHighlight = it) },
                appSettingsManager.highlightMistakes.setting { copy(mistakesMethod = it) },
                appSettingsManager.funKeyboardOverNumbers.setting { copy(funKeyboardOverNum = it) },
                appSettingsManager.mistakesLimit.setting { copy(mistakesLimit = it) },
                appSettingsManager.autoEraseNotes.setting { copy(autoEraseNotes = it) },
                appSettingsManager.resetTimerEnabled.setting { copy(resetTimerOnRestart = it) },
                appSettingsManager.hintsDisabled.setting { copy(disableHints = it) },
                appSettingsManager.inputMethod.setting { copy(inputMethod = it) },
                appSettingsManager.advancedHintEnabled.setting { copy(advancedHintEnabled = it) }
            ) { mutations ->
                mutations.fold(GameSettings()) { settings, mutate -> mutate(settings) }
            }.collect { settings ->
                val previous = state.settings
                if (!settings.timerEnabled) playRequested = true
                _uiState.update { it.copy(settings = settings) }
                if (state.hint != null && (!settings.advancedHintEnabled || settings.disableHints)) {
                    cancelAdvancedHint()
                }
                settingsReady.complete(Unit)
                if (!state.isLoading && state.loadError == null) {
                    if (previous.mistakesMethod != settings.mistakesMethod) checkMistakesAll()
                    if (previous.inputMethod != settings.inputMethod) {
                        overrideInputMethodDF = false
                        _uiState.update { it.copy(digitFirstNumber = 0, currCell = Cell(-1, -1)) }
                    }
                    if (settings.firstGame) pauseTimer() else startTimer()
                }
            }
        }
        loadGame()
    }

    fun sendEvent(event: GameUiEvent) {
        if (!canHandleEvent(event)) return

        val previous = state
        when (event) {
            GameUiEvent.ScreenResumed -> onScreenResumed()
            GameUiEvent.ScreenPaused -> onScreenPaused()
            GameUiEvent.NavigateBack -> leaveScreen(GameUiSideEffect.NavigateBack)
            GameUiEvent.OpenSettings -> leaveScreen(GameUiSideEffect.OpenSettings)
            GameUiEvent.OpenHintSettings -> leaveScreen(GameUiSideEffect.OpenHintSettings)
            GameUiEvent.RetryLoading -> retryLoading()
            GameUiEvent.TogglePause -> togglePause()
            GameUiEvent.FirstGameFinished -> finishFirstGameOnboarding()
            is GameUiEvent.CellTapped -> onCellTapped(event)
            is GameUiEvent.NumberTapped -> processInputKeyboard(event.number, event.longTap)
            is GameUiEvent.ToolbarClicked -> toolbarClick(event.item)
            GameUiEvent.ToggleEraseMode -> toggleEraseMode()
            GameUiEvent.RequestAdvancedHint -> getAdvancedHint()
            GameUiEvent.CancelAdvancedHint -> cancelAdvancedHint()
            GameUiEvent.ApplyAdvancedHint -> applyAdvancedHint()
            GameUiEvent.RevealSelectedCell -> {
                if (state.revealTarget != null) {
                    cancelAdvancedHint()
                    useHint()
                }
            }
            GameUiEvent.ToggleSolution -> toggleSolution()
            GameUiEvent.ShowRestartDialog -> showRestartDialog()
            GameUiEvent.DismissRestartDialog -> dismissRestartDialog()
            GameUiEvent.ConfirmRestart -> confirmRestart()
            GameUiEvent.ShowGiveUpDialog -> showGiveUpDialog()
            GameUiEvent.DismissGiveUpDialog -> dismissGiveUpDialog()
            GameUiEvent.ConfirmGiveUp -> confirmGiveUp()
            is GameUiEvent.SetMenuVisible -> setMenuVisible(event.visible)
            is GameUiEvent.SetNotesMenuVisible -> setNotesMenuVisible(event.visible)
            is GameUiEvent.SetUndoRedoMenuVisible -> setUndoRedoMenuVisible(event.visible)
            GameUiEvent.OpenHistory -> openHistory()
            GameUiEvent.CloseHistory -> _uiState.update { it.copy(history = null) }
            is GameUiEvent.JumpToMove -> {
                history.select(event.id)?.let(::restoreMove)
                _uiState.update { it.copy(history = null, currCell = Cell(-1, -1)) }
            }
            is GameUiEvent.BookmarkMove -> {
                history.bookmark(event.id, event.name)
                _uiState.update { it.copy(history = history.snapshot()) }
            }
            is GameUiEvent.DeleteBranch -> {
                history.prune(event.id)
                _uiState.update { it.copy(history = history.snapshot()) }
            }
            GameUiEvent.ToggleRenderNotes -> toggleRenderNotes()
            GameUiEvent.ComputeNotes -> computeNotes()
            GameUiEvent.ClearNotes -> clearNotes()
            GameUiEvent.ExportBoard -> exportBoard()
            is GameUiEvent.SetShareSheetVisible -> setShareSheetVisible(event.visible)
        }

        onGameStateChanged(previous)
    }

    private fun canHandleEvent(event: GameUiEvent): Boolean {
        if (state.history != null) return when (event) {
            GameUiEvent.ScreenResumed, GameUiEvent.ScreenPaused, GameUiEvent.CloseHistory -> true
            is GameUiEvent.JumpToMove, is GameUiEvent.BookmarkMove, is GameUiEvent.DeleteBranch ->
                state.gamePlaying && !state.status.isFinished
            else -> false
        }
        return canHandleGameEvent(event)
    }

    private fun canHandleGameEvent(event: GameUiEvent): Boolean = when (event) {
        is GameUiEvent.JumpToMove, is GameUiEvent.BookmarkMove, is GameUiEvent.DeleteBranch -> false
        GameUiEvent.ScreenResumed,
        GameUiEvent.ScreenPaused,
        GameUiEvent.NavigateBack,
        GameUiEvent.OpenSettings,
        GameUiEvent.OpenHintSettings,
        GameUiEvent.RetryLoading -> true
        is GameUiEvent.CellTapped, is GameUiEvent.NumberTapped, is GameUiEvent.ToolbarClicked,
        GameUiEvent.ToggleEraseMode, GameUiEvent.ComputeNotes, GameUiEvent.ClearNotes,
        GameUiEvent.RequestAdvancedHint -> !state.isLoading && state.loadError == null && state.hint == null
        else -> !state.isLoading && state.loadError == null
    }

    private fun onScreenResumed() {
        screenResumed = true
        startTimer()
    }

    private fun onScreenPaused() {
        screenResumed = false
        pauseTimer()
        cancelAdvancedHint()
        _uiState.update { it.copy(currCell = Cell(-1, -1)) }
        queueSave()
    }

    private fun retryLoading() {
        val error = state.loadError ?: return
        if (!error.canRetry) return
        if (error == PuzzleError.CheckLimit) solveAttempt++
        loadGame()
    }

    private fun togglePause() {
        if (!state.settings.timerEnabled) return
        cancelAdvancedHint()
        playRequested = !state.gamePlaying
        if (playRequested) startTimer() else pauseTimer()
        _uiState.update { it.copy(currCell = Cell(-1, -1)) }
    }

    private fun finishFirstGameOnboarding() {
        viewModelScope.launch {
            appSettingsManager.setFirstGame(false)
        }
    }

    private fun toggleEraseMode() {
        if (!state.gamePlaying) return
        toggleEraseButton()
        produceSideEffect(GameUiSideEffect.HapticFeedback)
    }

    private fun toggleSolution() {
        if (!state.status.isFinished) return
        _uiState.update { it.copy(showSolution = !it.showSolution) }
    }

    private fun showRestartDialog() {
        if (state.status.isFinished) return
        pauseTimer()
        cancelAdvancedHint()
        _uiState.update { it.copy(restartDialog = true) }
    }

    private fun dismissRestartDialog() {
        _uiState.update { it.copy(restartDialog = false) }
        startTimer()
    }

    private fun confirmRestart() {
        if (state.restartDialog) resetGame()
    }

    private fun showGiveUpDialog() {
        if (state.status.isFinished) return
        pauseTimer()
        cancelAdvancedHint()
        _uiState.update { it.copy(giveUpDialog = true, showMenu = false) }
    }

    private fun dismissGiveUpDialog() {
        _uiState.update { it.copy(giveUpDialog = false) }
        startTimer()
    }

    private fun confirmGiveUp() {
        if (state.giveUpDialog) finishGame(GameStatus.GIVEN_UP)
    }

    private fun setMenuVisible(visible: Boolean) {
        _uiState.update { it.copy(showMenu = visible) }
    }

    private fun setNotesMenuVisible(visible: Boolean) {
        if (visible && !state.gamePlaying) return
        _uiState.update { it.copy(showNotesMenu = visible) }
        if (visible) produceSideEffect(GameUiSideEffect.HapticFeedback)
    }

    private fun setUndoRedoMenuVisible(visible: Boolean) {
        _uiState.update { it.copy(showUndoRedoMenu = visible && it.gamePlaying) }
    }

    private fun openHistory() {
        if (state.hint != null || (!state.gamePlaying && !state.status.isFinished)) return
        val tree = history.snapshot()
        _uiState.update { it.copy(history = tree, showMenu = false, showUndoRedoMenu = false) }
    }

    private fun toggleRenderNotes() {
        _uiState.update { it.copy(renderNotes = !it.renderNotes) }
    }

    private fun computeNotes() {
        if (!state.gamePlaying) return
        _uiState.update { it.copy(notes = sudokuUtils.computeNotes(it.gameBoard, it.gameType)) }
        rememberMove(MoveKind.COMPUTE_NOTES)
    }

    private fun clearNotes() {
        if (!state.gamePlaying) return
        _uiState.update { it.copy(notes = emptyList()) }
        rememberMove(MoveKind.CLEAR_NOTES)
    }

    private fun exportBoard() {
        val board = parser.boardToString(state.gameBoard, emptySeparator = '.').uppercase()
        produceSideEffect(GameUiSideEffect.CopyBoard(board))
    }

    private fun setShareSheetVisible(visible: Boolean) {
        if (visible) {
            val board = boardEntity ?: return
            pauseTimer()
            cancelAdvancedHint()
            _uiState.update { it.copy(boardToShare = board, showMenu = false) }
        } else {
            _uiState.update { it.copy(boardToShare = null) }
            startTimer()
        }
    }

    private fun onGameStateChanged(previous: GameUiState) {
        if (previous.gameBoard != state.gameBoard || previous.notes != state.notes) {
            cancelAdvancedHint()
            when {
                state.status.isFinished -> Unit
                state.settings.mistakesLimit && state.mistakesCount >= PreferencesConstants.MISTAKES_LIMIT ->
                    finishGame(GameStatus.MISTAKES_LIMIT_REACHED)
                isCompleted() -> finishGame(GameStatus.WON)
                else -> queueSave()
            }
        } else if (::history.isInitialized && history.hasChanges) {
            queueSave()
        }
    }

    private fun loadGame() {
        if (loadJob?.isActive == true) return
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        loadJob = viewModelScope.launch {
            try {
                settingsReady.await()
                val entity = boardRepository.get(navArgs.gameUid)
                val saved = savedGameRepository.get(entity.uid)
                val initial = parser.parseBoard(entity.initialBoard, entity.type).map { row ->
                    row.map { it.copy(locked = it.value != 0) }
                }
                val needsSolution = entity.solvedBoard.isBlank() ||
                    entity.solvedBoard.any { it in SudokuParser.EMPTY_SEPARATORS }
                val boardWithSolution = if (needsSolution) {
                    val givens = initial.flatten().map { it.value }.toIntArray()
                    val solution = SudokuSolver.solve(givens, entity.type, solveAttempt).uniqueSolutionOrElse { error ->
                        _uiState.update { it.copy(isLoading = false, loadError = error) }
                        return@launch
                    }
                    entity.copy(solvedBoard = parser.boardToString(solution)).also { boardRepository.update(it) }
                } else entity
                val solved = parser.parseBoard(boardWithSolution.solvedBoard, entity.type).mapIndexed { row, cells ->
                    cells.mapIndexed { col, cell -> cell.copy(locked = initial[row][col].locked) }
                }
                val board = saved?.let { parser.parseBoard(it.currentBoard, entity.type) } ?: initial
                val restoredBoard = board.mapIndexed { row, cells ->
                    cells.mapIndexed { col, cell -> cell.copy(locked = initial[row][col].locked) }
                }
                val notes = saved?.let { parser.parseNotes(it.notes) }.orEmpty()
                val moves = if (saved?.currentMove != null) savedGameRepository.moves(entity.uid, initial) else emptyList()
                history = GameHistory.restore(Position.capture(restoredBoard, notes), saved?.currentMove, moves)
                boardEntity = boardWithSolution
                initialBoard = initial
                accumulatedDuration = saved?.timer?.toKotlinDuration() ?: Duration.ZERO
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        gameType = entity.type,
                        gameDifficulty = entity.difficulty,
                        gameBoard = restoredBoard,
                        solvedBoard = solved,
                        cages = entity.killerCages?.let(parser::parseKillerSudokuCages) ?: emptyList(),
                        notes = notes,
                        timeText = accumulatedDuration.toFormattedString(),
                        mistakesCount = saved?.mistakes ?: 0,
                        hintsUsed = saved?.hintsUsed ?: 0,
                        mistakesMade = saved?.let { maxOf(it.mistakesMade, it.mistakes) } ?: 0,
                        notesTaken = saved?.notesTaken ?: 0,
                        status = saved?.status ?: GameStatus.IN_PROGRESS,
                        remainingUsesList = countRemainingUses(restoredBoard)
                    )
                }
                checkMistakesAll()
                if (state.status == GameStatus.WON) observeRecordTimes()
                if (!state.status.isFinished) queueSave()
                startTimer()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.e("GameViewModel", "Failed to load game ${navArgs.gameUid}", e)
                _uiState.update { it.copy(isLoading = false, loadError = PuzzleError.LoadFailed) }
            }
        }
    }

    private fun onCellTapped(event: GameUiEvent.CellTapped) {
        if (state.status.isFinished || event.row !in state.gameBoard.indices || event.col !in state.gameBoard.indices) return
        if (!state.gamePlaying) {
            if (!event.longTap) {
                playRequested = true
                startTimer()
                if (state.gamePlaying) produceSideEffect(GameUiSideEffect.HapticFeedback)
            }
            return
        }
        val cell = state.gameBoard[event.row][event.col]
        val selected = if (state.currCell.row == cell.row && state.currCell.col == cell.col && state.digitFirstNumber == 0) {
            Cell(-1, -1)
        } else cell.copy()
        _uiState.update { it.copy(currCell = selected) }
        if (selected.row < 0 || selected.locked) return
        if ((state.settings.inputMethod == 1 || overrideInputMethodDF) && state.digitFirstNumber > 0) {
            if (event.longTap) {
                setValueCell(0)
                setNote(state.digitFirstNumber)
                rememberMove()
            } else if (!state.settings.remainingUse || state.remainingUsesList[state.digitFirstNumber - 1] > 0) {
                processNumberInput(state.digitFirstNumber)
                rememberMove()
                if (state.notesToggled) _uiState.update { it.copy(currCell = selected.copy(value = it.digitFirstNumber)) }
            }
        } else if (state.eraseButtonToggled) {
            processNumberInput(0)
            rememberMove()
        }
        if (event.longTap) produceSideEffect(GameUiSideEffect.HapticFeedback)
    }

    private fun processInputKeyboard(number: Int, longTap: Boolean) {
        if (!state.gamePlaying || number !in 1..state.size) return
        if (!longTap) {
            if (state.settings.inputMethod == 0 && selectedCellEditable()) {
                overrideInputMethodDF = false
                _uiState.update { it.copy(digitFirstNumber = 0) }
                processNumberInput(number)
                rememberMove()
            } else if (state.settings.inputMethod == 1) {
                selectDigit(number)
            }
        } else if (state.settings.inputMethod == 0) {
            overrideInputMethodDF = true
            selectDigit(number)
        }
        _uiState.update { it.copy(eraseButtonToggled = false) }
    }

    private fun selectDigit(number: Int) {
        _uiState.update {
            val digit = if (it.digitFirstNumber == number) 0 else number
            it.copy(digitFirstNumber = digit, currCell = Cell(-1, -1, digit))
        }
    }

    private fun selectedCellEditable(): Boolean = state.currCell.let {
        it.row in state.gameBoard.indices && it.col in state.gameBoard.indices && !state.gameBoard[it.row][it.col].locked
    }

    private fun processNumberInput(number: Int) {
        if (!state.gamePlaying || !selectedCellEditable()) return
        if (state.notesToggled && number > 0) {
            setValueCell(0)
            setNote(number)
        } else {
            clearNotesAtCell()
            val cell = state.currCell
            setValueCell(if (state.gameBoard[cell.row][cell.col].value == number) 0 else number)
        }
    }

    private fun clearNotesAtCell() {
        _uiState.update { current ->
            current.copy(notes = current.notes.filterNot { it.row == current.currCell.row && it.col == current.currCell.col })
        }
    }

    private fun setNote(number: Int) {
        val note = Note(state.currCell.row, state.currCell.col, number)
        _uiState.update {
            if (note in it.notes) it.copy(notes = it.notes - note)
            else it.copy(notes = it.notes + note, notesTaken = it.notesTaken + 1)
        }
    }

    private fun setValueCell(value: Int, countMistake: Boolean = true) {
        val current = state
        val selected = current.currCell
        val board = current.gameBoard.copyCells()
        board[selected.row][selected.col].value = value
        val checked = checkedBoard(board)
        val cell = checked[selected.row][selected.col]
        if (!countMistake) cell.error = false
        _uiState.update {
            it.copy(
                gameBoard = checked,
                currCell = cell.copy(),
                remainingUsesList = countRemainingUses(checked),
                mistakesMade = it.mistakesMade + if (countMistake && cell.error) 1 else 0,
                mistakesCount = it.mistakesCount + if (countMistake && cell.error && it.settings.mistakesLimit) 1 else 0,
                notes = if (value != 0 && it.settings.autoEraseNotes) {
                    sudokuUtils.autoEraseNotes(checked, it.notes, cell, it.gameType)
                } else it.notes
            )
        }
    }

    private fun checkedBoard(board: List<List<Cell>>): List<List<Cell>> = board.map { row ->
        row.map { cell ->
            val error = if (cell.value == 0 || cell.locked) false else when (state.settings.mistakesMethod) {
                1 -> !sudokuUtils.isValidCellDynamic(board, cell, state.gameType)
                2 -> state.solvedBoard[cell.row][cell.col].value != cell.value
                else -> false
            }
            cell.copy(error = error)
        }
    }

    private fun checkMistakesAll() {
        val board = checkedBoard(state.gameBoard)
        _uiState.update {
            it.copy(gameBoard = board, currCell = board.getOrNull(it.currCell.row)?.getOrNull(it.currCell.col)?.copy() ?: it.currCell)
        }
    }

    private fun countRemainingUses(board: List<List<Cell>>) =
        (1..board.size).map { board.size - sudokuUtils.countNumberInBoard(board, it) }

    private fun rememberMove(kind: MoveKind = MoveKind.INPUT, technique: HistoryTechnique? = null) {
        history.record(Position.capture(state.gameBoard, state.notes), kind, technique)
    }

    private fun toolbarClick(item: ToolBarItem) {
        if (!state.gamePlaying) return
        when (item) {
            ToolBarItem.Undo -> history.undo()?.let(::restoreMove)
            ToolBarItem.Redo -> history.redo()?.let(::restoreMove)
            ToolBarItem.Hint -> if (!state.settings.disableHints) useHint()
            ToolBarItem.Note -> _uiState.update { it.copy(notesToggled = !it.notesToggled, eraseButtonToggled = false) }
            ToolBarItem.Remove -> {
                if (state.settings.inputMethod == 1 || state.eraseButtonToggled) toggleEraseButton()
                else if (selectedCellEditable()) {
                    clearNotesAtCell()
                    setValueCell(0)
                    rememberMove()
                }
            }
        }
    }

    private fun restoreMove(move: Position) {
        val board = checkedBoard(move.board(initialBoard))
        val notes = move.notes()
        _uiState.update {
            it.copy(
                gameBoard = board, notes = notes, remainingUsesList = countRemainingUses(board),
                currCell = board.getOrNull(it.currCell.row)?.getOrNull(it.currCell.col)?.copy() ?: it.currCell
            )
        }
    }

    private fun toggleEraseButton() {
        _uiState.update {
            it.copy(notesToggled = false, currCell = Cell(-1, -1), digitFirstNumber = -1, eraseButtonToggled = !it.eraseButtonToggled)
        }
    }

    private fun useHint() {
        if (!selectedCellEditable()) return
        val (row, col) = state.currCell
        val solution = state.solvedBoard[row][col].value
        if (solution !in 1..state.size || solution == state.gameBoard[row][col].value) return
        clearNotesAtCell()
        setValueCell(solution, countMistake = false)
        accumulatedDuration += 30.seconds
        val elapsed = currentDuration()
        _uiState.update { it.copy(timeText = elapsed.toFormattedString(), hintsUsed = it.hintsUsed + 1) }
        rememberMove(MoveKind.REVEAL)
    }

    private fun resetGame() {
        cancelAdvancedHint()
        if (state.settings.resetTimerOnRestart) accumulatedDuration = Duration.ZERO
        overrideInputMethodDF = false
        val board = initialBoard.copyCells()
        _uiState.update {
            GameUiState(
                isLoading = false, settings = it.settings, gameType = it.gameType, gameDifficulty = it.gameDifficulty,
                gameBoard = board, solvedBoard = it.solvedBoard, cages = it.cages,
                remainingUsesList = countRemainingUses(board), timeText = accumulatedDuration.toFormattedString(),
                renderNotes = it.renderNotes
            )
        }
        history = GameHistory(Position.capture(board, emptyList()))
        playRequested = true
        startTimer()
        queueSave()
        produceSideEffect(GameUiSideEffect.GameRestarted)
    }

    private fun isCompleted(): Boolean = state.solvedBoard.isNotEmpty() && state.gameBoard.indices.all { row ->
        state.gameBoard[row].indices.all { col -> state.gameBoard[row][col].value == state.solvedBoard[row][col].value }
    }

    private fun finishGame(status: GameStatus) {
        if (state.status.isFinished) return
        pauseTimer()
        cancelAdvancedHint()
        _uiState.update {
            it.copy(status = status, currCell = Cell(-1, -1), giveUpDialog = false, showMenu = false)
        }
        queueSave()
        if (status == GameStatus.WON) observeRecordTimes()
    }

    private fun observeRecordTimes() {
        val board = boardEntity ?: return
        viewModelScope.launch {
            savedGameRepository.getRecordTimes(board.difficulty, board.type).collect { times ->
                _uiState.update { it.copy(recordTimes = times) }
            }
        }
    }

    private fun currentDuration(): Duration =
        accumulatedDuration + (startedAt?.elapsedNow() ?: Duration.ZERO)

    private fun startTimer() {
        if (!screenResumed || !playRequested || state.isLoading || state.loadError != null || state.status.isFinished ||
            state.settings.firstGame || state.restartDialog || state.giveUpDialog ||
            state.boardToShare != null || timerJob?.isActive == true) return
        startedAt = timeSource.markNow()
        _uiState.update { it.copy(gamePlaying = true) }
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay((1000L - currentDuration().inWholeMilliseconds % 1000L).milliseconds)
                val elapsed = currentDuration()
                _uiState.update { it.copy(timeText = elapsed.toFormattedString()) }
                queueSave()
            }
        }
    }

    private fun pauseTimer() {
        accumulatedDuration = currentDuration()
        startedAt = null
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(gamePlaying = false, timeText = accumulatedDuration.toFormattedString()) }
    }

    private fun queueSave(): CompletableDeferred<Unit>? {
        val entity = boardEntity ?: return null
        val current = state
        if (current.isLoading || current.loadError != null) return null
        val snapshot = GameSnapshot(
            boardUid = entity.uid,
            gameBoard = current.gameBoard,
            notes = current.notes,
            duration = currentDuration(),
            mistakesCount = current.mistakesCount,
            hintsUsed = current.hintsUsed,
            mistakesMade = current.mistakesMade,
            notesTaken = current.notesTaken,
            status = current.status,
            history = history.takeUpdate()
        )
        val request = SaveRequest(snapshot)
        return if (saves.trySend(request).isSuccess) request.completed else null
    }

    private fun getAdvancedHint() {
        if (!state.gamePlaying || !state.settings.advancedHintEnabled || state.settings.disableHints) return
        val snapshot = state
        _uiState.update { it.copy(hint = HintSession()) }
        hintJob = viewModelScope.launch {
            val settings = appSettingsManager.advancedHintSettings.first()
            val session = withContext(Dispatchers.Default) {
                val hint = hintEngine.find(
                    type = snapshot.gameType,
                    board = snapshot.gameBoard,
                    solution = snapshot.solvedBoard,
                    notes = snapshot.notes,
                    settings = settings,
                    selected = snapshot.currCell,
                    cages = snapshot.cages,
                    checkpoint = { ensureActive() }
                )
                val cage = inspectCage(
                    snapshot.gameType, snapshot.gameBoard, snapshot.solvedBoard, snapshot.cages,
                    snapshot.currCell, hint
                ) { ensureActive() }
                HintSession(hint, cage)
            }
            _uiState.update { it.copy(hint = session) }
        }
    }

    private fun cancelAdvancedHint() {
        hintJob?.cancel()
        hintJob = null
        if (state.hint != null) _uiState.update { it.copy(hint = null) }
    }

    private fun applyAdvancedHint() {
        if (!state.gamePlaying) return
        when (val hint = state.hint?.result) {
            null, is SmartHint.Unavailable -> return
            is SmartHint.Correction -> {
                applyValue(hint.wrong, erase = true)
                rememberMove(MoveKind.CORRECTION)
            }
            is SmartHint.Deduction -> {
                val technique = HistoryTechnique.from(hint, history.current.position)
                if (hint.placement != null) applyValue(hint.placement)
                else _uiState.update { it.copy(notes = hint.updateNotes(it.notes)) }
                rememberMove(MoveKind.DEDUCTION, technique)
            }
        }
        cancelAdvancedHint()
    }

    private fun applyValue(target: Candidate, erase: Boolean = false) {
        val row = target.cell / state.size
        val col = target.cell % state.size
        val cell = state.gameBoard[row][col]
        if (cell.locked || cell.value != (if (erase) target.value else 0)) return
        _uiState.update { it.copy(currCell = cell.copy()) }
        clearNotesAtCell()
        setValueCell(if (erase) 0 else target.value, countMistake = false)
    }

    private fun leaveScreen(effect: GameUiSideEffect) {
        screenResumed = false
        pauseTimer()
        cancelAdvancedHint()
        _uiState.update { it.copy(showMenu = false) }
        val saved = queueSave()
        viewModelScope.launch {
            saved?.await()
            effectChannel.send(effect)
        }
    }

    private fun produceSideEffect(effect: GameUiSideEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }
}

private fun List<List<Cell>>.copyCells() = map { row -> row.map { it.copy() } }

private fun <T> Flow<T>.setting(mutation: GameSettings.(T) -> GameSettings): Flow<(GameSettings) -> GameSettings> =
    map { value -> { settings -> settings.mutation(value) } }
