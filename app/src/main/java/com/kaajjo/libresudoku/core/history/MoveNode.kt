package com.kaajjo.libresudoku.core.history

/**
 * One position in a game and the action that produced it
 *
 * @property id stable move identifier within the game
 * @property parent preceding move, or null at the root
 * @property position board and notes after the action
 * @property kind source of the change
 * @property technique language-independent key for an applied deduction
 * @property preferredChild continuation used by redo, or null at a leaf
 * @property bookmark optional name given to this position by the player
 */
data class MoveNode(
    val id: Int,
    val parent: Int?,
    val position: Position,
    val kind: MoveKind,
    val technique: String? = null,
    val preferredChild: Int? = null,
    val bookmark: String? = null
) {
    companion object {
        const val BOOKMARK_LIMIT = 48
    }
}
