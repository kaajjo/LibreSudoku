package com.kaajjo.libresudoku.ui.create_edit_sudoku

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CreateSudokuViewModelTest {
    private lateinit var viewModel: CreateSudokuViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = CreateSudokuViewModel(
            appSettingsManager = mockk(relaxed = true) {
                every { inputMethod } returns flowOf(0)
            },
            themeSettingsManager = mockk(relaxed = true),
            getBoardUseCase = mockk(),
            updateBoardUseCase = mockk(),
            insertBoardUseCase = mockk(),
            savedStateHandle = SavedStateHandle(mapOf("gameUid" to -1L))
        )
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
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
