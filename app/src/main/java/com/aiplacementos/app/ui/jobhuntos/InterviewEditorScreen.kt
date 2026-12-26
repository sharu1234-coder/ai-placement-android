package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.domain.model.InterviewMode
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.model.InterviewType
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.LoadingState
import com.aiplacementos.app.ui.common.PrimaryButton
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.ZoneId

/** [interviewId] null schedules a new round on the application; otherwise edits that round. */
@Composable
fun InterviewEditorScreen(
    applicationId: Int,
    interviewId: Int?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val network = networkModule()
    val viewModel: InterviewEditorViewModel = viewModel(
        key = "interview-editor-$applicationId-$interviewId",
        factory = viewModelFactory {
            initializer {
                InterviewEditorViewModel(network.jobApplicationsRepository, network.jobHuntAlarmSync, applicationId, interviewId)
            }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        if (state is InterviewEditorUiState.Saved) onSaved()
    }

    Scaffold(
        topBar = { DetailTopBar(title = if (interviewId == null) "Schedule interview" else "Edit interview", onBack = onBack) },
    ) { padding ->
        when (val current = state) {
            InterviewEditorUiState.Loading, InterviewEditorUiState.Saved ->
                LoadingState(modifier = Modifier.fillMaxSize().padding(padding))
            is InterviewEditorUiState.LoadError -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.padding(padding),
                onRetry = viewModel::load,
            )
            is InterviewEditorUiState.Editing -> InterviewFormContent(
                state = current,
                modifier = Modifier.padding(padding),
                onEdit = viewModel::edit,
                onSave = viewModel::save,
            )
        }
    }
}

@Composable
private fun InterviewFormContent(
    state: InterviewEditorUiState.Editing,
    modifier: Modifier,
    onEdit: ((InterviewForm) -> InterviewForm) -> Unit,
    onSave: () -> Unit,
) {
    val form = state.form
    val errors = state.fieldErrors
    val zone = remember { ZoneId.systemDefault() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            text = state.round?.let { "Round $it · ${state.applicationLabel}" } ?: state.applicationLabel,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceChips(
            label = "Round type",
            options = InterviewType.optionsFor(form.interviewType),
            selected = form.interviewType,
            labelFor = InterviewType::label,
            onSelect = { type -> onEdit { it.copy(interviewType = type) } },
        )
        ChoiceChips(
            label = "Format",
            options = InterviewMode.ALL,
            selected = form.mode,
            labelFor = InterviewMode::label,
            onSelect = { mode -> onEdit { it.copy(mode = mode) } },
        )

        DateTimeField(
            label = "Starts",
            value = form.scheduledAt,
            onChange = { at -> onEdit { it.copy(scheduledAt = at) } },
            placeholder = "Not scheduled yet",
        )
        if (form.scheduledAt != null) {
            TextButton(onClick = { onEdit { it.copy(scheduledAt = null) } }) { Text("Clear start time") }
        }
        errors[InterviewField.SCHEDULED_AT]?.let { InlineError(it) }

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = form.durationMinutes,
                onValueChange = { value -> onEdit { it.copy(durationMinutes = value.filter(Char::isDigit).take(4)) } },
                label = { Text("Length (minutes)") },
                singleLine = true,
                isError = InterviewField.DURATION in errors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            val start = form.scheduledAt
            val minutes = InterviewFormRules.duration(form)
            if (start != null && minutes != null && InterviewField.DURATION !in errors) {
                Text(
                    text = "Ends ${JobHuntOsFormat.time(start.plusSeconds(minutes * 60L), zone)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        errors[InterviewField.DURATION]?.let { InlineError(it) }
        Text(
            text = "Times are in your phone's time zone (${zone.id}). You'll get a notification an hour before.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = form.locationOrLink,
            onValueChange = { value -> onEdit { it.copy(locationOrLink = value) } },
            label = { Text("Meeting link or address") },
            singleLine = true,
            isError = InterviewField.LOCATION in errors,
            supportingText = {
                Text(errors[InterviewField.LOCATION] ?: "Paste a full https:// link, or type where it is.")
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.interviewerName,
            onValueChange = { value -> onEdit { it.copy(interviewerName = value) } },
            label = { Text("Interviewer (optional)") },
            singleLine = true,
            isError = InterviewField.INTERVIEWER in errors,
            supportingText = errors[InterviewField.INTERVIEWER]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.prepNotes,
            onValueChange = { value -> onEdit { it.copy(prepNotes = value) } },
            label = { Text("Prep notes (optional)") },
            placeholder = { Text("Topics to revise, questions to ask, what to bring") },
            minLines = 3,
            isError = InterviewField.PREP_NOTES in errors,
            supportingText = errors[InterviewField.PREP_NOTES]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.isEdit) {
            ChoiceChips(
                label = "Outcome",
                options = InterviewOutcome.RECORDABLE,
                selected = form.outcome,
                labelFor = InterviewOutcome::label,
                onSelect = { outcome -> onEdit { it.copy(outcome = outcome) } },
            )
            if (form.outcome == InterviewOutcome.CANCELLED) {
                Text(
                    text = "This round is cancelled. Choose \"${InterviewOutcome.label(InterviewOutcome.PENDING)}\" to bring it back.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = form.feedback,
                onValueChange = { value -> onEdit { it.copy(feedback = value) } },
                label = { Text("How it went (optional)") },
                minLines = 3,
                isError = InterviewField.FEEDBACK in errors,
                supportingText = errors[InterviewField.FEEDBACK]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        state.error?.let { InlineError(it) }
        PrimaryButton(
            text = if (state.isEdit) "Save interview" else "Schedule interview",
            onClick = onSave,
            loading = state.saving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
