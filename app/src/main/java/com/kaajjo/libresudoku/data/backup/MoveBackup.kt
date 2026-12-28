package com.kaajjo.libresudoku.data.backup

import com.kaajjo.libresudoku.data.database.model.GameMove
import kotlinx.serialization.Serializable
import java.util.Base64

/**
 * One move in a version 4 game backup
 *
 * @property id move ID within the saved game
 * @property parent preceding move ID, or null at the root
 * @property preferredChild continuation chosen for redo
 * @property position Base64 encoding of the packed cells in row order
 * @property kind persisted action name
 * @property technique optional smart hint key
 * @property bookmark optional player label
 */
@Serializable
data class MoveBackup(
    val id: Int,
    val parent: Int?,
    val preferredChild: Int?,
    val position: String,
    val kind: String,
    val technique: String?,
    val bookmark: String?
) {
    /**
     * Decodes a backed-up position for insertion into Room
     *
     * @param uid board that owns this history
     * @return move row associated with [uid]
     */
    internal fun toMove(uid: Long): GameMove {
        require(position.length <= 384) // 12 × 12 × 2 bytes in Base64
        return GameMove(uid, id, parent, preferredChild, Base64.getDecoder().decode(position), kind, technique, bookmark)
    }

    internal companion object {
        /**
         * Encodes a move without repeating its board ID in the backup
         *
         * @param move stored history row
         * @return move with a Base64-encoded position
         */
        fun from(move: GameMove) = MoveBackup(
            move.id, move.parent, move.preferredChild, Base64.getEncoder().encodeToString(move.position),
            move.kind, move.technique, move.bookmark
        )
    }
}
