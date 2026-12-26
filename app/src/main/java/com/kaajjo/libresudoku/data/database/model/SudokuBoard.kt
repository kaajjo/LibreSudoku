package com.kaajjo.libresudoku.data.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kaajjo.libresudoku.core.generator.rating.RatingMetadata
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.backup.serializer.RatingMetadataSerializer
import kotlinx.serialization.Serializable

/**
 * A puzzle, optionally filed in a folder
 *
 * @property uid board identifier
 * @property initialBoard original givens
 * @property solvedBoard solution or an empty string until solved
 * @property difficulty assigned difficulty
 * @property type Sudoku variant
 * @property folderId containing folder, if any
 * @property killerCages serialized cage layout
 * @property ratingMetadata optional difficulty evaluation
 */
@Serializable
@Entity(
    tableName = "board",
    indices = [Index("folder_id")],
    foreignKeys = [
        ForeignKey(
            onDelete = ForeignKey.CASCADE,
            entity = Folder::class,
            parentColumns = arrayOf("uid"),
            childColumns = arrayOf("folder_id")
        )
    ]
)
data class SudokuBoard(
    @PrimaryKey(autoGenerate = true) val uid: Long,
    @ColumnInfo(name = "initial_board") val initialBoard: String,
    @ColumnInfo(name = "solved_board") val solvedBoard: String,
    @ColumnInfo(name = "difficulty") val difficulty: GameDifficulty,
    @ColumnInfo(name = "type") val type: GameType,
    @ColumnInfo(name = "folder_id", defaultValue = "null") val folderId: Long? = null,
    @ColumnInfo(name = "killer_cages", defaultValue = "null") val killerCages: String? = null,
    @Serializable(with = RatingMetadataSerializer::class)
    @ColumnInfo(name = "rating_metadata", defaultValue = "null")
    val ratingMetadata: RatingMetadata? = null
)
