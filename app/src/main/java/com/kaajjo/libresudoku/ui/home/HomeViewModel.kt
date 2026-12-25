package com.kaajjo.libresudoku.ui.home

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.ui.components.generation.GenerationSession
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.repository.BoardRepository
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.observeWinStreak
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject


@HiltViewModel
class HomeViewModel
@Inject constructor(
    private val appSettingsManager: AppSettingsManager,
    private val boardRepository: BoardRepository,
    savedGameRepository: SavedGameRepository
) : ViewModel() {

    internal val winStreak = savedGameRepository.observeWinStreak()

    val lastGames = savedGameRepository.getLastPlayable(limit = 5)

    var insertedBoardUid = -1L

    private val difficulties = listOf(
        GameDifficulty.Easy,
        GameDifficulty.Moderate,
        GameDifficulty.Hard,
        GameDifficulty.Challenge,
    )

    private val types = listOf(
        GameType.Default9x9,
        GameType.Default6x6,
        GameType.Default12x12,
        GameType.Killer9x9,
        GameType.Killer12x12,
        GameType.Killer6x6
    )

    var selectedDifficulty by mutableStateOf(difficulties.first())
        private set
    var selectedType by mutableStateOf(types.first())
        private set

    private val restoreSelection = viewModelScope.launch {
        if (appSettingsManager.saveSelectedGameDifficultyType.first()) {
            val (difficulty, type) = appSettingsManager.lastSelectedGameDifficultyType.first()
            selectedDifficulty = difficulty
            selectedType = type
        }
    }

    val generation = GenerationSession(viewModelScope, onError = { exception ->
        Log.e(TAG, "Unable to generate or save a Sudoku puzzle", exception)
    })

    fun startGame() {
        restoreSelection.cancel()
        val type = selectedType
        val difficulty = selectedDifficulty
        generation.start(type, difficulty) { result ->
            check(result.solutionCount == 1) { "Generated puzzle is not unique" }
            val board = withContext(Dispatchers.Default) {
                val parser = SudokuParser()
                SudokuBoard(
                    uid = 0,
                    initialBoard = parser.boardToString(result.puzzle),
                    solvedBoard = parser.boardToString(result.solution),
                    difficulty = result.difficulty,
                    type = type,
                    killerCages = result.killerCages?.let(parser::killerSudokuCagesToString),
                    ratingMetadata = result.ratingMetadata
                )
            }
            if (appSettingsManager.saveSelectedGameDifficultyType.first()) {
                appSettingsManager.setLastSelectedGameDifficultyType(difficulty = result.difficulty, type = type)
            }
            insertedBoardUid = withContext(Dispatchers.IO) { boardRepository.insert(board) }
            selectedDifficulty = result.difficulty
        }
    }

    fun changeDifficulty(diff: Int) {
        restoreSelection.cancel()
        selectedDifficulty = difficulties.cycle(selectedDifficulty, diff)
    }

    fun changeType(diff: Int) {
        restoreSelection.cancel()
        selectedType = types.cycle(selectedType, diff)
    }

    private fun <T> List<T>.cycle(current: T, step: Int): T {
        val index = indexOf(current)
        if (index == -1) return if (step < 0) last() else first()
        return this[(index + step).mod(size)]
    }

    private companion object {
        const val TAG = "HomeViewModel"
    }
}
