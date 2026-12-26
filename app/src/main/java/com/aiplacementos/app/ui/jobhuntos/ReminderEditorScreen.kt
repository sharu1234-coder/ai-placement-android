package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.domain.model.ReminderKind
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.LoadingState
import com.aiplacementos.app.ui.common.PrimaryButton
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId

/** [reminderId] null sets a new reminder on the application; otherwise edits that one. */
@Composable
fun ReminderEditorScreen(
    applicationId: Int,
    reminderId: Int?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val network = networkModule()
    val viewModel: ReminderEditorViewModel = viewModel(
        key = "reminder-editor-$applicationId-$reminderId",
        factory = viewModelFactory {
            initializer {
                ReminderEditorViewModel(network.jobApplicationsRepository, network.jobHuntAlarmSync, applicationId, reminderId)
            }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        if (state is ReminderEditorUiState.Saved) onSaved()
    }

    Scaffold(
        topBar = { DetailTopBar(title = if (reminderId == null) "New reminder" else "Edit reminder", onBack = onBack) },
    ) { padding ->
        when (val current = state) {
            ReminderEditorUiState.Loading, ReminderEditorUiState.Saved ->
                LoadingState(modifier = Modifier.fillMaxSize().padding(padding))
            is ReminderEditorUiState.LoadError -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.padding(padding),
                onRetry = viewModel::load,
            )
            is ReminderEditorUiState.Editing -> ReminderFormContent(
                state = current,
                modifier = Modifier.padding(padding),
                onEdit = viewModel::edit,
                onSave = viewModel::save,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderFormContent(
    state: ReminderEditorUiState.Editing,
    modifier: Modifier,
    onEdit: ((ReminderForm) -> ReminderForm) -> Unit,
    onSave: () -> Unit,
) {
    val form = state.form
    val zone = remember { ZoneId.systemDefault() }
    val presets = remember { ReminderFormRules.presets(Instant.now(), zone) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            text = state.applicationLabel,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceChips(
            label = "Type",
            options = ReminderKind.ALL,
            selected = form.kind,
            labelFor = ReminderKind::label,
            onSelect = { kind -> onEdit { it.copy(kind = kind) } },
        )
        OutlinedTextField(
            value = form.title,
            onValueChange = { value -> onEdit { it.copy(title = value) } },
            label = { Text("Remind me to…") },
            singleLine = true,
            isError = ReminderField.TITLE in state.fieldErrors,
            supportingText = state.fieldErrors[ReminderField.TITLE]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        DateTimeField(
            label = "When",
            value = form.dueAt,
            onChange = { due -> onEdit { it.copy(dueAt = due) } },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            presets.forEach { (label, at) ->
                AssistChip(onClick = { onEdit { it.copy(dueAt = at) } }, label = { Text(label) })
            }
        }
        state.fieldErrors[ReminderField.DUE_AT]?.let { InlineError(it) }
        Text(
            text = "Times are in your phone's time zone (${zone.id}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = form.notes,
            onValueChange = { value -> onEdit { it.copy(notes = value) } },
            label = { Text("Notes (optional)") },
            minLines = 2,
            isError = ReminderField.NOTES in state.fieldErrors,
            supportingText = state.fieldErrors[ReminderField.NOTES]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        state.error?.let { InlineError(it) }
        PrimaryButton(
            text = if (state.isEdit) "Save reminder" else "Set reminder",
            onClick = onSave,
            loading = state.saving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
