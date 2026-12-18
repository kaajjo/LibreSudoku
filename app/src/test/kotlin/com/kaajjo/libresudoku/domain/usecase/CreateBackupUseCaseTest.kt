package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.Record
import com.kaajjo.libresudoku.data.database.model.SavedGame
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import com.kaajjo.libresudoku.domain.repository.RecordRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.ZonedDateTime

class CreateBackupUseCaseTest {
    private val boards = mockk<BoardRepository>()
    private val folders = mockk<FolderRepository>()
    private val records = mockk<RecordRepository>()
    private val games = mockk<SavedGameRepository>()
    private val createBackup = CreateBackupUseCase(boards, folders, records, games, mockk(), mockk())

    @Test
    fun serializesAllCollectionsWithoutReadingExcludedSettings() = runTest {
        val now = ZonedDateTime.now().withNano(0)
        val folder = Folder(1, "Games", now)
        val board = SudokuBoard(2, "0".repeat(81), "", GameDifficulty.Easy, GameType.Default9x9, folder.uid)
        val game = SavedGame(board.uid, board.initialBoard, "", Duration.ofSeconds(30))
        val record = Record(board.uid, board.type, board.difficulty, now, game.timer)
        every { boards.getAll() } returns flowOf(listOf(board))
        every { folders.getAll() } returns flowOf(listOf(folder))
        every { games.getAll() } returns flowOf(listOf(game))
        every { records.getAll() } returns flowOf(listOf(record))

        val json = requireNotNull(createBackup(includeSettings = false))
        val backup = Json.decodeFromString<BackupData>(json)

        assertEquals(listOf(board), backup.boards)
        assertEquals(listOf(folder), backup.folders)
        assertEquals(listOf(game), backup.savedGames)
        assertEquals(listOf(record), backup.records)
        assertNull(backup.settings)
    }

    @Test
    fun skipsEmptyAutomaticBackupBeforeLoadingOtherData() = runTest {
        every { boards.getAll() } returns flowOf(emptyList())

        assertNull(createBackup(includeSettings = true, skipIfEmpty = true))
    }
}
