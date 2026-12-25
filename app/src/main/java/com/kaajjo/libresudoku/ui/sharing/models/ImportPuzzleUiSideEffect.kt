package com.kaajjo.libresudoku.ui.sharing.models

/** One-time navigation and confirmation actions for the puzzle import screen */
sealed interface ImportPuzzleUiSideEffect {
    /** Returns to the previous screen without importing */
    data object NavigateBack : ImportPuzzleUiSideEffect

    /**
     * Opens a game with any existing progress
     *
     * @property uid board to open
     */
    data class OpenGame(val uid: Long) : ImportPuzzleUiSideEffect

    /** @property folderId Folder to open after confirming the puzzle was saved */
    data class OpenFolder(val folderId: Long) : ImportPuzzleUiSideEffect
}
