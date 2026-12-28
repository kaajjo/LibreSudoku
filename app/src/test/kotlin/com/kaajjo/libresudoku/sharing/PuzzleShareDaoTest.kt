package com.kaajjo.libresudoku.sharing

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.AppDatabase
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.PuzzleMatch
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.database.repository.BoardRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PuzzleShareDaoTest {
    private lateinit var db: AppDatabase
    private val now = ZonedDateTime.parse("2026-01-01T10:00:00Z")
    private val folder = Folder(0, "Shared", now)
    private val sharedLink = "libresudoku://p/1/c6/0jRWTmEjIwVhVhA0NFYCYSNAaEBUJXM1"
    private val puzzle = SudokuBoard(
        uid = 0,
        initialBoard = "ABC" + "0".repeat(141),
        solvedBoard = "",
        difficulty = GameDifficulty.Unspecified,
        type = GameType.Default12x12
    )

    @Before
    fun openDatabase() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).build()
    }

    @After
    fun closeDatabase() = db.close()

    @Test
    fun matchesSeparateVariantsAndReturnProgressInLastPlayedOrder() = runBlocking {
        val dao = db.boardDao()
        val folderId = dao.insertInNewFolder(listOf(puzzle), folder)
        val unplayed = dao.getAllInFolder(folderId).single()
        val resumable = dao.insert(puzzle)
        val completed = dao.insert(puzzle)
        dao.insert(puzzle.copy(initialBoard = "1" + puzzle.initialBoard.drop(1)))
        val killer = puzzle.copy(type = GameType.Killer12x12, killerCages = "[{\"sum\":21}]")
        val killerId = dao.insert(killer)
        val progress = SavedGame(resumable, puzzle.initialBoard, "", Duration.ZERO, lastPlayed = now)
        db.savedGameDao().save(progress)
        db.savedGameDao().save(
            progress.copy(uid = completed, status = GameStatus.WON, lastPlayed = now.minusDays(1))
        )

        assertEquals(
            listOf(
                PuzzleMatch(resumable, null, null, status = GameStatus.IN_PROGRESS),
                PuzzleMatch(completed, null, null, status = GameStatus.WON),
                PuzzleMatch(unplayed.uid, folderId, null, status = null)
            ),
            dao.findPuzzleMatches(puzzle.type, puzzle.initialBoard.lowercase())
        )
        assertEquals(
            listOf(PuzzleMatch(killerId, null, killer.killerCages, status = null)),
            dao.findPuzzleMatches(killer.type, puzzle.initialBoard)
        )
    }

    @Test
    fun sharedPositionStartsWithLocalTimeAndPreservesPreviousMoves() = runBlocking {
        val (board, progress) = PuzzleShareCodec.decode(sharedLink)
        val local = db.boardDao().insert(board)
        val previous = SavedGame(local, board.initialBoard, "", Duration.ofMinutes(5))
        db.savedGameDao().save(previous)
        val id = BoardRepositoryImpl(db).insertWithProgress(board, requireNotNull(progress))
        val imported = requireNotNull(db.savedGameDao().get(id))
        assertEquals(board.initialBoard, db.boardDao().get(id).initialBoard)
        assertEquals("6" + board.initialBoard.drop(1), imported.currentBoard)
        assertEquals(progress.notes, SudokuParser().parseNotes(imported.notes))
        assertEquals(Duration.ZERO, imported.timer)
        assertEquals(GameStatus.IN_PROGRESS, imported.status)
        assertEquals(0, imported.mistakes)
        assertEquals(2L, imported.startOrder)
        assertEquals(previous.copy(startOrder = 1, streakInterrupted = true), db.savedGameDao().get(local))
    }

    @Test
    fun failedProgressInsertRollsBackNewBoard() = runBlocking {
        val (board, progress) = PuzzleShareCodec.decode(sharedLink)
        db.openHelper.writableDatabase.execSQL(
            """CREATE TRIGGER reject_progress BEFORE INSERT ON saved_game
               BEGIN SELECT RAISE(ABORT, 'Cannot save progress'); END"""
        )
        try {
            BoardRepositoryImpl(db).insertWithProgress(board, requireNotNull(progress))
            fail("Expected the progress insert to fail")
        } catch (_: SQLiteConstraintException) {
            assertTrue(db.boardDao().getAll().isEmpty())
        }
    }

    @Test
    fun failedBoardInsertRollsBackNewFolder() = runBlocking {
        val dao = db.boardDao()
        val existing = puzzle.copy(uid = dao.insert(puzzle))
        try {
            dao.insertInNewFolder(listOf(puzzle, existing), folder)
            fail("Expected a duplicate board ID to fail")
        } catch (_: SQLiteConstraintException) {
            assertTrue(db.folderDao().getAll().isEmpty())
            assertEquals(listOf(existing), dao.getAll())
        }
    }
}
