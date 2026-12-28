package com.kaajjo.libresudoku.ui.sharing.models

/** Events for [com.kaajjo.libresudoku.ui.sharing.ImportPuzzleScreen] */
sealed interface ImportPuzzleUiEvent {
    /** Closes the dialog or leaves the import screen */
    data object NavigateBack : ImportPuzzleUiEvent

    /**
     * Checks a link pasted by the user
     *
     * @property text Clipboard text, or null when no text is available
     */
    data class PasteLink(val text: String?) : ImportPuzzleUiEvent

    /** Opens the shared position in a new game, starting over for a solved board */
    data object StartGame : ImportPuzzleUiEvent

    /** Resumes the most recent unfinished game for this puzzle */
    data object ContinueGame : ImportPuzzleUiEvent

    /** Opens the folder picker for the original puzzle, without starting a game */
    data object ShowFolderDialog : ImportPuzzleUiEvent

    /** Discards the folder selection and any draft name */
    data object DismissFolderDialog : ImportPuzzleUiEvent

    /** Switches from the folder list to the name editor */
    data object ShowCreateFolder : ImportPuzzleUiEvent

    /** @property name New contents of the folder name field */
    data class ChangeFolderName(val name: String) : ImportPuzzleUiEvent

    /** Creates the folder and saves the puzzle in a single transaction */
    data object CreateFolder : ImportPuzzleUiEvent

    /** @property folderId Existing folder selected for the puzzle */
    data class AddToFolder(val folderId: Long) : ImportPuzzleUiEvent
}
