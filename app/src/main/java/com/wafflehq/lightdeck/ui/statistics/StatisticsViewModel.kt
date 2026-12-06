package com.wafflehq.lightdeck.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.history.LightHistoryRepository
import com.wafflehq.lightdeck.domain.history.Statistics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class StatisticsRange(val millis: Long) {
    DAY(DAY_MILLIS),
    WEEK(7 * DAY_MILLIS),
    MONTH(30 * DAY_MILLIS),
}

data class StatisticsUiState(val range: StatisticsRange, val statistics: Statistics?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val history: LightHistoryRepository,
) : ViewModel() {

    private val range = MutableStateFlow(StatisticsRange.DAY)

    val uiState: StateFlow<StatisticsUiState> = range.flatMapLatest { selected ->
        val now = System.currentTimeMillis()
        history.observe(now - selected.millis, now).map { StatisticsUiState(selected, it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), StatisticsUiState(StatisticsRange.DAY, null))

    fun selectRange(selected: StatisticsRange) {
        range.value = selected
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}

private const val DAY_MILLIS = 24L * 60 * 60 * 1000
