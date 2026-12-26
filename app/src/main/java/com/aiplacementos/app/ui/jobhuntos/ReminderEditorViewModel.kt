package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.data.remote.ReminderCreateDto
import com.aiplacementos.app.data.remote.ReminderUpdateDto
import com.aiplacementos.app.domain.model.ReminderKind
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReminderForm(
    val kind: String = ReminderKind.FOLLOW_UP,
    val title: String = "",
    val notes: String = "",
    val dueAt: Instant? = null,
)

enum class ReminderField { TITLE, NOTES, DUE_AT }

/** The server's limits (docs/JOB_HUNT_OS_API.md, "Reminders"), checked before sending. */
object ReminderFormRules {
    const val MAX_TITLE = 300
    const val MAX_NOTES = 2000

    /** The server accepts up to 5 minutes back for clock skew; the form asks for a time that
     * has not passed, allowing the minute the picker cannot resolve. */
    private val PAST_ALLOWANCE: Duration = Duration.ofMinutes(1)
    private val MAX_AHEAD: Duration = Duration.ofDays(3L * 365)

    fun validate(form: ReminderForm, now: Instant): Map<ReminderField, String> = buildMap {
        val title = form.title.trim()
        if (title.isEmpty()) put(ReminderField.TITLE, "Give the reminder a title.")
        else if (title.length > MAX_TITLE) put(ReminderField.TITLE, "Keep it under $MAX_TITLE characters.")
        if (form.notes.trim().length > MAX_NOTES) put(ReminderField.NOTES, "Keep notes under $MAX_NOTES characters.")
        val due = form.dueAt
        when {
            due == null -> put(ReminderField.DUE_AT, "Pick when to be reminded.")
            due.isBefore(now.minus(PAST_ALLOWANCE)) -> put(ReminderField.DUE_AT, "That time has passed. Pick a time ahead.")
            due.isAfter(now.plus(MAX_AHEAD)) -> put(ReminderField.DUE_AT, "Pick a time within the next 3 years.")
        }
    }

    /** One-tap due times, in the student's zone: tomorrow morning, three days out, next week. */
    fun presets(now: Instant, zone: ZoneId): List<Pair<String, Instant>> {
        val today = now.atZone(zone).toLocalDate()
        val nine = LocalTime.of(9, 0)
        return listOf(
            "Tomorrow, 9 AM" to JobHuntTime.fromLocal(today.plusDays(1), nine, zone),
            "In 3 days" to JobHuntTime.fromLocal(today.plusDays(3), nine, zone),
            "Next week" to JobHuntTime.fromLocal(today.plusDays(7), nine, zone),
        )
    }

    /** Only what changed. A new due time reschedules (and ends a snooze), so it is sent only
     * when the student actually moved it. */
    fun update(original: ApplicationReminderDto, form: ReminderForm): ReminderUpdateDto {
        val title = form.title.trim()
        val notes = form.notes.trim()
        val originalDue = JobHuntTime.parse(original.dueAt)
        return ReminderUpdateDto(
            kind = form.kind.takeIf { it != original.kind },
            title = title.takeIf { it != original.title },
            notes = notes.takeIf { it.isNotEmpty() && it != original.notes },
            dueAt = form.dueAt?.takeIf { it != originalDue }?.let(JobHuntTime::format),
            clearNotes = notes.isEmpty() && !original.notes.isNullOrEmpty(),
        )
    }
}

sealed interface ReminderEditorUiState {
    data object Loading : ReminderEditorUiState
    data class LoadError(val message: String, val isOffline: Boolean) : ReminderEditorUiState
    data class Editing(
        val form: ReminderForm,
        val isEdit: Boolean,
        /** "Backend Engineer at Acme" -- whose reminder this is. */
        val applicationLabel: String,
        val saving: Boolean = false,
        val error: String? = null,
        val fieldErrors: Map<ReminderField, String> = emptyMap(),
    ) : ReminderEditorUiState
    data object Saved : ReminderEditorUiState
}

/**
 * Sets or changes one reminder. The due time is picked as a wall-clock time in the student's
 * zone and sent as a UTC instant; the alarm is armed from the server's reply, never from what
 * was typed.
 */
class ReminderEditorViewModel(
    private val repository: JobApplicationsRepository,
    private val alarms: JobHuntAlarmUpdates,
    private val applicationId: Int,
    private val reminderId: Int?,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _uiState = MutableStateFlow<ReminderEditorUiState>(ReminderEditorUiState.Loading)
    val uiState: StateFlow<ReminderEditorUiState> = _uiState.asStateFlow()

    private val keys = OperationKeyHolder()
    private var original: ApplicationReminderDto? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = ReminderEditorUiState.Loading
        viewModelScope.launch {
            try {
                if (reminderId != null) {
                    val reminder = repository.getReminder(reminderId)
                    original = reminder
                    _uiState.value = ReminderEditorUiState.Editing(
                        form = ReminderForm(
                            kind = reminder.kind,
                            title = reminder.title,
                            notes = reminder.notes.orEmpty(),
                            dueAt = JobHuntTime.parse(reminder.dueAt),
                        ),
                        isEdit = true,
                        applicationLabel = "${reminder.application.roleTitle} at ${reminder.application.companyName}",
                    )
                } else {
                    val application = repository.getApplication(applicationId)
                    _uiState.value = ReminderEditorUiState.Editing(
                        form = ReminderForm(title = "Follow up with ${application.companyName}".take(ReminderFormRules.MAX_TITLE)),
                        isEdit = false,
                        applicationLabel = "${application.roleTitle} at ${application.companyName}",
                    )
                }
            } catch (e: Exception) {
                _uiState.value = ReminderEditorUiState.LoadError(e.jobHuntOsMessage("open this reminder"), e.isOffline())
            }
        }
    }

    fun edit(transform: (ReminderForm) -> ReminderForm) {
        val editing = _uiState.value as? ReminderEditorUiState.Editing ?: return
        if (editing.saving) return
        _uiState.value = editing.copy(form = transform(editing.form), error = null, fieldErrors = emptyMap())
    }

    fun save() {
        val editing = _uiState.value as? ReminderEditorUiState.Editing ?: return
        if (editing.saving) return
        val fieldErrors = ReminderFormRules.validate(editing.form, now())
        if (fieldErrors.isNotEmpty()) {
            _uiState.value = editing.copy(fieldErrors = fieldErrors)
            return
        }
        val before = original
        if (editing.isEdit && before == null) return
        val form = editing.form
        val dueAt = form.dueAt ?: return
        _uiState.value = editing.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val saved = if (before != null) {
                    repository.updateReminder(before.id, ReminderFormRules.update(before, form))
                } else {
                    val request = ReminderCreateDto(
                        kind = form.kind,
                        title = form.title.trim(),
                        notes = form.notes.trim().ifEmpty { null },
                        dueAt = JobHuntTime.format(dueAt),
                    )
                    // Same form, same key: a retry after a lost response replays the original
                    // instead of creating a second reminder. An edited form is a new operation.
                    val identity = request.toString()
                    repository.createReminder(applicationId, request, keys.keyFor(identity)).also {
                        keys.consume(identity)
                    }
                }
                alarms.onReminderSaved(saved)
                _uiState.value = ReminderEditorUiState.Saved
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(if (editing.isEdit) "save this reminder" else "set this reminder")
                _uiState.value = editing.copy(saving = false, error = message)
            }
        }
    }
}
