package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.InterviewUpdateDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import com.aiplacementos.app.ui.common.ErrorKind
import com.aiplacementos.app.ui.common.classify
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface InterviewDetailUiState {
    data object Loading : InterviewDetailUiState
    data class Error(val message: String, val isOffline: Boolean, val notFound: Boolean) : InterviewDetailUiState
    data class Ready(
        val interview: ApplicationInterviewDto,
        val busy: Boolean = false,
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : InterviewDetailUiState
    data object Deleted : InterviewDetailUiState
}

/** One interview round: its details, and cancelling it, recording how it went, or deleting it. */
class InterviewDetailViewModel(
    private val repository: JobApplicationsRepository,
    private val alarms: JobHuntAlarmUpdates,
    private val interviewId: Int,
) : ViewModel() {
    private val _uiState = MutableStateFlow<InterviewDetailUiState>(InterviewDetailUiState.Loading)
    val uiState: StateFlow<InterviewDetailUiState> = _uiState.asStateFlow()

    /** Called on every resume: coming back from the editor must show the saved round. */
    fun load() = reload(notice = null)

    /** [notice] is carried through the reload: it explains why the round just changed. */
    private fun reload(notice: String?) {
        val current = _uiState.value
        if (current is InterviewDetailUiState.Deleted) return
        val shown = current as? InterviewDetailUiState.Ready
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: InterviewDetailUiState.Loading
        viewModelScope.launch {
            try {
                _uiState.value = InterviewDetailUiState.Ready(repository.getInterview(interviewId), notice = notice)
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load this interview")
                val notFound = e.classify() == ErrorKind.NOT_FOUND
                if (notFound) alarms.onInterviewDeleted(interviewId)
                _uiState.value = if (shown != null && !notFound) {
                    shown.copy(refreshing = false, notice = notice ?: message)
                } else {
                    InterviewDetailUiState.Error(
                        message = if (notFound) "This interview no longer exists." else message,
                        isOffline = e.isOffline(),
                        notFound = notFound,
                    )
                }
            }
        }
    }

    fun cancelRound() = act("cancel this interview") { repository.cancelInterview(interviewId) }

    /** After the round: passed, didn't pass, or no-show. */
    fun recordOutcome(outcome: String) {
        if (outcome !in InterviewOutcome.RECORDABLE) return
        act("record how it went") { repository.updateInterview(interviewId, InterviewUpdateDto(outcome = outcome)) }
    }

    fun delete() {
        val ready = _uiState.value as? InterviewDetailUiState.Ready ?: return
        if (ready.busy) return
        _uiState.value = ready.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                repository.deleteInterview(interviewId)
                alarms.onInterviewDeleted(interviewId)
                _uiState.value = InterviewDetailUiState.Deleted
            } catch (e: Exception) {
                updateReady { it.copy(busy = false, notice = e.jobHuntOsMessage("delete this interview")) }
            }
        }
    }

    fun noticeShown() {
        updateReady { it.copy(notice = null) }
    }

    private fun act(action: String, call: suspend () -> ApplicationInterviewDto) {
        val ready = _uiState.value as? InterviewDetailUiState.Ready ?: return
        if (ready.busy) return
        _uiState.value = ready.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                val updated = call()
                alarms.onInterviewSaved(updated)
                updateReady { it.copy(interview = updated, busy = false) }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(action)
                updateReady { it.copy(busy = false) }
                when (e.classify()) {
                    ErrorKind.NOT_FOUND, ErrorKind.CONFLICT -> reload(notice = message)
                    else -> updateReady { it.copy(notice = message) }
                }
            }
        }
    }

    private fun updateReady(transform: (InterviewDetailUiState.Ready) -> InterviewDetailUiState.Ready) {
        _uiState.update { state -> (state as? InterviewDetailUiState.Ready)?.let(transform) ?: state }
    }

    companion object {
        /** A round that has started and is still marked scheduled is waiting for its outcome. */
        fun awaitsOutcome(interview: ApplicationInterviewDto, now: Instant): Boolean {
            if (interview.outcome != InterviewOutcome.PENDING) return false
            val start = JobHuntTime.parse(interview.scheduledAt) ?: return false
            return !start.isAfter(now)
        }

        /** Only a round still pending can be cancelled; a recorded outcome means it happened. */
        fun canCancel(interview: ApplicationInterviewDto): Boolean = interview.outcome == InterviewOutcome.PENDING
    }
}
