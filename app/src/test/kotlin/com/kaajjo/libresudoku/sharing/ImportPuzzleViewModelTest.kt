package com.kaajjo.libresudoku.sharing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.PuzzleMatch
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.ui.sharing.ImportPuzzleViewModel
import com.kaajjo.libresudoku.ui.sharing.models.FolderDialog
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiEvent
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiSideEffect
import com.kaajjo.libresudoku.ui.sharing.models.PuzzlePreview
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class ImportPuzzleViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val boards = mockk<BoardRepository>()
    private val folders = MutableStateFlow(listOf(Folder(4, "Killer", ZonedDateTime.now())))
    private val fontSizes = MutableStateFlow(2)
    private val savedState = SavedStateHandle()
    private lateinit var model: ImportPuzzleViewModel
    private val link = "libresudoku://p/1/k6/DJOQWYSAaEKMKMCUaEWYGAOQOQWYCIaEKMSADAcLBwUFCQcLAwcHCwMHBQmOdvAn"

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        coEvery { boards.findPuzzleMatches(any(), any()) } returns emptyList()
        model = createViewModel(savedState)
    }

    private fun createViewModel(handle: SavedStateHandle) = ImportPuzzleViewModel(
        boardRepository = boards,
        folderRepository = mockk { every { getAll() } returns folders },
        appSettingsManager = mockk { every { fontSize } returns fontSizes },
        savedStateHandle = handle
    )

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `invalid paste can be retried and preview follows the board font setting`() = runTest(dispatcher) {
        model.sendEvent(ImportPuzzleUiEvent.PasteLink(null))
        val error = model.uiState.first { it.error != null }
        assertEquals(R.string.puzzle_bad_link, error.error)
        assertNull(error.preview)

        val preview = loadPreview()
        assertNull(model.uiState.value.error)
        assertEquals(6, preview.cells.size)
        assertTrue(preview.cages.isNotEmpty())
        assertEquals(2, model.uiState.value.fontSize)
        fontSizes.value = 0
        runCurrent()
        assertEquals(0, model.uiState.value.fontSize)
        coVerify(exactly = 0) { boards.insert(any<SudokuBoard>()) }
    }

    @Test
    fun `incoming link previews without starting a game and ignores input while checking`() = runTest(dispatcher) {
        model.viewModelScope.cancel()
        model = createViewModel(SavedStateHandle(mapOf("link" to link)))
        assertTrue(model.uiState.value.isChecking)
        model.sendEvent(ImportPuzzleUiEvent.PasteLink(null))
        model.sendEvent(ImportPuzzleUiEvent.StartGame)
        model.sendEvent(ImportPuzzleUiEvent.ShowCreateFolder)

        val state = model.uiState.first { !it.isChecking }
        assertEquals(6, state.preview?.cells?.size)
        assertNull(state.folderDialog)
        coVerify(exactly = 0) { boards.insert(any<SudokuBoard>()) }
        model.sendEvent(ImportPuzzleUiEvent.NavigateBack)
        assertEquals(ImportPuzzleUiSideEffect.NavigateBack, model.effect.first())
    }

    @Test
    fun `recreation restores the pasted puzzle and draft until back closes the dialog`() = runTest(dispatcher) {
        val preview = loadPreview()
        showFolderDialog()
        model.sendEvent(ImportPuzzleUiEvent.ShowCreateFolder)
        model.sendEvent(ImportPuzzleUiEvent.ChangeFolderName("Draft"))
        model.viewModelScope.cancel()
        val restored = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
        model = createViewModel(restored)

        val state = model.uiState.first { !it.isChecking }
        assertEquals(preview, state.preview)
        assertEquals(FolderDialog.Create("Draft"), state.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.NavigateBack)
        assertNull(model.uiState.value.folderDialog)
        showFolderDialog()
        assertEquals(FolderDialog.Choose(folders.value), model.uiState.value.folderDialog)
        coVerify(exactly = 0) { boards.insertInNewFolder(any(), any()) }
    }

    @Test
    fun `repeated taps start a single game and navigate once`() = runTest(dispatcher) {
        val preview = loadPreview()
        coEvery { boards.insert(preview.board) } returns 12
        val effects = mutableListOf<ImportPuzzleUiSideEffect>()
        backgroundScope.launch { model.effect.toList(effects) }
        model.sendEvent(ImportPuzzleUiEvent.StartGame)
        model.sendEvent(ImportPuzzleUiEvent.StartGame)
        model.sendEvent(ImportPuzzleUiEvent.NavigateBack)
        runCurrent()
        coVerify(exactly = 1) { boards.insert(preview.board) }
        assertEquals(listOf(ImportPuzzleUiSideEffect.OpenGame(12, playedBefore = false)), effects)
    }

    @Test
    fun `reordered cages match the saved game and resume without overwriting`() = runTest(dispatcher) {
        val parser = SudokuParser()
        val cages = parser.parseKillerSudokuCages(PuzzleShareCodec.decode(link).killerCages!!)
        val reordered = parser.killerSudokuCagesToString(cages.reversed())
        val other = parser.killerSudokuCagesToString(cages.drop(1))
        coEvery { boards.findPuzzleMatches(any(), any()) } returns listOf(
            PuzzleMatch(1, 3, other, true),
            PuzzleMatch(2, 4, reordered, true)
        )
        val preview = loadPreview()
        assertEquals(setOf(4L), preview.foldersWithPuzzle)
        assertEquals(2L, preview.resumeId)
        showFolderDialog()
        model.sendEvent(ImportPuzzleUiEvent.AddToFolder(4))
        runCurrent()
        assertEquals(R.string.puzzle_folder_duplicate, model.uiState.value.error)
        model.sendEvent(ImportPuzzleUiEvent.ContinueGame)
        assertEquals(ImportPuzzleUiSideEffect.OpenGame(2, playedBefore = true), model.effect.first())
        coVerify(exactly = 0) { boards.insert(any<SudokuBoard>()) }
    }

    @Test
    fun `saving to an existing folder can be retried after failure`() = runTest(dispatcher) {
        val preview = loadPreview()
        val board = preview.board.copy(folderId = 4)
        coEvery { boards.insert(board) } throws IllegalStateException("Storage unavailable")
        showFolderDialog()
        assertEquals(FolderDialog.Choose(folders.value), model.uiState.value.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.AddToFolder(4))
        runCurrent()
        assertEquals(R.string.game_save_error, model.uiState.value.error)
        assertFalse(model.uiState.value.isSaving)
        assertEquals(preview, model.uiState.value.preview)

        coEvery { boards.insert(board) } returns 42
        showFolderDialog()
        model.sendEvent(ImportPuzzleUiEvent.AddToFolder(4))
        assertEquals(ImportPuzzleUiSideEffect.OpenFolder(4), model.effect.first())
        coVerify(exactly = 2) { boards.insert(board) }
    }

    @Test
    fun `new folder uses the trimmed draft and saves the puzzle in one transaction`() = runTest(dispatcher) {
        val preview = loadPreview()
        coEvery { boards.insertInNewFolder(preview.board, any()) } returns 5
        showFolderDialog()
        model.sendEvent(ImportPuzzleUiEvent.ShowCreateFolder)
        model.sendEvent(ImportPuzzleUiEvent.ChangeFolderName("  Easy  "))
        assertEquals(FolderDialog.Create("  Easy  "), model.uiState.value.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.CreateFolder)
        assertEquals(ImportPuzzleUiSideEffect.OpenFolder(5), model.effect.first())
        coVerify(exactly = 1) { boards.insertInNewFolder(preview.board, match { it.name == "Easy" }) }
    }

    @Test
    fun `empty folder list opens creation and dismissing discards the draft`() = runTest(dispatcher) {
        folders.value = emptyList()
        loadPreview()
        showFolderDialog()
        assertEquals(FolderDialog.Create(""), model.uiState.value.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.ChangeFolderName("Draft"))
        model.sendEvent(ImportPuzzleUiEvent.DismissFolderDialog)
        assertNull(model.uiState.value.folderDialog)
        showFolderDialog()
        assertEquals(FolderDialog.Create(""), model.uiState.value.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.NavigateBack)
        assertNull(model.uiState.value.folderDialog)
        model.sendEvent(ImportPuzzleUiEvent.NavigateBack)
        assertEquals(ImportPuzzleUiSideEffect.NavigateBack, model.effect.first())
        coVerify(exactly = 0) { boards.insertInNewFolder(any(), any()) }
    }

    private fun TestScope.showFolderDialog() {
        model.sendEvent(ImportPuzzleUiEvent.ShowFolderDialog)
        runCurrent()
    }

    private suspend fun TestScope.loadPreview(): PuzzlePreview {
        model.sendEvent(ImportPuzzleUiEvent.PasteLink(link))
        runCurrent()
        val state = model.uiState.first { !it.isChecking }
        return requireNotNull(state.preview) { "Preview failed with error ${state.error}" }
    }
}
