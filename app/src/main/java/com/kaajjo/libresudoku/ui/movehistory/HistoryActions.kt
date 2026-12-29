package com.kaajjo.libresudoku.ui.movehistory

/**
 * Editing callbacks supplied only for an active game
 *
 * @property onJump resume play at the chosen move
 * @property onBookmark name a move or remove its bookmark with a null label
 * @property onDelete remove the confirmed branch starting at the given move
 */
internal class HistoryActions(
    val onJump: (Int) -> Unit,
    val onBookmark: (Int, String?) -> Unit,
    val onDelete: (Int) -> Unit
)
