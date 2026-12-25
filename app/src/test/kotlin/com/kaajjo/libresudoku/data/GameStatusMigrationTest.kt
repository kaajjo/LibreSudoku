package com.kaajjo.libresudoku.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.data.backup.decodeBackup
import com.kaajjo.libresudoku.data.database.AppDatabase
import com.kaajjo.libresudoku.data.database.converters.GameStatusConverter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GameStatusMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val databaseName = "game-status-migration"
    private val solution = "123456456123234561561234345612612345"
    private val partial = "0" + solution.drop(1)

    private fun createLegacyDatabase(fromVersion: Int, populate: (SQLiteDatabase) -> Unit) {
        val schema = File("schemas/${AppDatabase::class.java.name}/$fromVersion.json").readText()
        val entities = Json.parseToJsonElement(schema).jsonObject.getValue("database")
            .jsonObject.getValue("entities").jsonArray
        context.openOrCreateDatabase(databaseName, 0, null).use { db ->
            entities.forEach {
                val table = it.jsonObject.getValue("tableName").jsonPrimitive.content
                val create = it.jsonObject.getValue("createSql").jsonPrimitive.content
                db.execSQL(create.replace("\${TABLE_NAME}", table))
            }
            db.version = fromVersion
            populate(db)
        }
    }

    private fun openDatabase() = AppDatabase.open(context, databaseName)

    @Test
    fun allEarlierSchemasKeepResumableGames() = runBlocking {
        for (version in 1..6) {
            createLegacyDatabase(version) { db ->
                db.execSQL(
                    "INSERT INTO board (uid, initial_board, solved_board, difficulty, type) " +
                        "VALUES (27, '$partial', '$solution', 2, 3)"
                )
                db.execSQL(
                    "INSERT INTO saved_game (board_uid, current_board, notes, timer, can_continue) " +
                        "VALUES (27, '$partial', '0,0,1;', 42, 1)"
                )
            }
            val db = openDatabase()
            try {
                val game = db.savedGameDao().getAll().single()
                assertEquals("Migration from v$version", GameStatus.IN_PROGRESS, game.status)
                assertEquals(27L, game.uid)
                assertEquals(partial, game.currentBoard)
                assertEquals("0,0,1;", game.notes)
                assertEquals(42L, game.timer.seconds)
                assertFalse(game.streakInterrupted)
                assertNull(game.startedAt)
            } finally {
                db.close()
                context.deleteDatabase(databaseName)
            }
        }
    }

    @Test
    fun upgradePreservesGamesAndRecordsAfterFolderDeletion() = runBlocking {
        createLegacyDatabase(7) { db ->
            db.execSQL("INSERT INTO Folder VALUES (1, 'Games', 10)")
            for (id in 1..6) {
                db.execSQL(
                    "INSERT INTO board (uid, initial_board, solved_board, difficulty, type, folder_id) " +
                        "VALUES ($id, '$partial', '$solution', 2, 3, 1)"
                )
            }
            db.execSQL(
                """INSERT INTO saved_game
                   (board_uid,current_board,notes,timer,completed,give_up,can_continue,mistakes,last_played,started_at,finished_at)
                   VALUES (1,'$partial','0,0,1;',25,1,0,1,2,31,11,NULL),
                          (2,'$solution','',30,1,0,0,0,52,22,52),
                          (3,'$partial','',31,1,1,0,3,53,23,53),
                          (4,'$partial','',32,1,0,0,0,54,24,54),
                          (5,'$partial','',33,0,0,1,0,55,50,NULL),
                          (6,'$partial','',34,1,0,0,0,NULL,NULL,NULL)"""
            )
            db.execSQL("INSERT INTO record VALUES (6,3,2,45,34)")
        }
        val db = openDatabase()
        try {
            val saves = db.savedGameDao().getAll().associateBy { it.uid }
            assertEquals(6, saves.size)
            val interrupted = saves.getValue(1)
            assertEquals(GameStatus.IN_PROGRESS, interrupted.status)
            assertTrue(interrupted.streakInterrupted)
            assertEquals("0,0,1;", interrupted.notes)
            assertEquals(25L, interrupted.timer.seconds)
            assertEquals(2, interrupted.mistakes)
            assertEquals(11L, interrupted.startedAt?.toEpochSecond())
            assertEquals(31L, interrupted.lastPlayed?.toEpochSecond())
            assertEquals(GameStatus.WON, saves.getValue(2).status)
            assertEquals(52L, saves.getValue(2).finishedAt?.toEpochSecond())
            assertEquals(GameStatus.LOST, saves.getValue(3).status)
            assertEquals(GameStatus.IN_PROGRESS, saves.getValue(4).status)
            assertNull(saves.getValue(4).finishedAt)
            assertTrue(saves.getValue(4).streakInterrupted)
            assertFalse(saves.getValue(5).streakInterrupted)
            assertEquals(GameStatus.WON, saves.getValue(6).status)
            assertNull(saves.getValue(6).startedAt)
            assertEquals(45L, saves.getValue(6).finishedAt?.toEpochSecond())
            assertTrue(saves.getValue(2).recordHidden)
            val games = db.savedGameDao()
            assertEquals(6L, games.getRecords(null, null, 5).first().single().boardUid)
            assertEquals(listOf(5L, 4L, 1L), games.getLastPlayable(5, inFoldersOnly = true).first().map { it.uid })
            db.folderDao().delete(1)
            assertTrue(db.folderDao().getAll().isEmpty())
            assertTrue(db.boardDao().getAll().all { it.folderId == null })
            assertEquals(saves, games.getAll().associateBy { it.uid })
            assertTrue(games.getLastPlayable(5, inFoldersOnly = true).first().isEmpty())
            assertEquals(listOf(5L, 4L, 1L), games.getLastPlayable(5).first().map { it.uid })
            assertEquals(6L, games.getRecords(null, null, 5).first().single().boardUid)
        } finally {
            db.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun oldJsonRetainsProgressAndDistinguishesFalseWins() {
        val source = """
            {
                "appVersionName":"2.0.2","appVersionCode":22,"createdAt":100,
                "boards":[${(1..5).joinToString { id ->
                    """{"uid":$id,"initialBoard":"$partial","solvedBoard":"$solution","difficulty":"Easy","type":"Default6x6"}"""
                }}],
                "savedGames":[
                    {"uid":1,"currentBoard":"$partial","notes":"0,0,1;","timer":25,"completed":true,"canContinue":true},
                    {"uid":2,"currentBoard":"$solution","notes":"","timer":30,"completed":true,"canContinue":false},
                    {"uid":3,"currentBoard":"$partial","notes":"","timer":31,"completed":true,"canContinue":false,"giveUp":true},
                    {"uid":4,"currentBoard":"$partial","notes":"","timer":32,"completed":true,"canContinue":false,"finishedAt":54},
                    {"uid":5,"currentBoard":"$partial","notes":"","timer":33,"startedAt":60}
                ]
            }
        """.trimIndent()
        val old = decodeBackup(source)
        assertEquals(old, decodeBackup(source.replace(
            "\"appVersionName\"", "\"backupSchemeVersion\":1,\"appVersionName\""
        )))
        assertEquals(3, old.backupSchemeVersion)
        assertTrue(old.savedGames.single { it.uid == 2L }.recordHidden)
        assertEquals(
            listOf(GameStatus.IN_PROGRESS, GameStatus.WON, GameStatus.LOST, GameStatus.IN_PROGRESS, GameStatus.IN_PROGRESS),
            old.savedGames.sortedBy { it.uid }.map { it.status }
        )
        assertEquals(listOf(1L, 4L), old.savedGames.filter { it.streakInterrupted }.map { it.uid })
        assertEquals("0,0,1;", old.savedGames.first().notes)
        assertTrue(old.savedGames.all { it.finishedAt == null })
        assertThrows(IllegalStateException::class.java) { decodeBackup("""{"backupSchemeVersion":4}""") }
        assertThrows(SerializationException::class.java) {
            decodeBackup(source.replace("\"appVersionName\"", "\"backupSchemeVersion\":2,\"appVersionName\""))
        }
    }

    @Test
    fun upgradeFromSevenPreservesVisibleTimesAndHiddenWins() = runBlocking {
        createLegacyDatabase(7) { db ->
            for (id in 1..4) {
                db.execSQL(
                    "INSERT INTO board (uid, initial_board, solved_board, difficulty, type) " +
                        "VALUES ($id, '$partial', '$solution', 2, 3)"
                )
            }
            db.execSQL(
                """INSERT INTO saved_game
                   (board_uid,current_board,notes,timer,completed,can_continue,started_at,finished_at)
                   VALUES (1,'$solution','',70,1,0,20,42),
                          (2,'$solution','',10,1,0,30,45),
                          (3,'$partial','0,0,1;',25,0,1,10,NULL)"""
            )
            db.execSQL("INSERT INTO record VALUES (1,3,2,40,65),(3,3,2,15,7),(4,3,2,14,20)")
        }
        val db = openDatabase()
        try {
            val games = db.savedGameDao()
            val upgraded = games.getAll().associateBy { it.uid }
            assertEquals(listOf(4L, 3L, 1L, 2L), upgraded.keys.toList())
            assertEquals(65L, upgraded.getValue(1).timer.seconds)
            assertEquals(40L, upgraded.getValue(1).finishedAt?.toEpochSecond())
            assertFalse(upgraded.getValue(1).recordHidden)
            assertTrue(upgraded.getValue(2).recordHidden)
            assertEquals(GameStatus.WON, upgraded.getValue(2).status)
            assertEquals("0,0,1;", upgraded.getValue(3).notes)
            assertEquals(25L, upgraded.getValue(3).timer.seconds)
            assertNull(upgraded.getValue(3).finishedAt)
            assertTrue(upgraded.getValue(3).streakInterrupted)
            assertFalse(upgraded.getValue(3).recordHidden)
            assertEquals(3L, games.getLastPlayable(5).first().single().uid)
            assertEquals(solution, upgraded.getValue(4).currentBoard)
            assertEquals(listOf(4L, 1L), games.getRecords(null, null, 5).first().map { it.boardUid })
            val sql = db.openHelper.readableDatabase
            sql.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'record'").use {
                assertFalse(it.moveToFirst())
            }
            sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        } finally {
            db.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun olderBackupsKeepPublishedTimesAndNeverResurrectDeletedRecords() {
        for (version in 1..2) {
            val boards = (1..3).joinToString { id ->
                """{"uid":$id,"initialBoard":"$partial","solvedBoard":"$solution","difficulty":"Easy","type":"Default6x6"}"""
            }
            val games = (1..2).joinToString { id ->
                val fields = if (version == 1) {
                    """"completed":true,"giveUp":false,"canContinue":false"""
                } else {
                    """"status":"WON","startOrder":$id,"streakInterrupted":false,"mistakes":0"""
                }
                """{"uid":$id,"currentBoard":"$solution","notes":"","timer":12,"lastPlayed":40,
                   "startedAt":20,"finishedAt":null,$fields}"""
            }
            val backup = decodeBackup(
                """{"appVersionName":"2.0.2","appVersionCode":22,"createdAt":100,"backupSchemeVersion":$version,
                    "boards":[$boards],"savedGames":[$games],"records":[
                    {"board_uid":1,"type":"Default6x6","difficulty":"Easy","date":40,"time":65},
                    {"board_uid":3,"type":"Default6x6","difficulty":"Easy","date":14,"time":20}]}"""
            )
            assertEquals(3, backup.backupSchemeVersion)
            val upgraded = backup.savedGames.associateBy { it.uid }
            assertEquals(65L, upgraded.getValue(1).timer)
            assertEquals(40L, upgraded.getValue(1).finishedAt)
            assertFalse(upgraded.getValue(1).recordHidden)
            assertTrue(upgraded.getValue(2).recordHidden)
            assertEquals(GameStatus.WON, upgraded.getValue(3).status)
            assertEquals(solution, upgraded.getValue(3).currentBoard)
        }
    }

    @Test
    fun statusCodesAreStable() {
        val converter = GameStatusConverter()
        val statuses = listOf(
            GameStatus.IN_PROGRESS, GameStatus.WON, GameStatus.GIVEN_UP, GameStatus.MISTAKES_LIMIT_REACHED, GameStatus.LOST
        )
        statuses.forEachIndexed { code, status ->
            assertEquals(status, converter.toStatus(code))
            assertEquals(code, converter.fromStatus(status))
        }
    }
}
