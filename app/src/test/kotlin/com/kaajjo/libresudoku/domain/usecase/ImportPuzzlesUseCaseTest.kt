package com.kaajjo.libresudoku.domain.usecase

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Folder
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ImportPuzzlesUseCaseTest {
    private val boards = mockk<BoardRepository>(relaxed = true)
    private val importPuzzles = ImportPuzzlesUseCase(boards)
    private val puzzles = listOf("0".repeat(81), "1" + "0".repeat(80))

    @Test
    fun importsAllPuzzlesWithTheNewFolderInOneOperation() = runTest {
        importPuzzles(puzzles, GameDifficulty.Easy, folderUid = null, folderName = null)

        val expected = puzzles.map {
            SudokuBoard(0, it, "", GameDifficulty.Easy, GameType.Default9x9)
        }
        coVerify(exactly = 1) { boards.insertInNewFolder(expected, match<Folder> { it.name == "2" }) }
    }

    @Test
    fun importsIntoExistingFolderWithoutCreatingAnother() = runTest {
        importPuzzles(puzzles, GameDifficulty.Easy, folderUid = 7, folderName = null)

        coVerify(exactly = 0) { boards.insertInNewFolder(any(), any()) }
        coVerify {
            boards.insert(match<List<SudokuBoard>> { list ->
                list.size == puzzles.size && list.all { it.folderId == 7L }
            })
        }
    }
}
