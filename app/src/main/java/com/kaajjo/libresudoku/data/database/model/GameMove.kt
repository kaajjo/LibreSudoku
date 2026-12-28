package com.kaajjo.libresudoku.data.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.history.Position

/** Small rows keep long histories out of the cursor used for the list of games */
@Entity(
    tableName = "game_move",
    primaryKeys = ["board_uid", "id"],
    foreignKeys = [ForeignKey(
        entity = SavedGame::class,
        parentColumns = ["board_uid"],
        childColumns = ["board_uid"],
        onDelete = ForeignKey.CASCADE
    )]
)
class GameMove(
    @ColumnInfo(name = "board_uid") val boardUid: Long,
    val id: Int,
    val parent: Int?,
    @ColumnInfo(name = "preferred_child") val preferredChild: Int?,
    val position: ByteArray,
    val kind: String,
    val technique: String?,
    val bookmark: String?
) {
    fun toNode(clues: List<List<Cell>>) = MoveNode(
        id, parent, Position.decode(position, clues), MoveKind.valueOf(kind), technique, preferredChild, bookmark
    )

    companion object {
        fun from(uid: Long, node: MoveNode) = GameMove(
            uid, node.id, node.parent, node.preferredChild, node.position.encode(),
            node.kind.name, node.technique, node.bookmark
        )
    }
}
