package com.kaajjo.libresudoku.ui.sharing.models

/** One-time navigation and confirmation actions for the puzzle import screen */
sealed interface ImportPuzzleUiSideEffect {
    /** Returns to the previous screen without importing */
    data object NavigateBack : ImportPuzzleUiSideEffect

    /**
     * @property uid Board to open
     * @property playedBefore Whether to restore an existing game
     */
    data class OpenGame(val uid: Long, val playedBefore: Boolean) : ImportPuzzleUiSideEffect

    /** @property folderId Folder to open after confirming the puzzle was saved */
    data class OpenFolder(val folderId: Long) : ImportPuzzleUiSideEffect
}
