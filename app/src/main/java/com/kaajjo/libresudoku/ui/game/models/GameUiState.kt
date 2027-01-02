package com.kaajjo.libresudoku.ui.game.models

import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.hint.CageCombinations
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.ui.util.PuzzleError

/**
 * UI model for the Game screen. Changes are requested through [GameUiEvent].
 *
 * @property isLoading Whether the board, solution and saved progress are being loaded.
 * @property loadError Reason the board could not be opened, if any
 * @property settings Current preferences used to render and play the game.
 * @property gameType The loaded Sudoku variant, or [GameType.Unspecified] before loading.
 * @property gameDifficulty The loaded board difficulty, or [GameDifficulty.Unspecified] before loading.
 * @property gameBoard The player's current board, including locked clues and mistake flags.
 * @property solvedBoard The solution used for hints, mistake checking and the solution preview.
 * @property cages Killer Sudoku cages, or an empty list when the board has no cages.
 * @property notes Candidate notes currently present on the board.
 * @property currCell The selected cell; row and column are -1 when no board cell is selected.
 * @property remainingUsesList Remaining occurrences for each digit, indexed by digit minus one.
 * @property gamePlaying Whether the timer is running and game input is accepted.
 * @property status Current state or final outcome
 * @property timeText Formatted elapsed game time, including penalties from regular hints.
 * @property mistakesCount Persisted number of mistakes counted toward the enabled mistake limit.
 * @property hintsUsed Regular hints used in the current session; advanced hints do not increase it.
 * @property mistakesMade Entries flagged as mistakes in the current session, even when the mistake limit is disabled.
 * @property notesTaken Notes added manually in the current session; computed notes do not increase it.
 * @property digitFirstNumber The selected digit for digit-first input; 0 means none, and -1 clears
 * number selection when erase mode is toggled.
 * @property notesToggled Whether number input adds or removes notes instead of entering a value.
 * @property eraseButtonToggled Whether tapping an editable cell erases its contents.
 * @property showSolution Whether to display [solvedBoard] instead of the player's board.
 * @property renderNotes Whether notes are visible on the player's board.
 * @property restartDialog Whether the restart confirmation dialog is visible.
 * @property giveUpDialog Whether the give-up confirmation dialog is visible.
 * @property showMenu Whether the game actions menu is expanded.
 * @property boardToShare Original puzzle while the QR sheet is open, otherwise null
 * @property showNotesMenu Whether the notes actions menu is expanded.
 * @property showUndoRedoMenu Whether the undo/redo menu is expanded.
 * @property hint The open walkthrough, or null during normal play
 * @property recordTimes best and average times for the current variant and difficulty
 * @property size The number of rows and columns in [gameBoard].
 */
data class GameUiState(
    val isLoading: Boolean = true,
    val loadError: PuzzleError? = null,
    val settings: GameSettings = GameSettings(),
    val gameType: GameType = GameType.Unspecified,
    val gameDifficulty: GameDifficulty = GameDifficulty.Unspecified,
    val gameBoard: List<List<Cell>> = List(9) { row -> List(9) { col -> Cell(row, col) } },
    val solvedBoard: List<List<Cell>> = emptyList(),
    val cages: List<Cage> = emptyList(),
    val notes: List<Note> = emptyList(),
    val currCell: Cell = Cell(-1, -1),
    val remainingUsesList: List<Int> = emptyList(),
    val gamePlaying: Boolean = false,
    val status: GameStatus = GameStatus.IN_PROGRESS,
    val timeText: String = "00:00",
    val mistakesCount: Int = 0,
    val hintsUsed: Int = 0,
    val mistakesMade: Int = 0,
    val notesTaken: Int = 0,
    val digitFirstNumber: Int = 0,
    val notesToggled: Boolean = false,
    val eraseButtonToggled: Boolean = false,
    val showSolution: Boolean = false,
    val renderNotes: Boolean = true,
    val restartDialog: Boolean = false,
    val giveUpDialog: Boolean = false,
    val showMenu: Boolean = false,
    val boardToShare: SudokuBoard? = null,
    val showNotesMenu: Boolean = false,
    val showUndoRedoMenu: Boolean = false,
    val hint: HintSession? = null,
    val recordTimes: RecordTimes? = null
) {
    val size: Int get() = gameBoard.size

    // Digit-first note input can put a highlight value in currCell while the board cell is empty
    val revealTarget: Cell?
        get() {
            if (!gamePlaying || settings.disableHints || hint?.result == null ||
                hint.result == SmartHint.Unavailable.INVALID
            ) return null
            return gameBoard.getOrNull(currCell.row)?.getOrNull(currCell.col)
                ?.takeIf { !it.locked && it.value == 0 }
        }
}

/** A null result means the search is still running */
data class HintSession(val result: SmartHint? = null, val cage: CageCombinations? = null)

/**
 * Preference values used by the Game screen and its input rules.
 *
 * @property firstGame Whether to show the introductory game dialog and keep gameplay paused.
 * @property keepScreenOn Whether the screen should stay on while the Game screen is displayed.
 * @property remainingUse Whether to show remaining digit counts and hide exhausted keyboard digits.
 * @property timerEnabled Whether to show the timer and allow manual pause during play
 * @property identicalHighlight Whether to highlight cells matching the selected value.
 * @property mistakesMethod Mistake checking mode: 0 for off, 1 for rule violations, and 2 for
 * comparison with the solution.
 * @property funKeyboardOverNum Whether to place the function toolbar above the number keyboard.
 * @property mistakesLimit Whether counted mistakes end the game at [PreferencesConstants.MISTAKES_LIMIT].
 * @property autoEraseNotes Whether entering a value removes conflicting notes from related cells.
 * @property resetTimerOnRestart Whether restarting a game resets its elapsed time.
 * @property disableHints Whether the hint button is hidden
 * @property inputMethod Preferred input order: 0 for cell-first and 1 for digit-first.
 * @property advancedHintEnabled Whether the advanced hint action is available.
 * @property controlPanelPosition Keyboard placement: 0 for automatic, 1 for below and 2 for beside the board
 * @property controlPanelScale Keyboard size in percent
 * @property hideGameInfo Whether the difficulty, mistakes and timer row is hidden
 * @property showAppBarToggle Whether the function toolbar has a button that hides the app bar
 * @property hideAppBar Whether the app bar was hidden with that button
 */
data class GameSettings(
    val firstGame: Boolean = false,
    val keepScreenOn: Boolean = PreferencesConstants.DEFAULT_KEEP_SCREEN_ON,
    val remainingUse: Boolean = PreferencesConstants.DEFAULT_REMAINING_USES,
    val timerEnabled: Boolean = PreferencesConstants.DEFAULT_SHOW_TIMER,
    val identicalHighlight: Boolean = PreferencesConstants.DEFAULT_HIGHLIGHT_IDENTICAL,
    val mistakesMethod: Int = PreferencesConstants.DEFAULT_HIGHLIGHT_MISTAKES,
    val funKeyboardOverNum: Boolean = PreferencesConstants.DEFAULT_FUN_KEYBOARD_OVER_NUM,
    val mistakesLimit: Boolean = PreferencesConstants.DEFAULT_MISTAKES_LIMIT,
    val autoEraseNotes: Boolean = PreferencesConstants.DEFAULT_AUTO_ERASE_NOTES,
    val resetTimerOnRestart: Boolean = PreferencesConstants.DEFAULT_GAME_RESET_TIMER,
    val disableHints: Boolean = PreferencesConstants.DEFAULT_HINTS_DISABLED,
    val inputMethod: Int = PreferencesConstants.DEFAULT_INPUT_METHOD,
    val advancedHintEnabled: Boolean = PreferencesConstants.DEFAULT_ADVANCED_HINT,
    val controlPanelPosition: Int = PreferencesConstants.DEFAULT_CONTROL_PANEL_POSITION,
    val controlPanelScale: Int = PreferencesConstants.DEFAULT_CONTROL_PANEL_SCALE,
    val hideGameInfo: Boolean = PreferencesConstants.DEFAULT_HIDE_GAME_INFO,
    val showAppBarToggle: Boolean = PreferencesConstants.DEFAULT_SHOW_APP_BAR_TOGGLE,
    val hideAppBar: Boolean = PreferencesConstants.DEFAULT_HIDE_APP_BAR
)
