package com.kaajjo.libresudoku.data.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.HistoryTechnique
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.history.Position

/**
 * Stores each move separately so game lists can load without reading the full tree
 *
 * @property boardUid ID of the saved game
 * @property id move ID within the game
 * @property parent preceding move ID, or null at the root
 * @property preferredChild move ID to follow on redo
 * @property position packed digits and notes
 * @property kind stored [MoveKind] name
 * @property technique optional key for the applied hint
 * @property bookmark optional player label
 */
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
    /**
     * Validates the stored position against the original puzzle
     *
     * @param clues grid of original givens
     * @return node ready to insert into the move tree
     */
    fun toNode(clues: List<List<Cell>>) = MoveNode(
        id, parent, Position.decode(position, clues), MoveKind.valueOf(kind),
        technique?.let(HistoryTechnique::fromKey), preferredChild, bookmark
    )

    companion object {
        /**
         * Packs a node for storage in Room
         *
         * @param uid board that owns the tree
         * @param node move to persist
         * @return row keyed by the board and move IDs
         */
        fun from(uid: Long, node: MoveNode) = GameMove(
            uid, node.id, node.parent, node.preferredChild, node.position.encode(),
            node.kind.name, node.technique?.key, node.bookmark
        )
    }
}
