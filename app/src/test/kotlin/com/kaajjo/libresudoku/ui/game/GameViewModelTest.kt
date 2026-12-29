package com.kaajjo.libresudoku.ui.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.hint.HintSettings
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.core.history.HistoryTechnique
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.LoadGameHistoryUseCase
import com.kaajjo.libresudoku.domain.usecase.SaveGameUseCase
import com.kaajjo.libresudoku.generation.NON_UNIQUE_6X6
import com.kaajjo.libresudoku.generation.PUZZLE_6X6
import com.kaajjo.libresudoku.generation.SEARCH_LIMIT_12X12
import com.kaajjo.libresudoku.generation.SOLUTION_6X6
import com.kaajjo.libresudoku.generation.UNSOLVABLE_6X6
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.game.models.GameSettings
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiSideEffect
import com.kaajjo.libresudoku.ui.util.PuzzleError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val boardRepository = mockk<BoardRepository>(relaxed = true)
    private val savedGameRepository = mockk<SavedGameRepository>(relaxed = true)
    private val appSettings = mockk<AppSettingsManager>()
    private val viewModels = mutableListOf<GameViewModel>()
    private val savedGames = mutableListOf<SavedGame>()
    private val moveSaves = mutableListOf<HistoryUpdate>()
    private var persistedGame: SavedGame? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        stubSettings(GameSettings(inputMethod = 0, remainingUse = false))
        coEvery { boardRepository.get(BOARD_ID) } returns board()
        every { savedGameRepository.getRecordTimes(any(), any()) } returns flowOf(null)
        coEvery { savedGameRepository.get(BOARD_ID) } answers { persistedGame }
        coEvery { savedGameRepository.save(any(), any()) } answers {
            persistedGame = firstArg()
            moveSaves += secondArg<HistoryUpdate>()
            savedGames += firstArg<SavedGame>()
        }
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun `missing solution is restored from parsed givens and cached once`() = runGameTest {
        val imported = board().copy(initialBoard = ".-" + SOLUTION.drop(2), solvedBoard = "")
        coEvery { boardRepository.get(BOARD_ID) } returns imported
        val model = createViewModel()
        val state = model.uiState.first { !it.isLoading }

        assertNull(state.loadError)
        assertEquals(SOLUTION, SudokuParser().boardToString(state.solvedBoard))
        coVerify(exactly = 1) { boardRepository.update(imported.copy(solvedBoard = SOLUTION)) }
    }

    @Test
    fun `recovering a missing Killer solution preserves cages and variant`() = runGameTest {
        val cages = listOf(Cage(sum = 8, cells = listOf(Cell(0, 0), Cell(0, 1))))
        val imported = board().copy(
            type = GameType.Killer6x6,
            initialBoard = PUZZLE_6X6,
            solvedBoard = "",
            killerCages = SudokuParser().killerSudokuCagesToString(cages)
        )
        coEvery { boardRepository.get(BOARD_ID) } returns imported
        val state = createViewModel().uiState.first { !it.isLoading }

        assertNull(state.loadError)
        assertEquals(GameType.Killer6x6, state.gameType)
        assertEquals(cages, state.cages)
        assertEquals(SOLUTION_6X6, SudokuParser().boardToString(state.solvedBoard))
        coVerify(exactly = 1) { boardRepository.update(imported.copy(solvedBoard = SOLUTION_6X6)) }
    }

    @Test
    fun `invalid boards do not cache a solution or start a saved game`() = runGameTest {
        for ((puzzle, error) in listOf(
            UNSOLVABLE_6X6 to PuzzleError.NoSolution,
            NON_UNIQUE_6X6 to PuzzleError.MultipleSolutions
        )) {
            coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
                type = GameType.Default6x6, initialBoard = puzzle, solvedBoard = "0".repeat(36)
            )
            val model = createViewModel()
            model.sendEvent(GameUiEvent.ScreenResumed)
            val state = model.uiState.first { !it.isLoading }
            assertEquals(error, state.loadError)
            assertFalse(state.gamePlaying)
        }
        coVerify(exactly = 0) { boardRepository.update(any()) }
        coVerify(exactly = 0) { savedGameRepository.save(any(), any()) }
    }

    @Test
    fun `retry checks the same puzzle in a different order after exhaustion`() = runGameTest {
        coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
            type = GameType.Default12x12, initialBoard = SEARCH_LIMIT_12X12, solvedBoard = ""
        )
        val model = createViewModel()
        assertEquals(PuzzleError.CheckLimit, model.uiState.first { !it.isLoading }.loadError)

        model.sendEvent(GameUiEvent.RetryLoading)
        assertEquals(PuzzleError.MultipleSolutions, model.uiState.first { !it.isLoading }.loadError)
        coVerify(exactly = 0) { boardRepository.update(any()) }
        coVerify(exactly = 0) { savedGameRepository.save(any(), any()) }
    }

    @Test
    fun `input while loading does not change the game`() = runGameTest {
        val pendingBoard = CompletableDeferred<SudokuBoard>()
        coEvery { boardRepository.get(BOARD_ID) } coAnswers { pendingBoard.await() }
        val viewModel = createViewModel()
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        val loading = viewModel.uiState.value
        assertTrue(loading.isLoading)

        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Note))
        viewModel.sendEvent(GameUiEvent.ComputeNotes)
        runCurrent()

        assertEquals(loading.gameBoard, viewModel.uiState.value.gameBoard)
        assertEquals(loading.currCell, viewModel.uiState.value.currCell)
        assertEquals(loading.notes, viewModel.uiState.value.notes)
        assertEquals(loading.notesToggled, viewModel.uiState.value.notesToggled)
        pendingBoard.complete(board())
        runCurrent()
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(0, viewModel.uiState.value.gameBoard[0][0].value)
    }

    @Test
    fun `input while paused does not change the game`() = runGameTest {
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.TogglePause)
        runCurrent()
        val paused = viewModel.uiState.value
        assertFalse(paused.gamePlaying)

        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Note))
        viewModel.sendEvent(GameUiEvent.ComputeNotes)
        runCurrent()

        assertEquals(paused.gameBoard, viewModel.uiState.value.gameBoard)
        assertEquals(paused.currCell, viewModel.uiState.value.currCell)
        assertEquals(paused.notes, viewModel.uiState.value.notes)
        assertEquals(paused.notesToggled, viewModel.uiState.value.notesToggled)

        // Tapping the paused board resumes play but does not select or edit a cell.
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        runCurrent()
        assertTrue(viewModel.uiState.value.gamePlaying)
        assertEquals(paused.gameBoard, viewModel.uiState.value.gameBoard)
        assertEquals(paused.currCell, viewModel.uiState.value.currCell)
    }

    @Test
    fun `edits undo and redo never mutate previously emitted snapshots`() = runGameTest {
        val viewModel = loadedGame()
        val initial = viewModel.uiState.value
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        runCurrent()
        val edited = viewModel.uiState.value
        assertEquals(5, edited.gameBoard[0][0].value)

        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        runCurrent()
        val undone = viewModel.uiState.value
        assertEquals(0, undone.gameBoard[0][0].value)
        assertEquals(5, edited.gameBoard[0][0].value)

        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo))
        runCurrent()
        assertEquals(5, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals(0, initial.gameBoard[0][0].value)
        assertEquals(0, undone.gameBoard[0][0].value)
        assertEquals(5, edited.currCell.value)
    }

    @Test
    fun `restart clears mistakes and prevents undo from restoring the previous game`() = runGameTest {
        stubSettings(
            GameSettings(inputMethod = 0, remainingUse = false, mistakesLimit = true, mistakesMethod = 2)
        )
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(3))
        runCurrent()
        assertEquals(1, viewModel.uiState.value.mistakesCount)
        assertTrue(viewModel.uiState.value.gameBoard[0][0].error)

        viewModel.sendEvent(GameUiEvent.ShowRestartDialog)
        viewModel.sendEvent(GameUiEvent.ConfirmRestart)
        runCurrent()
        val restarted = viewModel.uiState.value
        assertEquals(0, restarted.mistakesCount)
        assertEquals(0, restarted.mistakesMade)
        assertEquals(0, restarted.gameBoard[0][0].value)
        assertFalse(restarted.gameBoard[0][0].error)
        assertFalse(restarted.restartDialog)
        assertEquals(GameStatus.IN_PROGRESS, restarted.status)

        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo))
        runCurrent()
        assertEquals(restarted.gameBoard, viewModel.uiState.value.gameBoard)
        assertEquals(0, viewModel.uiState.value.mistakesCount)
    }

    @Test
    fun `last digit persists the winning snapshot exactly once`() = runGameTest {
        val puzzle = board(emptyCells = 1)
        val times = MutableStateFlow<RecordTimes?>(null)
        coEvery { boardRepository.get(BOARD_ID) } returns puzzle
        every { savedGameRepository.getRecordTimes(puzzle.difficulty, puzzle.type) } returns times
        val clock = TestTimeSource()
        val viewModel = loadedGame(clock)
        clock += 1_237.milliseconds
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        runCurrent()

        assertFalse(viewModel.uiState.value.gamePlaying)
        assertEquals(GameStatus.WON, viewModel.uiState.value.status)
        assertEquals(SOLUTION, persistedGame?.currentBoard)
        assertEquals(GameStatus.WON, persistedGame?.status)
        assertTrue(persistedGame?.finishedAt != null)
        val elapsed = java.time.Duration.ofMillis(1_237)
        assertEquals("00:01", viewModel.uiState.value.timeText)
        assertEquals(elapsed, persistedGame?.timer)
        assertEquals(1, savedGames.count { it.status.isFinished })

        times.value = RecordTimes(best = 1, average = 10)
        runCurrent()
        assertEquals(times.value, viewModel.uiState.value.recordTimes)

        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        runCurrent()
        assertEquals(SOLUTION, persistedGame?.currentBoard)
        assertEquals(1, savedGames.count { it.status.isFinished })
    }

    @Test
    fun `late timer wakeup catches up in one update and one save`() = runGameTest {
        val clock = TestTimeSource()
        val viewModel = loadedGame(clock)
        val savesAfterLoad = savedGames.size
        clock += 4_250.milliseconds
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals("00:04", viewModel.uiState.value.timeText)
        assertEquals(savesAfterLoad + 1, savedGames.size)
        assertEquals(java.time.Duration.ofMillis(4_250), savedGames.last().timer)

        clock += 750.milliseconds
        advanceTimeBy(750)
        runCurrent()
        assertEquals("00:05", viewModel.uiState.value.timeText)
    }

    @Test
    fun `QR sharing uses the original puzzle and excludes time in the system share sheet`() = runGameTest {
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        advanceTimeBy(600)
        viewModel.sendEvent(GameUiEvent.SetMenuVisible(true))
        viewModel.sendEvent(GameUiEvent.SetShareSheetVisible(true))

        val sharing = viewModel.uiState.value
        assertEquals(5, sharing.gameBoard[0][0].value)
        assertEquals(board(), sharing.boardToShare)
        assertFalse(sharing.showMenu)
        assertFalse(sharing.gamePlaying)
        viewModel.sendEvent(GameUiEvent.ScreenPaused)
        advanceTimeBy(5_000)
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        advanceTimeBy(5_000)
        assertFalse(viewModel.uiState.value.gamePlaying)

        viewModel.sendEvent(GameUiEvent.SetShareSheetVisible(false))
        advanceTimeBy(400)
        runCurrent()
        assertNull(viewModel.uiState.value.boardToShare)
        assertTrue(viewModel.uiState.value.gamePlaying)
        assertEquals("00:01", viewModel.uiState.value.timeText)
    }

    @Test
    fun `closing QR sharing preserves a manual pause`() = runGameTest {
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.TogglePause)
        viewModel.sendEvent(GameUiEvent.SetShareSheetVisible(true))
        assertEquals(board(), viewModel.uiState.value.boardToShare)
        viewModel.sendEvent(GameUiEvent.SetShareSheetVisible(false))
        assertFalse(viewModel.uiState.value.gamePlaying)
    }

    @Test
    fun `short intervals across manual and dialog pauses add up to a second`() = runGameTest {
        val viewModel = loadedGame()
        advanceTimeBy(327)
        viewModel.sendEvent(GameUiEvent.TogglePause)
        advanceTimeBy(5_000)
        viewModel.sendEvent(GameUiEvent.TogglePause)
        advanceTimeBy(412)
        viewModel.sendEvent(GameUiEvent.ShowGiveUpDialog)
        advanceTimeBy(3_000)
        viewModel.sendEvent(GameUiEvent.DismissGiveUpDialog)
        advanceTimeBy(260)
        runCurrent()
        assertEquals("00:00", viewModel.uiState.value.timeText)
        advanceTimeBy(1)
        runCurrent()
        assertEquals("00:01", viewModel.uiState.value.timeText)
        assertEquals(java.time.Duration.ofSeconds(1), persistedGame?.timer)
    }

    @Test
    fun `hint adds its penalty to active time and keeps the fractional second`() = runGameTest {
        val viewModel = loadedGame()
        advanceTimeBy(1_235)
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint))
        runCurrent()
        assertEquals("00:31", viewModel.uiState.value.timeText)
        assertEquals(java.time.Duration.ofMillis(31_235), persistedGame?.timer)
        advanceTimeBy(765)
        runCurrent()
        assertEquals("00:32", viewModel.uiState.value.timeText)
    }

    @Test
    fun `restart excludes dialog time and respects timer reset setting`() = runGameTest {
        for (reset in listOf(false, true)) {
            stubSettings(GameSettings(resetTimerOnRestart = reset))
            val viewModel = loadedGame()
            advanceTimeBy(1_375)
            viewModel.sendEvent(GameUiEvent.ShowRestartDialog)
            advanceTimeBy(5_000)
            viewModel.sendEvent(GameUiEvent.ConfirmRestart)
            runCurrent()
            assertEquals(if (reset) "00:00" else "00:01", viewModel.uiState.value.timeText)
            assertEquals(java.time.Duration.ofMillis(if (reset) 0 else 1_375), persistedGame?.timer)
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun `background time is excluded and repeated resume does not duplicate the timer`() = runGameTest {
        val viewModel = loadedGame()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("00:02", viewModel.uiState.value.timeText)

        viewModel.sendEvent(GameUiEvent.ScreenPaused)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals("00:02", viewModel.uiState.value.timeText)
        assertFalse(viewModel.uiState.value.gamePlaying)

        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("00:03", viewModel.uiState.value.timeText)
        assertTrue(viewModel.uiState.value.gamePlaying)
    }

    @Test
    fun `hidden timer disables manual pause but still excludes background time`() = runGameTest {
        every { appSettings.timerEnabled } returns flowOf(false)
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.TogglePause)
        assertTrue(viewModel.uiState.value.gamePlaying)

        viewModel.sendEvent(GameUiEvent.ScreenPaused)
        advanceTimeBy(5_000)
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        assertTrue(viewModel.uiState.value.gamePlaying)
        assertEquals("00:00", viewModel.uiState.value.timeText)
    }

    @Test
    fun `hiding the timer in settings clears manual pause on return`() = runGameTest {
        val timerEnabled = MutableStateFlow(true)
        every { appSettings.timerEnabled } returns timerEnabled
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.TogglePause)
        viewModel.sendEvent(GameUiEvent.ScreenPaused)
        timerEnabled.value = false
        runCurrent()
        assertFalse(viewModel.uiState.value.gamePlaying)

        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        assertTrue(viewModel.uiState.value.gamePlaying)
    }

    @Test
    fun `manual pause survives background and foreground transitions`() = runGameTest {
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.TogglePause)
        viewModel.sendEvent(GameUiEvent.ScreenPaused)
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        assertFalse(viewModel.uiState.value.gamePlaying)
        assertEquals("00:00", viewModel.uiState.value.timeText)

        viewModel.sendEvent(GameUiEvent.TogglePause)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(viewModel.uiState.value.gamePlaying)
        assertEquals("00:01", viewModel.uiState.value.timeText)
    }

    @Test
    fun `onboarding blocks play until the saved first game preference changes`() = runGameTest {
        val firstGame = MutableStateFlow(true)
        every { appSettings.firstGame } returns firstGame
        coEvery { appSettings.setFirstGame(false) } returns Unit
        val viewModel = createViewModel()
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.settings.firstGame)
        assertFalse(viewModel.uiState.value.gamePlaying)

        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(0, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals("00:00", viewModel.uiState.value.timeText)

        viewModel.sendEvent(GameUiEvent.FirstGameFinished)
        runCurrent()
        coVerify(exactly = 1) { appSettings.setFirstGame(false) }
        assertFalse(viewModel.uiState.value.gamePlaying)

        firstGame.value = false
        runCurrent()
        assertFalse(viewModel.uiState.value.settings.firstGame)
        assertTrue(viewModel.uiState.value.gamePlaying)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("00:01", viewModel.uiState.value.timeText)
    }

    @Test
    fun `changing mistake highlighting keeps older board and selected cell snapshots intact`() = runGameTest {
        val mistakeHighlight = MutableStateFlow(0)
        every { appSettings.highlightMistakes } returns mistakeHighlight
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(3))
        runCurrent()
        val unhighlighted = viewModel.uiState.value
        assertFalse(unhighlighted.gameBoard[0][0].error)
        assertFalse(unhighlighted.currCell.error)

        mistakeHighlight.value = 2
        runCurrent()
        val highlighted = viewModel.uiState.value
        assertTrue(highlighted.gameBoard[0][0].error)
        assertTrue(highlighted.currCell.error)
        assertEquals(0, highlighted.mistakesMade)
        assertFalse(unhighlighted.gameBoard[0][0].error)
        assertFalse(unhighlighted.currCell.error)

        mistakeHighlight.value = 0
        runCurrent()
        assertFalse(viewModel.uiState.value.gameBoard[0][0].error)
        assertFalse(viewModel.uiState.value.currCell.error)
        assertTrue(highlighted.gameBoard[0][0].error)
        assertTrue(highlighted.currCell.error)
    }

    @Test
    fun `giving up persists its own outcome`() = runGameTest {
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.ShowGiveUpDialog)
        viewModel.sendEvent(GameUiEvent.ConfirmGiveUp)
        runCurrent()

        assertEquals(GameStatus.GIVEN_UP, viewModel.uiState.value.status)
        assertEquals(GameStatus.GIVEN_UP, persistedGame?.status)
        assertFalse(viewModel.uiState.value.gamePlaying)
        assertTrue(persistedGame?.finishedAt != null)
    }

    @Test
    fun `interrupted game resumes with entries and can still be won`() = runGameTest {
        persistedGame = SavedGame(
            BOARD_ID, "50" + SOLUTION.drop(2), "", java.time.Duration.ofSeconds(75),
            streakInterrupted = true
        )
        val viewModel = loadedGame()
        assertEquals(GameStatus.IN_PROGRESS, viewModel.uiState.value.status)
        assertEquals(5, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals("01:15", viewModel.uiState.value.timeText)
        assertNull(persistedGame?.finishedAt)
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        viewModel.sendEvent(GameUiEvent.NumberTapped(SOLUTION[1].digitToInt()))
        runCurrent()
        assertEquals(GameStatus.WON, persistedGame?.status)
    }

    @Test
    fun `opening a finished game preserves its loss reason`() = runGameTest {
        persistedGame = SavedGame(
            BOARD_ID, "00" + SOLUTION.drop(2), "", java.time.Duration.ofSeconds(45),
            status = GameStatus.MISTAKES_LIMIT_REACHED, mistakes = 3
        )
        val viewModel = createViewModel()
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        assertEquals(GameStatus.MISTAKES_LIMIT_REACHED, viewModel.uiState.value.status)
        assertFalse(viewModel.uiState.value.gamePlaying)
        assertTrue(savedGames.isEmpty())
    }

    @Test
    fun `mistake limit persists the losing move and its cause`() = runGameTest {
        stubSettings(
            GameSettings(inputMethod = 0, remainingUse = false, mistakesLimit = true, mistakesMethod = 2)
        )
        val viewModel = loadedGame()
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        listOf(3, 4, 6).forEach { number -> viewModel.sendEvent(GameUiEvent.NumberTapped(number)) }
        runCurrent()

        assertEquals(3, viewModel.uiState.value.mistakesCount)
        assertEquals(6, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals(GameStatus.MISTAKES_LIMIT_REACHED, viewModel.uiState.value.status)
        assertFalse(viewModel.uiState.value.gamePlaying)
        assertEquals("60" + SOLUTION.drop(2), persistedGame?.currentBoard)
        assertEquals(3, persistedGame?.mistakes)
        assertEquals(GameStatus.MISTAKES_LIMIT_REACHED, persistedGame?.status)
        assertEquals(1, savedGames.count { it.status.isFinished })
    }

    @Test
    fun `saved 6x6 game restores notes time and given cell locks`() = runGameTest {
        assertSavedGameRestored(GameType.Default6x6)
    }

    @Test
    fun `saved 12x12 game restores notes time and given cell locks`() = runGameTest {
        assertSavedGameRestored(GameType.Default12x12)
    }

    @Test
    fun `smart hint previews do not edit the board or lose the original selection`() = runGameTest {
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        val before = viewModel.uiState.value
        val hint = requestHint(viewModel) as SmartHint.Deduction
        assertEquals(1, hint.placement?.cell)
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(4))
        viewModel.sendEvent(GameUiEvent.ComputeNotes)
        viewModel.sendEvent(GameUiEvent.CancelAdvancedHint)
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        assertEquals(before, viewModel.uiState.value)
    }

    @Test
    fun `elimination saves just the affected notes as a single undoable move`() = runGameTest {
        coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
            initialBoard = "700500090900300008100709050800023000600078300371050800060000100200095400008030000",
            solvedBoard = "732584691956312748184769253845123967629478315371956824563247189217895436498631572"
        )
        val viewModel = loadedGame(timeSource = TestTimeSource())
        val before = viewModel.uiState.value
        val hint = requestHint(viewModel) as SmartHint.Deduction
        assertTrue(hint.removals.isNotEmpty())
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        runCurrent()
        val after = viewModel.uiState.value
        assertEquals(before.gameBoard, after.gameBoard)
        // The 2 in box 2 must be in column 6, leaving these candidates outside the box
        val expected = listOf(Note(6, 5, 4), Note(6, 5, 7)) + listOf(1, 4, 6, 7).map { Note(8, 5, it) }
        assertEquals(expected, after.notes)
        assertEquals(expected, SudokuParser().parseNotes(persistedGame!!.notes))
        assertEquals(0, after.mistakesMade)
        assertEquals(0, after.hintsUsed)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        assertEquals(before.notes, viewModel.uiState.value.notes)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo))
        assertEquals(after.notes, viewModel.uiState.value.notes)
        val next = requestHint(viewModel) as SmartHint.Deduction
        assertTrue(next.priorEliminations.containsAll(hint.removals))
    }

    /**
     * Checks that the technique is identified while both cells in the pair are still empty
     */
    @Test
    fun `history identifies a killer pair before its placement leaves just one empty cell`() = runGameTest {
        val cage = Cage(sum = 17, cells = listOf(Cell(0, 2), Cell(0, 3), Cell(0, 4)))
        coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
            type = GameType.Killer9x9,
            initialBoard = "984001000100584709007900418049010070016427890070690104708000941600149087491000030",
            solvedBoard = "984761352132584769567932418249815673316427895875693124728356941653149287491278536",
            killerCages = SudokuParser().killerSudokuCagesToString(listOf(cage))
        )
        val vm = loadedGame(timeSource = TestTimeSource())
        requestHint(vm)
        vm.sendEvent(GameUiEvent.ApplyAdvancedHint)
        vm.sendEvent(GameUiEvent.OpenHistory)
        val tree = vm.uiState.value.history!!
        val move = tree.nodes.getValue(tree.currentId)
        assertEquals(7, move.position.value(3))
        assertEquals(HistoryTechnique.CagePair, move.technique)
    }

    @Test
    fun `killer eliminations are saved and undo restores the entire group`() = runGameTest {
        val cage = Cage(sum = 6, cells = List(3) { Cell(0, it) })
        coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
            type = GameType.Killer6x6, initialBoard = "0".repeat(36),
            solvedBoard = "123456456123234561561234345612612345",
            killerCages = SudokuParser().killerSudokuCagesToString(listOf(cage))
        )
        val viewModel = loadedGame(timeSource = TestTimeSource())
        val before = viewModel.uiState.value
        val hint = requestHint(viewModel) as SmartHint.Deduction
        assertEquals(9, hint.removals.size)
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        runCurrent()
        val expected = (0..2).flatMap { c -> (1..3).map { v -> Note(0, c, v) } }
        assertEquals(expected, viewModel.uiState.value.notes)
        assertEquals(expected, SudokuParser().parseNotes(persistedGame!!.notes))
        assertEquals(before.gameBoard, viewModel.uiState.value.gameBoard)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        assertEquals(before.notes, viewModel.uiState.value.notes)
        assertEquals(hint.removals, (requestHint(viewModel) as SmartHint.Deduction).removals)
    }

    @Test
    fun `placing a smart hint respects notes and finishes the puzzle without a penalty`() = runGameTest {
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.ComputeNotes)
        val notes = viewModel.uiState.value.notes
        requestHint(viewModel)
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        assertEquals(5, viewModel.uiState.value.gameBoard[0][0].value)
        assertFalse(viewModel.uiState.value.notes.any { it.row == 0 && it.col == 0 })
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        assertEquals(notes, viewModel.uiState.value.notes)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo))
        requestHint(viewModel)
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        runCurrent()
        assertTrue(viewModel.uiState.value.status.isFinished)
        assertEquals("00:00", viewModel.uiState.value.timeText)
        assertEquals(0, viewModel.uiState.value.mistakesCount)
        assertEquals(null, viewModel.uiState.value.hint)
    }

    @Test
    fun `pausing cancels the pending hint and prevents it from resurfacing`() = runGameTest {
        val viewModel = loadedGame(timeSource = TestTimeSource())
        // Hold the request at first() so a fast solver cannot finish before the pause
        val settings = MutableSharedFlow<HintSettings>(replay = 1)
        every { appSettings.advancedHintSettings } returns settings
        viewModel.sendEvent(GameUiEvent.RequestAdvancedHint)
        runCurrent()
        assertEquals(1, settings.subscriptionCount.value)
        assertTrue(viewModel.uiState.value.hint != null)

        viewModel.sendEvent(GameUiEvent.TogglePause)
        runCurrent()
        assertEquals(0, settings.subscriptionCount.value)
        assertEquals(null, viewModel.uiState.value.hint)

        viewModel.sendEvent(GameUiEvent.TogglePause)
        settings.emit(HintSettings())
        runCurrent()
        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        assertEquals(null, viewModel.uiState.value.hint)
        assertEquals(0, viewModel.uiState.value.gameBoard[0][0].value)
    }

    @Test
    fun `direct reveal from a walkthrough still uses the original cell and time penalty`() = runGameTest {
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        requestHint(viewModel)
        viewModel.sendEvent(GameUiEvent.RevealSelectedCell)
        assertEquals(null, viewModel.uiState.value.hint)
        assertEquals(3, viewModel.uiState.value.gameBoard[0][1].value)
        assertEquals("00:30", viewModel.uiState.value.timeText)
        assertEquals(1, viewModel.uiState.value.hintsUsed)
    }

    @Test
    fun `digit first notes do not prevent revealing the empty selected cell`() = runGameTest {
        stubSettings(GameSettings(inputMethod = 1, remainingUse = false))
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Note))
        viewModel.sendEvent(GameUiEvent.NumberTapped(4))
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        requestHint(viewModel)
        assertEquals(4, viewModel.uiState.value.currCell.value)
        assertEquals(0, viewModel.uiState.value.revealTarget?.value)
        viewModel.sendEvent(GameUiEvent.RevealSelectedCell)
        assertEquals(3, viewModel.uiState.value.gameBoard[0][1].value)
        assertEquals("00:30", viewModel.uiState.value.timeText)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        assertEquals(listOf(Note(0, 1, 4)), viewModel.uiState.value.notes)
    }

    @Test
    fun `disabling hints blocks walkthroughs and timed reveals`() = runGameTest {
        stubSettings(GameSettings(inputMethod = 0, disableHints = true))
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 1))
        val before = viewModel.uiState.value
        viewModel.sendEvent(GameUiEvent.RequestAdvancedHint)
        viewModel.sendEvent(GameUiEvent.RevealSelectedCell)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint))
        runCurrent()
        assertEquals(before, viewModel.uiState.value)
    }

    @Test
    fun `classic mode does not charge a second reveal on a correct cell`() = runGameTest {
        stubSettings(GameSettings(inputMethod = 0, advancedHintEnabled = false))
        val viewModel = loadedGame(timeSource = TestTimeSource())
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.RequestAdvancedHint)
        assertEquals(null, viewModel.uiState.value.hint)
        repeat(2) { viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint)) }
        assertEquals(5, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals(1, viewModel.uiState.value.hintsUsed)
        assertEquals("00:30", viewModel.uiState.value.timeText)
    }

    @Test
    fun `wrong value advanced hint clears the cell in cell first mode`() = runGameTest {
        assertWrongValueHintClearsCell(inputMethod = 0)
    }

    @Test
    fun `wrong value advanced hint clears the cell in digit first mode`() = runGameTest {
        assertWrongValueHintClearsCell(inputMethod = 1)
    }

    @Test
    fun `navigation waits for the latest move to be persisted`() = runGameTest {
        val viewModel = loadedGame()
        val effects = mutableListOf<GameUiSideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effect.toList(effects) }
        val releaseSave = CompletableDeferred<Unit>()
        coEvery { savedGameRepository.save(any(), any()) } coAnswers {
            releaseSave.await()
            persistedGame = firstArg()
            savedGames += firstArg<SavedGame>()
        }
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        viewModel.sendEvent(GameUiEvent.NavigateBack)
        runCurrent()
        assertFalse(GameUiSideEffect.NavigateBack in effects)
        assertEquals("00" + SOLUTION.drop(2), persistedGame?.currentBoard)

        releaseSave.complete(Unit)
        runCurrent()
        assertEquals("50" + SOLUTION.drop(2), persistedGame?.currentBoard)
        assertEquals(1, effects.count { it == GameUiSideEffect.NavigateBack })
    }

    /**
     * Verifies that browsing leaves play untouched and a jump persists the selected move ID
     */
    @Test
    fun `preview is isolated and selecting an identical board still saves a different branch`() = runGameTest {
        val vm = loadedGame()
        vm.sendEvent(GameUiEvent.CellTapped(0, 0))
        vm.sendEvent(GameUiEvent.NumberTapped(5))
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        vm.sendEvent(GameUiEvent.NumberTapped(5))
        runCurrent()
        val position = vm.uiState.value
        val before = moveSaves.size
        vm.sendEvent(GameUiEvent.OpenHistory)
        assertEquals(listOf(1, 2), vm.uiState.value.history!!.children[0])
        vm.sendEvent(GameUiEvent.NumberTapped(4))
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        vm.sendEvent(GameUiEvent.CloseHistory)
        runCurrent()
        assertEquals(position, vm.uiState.value)
        assertEquals(before, moveSaves.size)
        vm.sendEvent(GameUiEvent.OpenHistory)
        vm.sendEvent(GameUiEvent.BookmarkMove(1, "First"))
        vm.sendEvent(GameUiEvent.JumpToMove(1))
        runCurrent()
        assertNull(vm.uiState.value.history)
        assertEquals(position.gameBoard, vm.uiState.value.gameBoard)
        assertEquals(1, moveSaves.last().currentId)
        assertEquals(1, moveSaves.last().changed.single().preferredChild)
        vm.sendEvent(GameUiEvent.OpenHistory)
        assertEquals("First", vm.uiState.value.history!!.nodes[1]?.bookmark)
        vm.sendEvent(GameUiEvent.DeleteBranch(2))
        runCurrent()
        assertEquals(setOf(2), moveSaves.last().removed)
    }

    /**
     * Checks that redo retains the applied technique and a jump preserves hint usage
     */
    @Test
    fun `resuming restores redo and the technique without rolling back session counters`() = runGameTest {
        val vm = loadedGame()
        requestHint(vm)
        vm.sendEvent(GameUiEvent.ApplyAdvancedHint)
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        runCurrent()
        val history = moveSaves.reduce(HistoryUpdate::followedBy)
        val saved = persistedGame!!.copy(currentMove = history.currentId)
        coEvery { savedGameRepository.get(BOARD_ID) } returns saved
        coEvery { savedGameRepository.moves(BOARD_ID, any()) } returns history.changed
        val next = loadedGame()
        next.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo))
        assertEquals(5, next.uiState.value.gameBoard[0][0].value)
        next.sendEvent(GameUiEvent.OpenHistory)
        val hint = next.uiState.value.history!!.nodes.getValue(1)
        assertEquals(MoveKind.DEDUCTION, hint.kind)
        assertTrue(hint.technique != null)
        next.sendEvent(GameUiEvent.JumpToMove(0))
        next.sendEvent(GameUiEvent.CellTapped(0, 0))
        next.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint))
        next.sendEvent(GameUiEvent.OpenHistory)
        next.sendEvent(GameUiEvent.JumpToMove(0))
        assertEquals(1, next.uiState.value.hintsUsed)
        assertEquals(0, next.uiState.value.gameBoard[0][0].value)
    }

    /**
     * Checks that pruning leaves game totals intact and restarting clears them
     */
    @Test
    fun `branch changes and reopening preserve totals even after pruning a wrong guess`() = runGameTest {
        stubSettings(GameSettings(inputMethod = 0, remainingUse = false, mistakesMethod = 2, mistakesLimit = false))
        val vm = loadedGame()
        vm.sendEvent(GameUiEvent.CellTapped(0, 0))
        vm.sendEvent(GameUiEvent.NumberTapped(4))
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Note))
        vm.sendEvent(GameUiEvent.NumberTapped(5))
        vm.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint))
        vm.sendEvent(GameUiEvent.OpenHistory)
        vm.sendEvent(GameUiEvent.DeleteBranch(1))
        vm.sendEvent(GameUiEvent.JumpToMove(0))
        runCurrent()
        val changes = moveSaves.reduce(HistoryUpdate::followedBy)
        assertEquals(listOf(0, 2, 3), changes.changed.map { it.id })
        val saved = persistedGame!!.copy(currentMove = changes.currentId)
        coEvery { savedGameRepository.get(BOARD_ID) } returns saved
        coEvery { savedGameRepository.moves(BOARD_ID, any()) } returns changes.changed
        val next = loadedGame()
        val state = next.uiState.value
        assertEquals(0, state.gameBoard[0][0].value)
        assertEquals(1, state.mistakesMade)
        assertEquals(0, state.mistakesCount)
        assertEquals(1, state.notesTaken)
        assertEquals(1, state.hintsUsed)
        next.sendEvent(GameUiEvent.ShowRestartDialog)
        next.sendEvent(GameUiEvent.ConfirmRestart)
        runCurrent()
        assertEquals(0, persistedGame!!.mistakesMade)
        assertEquals(0, persistedGame!!.notesTaken)
        assertEquals(0, persistedGame!!.hintsUsed)
    }

    @Test
    fun `one failed save reports an effect and does not stop later saves`() = runGameTest {
        val viewModel = loadedGame()
        val effects = mutableListOf<GameUiSideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effect.toList(effects) }
        var failNextSave = true
        coEvery { savedGameRepository.save(any(), any()) } answers {
            if (failNextSave) {
                failNextSave = false
                throw IllegalStateException("Storage unavailable")
            }
            moveSaves += secondArg<HistoryUpdate>()
            persistedGame = firstArg()
            savedGames += firstArg<SavedGame>()
        }
        viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        viewModel.sendEvent(GameUiEvent.NumberTapped(3))
        runCurrent()
        assertEquals(listOf(GameUiSideEffect.SaveFailed), effects)

        viewModel.sendEvent(GameUiEvent.NumberTapped(5))
        runCurrent()
        assertEquals("50" + SOLUTION.drop(2), persistedGame?.currentBoard)
        assertEquals(listOf(0, 1, 2), moveSaves.last().changed.map { it.id })
        assertEquals(1, effects.count { it == GameUiSideEffect.SaveFailed })
    }

    private fun TestScope.assertSavedGameRestored(type: GameType) {
        val solution = buildString {
            repeat(type.size) { row ->
                repeat(type.size) { col ->
                    val value = (row * type.sectionWidth + row / type.sectionHeight + col) % type.size + 1
                    append(value.digitToChar(13))
                }
            }
        }
        val initial = "00" + solution.substring(2, solution.lastIndex) + "0"
        val current = "1" + initial.drop(1)
        val last = (type.size - 1).toString(13)
        val notes = "0,1,2;$last,$last,${type.size.toString(13)};"
        coEvery { boardRepository.get(BOARD_ID) } returns board().copy(
            type = type,
            initialBoard = initial,
            solvedBoard = solution
        )
        persistedGame = SavedGame(
            uid = BOARD_ID,
            currentBoard = current,
            notes = notes,
            timer = java.time.Duration.ofSeconds(75),
            mistakes = 1
        )
        val viewModel = createViewModel()
        viewModel.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()

        val restored = viewModel.uiState.value
        assertFalse(restored.isLoading)
        assertNull(restored.loadError)
        assertEquals(type, restored.gameType)
        assertEquals(type.size, restored.size)
        assertEquals(type.size, restored.remainingUsesList.size)
        assertEquals(1, restored.gameBoard[0][0].value)
        assertFalse(restored.gameBoard[0][0].locked)
        assertEquals(0, restored.gameBoard[0][1].value)
        assertFalse(restored.gameBoard[0][1].locked)
        assertTrue(restored.gameBoard[0][2].locked)
        assertEquals(
            listOf(Note(0, 1, 2), Note(type.size - 1, type.size - 1, type.size)),
            restored.notes
        )
        assertEquals("01:15", restored.timeText)
        assertEquals(1, restored.mistakesCount)
        // Board serialization uses lowercase digits for 10..12, including uppercase input.
        assertEquals(current.lowercase(), persistedGame?.currentBoard)
        assertEquals(notes, persistedGame?.notes)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("01:16", viewModel.uiState.value.timeText)
    }

    private suspend fun TestScope.assertWrongValueHintClearsCell(inputMethod: Int) {
        stubSettings(GameSettings(inputMethod = inputMethod, remainingUse = false, advancedHintEnabled = true))
        val viewModel = loadedGame()
        if (inputMethod == 0) {
            viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
            viewModel.sendEvent(GameUiEvent.NumberTapped(3))
        } else {
            viewModel.sendEvent(GameUiEvent.NumberTapped(3))
            viewModel.sendEvent(GameUiEvent.CellTapped(0, 0))
        }
        runCurrent()
        val beforeHint = viewModel.uiState.value
        assertEquals(3, beforeHint.gameBoard[0][0].value)

        val hint = requestHint(viewModel) as SmartHint.Correction
        assertEquals(3, hint.wrong.value)

        viewModel.sendEvent(GameUiEvent.ApplyAdvancedHint)
        runCurrent()
        assertEquals(0, viewModel.uiState.value.gameBoard[0][0].value)
        assertEquals(null, viewModel.uiState.value.hint)
        assertEquals(3, beforeHint.gameBoard[0][0].value)
        viewModel.sendEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo))
        runCurrent()
        assertEquals(3, viewModel.uiState.value.gameBoard[0][0].value)
    }

    private suspend fun TestScope.requestHint(viewModel: GameViewModel): SmartHint {
        viewModel.sendEvent(GameUiEvent.RequestAdvancedHint)
        runCurrent()
        // Hint computation uses Default, so measure the timeout in real time
        return withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                viewModel.uiState.first { it.hint?.result != null }.hint!!.result!!
            }
        }
    }

    private fun runGameTest(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            test()
        } finally {
            // viewModelScope is independent of TestScope; stop its timer before runTest drains tasks.
            viewModels.forEach { it.viewModelScope.cancel() }
        }
    }

    private fun TestScope.loadedGame(
        timeSource: TimeSource = testScheduler.timeSource
    ): GameViewModel = createViewModel(timeSource = timeSource).also {
        it.sendEvent(GameUiEvent.ScreenResumed)
        runCurrent()
        assertFalse(it.uiState.value.isLoading)
        assertNull(it.uiState.value.loadError)
        assertTrue(it.uiState.value.gamePlaying)
    }

    private fun createViewModel(
        timeSource: TimeSource = dispatcher.scheduler.timeSource
    ) = GameViewModel(
        savedGameRepository = savedGameRepository,
        loadGameHistory = LoadGameHistoryUseCase(savedGameRepository),
        saveGame = SaveGameUseCase(savedGameRepository),
        appSettingsManager = appSettings,
        boardRepository = boardRepository,
        savedStateHandle = SavedStateHandle(mapOf("gameUid" to BOARD_ID)),
        timeSource = timeSource
    ).also(viewModels::add)

    private fun stubSettings(settings: GameSettings) {
        every { appSettings.firstGame } returns flowOf(settings.firstGame)
        every { appSettings.keepScreenOn } returns flowOf(settings.keepScreenOn)
        every { appSettings.remainingUse } returns flowOf(settings.remainingUse)
        every { appSettings.timerEnabled } returns flowOf(settings.timerEnabled)
        every { appSettings.highlightIdentical } returns flowOf(settings.identicalHighlight)
        every { appSettings.highlightMistakes } returns flowOf(settings.mistakesMethod)
        every { appSettings.funKeyboardOverNumbers } returns flowOf(settings.funKeyboardOverNum)
        every { appSettings.mistakesLimit } returns flowOf(settings.mistakesLimit)
        every { appSettings.autoEraseNotes } returns flowOf(settings.autoEraseNotes)
        every { appSettings.resetTimerEnabled } returns flowOf(settings.resetTimerOnRestart)
        every { appSettings.hintsDisabled } returns flowOf(settings.disableHints)
        every { appSettings.inputMethod } returns flowOf(settings.inputMethod)
        every { appSettings.advancedHintEnabled } returns flowOf(settings.advancedHintEnabled)
        every { appSettings.advancedHintSettings } returns flowOf(HintSettings())
    }

    private fun board(emptyCells: Int = 2) = SudokuBoard(
        uid = BOARD_ID,
        initialBoard = "0".repeat(emptyCells) + SOLUTION.drop(emptyCells),
        solvedBoard = SOLUTION,
        difficulty = GameDifficulty.Easy,
        type = GameType.Default9x9
    )

    private companion object {
        const val BOARD_ID = 42L
        const val SOLUTION =
            "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
    }
}
