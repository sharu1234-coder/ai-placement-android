package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The cohorts a student can look at. The longest stays inside the server's 5-year limit, so
 * it is named for what it is rather than "all time". */
enum class InsightsPeriod(val label: String, val days: Long) {
    LAST_30_DAYS("30 days", 30),
    LAST_90_DAYS("90 days", 90),
    LAST_12_MONTHS("12 months", 365),
    LAST_5_YEARS("5 years", 5L * 365),
    ;

    /** An explicit [start, end) ending now, sent to the server as both bounds. */
    fun range(now: Instant): Pair<Instant, Instant> = now.minus(Duration.ofDays(days)) to now

    companion object {
        val DEFAULT = LAST_90_DAYS
    }
}

sealed interface InsightsUiState {
    val period: InsightsPeriod

    data class Loading(override val period: InsightsPeriod) : InsightsUiState
    data class Error(override val period: InsightsPeriod, val message: String, val isOffline: Boolean) : InsightsUiState
    data class Ready(
        override val period: InsightsPeriod,
        val analytics: ApplicationAnalyticsDto,
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : InsightsUiState
}

/** Pipeline analytics for a chosen period. Every figure is the server's; nothing is computed or
 * rounded into a different claim here. */
class InsightsViewModel(
    private val repository: JobApplicationsRepository,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _uiState = MutableStateFlow<InsightsUiState>(InsightsUiState.Loading(InsightsPeriod.DEFAULT))
    val uiState: StateFlow<InsightsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun load() = loadPeriod(_uiState.value.period)

    fun selectPeriod(period: InsightsPeriod) {
        if (period == _uiState.value.period && _uiState.value !is InsightsUiState.Error) return
        loadPeriod(period)
    }

    fun noticeShown() {
        _uiState.update { state -> (state as? InsightsUiState.Ready)?.copy(notice = null) ?: state }
    }

    private fun loadPeriod(period: InsightsPeriod) {
        // Only the latest choice may land: a slow answer for the previous period is dropped.
        loadJob?.cancel()
        val shown = (_uiState.value as? InsightsUiState.Ready)?.takeIf { it.period == period }
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: InsightsUiState.Loading(period)
        loadJob = viewModelScope.launch {
            try {
                val (start, end) = period.range(now())
                _uiState.value = InsightsUiState.Ready(period, repository.analytics(start, end))
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load your insights")
                _uiState.value = shown?.copy(refreshing = false, notice = message)
                    ?: InsightsUiState.Error(period, message, e.isOffline())
            }
        }
    }

    companion object {
        /** A whole-number percentage for a bar, or null when there was nothing to measure. */
        fun percent(rate: Double?): Int? = rate?.let { (it * 100).roundToInt().coerceIn(0, 100) }
    }
}
