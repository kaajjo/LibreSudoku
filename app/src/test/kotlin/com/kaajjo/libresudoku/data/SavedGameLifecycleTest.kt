package com.kaajjo.libresudoku.data

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.HistoryTechnique
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.backup.decodeBackup
import com.kaajjo.libresudoku.data.database.AppDatabase
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.database.repository.DatabaseRepositoryImpl
import com.kaajjo.libresudoku.data.database.repository.SavedGameRepositoryImpl
import com.kaajjo.libresudoku.domain.usecase.LoadGameHistoryUseCase
import com.kaajjo.libresudoku.domain.usecase.WinStreak
import com.kaajjo.libresudoku.domain.usecase.gameStatistics
import com.kaajjo.libresudoku.domain.usecase.winStreak
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SavedGameLifecycleTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).build()
    private val games = db.savedGameDao()
    private val loadHistory = LoadGameHistoryUseCase(SavedGameRepositoryImpl(games))
    private val now = ZonedDateTime.now().withNano(0)
    private val json = Json { encodeDefaults = true }
    private val board = SudokuBoard(
        0, "0".repeat(36), "123456456123234561561234345612612345", GameDifficulty.Easy, GameType.Default6x6
    )

    @After
    fun close() = db.close()

    private fun snapshot(id: Long, seconds: Long, status: GameStatus = GameStatus.IN_PROGRESS): SavedGame {
        val date = now.plusSeconds(seconds)
        return SavedGame(
            uid = id,
            currentBoard = if (status == GameStatus.WON) board.solvedBoard else board.initialBoard,
            notes = "",
            timer = Duration.ofSeconds(seconds),
            status = status,
            lastPlayed = date,
            startedAt = date,
            finishedAt = date.takeIf { status.isFinished }
        )
    }

    private suspend fun records() = games.getRecords(null, null, 5).first()

    private suspend fun streak() = winStreak(games.getResults().first())

    /**
     * Checks that a backup retains the redo target, bookmark and hint on an inactive branch
     */
    @Test
    fun backupPreservesAnInactiveBranchAndItsBookmark() = runBlocking {
        val repo = DatabaseRepositoryImpl(db)
        val uid = db.boardDao().insert(board)
        val clues = SudokuParser().parseBoard(board.initialBoard, board.type)
        val start = Position.capture(clues, emptyList())
        val history = GameHistory(start)
        history.record(Position.capture(clues, listOf(Note(1, 2, 6))), MoveKind.DEDUCTION, HistoryTechnique.Cage)
        history.bookmark(1, "Проверить 6")
        history.undo()
        games.save(snapshot(uid, 10).copy(hintsUsed = 1, notesTaken = 5, mistakesMade = 2), history.takeUpdate())
        val exported = json.encodeToString(repo.snapshot())
        assertEquals("CAGE", decodeBackup(exported).savedGames.single().moves.last().technique)
        repo.clearHistory()
        repo.restore(decodeBackup(exported))
        val saved = games.get(uid)!!
        assertEquals(1, saved.hintsUsed)
        assertEquals(5, saved.notesTaken)
        assertEquals(2, saved.mistakesMade)
        val restored = loadHistory(saved, clues, clues, emptyList())
        assertEquals(0, restored.current.id)
        assertEquals(listOf(Note(1, 2, 6)), restored.redo()?.notes())
        assertEquals("Проверить 6", restored.current.bookmark)
        assertEquals(HistoryTechnique.Cage, restored.current.technique)
    }

    /**
     * Checks that renaming a bookmark preserves unfamiliar technique keys from a backup
     */
    @Test
    fun editingAnImportedMoveKeepsItsOriginalTechnique() = runBlocking {
        val uid = db.boardDao().insert(board)
        val clues = SudokuParser().parseBoard(board.initialBoard, board.type)
        val history = GameHistory(Position.capture(clues, emptyList()))
        val mark = Note(1, 2, 6)
        history.record(Position.capture(clues, listOf(mark)), MoveKind.DEDUCTION, HistoryTechnique.CagePair)
        games.save(snapshot(uid, 10).copy(notes = "1,2,6;"), history.takeUpdate())
        val repo = DatabaseRepositoryImpl(db)
        val backup = json.encodeToString(repo.snapshot())
        assertTrue("CAGE_PAIR" in backup)
        repo.restore(decodeBackup(backup.replace("CAGE_PAIR", "FUTURE_RULE")))

        val restored = loadHistory(games.get(uid), clues, clues, listOf(mark))
        assertEquals(HistoryTechnique.Unknown("FUTURE_RULE"), restored.current.technique)
        restored.bookmark(restored.current.id, "Review")
        games.save(games.get(uid)!!, restored.takeUpdate())
        val edited = repo.snapshot().savedGames.single().moves.last()
        assertEquals("Review", edited.bookmark)
        assertEquals("FUTURE_RULE", edited.technique)
    }

    /**
     * Verifies that importing a version 3 win preserves its record without inventing moves
     */
    @Test
    fun versionThreeKeepsVisibleRecordsWithoutSynthesizingMoves() = runBlocking {
        val uid = db.boardDao().insert(board)
        games.save(snapshot(uid, 12, GameStatus.WON))
        val legacy = Json.encodeToString(DatabaseRepositoryImpl(db).snapshot().copy(backupSchemeVersion = 3))
        val saved = decodeBackup(legacy).savedGames.single()
        assertFalse(saved.recordHidden)
        assertNull(saved.currentMove)
        assertTrue(saved.moves.isEmpty())
    }

    /**
     * Checks that pruning, restarting and late saves keep the stored cursor and tree consistent
     */
    @Test
    fun historyFollowsTheSavedCursorAcrossBranchesRestartsAndLateSaves() = runBlocking {
        val uid = db.boardDao().insert(board)
        val parser = SudokuParser()
        val clues = parser.parseBoard(board.initialBoard, board.type)
        val start = Position.capture(clues, emptyList())
        val history = GameHistory(start)
        val left = Position.capture(clues, listOf(Note(0, 0, 4)))
        val right = Position.capture(clues, listOf(Note(0, 0, 6)))
        suspend fun save() {
            val notes = parser.notesToString(history.current.position.notes())
            games.save(snapshot(uid, 1).copy(notes = notes), history.takeUpdate())
        }
        save()
        history.record(left)
        history.bookmark(1, "Left")
        save()
        history.undo()
        history.record(right, MoveKind.DEDUCTION, HistoryTechnique.Cage)
        save()
        history.select(1)
        save()
        val restored = loadHistory(games.get(uid), clues, clues, left.notes())
        assertEquals("Left", restored.current.bookmark)
        assertEquals(HistoryTechnique.Cage, restored.snapshot().nodes.getValue(2).technique)
        assertEquals(start, restored.undo())
        assertEquals(left, restored.redo())
        history.prune(2)
        save()
        assertEquals(listOf(0, 1), games.moves(uid).map { it.id })
        val restart = GameHistory(start)
        games.save(snapshot(uid, 2), restart.takeUpdate())
        assertEquals(listOf(0), games.moves(uid).map { it.id })
        restart.record(Position.capture(parser.parseBoard(board.solvedBoard, board.type), emptyList()))
        games.save(snapshot(uid, 3, GameStatus.WON), restart.takeUpdate())
        games.save(snapshot(uid, 4), GameHistory(start).takeUpdate())
        assertEquals(1, games.get(uid)!!.currentMove)
        assertEquals(listOf(0, 1), games.moves(uid).map { it.id })
        db.databaseDao().clearSavedGames()
        assertTrue(games.moves(uid).isEmpty())
    }

    @Test
    fun recordsRespectFiltersAndCountAllVisibleTimes() = runBlocking {
        assertNull(games.getRecordTimes(null, null).first())
        val ids = db.boardDao().insert(List(6) { board })
        val times = listOf(10L, 10L, 20L, 30L, 40L, 70L)
        ids.zip(times).forEach { (id, time) -> games.save(snapshot(id, time, GameStatus.WON)) }
        val different = db.boardDao().insert(board.copy(difficulty = GameDifficulty.Hard))
        games.save(snapshot(different, 1, GameStatus.WON))
        val loss = db.boardDao().insert(board)
        games.save(snapshot(loss, 2, GameStatus.GIVEN_UP))

        val filtered = games.getRecords(board.difficulty, board.type, 5)
        val aggregate = games.getRecordTimes(board.difficulty, board.type)
        assertEquals(ids.take(5), filtered.first().map { it.boardUid })
        assertEquals(RecordTimes(10, 30), aggregate.first())
        assertEquals(different, records().first().boardUid)
        assertNull(games.getRecordTimes(board.difficulty, GameType.Default9x9).first())
        val before = gameStatistics(games.getResults().first())
        games.hideRecord(ids.first())
        assertEquals(ids.drop(1), filtered.first().map { it.boardUid })
        assertEquals(RecordTimes(10, 34), aggregate.first())
        assertEquals(before, gameStatistics(games.getResults().first()))
        assertEquals(GameStatus.WON, games.get(ids.first())!!.status)
        assertTrue(games.get(ids.first())!!.recordHidden)
    }

    @Test
    fun removalOnlyDeletesUnplayedPuzzles() = runBlocking {
        val boards = db.boardDao()
        val folders = db.folderDao()
        val folder = boards.insertInNewFolder(List(6) { board }, Folder(0, "One", now))
        val other = folders.insert(Folder(0, "Two", now))
        val ids = boards.getAllInFolder(folder).map { it.uid }
        val (won, lost, active, unused, moved) = ids
        games.save(snapshot(won, 1, GameStatus.WON))
        games.save(snapshot(lost, 2, GameStatus.MISTAKES_LIMIT_REACHED))
        games.save(snapshot(active, 3).copy(notes = "0,0,1;"))
        val original = games.getAll()
        assertEquals(listOf(6, 0), folders.getWithCounts().first().map { it.puzzleCount })
        boards.move(folder, other, listOf(moved))
        boards.removeFromFolder(folder, listOf(won))
        boards.removeFromFolder(folder, listOf(lost, unused, moved))
        assertEquals(listOf(2, 1), folders.getWithCounts().first().map { it.puzzleCount })
        assertEquals(other, boards.get(moved).folderId)
        assertEquals(active, games.getLastPlayable(10, inFoldersOnly = true).first().single().uid)
        folders.delete(folder)

        assertEquals(setOf(won, lost, active, moved), boards.getAll().map { it.uid }.toSet())
        assertEquals(original, games.getAll())
        assertTrue(games.getSavedWithBoards().first().values.all { it.folderId == null })
        assertEquals(won, records().single().boardUid)
        assertTrue(games.getLastPlayable(10, inFoldersOnly = true).first().isEmpty())
        assertEquals(active, games.getLastPlayable(5).first().single().uid)
        games.save(snapshot(active, 4, GameStatus.WON))
        assertEquals(2, records().size)
    }

    @Test
    fun clearingHistoryPreservesFoldersAndTheirPuzzles() = runBlocking {
        val boards = db.boardDao()
        val folder = boards.insertInNewFolder(listOf(board, board), Folder(0, "Library", now))
        val originals = boards.getAllInFolder(folder)
        games.save(snapshot(originals.first().uid, 10, GameStatus.WON))
        games.save(snapshot(boards.insert(board), 11))
        val repository = DatabaseRepositoryImpl(db)
        repository.clearHistory()
        assertEquals(originals, boards.getAllInFolder(folder))
        assertEquals(originals.toSet(), boards.getAll().toSet())
        val displayed = boards.getInFolderWithSaved(folder).first()
        assertEquals(originals.toSet(), displayed.keys)
        assertTrue(displayed.values.all { it == null })
        assertEquals(2, db.folderDao().getWithCounts().first().single().puzzleCount)
        assertTrue(games.getAll().isEmpty())
    }

    @Test
    fun failureInLastRemovalBatchRollsBackEarlierBatches() = runBlocking {
        val boards = db.boardDao()
        val folder = db.folderDao().insert(Folder(0, "Large", now))
        val ids = boards.insert(List(1001) { board.copy(folderId = folder) })
        db.openHelper.writableDatabase.execSQL(
            """CREATE TRIGGER reject_delete BEFORE DELETE ON board WHEN OLD.uid = ${ids.last()}
               BEGIN SELECT RAISE(ABORT, 'Deletion failed'); END"""
        )
        try {
            boards.removeFromFolder(folder, ids)
            fail("Expected the last batch to fail")
        } catch (_: SQLiteConstraintException) {
            assertEquals(ids.size, db.folderDao().getWithCounts().first().single().puzzleCount)
        }
    }

    @Test
    fun startingAnotherGameBreaksTheStreakOnlyOnce() = runBlocking {
        val (b, a, first, second) = db.boardDao().insert(List(4) { board })
        games.save(snapshot(first, 1, GameStatus.WON))
        games.save(snapshot(second, 2, GameStatus.WON))
        games.save(snapshot(a, 3))
        games.save(snapshot(a, 4))
        assertEquals(WinStreak(2, 2, true), streak())

        // A pre-generated board with a smaller ID may start in the very same second
        games.save(snapshot(b, 3).copy(lastPlayed = now.plusSeconds(5)))
        assertEquals(WinStreak(0, 2, true), streak())
        assertTrue(games.get(a)!!.streakInterrupted)
        assertEquals(GameStatus.IN_PROGRESS, games.get(a)!!.status)
        assertEquals(listOf(b, a), games.getLastPlayable(5).first().map { it.uid })
        games.save(snapshot(b, 6, GameStatus.WON))
        assertEquals(listOf(a), games.getLastPlayable(5).first().map { it.uid })
        assertEquals(WinStreak(1, 2, false), streak())

        games.save(snapshot(a, 7))
        games.save(snapshot(a, 8, GameStatus.WON))
        assertEquals(now.plusSeconds(3), games.get(a)!!.startedAt)
        assertEquals(WinStreak(1, 2, false), streak())
        assertEquals(4, records().size)
        val record = records().single { it.boardUid == a }
        assertEquals(now.plusSeconds(8), record.date)
        assertEquals(Duration.ofSeconds(8), record.time)
        games.hideRecord(record.boardUid)
        games.save(snapshot(a, 9))
        games.save(snapshot(a, 10, GameStatus.WON))
        assertEquals(now.plusSeconds(8), games.get(a)!!.finishedAt)
        assertEquals(3, records().size)
    }

    @Test
    fun failedStartRollsBackInterruption() = runBlocking {
        val id = db.boardDao().insert(board)
        games.save(snapshot(id, 1))
        try {
            games.save(snapshot(id + 1, 2))
            fail("Expected a foreign key violation")
        } catch (_: SQLiteConstraintException) {
            assertFalse(games.get(id)!!.streakInterrupted)
        }
    }

    @Test
    fun backupPreservesParticipationAndRollsBackBadImports() = runBlocking {
        val hidden = db.boardDao().insert(board)
        games.save(snapshot(hidden, 0, GameStatus.WON))
        val ids = db.boardDao().insert(List(GameStatus.entries.size) { board })
        GameStatus.entries.forEachIndexed { index, status ->
            games.save(snapshot(ids[index], index + 1L, status))
        }
        val statistics = gameStatistics(games.getResults().first())
        games.hideRecord(hidden)
        val original = games.getAll()
        val originalRecords = records()
        assertEquals(1, originalRecords.size)

        val repository = DatabaseRepositoryImpl(db)
        val backup = repository.snapshot()
        val encoded = json.encodeToString(backup)
        assertFalse(listOf("completed", "giveUp", "canContinue", "records").any { it in encoded })
        repository.restore(decodeBackup(encoded))
        assertEquals(original.toSet(), games.getAll().toSet())
        assertEquals(originalRecords, records())
        assertEquals(statistics, gameStatistics(games.getResults().first()))
        try {
            repository.restore(backup.copy(boards = emptyList()))
            fail("Expected a foreign key violation")
        } catch (_: SQLiteConstraintException) {
            assertEquals(original.toSet(), games.getAll().toSet())
            assertEquals(originalRecords, records())
        }
    }
}
