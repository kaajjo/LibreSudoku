package com.kaajjo.libresudoku.data.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.kaajjo.libresudoku.data.backup.serializer.ZonedDateTimeLongSerializer
import kotlinx.serialization.Serializable
import java.time.ZonedDateTime

/**
 * Puzzle folder
 *
 * @property uid folder identifier
 * @property name display name
 * @property createdAt creation time
 */
@Serializable
@Entity
data class Folder(
    @PrimaryKey(autoGenerate = true) val uid: Long,
    @ColumnInfo(name = "name") val name: String,
    @Serializable(with = ZonedDateTimeLongSerializer::class)
    @ColumnInfo(name = "date_created") val createdAt: ZonedDateTime
)

/**
 * Folder and its current size
 *
 * @property folder stored folder
 * @property puzzleCount number of boards in the folder
 */
data class FolderWithCount(@Embedded val folder: Folder, val puzzleCount: Int)
