package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.CurrentPipelineDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import com.aiplacementos.app.ui.common.ErrorKind
import com.aiplacementos.app.ui.common.classify
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything the pipeline home shows, fetched together. */
data class PipelineDashboard(
    val actions: List<NextActionDto>,
    val totalActions: Int,
    val dismissedCount: Int,
    val upcomingInterviews: List<ApplicationInterviewDto>,
    val activeReminders: List<ApplicationReminderDto>,
    val pipeline: CurrentPipelineDto,
) {
    val overdueReminders: Int get() = activeReminders.count { it.isOverdue }
    val isEmpty: Boolean get() = pipeline.totalApplications == 0
}

sealed interface PipelineDashboardUiState {
    data object Loading : PipelineDashboardUiState
    data class Error(val message: String, val isOffline: Boolean) : PipelineDashboardUiState
    data class Ready(
        val dashboard: PipelineDashboard,
        val dismissing: Set<String> = emptySet(),
        val refreshing: Boolean = false,
        /** A one-off message about the last action (a refused dismissal, a failed refresh). */
        val notice: String? = null,
    ) : PipelineDashboardUiState
}

/**
 * The Job Hunt OS home: what to do next, what is coming up, and where the pipeline stands.
 *
 * Next Actions are the server's deterministic rules (docs/JOB_HUNT_OS_API.md, "Next Actions");
 * this screen orders nothing and decides nothing, it shows the list in the order it came. A
 * dismissal is sent with the action's fingerprint, and a 409 means the action changed since it
 * was shown -- the list is reloaded rather than guessed at.
 */
class PipelineDashboardViewModel(
    private val repository: JobApplicationsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow<PipelineDashboardUiState>(PipelineDashboardUiState.Loading)
    val uiState: StateFlow<PipelineDashboardUiState> = _uiState.asStateFlow()

    /** Full load, or -- when content is already showing -- a refresh that keeps it on screen
     * and reports a failure as a notice instead of replacing the page with an error. */
    fun load() = reload(notice = null)

    /** [notice] is carried through the reload: it explains why the list just changed. */
    private fun reload(notice: String?) {
        val shown = _uiState.value as? PipelineDashboardUiState.Ready
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: PipelineDashboardUiState.Loading
        viewModelScope.launch {
            try {
                val dashboard = fetch()
                _uiState.value = PipelineDashboardUiState.Ready(dashboard, notice = notice)
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load your pipeline")
                _uiState.value = shown?.copy(refreshing = false, notice = notice ?: message)
                    ?: PipelineDashboardUiState.Error(message, isOffline = e.isOffline())
            }
        }
    }

    fun dismiss(action: NextActionDto) {
        val ready = _uiState.value as? PipelineDashboardUiState.Ready ?: return
        if (action.actionId in ready.dismissing) return
        _uiState.value = ready.copy(dismissing = ready.dismissing + action.actionId, notice = null)
        viewModelScope.launch {
            try {
                repository.dismissNextAction(action)
                updateReady { state ->
                    val d = state.dashboard
                    state.copy(
                        dashboard = d.copy(
                            actions = d.actions.filterNot { it.actionId == action.actionId },
                            dismissedCount = d.dismissedCount + 1,
                        ),
                    )
                }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("dismiss this suggestion")
                // The action changed or no longer exists: show the list as it is now, and say why.
                if (e.classify() == ErrorKind.CONFLICT) reload(notice = message) else updateReady { it.copy(notice = message) }
            } finally {
                updateReady { it.copy(dismissing = it.dismissing - action.actionId) }
            }
        }
    }

    fun noticeShown() {
        updateReady { it.copy(notice = null) }
    }

    private suspend fun fetch(): PipelineDashboard = coroutineScope {
        val actions = async { repository.nextActions(limit = 20) }
        val interviews = async { repository.upcomingInterviews() }
        val reminders = async { repository.activeReminders() }
        val analytics = async { repository.analytics() }
        val next = actions.await()
        PipelineDashboard(
            actions = next.actions,
            totalActions = next.totalAvailable,
            dismissedCount = next.dismissedCount,
            upcomingInterviews = interviews.await().interviews,
            activeReminders = reminders.await().reminders,
            pipeline = analytics.await().currentPipeline,
        )
    }

    private fun updateReady(transform: (PipelineDashboardUiState.Ready) -> PipelineDashboardUiState.Ready) {
        _uiState.update { state -> (state as? PipelineDashboardUiState.Ready)?.let(transform) ?: state }
    }
}
