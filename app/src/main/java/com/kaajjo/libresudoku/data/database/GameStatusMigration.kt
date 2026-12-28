package com.kaajjo.libresudoku.data.database

import android.database.Cursor
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.LegacySavedGame
import com.kaajjo.libresudoku.data.database.converters.GameStatusConverter

/**
 * Replaces the legacy game flags and moves records into the corresponding wins
 */
internal val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE saved_game_new (
                board_uid INTEGER PRIMARY KEY NOT NULL REFERENCES board(uid) ON DELETE CASCADE,
                current_board TEXT NOT NULL, notes TEXT NOT NULL, timer INTEGER NOT NULL,
                status INTEGER NOT NULL, mistakes INTEGER NOT NULL DEFAULT 0,
                start_order INTEGER NOT NULL, streak_interrupted INTEGER NOT NULL DEFAULT 0,
                last_played INTEGER, started_at INTEGER, finished_at INTEGER,
                record_hidden INTEGER NOT NULL DEFAULT 0
            )"""
        )
        val converter = GameStatusConverter()
        db.query(
            """SELECT s.*, b.solved_board, r.time AS record_time, r.date AS record_date
               FROM saved_game s JOIN board b ON b.uid = s.board_uid
               LEFT JOIN record r ON r.board_uid = s.board_uid
               ORDER BY COALESCE(s.started_at, s.finished_at, s.last_played) DESC, s.board_uid DESC"""
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val recordTime = cursor.longOrNull("record_time")
                val game = cursor.legacyGame().migrate(
                    solution = cursor.getString(cursor.getColumnIndexOrThrow("solved_board")),
                    hasRecord = recordTime != null,
                    startOrder = (cursor.count - cursor.position).toLong(),
                    latest = cursor.isFirst
                )
                val isWin = game.status == GameStatus.WON
                val timer = recordTime.takeIf { isWin } ?: game.timer
                val finishedAt = cursor.longOrNull("record_date").takeIf { isWin } ?: game.finishedAt
                db.execSQL(
                    "INSERT INTO saved_game_new VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        game.uid, game.currentBoard, game.notes, timer, converter.fromStatus(game.status),
                        game.mistakes, game.startOrder, game.streakInterrupted,
                        game.lastPlayed, game.startedAt, finishedAt, isWin && recordTime == null
                    )
                )
            }
        }
        // Old records could exist without a save. Put these wins before the ordered history.
        val won = converter.fromStatus(GameStatus.WON)
        db.execSQL(
            """INSERT INTO saved_game_new
                   (board_uid, current_board, notes, timer, status, start_order, last_played, finished_at)
               SELECT b.uid, COALESCE(NULLIF(b.solved_board, ''), b.initial_board), '', r.time, $won, -b.uid, r.date, r.date
               FROM record r JOIN board b ON b.uid = r.board_uid
               WHERE NOT EXISTS (SELECT 1 FROM saved_game s WHERE s.board_uid = b.uid)"""
        )
        db.execSQL("DROP TABLE record")
        db.execSQL("DROP TABLE saved_game")
        db.execSQL("ALTER TABLE saved_game_new RENAME TO saved_game")
        db.execSQL("CREATE INDEX index_board_folder_id ON board(folder_id)")
        db.execSQL("CREATE INDEX index_saved_game_start_order ON saved_game(start_order)")
        db.execSQL(
            "CREATE INDEX index_saved_game_status_last_played_start_order ON saved_game(status, last_played, start_order)"
        )
        db.execSQL(
            "CREATE INDEX index_saved_game_status_record_hidden_timer_start_order " +
                "ON saved_game(status, record_hidden, timer, start_order)"
        )
    }
}

private fun Cursor.flag(name: String) = getInt(getColumnIndexOrThrow(name)) != 0

private fun Cursor.longOrNull(name: String): Long? {
    val index = getColumnIndexOrThrow(name)
    return if (isNull(index)) null else getLong(index)
}

private fun Cursor.legacyGame() = LegacySavedGame(
    uid = getLong(getColumnIndexOrThrow("board_uid")),
    currentBoard = getString(getColumnIndexOrThrow("current_board")),
    notes = getString(getColumnIndexOrThrow("notes")),
    timer = getLong(getColumnIndexOrThrow("timer")),
    completed = flag("completed"),
    giveUp = flag("give_up"),
    canContinue = flag("can_continue"),
    mistakes = getInt(getColumnIndexOrThrow("mistakes")),
    lastPlayed = longOrNull("last_played"),
    startedAt = longOrNull("started_at"),
    finishedAt = longOrNull("finished_at")
)
