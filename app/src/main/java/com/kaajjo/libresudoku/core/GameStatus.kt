package com.kaajjo.libresudoku.core

import kotlinx.serialization.Serializable

/**
 * Current state or final outcome of a started puzzle
 */
@Serializable
enum class GameStatus {
    /**
     * The player can resume this game
     */
    IN_PROGRESS,

    /**
     * The player solved the puzzle
     */
    WON,

    /**
     * The player chose to give up
     */
    GIVEN_UP,

    /**
     * The game ended at the mistake limit
     */
    MISTAKES_LIMIT_REACHED,

    /**
     * A loss from a legacy save that did not distinguish the cause
     */
    LOST;

    val isFinished: Boolean get() = this != IN_PROGRESS
}
