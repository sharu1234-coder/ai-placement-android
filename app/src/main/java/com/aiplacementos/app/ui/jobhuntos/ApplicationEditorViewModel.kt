package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.JobApplicationCreateDto
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.data.remote.JobApplicationUpdateDto
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ApplicationForm(
    val roleTitle: String = "",
    val companyName: String = "",
    /** Only chosen when creating; afterwards status moves through the transition endpoint. */
    val status: String = ApplicationStatus.APPLIED,
    val location: String = "",
    val workMode: String? = null,
    val jobUrl: String = "",
    val notes: String = "",
)

enum class ApplicationField { ROLE_TITLE, COMPANY_NAME, LOCATION, JOB_URL }

/** The server's limits (app/schemas/job_applications.py), checked before sending so a student
 * sees which field is wrong instead of a generic refusal. The server still checks everything. */
object ApplicationFormRules {
    const val MAX_TITLE = 300
    const val MAX_LOCATION = 300
    const val MAX_URL = 1000

    fun validate(form: ApplicationForm, isEdit: Boolean): Map<ApplicationField, String> = buildMap {
        if (!isEdit) {
            if (form.roleTitle.isBlank()) put(ApplicationField.ROLE_TITLE, "Add the role you applied for.")
            else if (form.roleTitle.trim().length > MAX_TITLE) put(ApplicationField.ROLE_TITLE, "Keep it under $MAX_TITLE characters.")
            if (form.companyName.isBlank()) put(ApplicationField.COMPANY_NAME, "Add the company.")
            else if (form.companyName.trim().length > MAX_TITLE) put(ApplicationField.COMPANY_NAME, "Keep it under $MAX_TITLE characters.")
        }
        if (form.location.trim().length > MAX_LOCATION) put(ApplicationField.LOCATION, "Keep it under $MAX_LOCATION characters.")
        val url = form.jobUrl.trim()
        if (url.isNotEmpty()) {
            if (!WebLinks.isWebLink(url)) {
                put(ApplicationField.JOB_URL, "Use the full link, starting with https://")
            } else if (url.length > MAX_URL) {
                put(ApplicationField.JOB_URL, "That link is too long.")
            }
        }
    }

    /** The set-or-clear update for the fields that changed: a new value replaces, an emptied
     * field is cleared, an untouched one is not sent. */
    fun update(original: JobApplicationDto, form: ApplicationForm): JobApplicationUpdateDto {
        fun change(old: String?, new: String): Pair<String?, Boolean> {
            val trimmed = new.trim()
            return when {
                trimmed.isEmpty() && !old.isNullOrEmpty() -> null to true
                trimmed.isNotEmpty() && trimmed != old -> trimmed to false
                else -> null to false
            }
        }
        val (notes, clearNotes) = change(original.notes, form.notes)
        val (location, clearLocation) = change(original.location, form.location)
        val (jobUrl, clearJobUrl) = change(original.jobUrl, form.jobUrl)
        val (workMode, clearWorkMode) = change(original.workMode, form.workMode.orEmpty())
        return JobApplicationUpdateDto(
            notes = notes,
            location = location,
            workMode = workMode,
            jobUrl = jobUrl,
            clearNotes = clearNotes,
            clearLocation = clearLocation,
            clearWorkMode = clearWorkMode,
            clearJobUrl = clearJobUrl,
        )
    }
}

sealed interface ApplicationEditorUiState {
    data object Loading : ApplicationEditorUiState
    data class LoadError(val message: String, val isOffline: Boolean) : ApplicationEditorUiState
    data class Editing(
        val form: ApplicationForm,
        val isEdit: Boolean,
        val saving: Boolean = false,
        val error: String? = null,
        val fieldErrors: Map<ApplicationField, String> = emptyMap(),
    ) : ApplicationEditorUiState
    data class Saved(val applicationId: Int) : ApplicationEditorUiState
}

/**
 * Logs a new application, or edits the details of an existing one. Role and company are fixed
 * once created -- the server's update schema has no field for them, because an application is a
 * record of what was applied to -- and status changes go through the detail screen's
 * transition control, never through this form.
 */
class ApplicationEditorViewModel(
    private val repository: JobApplicationsRepository,
    private val applicationId: Int?,
) : ViewModel() {
    private val _uiState = MutableStateFlow<ApplicationEditorUiState>(
        if (applicationId == null) ApplicationEditorUiState.Editing(ApplicationForm(), isEdit = false)
        else ApplicationEditorUiState.Loading,
    )
    val uiState: StateFlow<ApplicationEditorUiState> = _uiState.asStateFlow()

    private var original: JobApplicationDto? = null

    init {
        if (applicationId != null) load()
    }

    fun load() {
        val id = applicationId ?: return
        _uiState.value = ApplicationEditorUiState.Loading
        viewModelScope.launch {
            try {
                val application = repository.getApplication(id)
                original = application
                _uiState.value = ApplicationEditorUiState.Editing(
                    form = ApplicationForm(
                        roleTitle = application.roleTitle,
                        companyName = application.companyName,
                        status = application.status,
                        location = application.location.orEmpty(),
                        workMode = application.workMode,
                        jobUrl = application.jobUrl.orEmpty(),
                        notes = application.notes.orEmpty(),
                    ),
                    isEdit = true,
                )
            } catch (e: Exception) {
                _uiState.value = ApplicationEditorUiState.LoadError(e.jobHuntOsMessage("load this application"), e.isOffline())
            }
        }
    }

    fun edit(transform: (ApplicationForm) -> ApplicationForm) {
        val editing = _uiState.value as? ApplicationEditorUiState.Editing ?: return
        if (editing.saving) return
        _uiState.value = editing.copy(form = transform(editing.form), error = null, fieldErrors = emptyMap())
    }

    fun save() {
        val editing = _uiState.value as? ApplicationEditorUiState.Editing ?: return
        if (editing.saving) return
        val fieldErrors = ApplicationFormRules.validate(editing.form, editing.isEdit)
        if (fieldErrors.isNotEmpty()) {
            _uiState.value = editing.copy(fieldErrors = fieldErrors)
            return
        }
        val before = original
        if (editing.isEdit && before == null) return
        _uiState.value = editing.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val saved = if (editing.isEdit && before != null) {
                    repository.updateApplication(before.id, ApplicationFormRules.update(before, editing.form))
                } else {
                    val form = editing.form
                    repository.createApplication(
                        JobApplicationCreateDto(
                            roleTitle = form.roleTitle.trim(),
                            companyName = form.companyName.trim(),
                            status = form.status,
                            location = form.location.trim().ifEmpty { null },
                            workMode = form.workMode?.ifBlank { null },
                            jobUrl = form.jobUrl.trim().ifEmpty { null },
                            notes = form.notes.trim().ifEmpty { null },
                        ),
                    )
                }
                _uiState.value = ApplicationEditorUiState.Saved(saved.id)
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage(if (editing.isEdit) "save your changes" else "log this application")
                _uiState.value = editing.copy(saving = false, error = message)
            }
        }
    }
}
