package com.kaajjo.libresudoku.ui.movehistory.graph

/**
 * One visible move or a collapsed run represented by its last move
 *
 * @property id last move ID in the run
 * @property parent ID of the preceding visible point, or null at the root
 * @property column horizontal lane, fractional for centred forks
 * @property row depth in the visible tree
 * @property count number of moves represented
 */
internal data class TreePoint(
    val id: Int,
    val parent: Int?,
    val column: Float,
    val row: Int,
    val count: Int
)
