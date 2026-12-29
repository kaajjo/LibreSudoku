package com.kaajjo.libresudoku.core.history

/**
 * Action stored by name so its label follows the app language
 */
enum class MoveKind {
    /**
     * First known position, including progress restored without a move tree
     */
    START,

    /**
     * Manual edit and any notes removed automatically by that edit
     */
    INPUT,

    /**
     * Replace notes with candidates computed from the board
     */
    COMPUTE_NOTES,

    /**
     * Remove all pencil marks in one move
     */
    CLEAR_NOTES,

    /**
     * Reveal a digit from the solution with a time penalty
     */
    REVEAL,

    /**
     * Remove an incorrect entry identified by a smart hint
     */
    CORRECTION,

    /**
     * Apply a logical placement or candidate elimination
     */
    DEDUCTION;

    /**
     * Whether this action belongs in the list of applied hints
     */
    val isHint: Boolean get() = this == REVEAL || this == CORRECTION || this == DEDUCTION
}
