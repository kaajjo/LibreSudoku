package com.kaajjo.libresudoku.ui.sharing.models

import androidx.annotation.StringRes
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard

/**
 * State of the puzzle import screen, updated through [ImportPuzzleUiEvent]
 *
 * @property isChecking Whether the link is being decoded and checked against saved games
 * @property preview The verified puzzle, or null until a link passes validation
 * @property folderDialog The active folder picker or name editor, if any
 * @property isSaving Whether actions are locked while opening or saving the puzzle
 * @property error Inline error message for the current import step
 */
data class ImportPuzzleUiState(
    val isChecking: Boolean = false,
    val preview: PuzzlePreview? = null,
    val folderDialog: FolderDialog? = null,
    val isSaving: Boolean = false,
    @StringRes val error: Int? = null
)

/**
 * @property board Original puzzle to save when starting a new game or adding it to a folder
 * @property cells Preview with only the original clues locked
 * @property progress Shared entries and notes, or null for a fresh puzzle
 * @property isSolved Whether the sender shared the complete solution
 * @property cages Killer Sudoku cages, empty for classic puzzles
 * @property resumeId Most recently played matching game that can be continued
 * @property foldersWithPuzzle IDs of folders that already contain this puzzle
 */
data class PuzzlePreview(
    val board: SudokuBoard,
    val cells: List<List<Cell>>,
    val progress: GameState?,
    val isSolved: Boolean,
    val cages: List<Cage>,
    val resumeId: Long?,
    val foldersWithPuzzle: Set<Long>
)

/** Destination picker for an imported puzzle */
sealed interface FolderDialog {
    /** @property folders Available destinations for the puzzle */
    data class Choose(val folders: List<Folder>) : FolderDialog

    /** @property name Draft name of the new folder */
    data class Create(val name: String) : FolderDialog
}
