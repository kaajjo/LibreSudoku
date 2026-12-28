package com.kaajjo.libresudoku.data.backup

import com.kaajjo.libresudoku.data.database.model.GameMove
import kotlinx.serialization.Serializable
import java.util.Base64

/** Position is the same two bytes per cell as in Room, in row order */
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
    internal fun toMove(uid: Long): GameMove {
        require(position.length <= 384) // 12 × 12 × 2 bytes in Base64
        return GameMove(uid, id, parent, preferredChild, Base64.getDecoder().decode(position), kind, technique, bookmark)
    }

    internal companion object {
        fun from(move: GameMove) = MoveBackup(
            move.id, move.parent, move.preferredChild, Base64.getEncoder().encodeToString(move.position),
            move.kind, move.technique, move.bookmark
        )
    }
}
