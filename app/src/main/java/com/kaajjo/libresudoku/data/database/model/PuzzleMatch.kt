package com.kaajjo.libresudoku.data.database.model

import com.kaajjo.libresudoku.core.GameStatus

/**
 * A matching puzzle found during import
 *
 * @property uid board identifier
 * @property folderId containing folder, if any
 * @property killerCages serialized cage layout
 * @property status saved progress or null for an unplayed puzzle
 */
data class PuzzleMatch(
    val uid: Long,
    val folderId: Long?,
    val killerCages: String?,
    val status: GameStatus?
)
