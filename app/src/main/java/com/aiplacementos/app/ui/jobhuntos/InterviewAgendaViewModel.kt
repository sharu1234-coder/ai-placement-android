package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AgendaDay(val date: LocalDate, val interviews: List<ApplicationInterviewDto>)

sealed interface InterviewAgendaUiState {
    data object Loading : InterviewAgendaUiState
    data class Error(val message: String, val isOffline: Boolean) : InterviewAgendaUiState
    data class Ready(
        /** Upcoming rounds across every application, soonest first -- the server's order. */
        val interviews: List<ApplicationInterviewDto>,
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : InterviewAgendaUiState
}

/** Every upcoming interview round, as a day-by-day agenda in the student's time zone. */
class InterviewAgendaViewModel(private val repository: JobApplicationsRepository) : ViewModel() {
    private val _uiState = MutableStateFlow<InterviewAgendaUiState>(InterviewAgendaUiState.Loading)
    val uiState: StateFlow<InterviewAgendaUiState> = _uiState.asStateFlow()

    fun load() {
        val shown = _uiState.value as? InterviewAgendaUiState.Ready
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: InterviewAgendaUiState.Loading
        viewModelScope.launch {
            try {
                _uiState.value = InterviewAgendaUiState.Ready(repository.upcomingInterviews().interviews)
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load your interviews")
                _uiState.value = shown?.copy(refreshing = false, notice = message)
                    ?: InterviewAgendaUiState.Error(message, e.isOffline())
            }
        }
    }

    fun noticeShown() {
        _uiState.update { state -> (state as? InterviewAgendaUiState.Ready)?.copy(notice = null) ?: state }
    }

    companion object {
        /** Rounds grouped by the local calendar day they start on, days in order. A round the
         * server listed without a time cannot be upcoming, but is skipped defensively. */
        fun byDay(interviews: List<ApplicationInterviewDto>, zone: ZoneId): List<AgendaDay> =
            interviews
                .mapNotNull { interview -> JobHuntTime.parse(interview.scheduledAt)?.let { it to interview } }
                .sortedWith(compareBy({ it.first }, { it.second.id }))
                .groupBy({ (start, _) -> start.atZone(zone).toLocalDate() }, { it.second })
                .map { (date, rounds) -> AgendaDay(date, rounds) }
                .sortedBy { it.date }
    }
}
