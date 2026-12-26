package com.kaajjo.libresudoku.ui.create_edit_sudoku

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.generation.PUZZLE_6X6
import com.kaajjo.libresudoku.generation.SEARCH_LIMIT_12X12
import com.kaajjo.libresudoku.generation.SOLUTION_6X6
import com.kaajjo.libresudoku.generation.UNSOLVABLE_6X6
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.util.PuzzleError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CreateSudokuViewModelTest {
    private val repository = mockk<BoardRepository>()
    private lateinit var viewModel: CreateSudokuViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = CreateSudokuViewModel(
            appSettingsManager = mockk(relaxed = true) {
                every { inputMethod } returns flowOf(0)
            },
            boardRepository = repository,
            savedStateHandle = SavedStateHandle(mapOf("gameUid" to -1L))
        )
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun saveWaitsForTheDatabaseAndIgnoresRepeatedTaps() = runBlocking {
        val inserted = CompletableDeferred<SudokuBoard>()
        val commit = CompletableDeferred<Long>()
        coEvery { repository.insert(any<SudokuBoard>()) } coAnswers {
            inserted.complete(firstArg())
            commit.await()
        }
        assertTrue(viewModel.setFromString(PUZZLE_6X6))
        viewModel.saveGame()
        val board = withTimeout(5_000) { inserted.await() }
        assertEquals(PUZZLE_6X6, board.initialBoard)
        assertEquals(SOLUTION_6X6, board.solvedBoard)
        assertEquals(GameType.Default6x6, board.type)
        assertEquals(EditorSaveState.Saving, viewModel.saveState.value)

        viewModel.saveGame()
        assertFalse(viewModel.setFromString("0".repeat(81)))
        commit.complete(1L)
        withTimeout(5_000) { viewModel.saveState.first { it == EditorSaveState.Saved } }
        coVerify(exactly = 1) { repository.insert(any<SudokuBoard>()) }
    }

    @Test
    fun retryDistinguishesSearchLimitFromInvalidPuzzlesWithoutSaving() = runBlocking {
        suspend fun checkFailure(expected: PuzzleError) {
            viewModel.saveGame()
            val failure = withTimeout(5_000) {
                viewModel.saveState.first { it is EditorSaveState.Failed }
            } as EditorSaveState.Failed
            assertEquals(expected, failure.error)
        }

        assertTrue(viewModel.setFromString(SEARCH_LIMIT_12X12))
        checkFailure(PuzzleError.CheckLimit)
        checkFailure(PuzzleError.MultipleSolutions)
        viewModel.dismissSaveError()
        assertTrue(viewModel.setFromString(UNSOLVABLE_6X6))
        checkFailure(PuzzleError.NoSolution)
        coVerify(exactly = 0) { repository.insert(any<SudokuBoard>()) }
    }

    @Test
    fun invalidImportPreservesCurrentBoardAndType() {
        assertTrue(viewModel.setFromString("1".padEnd(81, '0')))
        val original = viewModel.gameBoard
        val invalidInputs = listOf(
            "",
            "0".repeat(80),
            "7".padStart(36, '0'),
            "A".padStart(81, '0'),
            "D".padStart(36, '0'),
            "f".padStart(144, '0')
        )
        for (input in invalidInputs) {
            assertFalse(input, viewModel.setFromString(input))
            assertEquals(GameType.Default9x9, viewModel.gameType)
            assertSame(original, viewModel.gameBoard)
        }
    }

    @Test
    fun importUsesBoardSizeAndSeparatorsFromTheString() {
        assertTrue(viewModel.setFromString("0.-_6".padEnd(36, '0')))
        assertEquals(GameType.Default6x6, viewModel.gameType)
        assertEquals(listOf(0, 0, 0, 0, 6, 0), viewModel.gameBoard.first().map { it.value })

        assertTrue(viewModel.setFromString("c".padStart(144, '.')))
        assertEquals(GameType.Default12x12, viewModel.gameType)
        assertEquals(12, viewModel.gameBoard.last().last().value)
    }

    @Test
    fun importingSmallerBoardResetsSelectionAndUndoHistory() {
        viewModel.processInput(viewModel.gameBoard[8][8])
        viewModel.processInputKeyboard(9)
        assertTrue(viewModel.setFromString("6".padEnd(36, '0')))
        viewModel.processInputKeyboard(1)
        viewModel.processInput(viewModel.gameBoard[0][1])
        viewModel.processInputKeyboard(2)
        viewModel.toolbarClick(ToolBarItem.Undo)

        assertEquals(6, viewModel.gameBoard.size)
        assertEquals(6, viewModel.gameBoard[0][0].value)
        assertEquals(0, viewModel.gameBoard[0][1].value)
    }
}
