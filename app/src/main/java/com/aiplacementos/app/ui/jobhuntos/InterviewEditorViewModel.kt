package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.InterviewCreateDto
import com.aiplacementos.app.data.remote.InterviewUpdateDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class InterviewForm(
    val interviewType: String = "technical",
    val mode: String = "video",
    val scheduledAt: Instant? = null,
    /** As typed; blank means "not known yet". */
    val durationMinutes: String = "60",
    val locationOrLink: String = "",
    val interviewerName: String = "",
    val prepNotes: String = "",
    val outcome: String = InterviewOutcome.PENDING,
    val feedback: String = "",
)

enum class InterviewField { SCHEDULED_AT, DURATION, LOCATION, INTERVIEWER, PREP_NOTES, FEEDBACK }

/** The server's limits (docs/JOB_HUNT_OS_API.md, "Interviews"), checked before sending. */
object InterviewFormRules {
    const val MIN_DURATION = 5
    const val MAX_DURATION = 1440
    const val MAX_LOCATION = 1000
    const val MAX_INTERVIEWER = 200
    const val MAX_NOTES = 5000

    // A day inside the server's 5 x 366 / 3 x 366 day window, so the form never accepts a time
    // the server would refuse.
    private val MAX_PAST: Duration = Duration.ofDays(5L * 365)
    private val MAX_AHEAD: Duration = Duration.ofDays(3L * 365)

    /** Schemes the server refuses outright. Caught here only for a faster, clearer message;
     * the server remains the judge of every link (it also refuses private hosts). */
    private val UNSAFE_SCHEME = Regex("^(?:javascript|data|vbscript|file|intent|content|blob|about):", RegexOption.IGNORE_CASE)
    const val UNSAFE_LINK_MESSAGE = "That meeting link could not be saved. Enter a full https:// link, or the address as text."

    fun duration(form: InterviewForm): Int? = form.durationMinutes.trim().toIntOrNull()

    fun validate(form: InterviewForm, now: Instant): Map<InterviewField, String> = buildMap {
        form.scheduledAt?.let { at ->
            if (at.isBefore(now.minus(MAX_PAST)) || at.isAfter(now.plus(MAX_AHEAD))) {
                put(InterviewField.SCHEDULED_AT, "Choose a time within the last 5 years or the next 3 years.")
            }
        }
        val durationText = form.durationMinutes.trim()
        if (durationText.isNotEmpty()) {
            val minutes = durationText.toIntOrNull()
            if (minutes == null || minutes < MIN_DURATION || minutes > MAX_DURATION) {
                put(InterviewField.DURATION, "Enter minutes between $MIN_DURATION and $MAX_DURATION, or leave it blank.")
            }
        }
        val location = form.locationOrLink.trim()
        when {
            location.length > MAX_LOCATION -> put(InterviewField.LOCATION, "Keep it under $MAX_LOCATION characters.")
            UNSAFE_SCHEME.containsMatchIn(location) -> put(InterviewField.LOCATION, UNSAFE_LINK_MESSAGE)
        }
        if (form.interviewerName.trim().length > MAX_INTERVIEWER) {
            put(InterviewField.INTERVIEWER, "Keep it under $MAX_INTERVIEWER characters.")
        }
        if (form.prepNotes.trim().length > MAX_NOTES) put(InterviewField.PREP_NOTES, "Keep notes under $MAX_NOTES characters.")
        if (form.feedback.trim().length > MAX_NOTES) put(InterviewField.FEEDBACK, "Keep feedback under $MAX_NOTES characters.")
    }

    fun create(form: InterviewForm): InterviewCreateDto = InterviewCreateDto(
        interviewType = form.interviewType,
        mode = form.mode,
        scheduledAt = form.scheduledAt?.let(JobHuntTime::format),
        durationMinutes = duration(form),
        locationOrLink = form.locationOrLink.trim().ifEmpty { null },
        interviewerName = form.interviewerName.trim().ifEmpty { null },
        prepNotes = form.prepNotes.trim().ifEmpty { null },
    )

    fun formOf(interview: ApplicationInterviewDto): InterviewForm = InterviewForm(
        interviewType = interview.interviewType,
        mode = interview.mode,
        scheduledAt = JobHuntTime.parse(interview.scheduledAt),
        durationMinutes = interview.durationMinutes?.toString().orEmpty(),
        locationOrLink = interview.locationOrLink.orEmpty(),
        interviewerName = interview.interviewerName.orEmpty(),
        prepNotes = interview.prepNotes.orEmpty(),
        outcome = interview.outcome,
        feedback = interview.feedback.orEmpty(),
    )

    /** Only what changed; an emptied field is cleared with its clear_* flag. A link the server
     * normalised comes back into the form as stored, so an untouched field is never re-sent. */
    fun update(original: ApplicationInterviewDto, form: InterviewForm): InterviewUpdateDto {
        val originalAt = JobHuntTime.parse(original.scheduledAt)
        val duration = duration(form)
        val location = form.locationOrLink.trim()
        val interviewer = form.interviewerName.trim()
        val prep = form.prepNotes.trim()
        val feedback = form.feedback.trim()
        return InterviewUpdateDto(
            interviewType = form.interviewType.takeIf { it != original.interviewType },
            mode = form.mode.takeIf { it != original.mode },
            scheduledAt = form.scheduledAt?.takeIf { it != originalAt }?.let(JobHuntTime::format),
            durationMinutes = duration?.takeIf { it != original.durationMinutes },
            locationOrLink = location.takeIf { it.isNotEmpty() && it != original.locationOrLink },
            interviewerName = interviewer.takeIf { it.isNotEmpty() && it != original.interviewerName },
            prepNotes = prep.takeIf { it.isNotEmpty() && it != original.prepNotes },
            outcome = form.outcome.takeIf { it != original.outcome },
            feedback = feedback.takeIf { it.isNotEmpty() && it != original.feedback },
            clearScheduledAt = form.scheduledAt == null && originalAt != null,
            clearDurationMinutes = duration == null && original.durationMinutes != null,
            clearLocationOrLink = location.isEmpty() && !original.locationOrLink.isNullOrEmpty(),
            clearInterviewerName = interviewer.isEmpty() && !original.interviewerName.isNullOrEmpty(),
            clearPrepNotes = prep.isEmpty() && !original.prepNotes.isNullOrEmpty(),
            clearFeedback = feedback.isEmpty() && !original.feedback.isNullOrEmpty(),
        )
    }
}

sealed interface InterviewEditorUiState {
    data object Loading : InterviewEditorUiState
    data class LoadError(val message: String, val isOffline: Boolean) : InterviewEditorUiState
    data class Editing(
        val form: InterviewForm,
        val isEdit: Boolean,
        val applicationLabel: String,
        /** The round being edited; null while scheduling (the server numbers the next one). */
        val round: Int?,
        val saving: Boolean = false,
        val error: String? = null,
        val fieldErrors: Map<InterviewField, String> = emptyMap(),
    ) : InterviewEditorUiState
    data object Saved : InterviewEditorUiState
}

/** Schedules a round for one application, or edits one -- including recording its outcome. */
class InterviewEditorViewModel(
    private val repository: JobApplicationsRepository,
    private val alarms: JobHuntAlarmUpdates,
    private val applicationId: Int,
    private val interviewId: Int?,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _uiState = MutableStateFlow<InterviewEditorUiState>(InterviewEditorUiState.Loading)
    val uiState: StateFlow<InterviewEditorUiState> = _uiState.asStateFlow()

    private val keys = OperationKeyHolder()
    private var original: ApplicationInterviewDto? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = InterviewEditorUiState.Loading
        viewModelScope.launch {
            try {
                if (interviewId != null) {
                    val interview = repository.getInterview(interviewId)
                    original = interview
                    _uiState.value = InterviewEditorUiState.Editing(
                        form = InterviewFormRules.formOf(interview),
                        isEdit = true,
                        applicationLabel = "${interview.application.roleTitle} at ${interview.application.companyName}",
                        round = interview.round,
                    )
                } else {
                    val application = repository.getApplication(applicationId)
                    _uiState.value = InterviewEditorUiState.Editing(
                        form = InterviewForm(),
                        isEdit = false,
                        applicationLabel = "${application.roleTitle} at ${application.companyName}",
                        round = null,
                    )
                }
            } catch (e: Exception) {
                _uiState.value = InterviewEditorUiState.LoadError(e.jobHuntOsMessage("open this interview"), e.isOffline())
            }
        }
    }

    fun edit(transform: (InterviewForm) -> InterviewForm) {
        val editing = _uiState.value as? InterviewEditorUiState.Editing ?: return
        if (editing.saving) return
        _uiState.value = editing.copy(form = transform(editing.form), error = null, fieldErrors = emptyMap())
    }

    fun save() {
        val editing = _uiState.value as? InterviewEditorUiState.Editing ?: return
        if (editing.saving) return
        val fieldErrors = InterviewFormRules.validate(editing.form, now())
        if (fieldErrors.isNotEmpty()) {
            _uiState.value = editing.copy(fieldErrors = fieldErrors)
            return
        }
        val before = original
        if (editing.isEdit && before == null) return
        val form = editing.form
        _uiState.value = editing.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val saved = if (before != null) {
                    repository.updateInterview(before.id, InterviewFormRules.update(before, form))
                } else {
                    val request = InterviewFormRules.create(form)
                    // Same form, same key: a retry after a lost response replays the original
                    // round instead of scheduling a second one.
                    val identity = request.toString()
                    repository.createInterview(applicationId, request, keys.keyFor(identity)).also {
                        keys.consume(identity)
                    }
                }
                alarms.onInterviewSaved(saved)
                _uiState.value = InterviewEditorUiState.Saved
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(if (editing.isEdit) "save this interview" else "schedule this interview")
                _uiState.value = editing.copy(saving = false, error = message)
            }
        }
    }
}
