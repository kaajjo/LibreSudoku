package com.kaajjo.libresudoku.ui.movehistory.graph

/**
 * Which moves can share a point at the current zoom level
 */
internal enum class TreeDetail {
    /**
     * Collapse linear runs between forks, bookmarks, endpoints and the active move
     */
    OVERVIEW,

    /**
     * Group consecutive manual edits that change only pencil marks
     */
    GROUP_NOTES,

    /**
     * Draw a separate point for every move
     */
    ALL
}
