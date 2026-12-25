package com.kaajjo.libresudoku.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.data.database.model.Record
import com.kaajjo.libresudoku.data.database.model.RecordTimes
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.TipCardsDataStore
import com.kaajjo.libresudoku.domain.repository.SavedGameRepository
import com.kaajjo.libresudoku.domain.usecase.gameStatistics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class Leaderboard(
    val difficulty: GameDifficulty?,
    val type: GameType?,
    val records: List<Record>,
    val times: RecordTimes?
)

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val tipCardsDataStore: TipCardsDataStore,
    private val savedGameRepository: SavedGameRepository,
    appSettingsManager: AppSettingsManager
) : ViewModel() {
    private val mode = MutableStateFlow<Pair<GameDifficulty?, GameType?>>(null to null)

    val recordTipCard = tipCardsDataStore.recordCard
    val streakTipCard = tipCardsDataStore.streakCard
    val dateFormat = appSettingsManager.dateFormat

    internal val statistics = savedGameRepository.getResults().map(::gameStatistics).flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val leaderboard = mode.flatMapLatest { (difficulty, type) ->
        combine(
            savedGameRepository.getRecords(difficulty, type, RECORD_LIMIT),
            savedGameRepository.getRecordTimes(difficulty, type)
        ) { records, times -> Leaderboard(difficulty, type, records, times) }
    }

    fun deleteRecord(boardUid: Long) {
        viewModelScope.launch { savedGameRepository.hideRecord(boardUid) }
    }

    fun setDifficulty(difficulty: GameDifficulty) {
        mode.value = if (difficulty == GameDifficulty.Unspecified) null to null
        else difficulty to (mode.value.second ?: GameType.Default9x9)
    }

    fun setType(type: GameType) {
        mode.value = if (type == GameType.Unspecified) null to null
        else (mode.value.first ?: GameDifficulty.Easy) to type
    }

    fun setRecordTipCard(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            tipCardsDataStore.setRecordCard(enabled)
        }
    }

    fun setStreakTipCard(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            tipCardsDataStore.setStreakCard(enabled)
        }
    }

    internal companion object {
        const val RECORD_LIMIT = 5
    }
}
