package com.kaajjo.libresudoku.data.database.converters

import androidx.room.TypeConverter
import com.kaajjo.libresudoku.core.GameStatus

class GameStatusConverter {
    @TypeConverter
    fun fromStatus(status: GameStatus): Int = when (status) {
        GameStatus.IN_PROGRESS -> 0
        GameStatus.WON -> 1
        GameStatus.GIVEN_UP -> 2
        GameStatus.MISTAKES_LIMIT_REACHED -> 3
        GameStatus.LOST -> 4
    }

    @TypeConverter
    fun toStatus(code: Int): GameStatus = when (code) {
        0 -> GameStatus.IN_PROGRESS
        1 -> GameStatus.WON
        2 -> GameStatus.GIVEN_UP
        3 -> GameStatus.MISTAKES_LIMIT_REACHED
        4 -> GameStatus.LOST
        else -> error("Unknown game status $code")
    }
}
