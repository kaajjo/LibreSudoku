package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.FolderRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ImportPuzzlesUseCaseTest {
    private val folders = mockk<FolderRepository>()
    private val boards = mockk<BoardRepository>(relaxed = true)
    private val importPuzzles = ImportPuzzlesUseCase(folders, boards)
    private val puzzles = listOf("0".repeat(81), "1" + "0".repeat(80))

    @Test
    fun createsFolderNamedAfterPuzzleCountAndUsesGeneratedId() = runTest {
        coEvery { folders.insert(match<Folder> { it.name == "2" }) } returns 42L

        importPuzzles(puzzles, GameDifficulty.Easy, folderUid = null, folderName = null)

        val expected = puzzles.map {
            SudokuBoard(0, it, "", GameDifficulty.Easy, GameType.Default9x9, folderId = 42)
        }
        coVerify(exactly = 1) { boards.insert(expected) }
    }

    @Test
    fun importsIntoExistingFolderWithoutCreatingAnother() = runTest {
        importPuzzles(puzzles, GameDifficulty.Easy, folderUid = 7, folderName = null)

        coVerify(exactly = 0) { folders.insert(any<Folder>()) }
        coVerify {
            boards.insert(match<List<SudokuBoard>> { list ->
                list.size == puzzles.size && list.all { it.folderId == 7L }
            })
        }
    }
}
