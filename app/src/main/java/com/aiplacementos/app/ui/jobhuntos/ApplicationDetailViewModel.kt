package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.data.remote.JobApplicationStatusEventDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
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

data class ApplicationDetail(
    val application: JobApplicationDto,
    val reminders: List<ApplicationReminderDto>,
    val interviews: List<ApplicationInterviewDto>,
    /** Append-only, oldest first, as the server returns it. */
    val history: List<JobApplicationStatusEventDto>,
) {
    val activeReminders: List<ApplicationReminderDto> get() = reminders.filter { it.isActive }
    val finishedReminders: List<ApplicationReminderDto> get() = reminders.filterNot { it.isActive }
}

sealed interface ApplicationDetailUiState {
    data object Loading : ApplicationDetailUiState
    data class Error(val message: String, val isOffline: Boolean, val notFound: Boolean) : ApplicationDetailUiState
    data class Ready(
        val detail: ApplicationDetail,
        /** A status change or delete is in flight; the whole screen's actions wait. */
        val busy: Boolean = false,
        val busyReminders: Set<Int> = emptySet(),
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : ApplicationDetailUiState
    data object Deleted : ApplicationDetailUiState
}

/**
 * One application with everything hanging off it. Every change goes to the server first and the
 * screen shows the server's answer; the alarm runtime is told about each reminder change with
 * that same answer, so this device's alarms follow without waiting for the next reconcile.
 */
class ApplicationDetailViewModel(
    private val repository: JobApplicationsRepository,
    private val alarms: JobHuntAlarmUpdates,
    private val applicationId: Int,
) : ViewModel() {
    private val _uiState = MutableStateFlow<ApplicationDetailUiState>(ApplicationDetailUiState.Loading)
    val uiState: StateFlow<ApplicationDetailUiState> = _uiState.asStateFlow()

    private val keys = OperationKeyHolder()

    fun load() = reload(notice = null)

    /** [notice] is carried through the reload: it explains why the page just changed, and
     * would otherwise be cleared before the student could see it. */
    private fun reload(notice: String?) {
        val shown = _uiState.value as? ApplicationDetailUiState.Ready
        if (_uiState.value is ApplicationDetailUiState.Deleted) return
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: ApplicationDetailUiState.Loading
        viewModelScope.launch {
            try {
                val detail = coroutineScope {
                    val application = async { repository.getApplication(applicationId) }
                    val reminders = async { repository.applicationReminders(applicationId) }
                    val interviews = async { repository.applicationInterviews(applicationId) }
                    val history = async { repository.statusHistory(applicationId) }
                    ApplicationDetail(application.await(), reminders.await(), interviews.await(), history.await())
                }
                _uiState.value = ApplicationDetailUiState.Ready(detail, notice = notice)
            } catch (e: Exception) {
                val notFound = e.classify() == ErrorKind.NOT_FOUND
                val message = if (notFound) {
                    "This application isn't available. It may have been deleted."
                } else {
                    e.jobHuntOsMessage("load this application")
                }
                _uiState.value = if (shown != null && !notFound) {
                    shown.copy(refreshing = false, notice = notice ?: message)
                } else {
                    ApplicationDetailUiState.Error(message, isOffline = e.isOffline(), notFound = notFound)
                }
            }
        }
    }

    fun changeStatus(toStatus: String, note: String?) {
        val ready = _uiState.value as? ApplicationDetailUiState.Ready ?: return
        if (ready.busy) return
        _uiState.value = ready.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                val updated = repository.changeStatus(applicationId, toStatus, note?.trim()?.ifEmpty { null })
                // History is append-only on the server; re-read it rather than inventing the row.
                val history = runCatching { repository.statusHistory(applicationId) }.getOrNull()
                updateReady { state ->
                    state.copy(
                        detail = state.detail.copy(
                            application = updated,
                            history = history ?: state.detail.history,
                        ),
                    )
                }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("update the status")
                // A 409 means it moved elsewhere: show where it actually is now, and say why.
                if (e.classify() == ErrorKind.CONFLICT) reload(notice = message) else updateReady { it.copy(notice = message) }
            } finally {
                updateReady { it.copy(busy = false) }
            }
        }
    }

    fun completeReminder(reminderId: Int) =
        reminderAction(reminderId, "mark this reminder done") { repository.completeReminder(reminderId) }

    fun cancelReminder(reminderId: Int) =
        reminderAction(reminderId, "cancel this reminder") { repository.cancelReminder(reminderId) }

    fun snoozeReminder(reminderId: Int, choice: SnoozeChoice) {
        val identity = "snooze:$reminderId:$choice"
        val request = when (choice) {
            is SnoozeChoice.Minutes -> ReminderSnoozeDto(snoozeMinutes = choice.minutes)
            is SnoozeChoice.Until -> ReminderSnoozeDto(snoozedUntil = JobHuntTime.format(choice.instant))
        }
        reminderAction(reminderId, "snooze this reminder", onSuccess = { keys.consume(identity) }) {
            repository.snoozeReminder(reminderId, request, keys.keyFor(identity))
        }
    }

    fun deleteReminder(reminderId: Int) {
        val ready = _uiState.value as? ApplicationDetailUiState.Ready ?: return
        if (reminderId in ready.busyReminders) return
        _uiState.value = ready.copy(busyReminders = ready.busyReminders + reminderId, notice = null)
        viewModelScope.launch {
            try {
                repository.deleteReminder(reminderId)
                alarms.onReminderDeleted(reminderId)
                updateReady { state ->
                    state.copy(detail = state.detail.copy(reminders = state.detail.reminders.filterNot { it.id == reminderId }))
                }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("delete this reminder")
                updateReady { it.copy(notice = message) }
            } finally {
                updateReady { it.copy(busyReminders = it.busyReminders - reminderId) }
            }
        }
    }

    fun deleteApplication() {
        val ready = _uiState.value as? ApplicationDetailUiState.Ready ?: return
        if (ready.busy) return
        _uiState.value = ready.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                val result = repository.deleteApplication(applicationId)
                // The server took the reminders and rounds with it; their alarms must go too.
                alarms.onApplicationDeleted(result)
                _uiState.value = ApplicationDetailUiState.Deleted
            } catch (e: Exception) {
                if (e.classify() == ErrorKind.NOT_FOUND) {
                    _uiState.value = ApplicationDetailUiState.Deleted
                    return@launch
                }
                val message = e.jobHuntOsMessage("delete this application")
                updateReady { it.copy(busy = false, notice = message) }
            }
        }
    }

    fun noticeShown() {
        updateReady { it.copy(notice = null) }
    }

    private fun reminderAction(
        reminderId: Int,
        action: String,
        onSuccess: () -> Unit = {},
        call: suspend () -> ApplicationReminderDto,
    ) {
        val ready = _uiState.value as? ApplicationDetailUiState.Ready ?: return
        if (reminderId in ready.busyReminders) return
        _uiState.value = ready.copy(busyReminders = ready.busyReminders + reminderId, notice = null)
        viewModelScope.launch {
            try {
                val updated = call()
                onSuccess()
                alarms.onReminderSaved(updated)
                updateReady { state ->
                    state.copy(
                        detail = state.detail.copy(
                            reminders = state.detail.reminders.map { if (it.id == updated.id) updated else it },
                        ),
                    )
                }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(action)
                // Finished or deleted elsewhere: the list on screen is stale, and so may be
                // this device's alarm for it.
                when (e.classify()) {
                    ErrorKind.NOT_FOUND -> {
                        alarms.onReminderDeleted(reminderId)
                        reload(notice = message)
                    }
                    ErrorKind.CONFLICT -> {
                        alarms.requestReconcile(force = true)
                        reload(notice = message)
                    }
                    else -> updateReady { it.copy(notice = message) }
                }
            } finally {
                updateReady { it.copy(busyReminders = it.busyReminders - reminderId) }
            }
        }
    }

    private fun updateReady(transform: (ApplicationDetailUiState.Ready) -> ApplicationDetailUiState.Ready) {
        _uiState.update { state -> (state as? ApplicationDetailUiState.Ready)?.let(transform) ?: state }
    }
}
