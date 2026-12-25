package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.backup.decodeBackup
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.DatabaseRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

class CreateBackupUseCaseTest {
    private val database = mockk<DatabaseRepository>()
    private val createBackup = CreateBackupUseCase(database, mockk(), mockk())
    private val now = ZonedDateTime.now().withNano(0)
    private val empty = BackupData("test", 22, createdAt = now, boards = emptyList(), savedGames = emptyList())

    @Test
    fun serializesSnapshotWithoutReadingExcludedSettings() = runTest {
        val board = SudokuBoard(2, "0".repeat(81), "", GameDifficulty.Easy, GameType.Default9x9)
        coEvery { database.snapshot() } returns empty.copy(boards = listOf(board))

        val json = requireNotNull(createBackup(includeSettings = false))
        val backup = decodeBackup(json)
        assertEquals(listOf(board), backup.boards)
        assertNull(backup.settings)
    }

    @Test
    fun skipsEmptyAutomaticBackup() = runTest {
        coEvery { database.snapshot() } returns empty
        assertNull(createBackup(includeSettings = true, skipIfEmpty = true))
    }
}
