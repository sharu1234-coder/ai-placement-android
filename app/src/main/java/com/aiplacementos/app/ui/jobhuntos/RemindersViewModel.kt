package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import com.aiplacementos.app.ui.common.ErrorKind
import com.aiplacementos.app.ui.common.classify
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReminderGroup(val title: String, val reminders: List<ApplicationReminderDto>)

sealed interface RemindersUiState {
    data object Loading : RemindersUiState
    data class Error(val message: String, val isOffline: Boolean) : RemindersUiState
    data class Ready(
        /** Active reminders, soonest first -- the server's order. */
        val reminders: List<ApplicationReminderDto>,
        val busy: Set<Int> = emptySet(),
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : RemindersUiState
}

/** Every active reminder across all applications -- the student's to-do list for the hunt. */
class RemindersViewModel(
    private val repository: JobApplicationsRepository,
    private val alarms: JobHuntAlarmUpdates,
) : ViewModel() {
    private val _uiState = MutableStateFlow<RemindersUiState>(RemindersUiState.Loading)
    val uiState: StateFlow<RemindersUiState> = _uiState.asStateFlow()

    private val keys = OperationKeyHolder()

    fun load() = reload(notice = null)

    /** [notice] is carried through the reload: it explains why the list just changed, and
     * would otherwise be cleared before the student could see it. */
    private fun reload(notice: String?) {
        val shown = _uiState.value as? RemindersUiState.Ready
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: RemindersUiState.Loading
        viewModelScope.launch {
            try {
                _uiState.value = RemindersUiState.Ready(repository.activeReminders().reminders, notice = notice)
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load your reminders")
                _uiState.value = shown?.copy(refreshing = false, notice = notice ?: message)
                    ?: RemindersUiState.Error(message, e.isOffline())
            }
        }
    }

    fun complete(reminderId: Int) = act(reminderId, "mark this reminder done") { repository.completeReminder(reminderId) }

    fun cancel(reminderId: Int) = act(reminderId, "cancel this reminder") { repository.cancelReminder(reminderId) }

    fun snooze(reminderId: Int, choice: SnoozeChoice) {
        val identity = "snooze:$reminderId:$choice"
        val request = when (choice) {
            is SnoozeChoice.Minutes -> ReminderSnoozeDto(snoozeMinutes = choice.minutes)
            is SnoozeChoice.Until -> ReminderSnoozeDto(snoozedUntil = JobHuntTime.format(choice.instant))
        }
        act(reminderId, "snooze this reminder", onSuccess = { keys.consume(identity) }) {
            repository.snoozeReminder(reminderId, request, keys.keyFor(identity))
        }
    }

    fun noticeShown() {
        updateReady { it.copy(notice = null) }
    }

    private fun act(
        reminderId: Int,
        action: String,
        onSuccess: () -> Unit = {},
        call: suspend () -> ApplicationReminderDto,
    ) {
        val ready = _uiState.value as? RemindersUiState.Ready ?: return
        if (reminderId in ready.busy) return
        _uiState.value = ready.copy(busy = ready.busy + reminderId, notice = null)
        viewModelScope.launch {
            try {
                val updated = call()
                onSuccess()
                alarms.onReminderSaved(updated)
                updateReady { state -> state.copy(reminders = applyChange(state.reminders, updated)) }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(action)
                // Finished or deleted elsewhere: show the list as it is now, and say why.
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
                updateReady { it.copy(busy = it.busy - reminderId) }
            }
        }
    }

    private fun updateReady(transform: (RemindersUiState.Ready) -> RemindersUiState.Ready) {
        _uiState.update { state -> (state as? RemindersUiState.Ready)?.let(transform) ?: state }
    }

    companion object {
        /** A finished reminder leaves the active list; a snoozed one moves to its new place. */
        fun applyChange(reminders: List<ApplicationReminderDto>, updated: ApplicationReminderDto): List<ApplicationReminderDto> {
            val others = reminders.filterNot { it.id == updated.id }
            if (!updated.isActive) return others
            return (others + updated).sortedWith(
                compareBy<ApplicationReminderDto> { JobHuntTime.parse(it.effectiveDueAt) ?: Instant.MAX }.thenBy { it.id },
            )
        }

        /**
         * Overdue (the server's judgement), then today, this week and later in the student's
         * zone. Empty groups are left out.
         */
        fun group(reminders: List<ApplicationReminderDto>, now: Instant, zone: ZoneId): List<ReminderGroup> {
            val today = now.atZone(zone).toLocalDate()
            val overdue = mutableListOf<ApplicationReminderDto>()
            val dueToday = mutableListOf<ApplicationReminderDto>()
            val thisWeek = mutableListOf<ApplicationReminderDto>()
            val later = mutableListOf<ApplicationReminderDto>()
            reminders.forEach { reminder ->
                val due = JobHuntTime.parse(reminder.effectiveDueAt)?.atZone(zone)?.toLocalDate()
                when {
                    reminder.isOverdue -> overdue += reminder
                    due == null || due.isAfter(today.plusDays(7)) -> later += reminder
                    !due.isAfter(today) -> dueToday += reminder
                    else -> thisWeek += reminder
                }
            }
            return listOf(
                ReminderGroup("Overdue", overdue),
                ReminderGroup("Today", dueToday),
                ReminderGroup("Next 7 days", thisWeek),
                ReminderGroup("Later", later),
            ).filter { it.reminders.isNotEmpty() }
        }
    }
}
