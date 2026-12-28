package com.kaajjo.libresudoku.ui.sharing

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.sharing.PuzzleCheckLimitException
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.observeWinStreak
import com.kaajjo.libresudoku.navArgs
import com.kaajjo.libresudoku.ui.sharing.models.FolderDialog
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiEvent
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiSideEffect
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiState
import com.kaajjo.libresudoku.ui.sharing.models.PuzzlePreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import javax.inject.Inject

@HiltViewModel
class ImportPuzzleViewModel @Inject constructor(
    private val boardRepository: BoardRepository,
    private val folderRepository: FolderRepository,
    savedGameRepository: SavedGameRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val _uiState = MutableStateFlow(ImportPuzzleUiState())
    val uiState = _uiState.asStateFlow()
    internal val winStreak = savedGameRepository.observeWinStreak()

    private val effectChannel = Channel<ImportPuzzleUiSideEffect>(Channel.BUFFERED)
    val effect = effectChannel.receiveAsFlow()

    private val state get() = _uiState.value
    private val parser = SudokuParser()
    private var foldersJob: Job? = null

    init {
        val link = savedStateHandle.get<String>(PASTED_LINK)
            ?: savedStateHandle.navArgs<ImportPuzzleScreenNavArgs>().link
        if (link != null) checkLink(link)
    }

    fun sendEvent(event: ImportPuzzleUiEvent) {
        if (state.isSaving) return

        when (event) {
            ImportPuzzleUiEvent.NavigateBack -> navigateBack()
            is ImportPuzzleUiEvent.PasteLink -> pasteLink(event.text)
            ImportPuzzleUiEvent.StartGame -> startGame()
            ImportPuzzleUiEvent.ContinueGame -> continueGame()
            ImportPuzzleUiEvent.ShowFolderDialog -> showFolderDialog()
            ImportPuzzleUiEvent.DismissFolderDialog -> setFolderDialog(null)
            ImportPuzzleUiEvent.ShowCreateFolder -> showCreateFolder()
            is ImportPuzzleUiEvent.ChangeFolderName -> changeFolderName(event.name)
            ImportPuzzleUiEvent.CreateFolder -> createFolder()
            is ImportPuzzleUiEvent.AddToFolder -> addToFolder(event.folderId)
        }
    }

    private fun navigateBack() {
        if (state.folderDialog != null) {
            setFolderDialog(null)
        } else {
            viewModelScope.launch { effectChannel.send(ImportPuzzleUiSideEffect.NavigateBack) }
        }
    }

    private fun pasteLink(text: String?) {
        if (state.isChecking || state.preview != null) return
        val link = puzzleLinkFromText(text)
        savedStateHandle[PASTED_LINK] = link
        checkLink(link)
    }

    private fun checkLink(link: String) {
        _uiState.update { it.copy(isChecking = true, error = null) }
        viewModelScope.launch {
            try {
                val preview = loadPreview(link)
                _uiState.update { it.copy(isChecking = false, preview = preview) }
                if (savedStateHandle.get<Boolean>(SHOW_FOLDER_DIALOG) == true) showFolderDialog()
            } catch (e: CancellationException) {
                throw e
            } catch (_: PuzzleCheckLimitException) {
                showLinkError(R.string.puzzle_check_limit)
            } catch (_: IllegalArgumentException) {
                showLinkError(R.string.puzzle_bad_link)
            } catch (_: Exception) {
                showLinkError(R.string.game_load_error)
            }
        }
    }

    private fun showLinkError(@StringRes message: Int) {
        _uiState.update { it.copy(isChecking = false, error = message) }
    }

    private suspend fun loadPreview(link: String) = withContext(Dispatchers.Default) {
        val (board, progress) = PuzzleShareCodec.decode(link) { ensureActive() }
        val cages = board.killerCages?.let(parser::parseKillerSudokuCages)
        val layout = cages?.let(::cageLayout)
        val matches = boardRepository.findPuzzleMatches(board.type, board.initialBoard)
            .filter { match ->
                val json = match.killerCages
                when {
                    json == board.killerCages -> true
                    json == null || layout == null -> false
                    else -> runCatching { parser.parseKillerSudokuCages(json) }
                        .getOrNull()?.let(::cageLayout) == layout
                }
            }
        PuzzlePreview(
            board = board,
            cells = progress?.board ?: parser.parseBoard(board.initialBoard, board.type).onEach { row ->
                row.forEach { it.locked = it.value != 0 }
            },
            progress = progress,
            isSolved = progress != null && parser.boardToString(progress.board) == board.solvedBoard,
            cages = cages.orEmpty(),
            resumeId = matches.firstOrNull { it.status == GameStatus.IN_PROGRESS }?.uid,
            foldersWithPuzzle = matches.mapNotNull { it.folderId }.toSet()
        )
    }

    // Cage IDs and cell order can differ between devices
    private fun cageLayout(cages: List<Cage>) = cages.map { cage ->
        cage.sum to cage.cells.map { it.row to it.col }.toSet()
    }.toSet()

    private fun startGame() = importPuzzle { preview ->
        val uid = if (preview.progress != null && !preview.isSolved) {
            boardRepository.insertWithProgress(preview.board, preview.progress)
        } else {
            boardRepository.insert(preview.board)
        }
        ImportPuzzleUiSideEffect.OpenGame(uid)
    }

    private fun continueGame() {
        val uid = state.preview?.resumeId ?: return
        importPuzzle { ImportPuzzleUiSideEffect.OpenGame(uid) }
    }

    private fun showFolderDialog() {
        if (state.preview == null || state.folderDialog != null || foldersJob?.isActive == true) return
        val draft = savedStateHandle.get<String>(FOLDER_NAME)
        if (draft != null) {
            setFolderDialog(FolderDialog.Create(draft))
            return
        }
        foldersJob = viewModelScope.launch {
            folderRepository.getAll()
                .catch {
                    setFolderDialog(null)
                    _uiState.update { it.copy(error = R.string.game_load_error) }
                }
                .collect { folders ->
                    if (folders.isEmpty()) {
                        setFolderDialog(FolderDialog.Create(""))
                        cancel()
                    } else {
                        setFolderDialog(FolderDialog.Choose(folders))
                    }
                }
        }
    }

    private fun showCreateFolder() {
        if (state.folderDialog !is FolderDialog.Choose) return
        setFolderDialog(FolderDialog.Create(""))
    }

    private fun changeFolderName(name: String) {
        if (state.folderDialog !is FolderDialog.Create) return
        setFolderDialog(FolderDialog.Create(name))
    }

    private fun setFolderDialog(dialog: FolderDialog?) {
        if (dialog !is FolderDialog.Choose) foldersJob?.cancel()
        savedStateHandle[SHOW_FOLDER_DIALOG] = dialog != null
        savedStateHandle[FOLDER_NAME] = (dialog as? FolderDialog.Create)?.name
        _uiState.update { it.copy(folderDialog = dialog) }
    }

    private fun addToFolder(folderId: Long) {
        val dialog = state.folderDialog as? FolderDialog.Choose ?: return
        if (dialog.folders.none { it.uid == folderId }) return
        setFolderDialog(null)
        if (folderId in state.preview?.foldersWithPuzzle.orEmpty()) {
            _uiState.update { it.copy(error = R.string.puzzle_folder_duplicate) }
            return
        }
        importPuzzle { preview ->
            boardRepository.insert(preview.board.copy(folderId = folderId))
            ImportPuzzleUiSideEffect.OpenFolder(folderId)
        }
    }

    private fun createFolder() {
        val dialog = state.folderDialog as? FolderDialog.Create ?: return
        val name = dialog.name.trim()
        if (name.isEmpty()) return
        setFolderDialog(null)
        importPuzzle { preview ->
            val folder = Folder(uid = 0, name = name, createdAt = ZonedDateTime.now())
            val folderId = boardRepository.insertInNewFolder(listOf(preview.board), folder)
            ImportPuzzleUiSideEffect.OpenFolder(folderId)
        }
    }

    private fun importPuzzle(action: suspend (PuzzlePreview) -> ImportPuzzleUiSideEffect) {
        val preview = state.preview ?: return
        if (state.folderDialog != null) return
        foldersJob?.cancel()
        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                effectChannel.send(action(preview))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, error = R.string.game_save_error) }
            }
        }
    }

    private companion object {
        const val PASTED_LINK = "pastedLink"
        const val SHOW_FOLDER_DIALOG = "showFolderDialog"
        const val FOLDER_NAME = "folderName"
    }
}
