package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.WorkMode
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.LoadingState
import com.aiplacementos.app.ui.common.PrimaryButton
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing

private const val NOT_SET = ""

/** [applicationId] null logs a new application; otherwise edits that one's details. */
@Composable
fun ApplicationEditorScreen(
    applicationId: Int?,
    onBack: () -> Unit,
    onSaved: (Int) -> Unit,
) {
    val network = networkModule()
    val viewModel: ApplicationEditorViewModel = viewModel(
        key = "application-editor-$applicationId",
        factory = viewModelFactory {
            initializer { ApplicationEditorViewModel(network.jobApplicationsRepository, applicationId) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        (state as? ApplicationEditorUiState.Saved)?.let { onSaved(it.applicationId) }
    }

    Scaffold(
        topBar = {
            DetailTopBar(title = if (applicationId == null) "Log application" else "Edit details", onBack = onBack)
        },
    ) { padding ->
        when (val current = state) {
            ApplicationEditorUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize().padding(padding))
            is ApplicationEditorUiState.LoadError -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.padding(padding),
                onRetry = viewModel::load,
            )
            is ApplicationEditorUiState.Editing -> EditorForm(
                state = current,
                modifier = Modifier.padding(padding),
                onEdit = viewModel::edit,
                onSave = viewModel::save,
            )
            is ApplicationEditorUiState.Saved -> LoadingState(modifier = Modifier.fillMaxSize().padding(padding))
        }
    }
}

@Composable
private fun EditorForm(
    state: ApplicationEditorUiState.Editing,
    modifier: Modifier,
    onEdit: ((ApplicationForm) -> ApplicationForm) -> Unit,
    onSave: () -> Unit,
) {
    val form = state.form
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (state.isEdit) {
            // Fixed once logged: this is the record of what was applied to.
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(form.roleTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(form.companyName, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            OutlinedTextField(
                value = form.roleTitle,
                onValueChange = { value -> onEdit { it.copy(roleTitle = value) } },
                label = { Text("Role") },
                placeholder = { Text("e.g. Backend Engineer") },
                singleLine = true,
                isError = ApplicationField.ROLE_TITLE in state.fieldErrors,
                supportingText = state.fieldErrors[ApplicationField.ROLE_TITLE]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.companyName,
                onValueChange = { value -> onEdit { it.copy(companyName = value) } },
                label = { Text("Company") },
                singleLine = true,
                isError = ApplicationField.COMPANY_NAME in state.fieldErrors,
                supportingText = state.fieldErrors[ApplicationField.COMPANY_NAME]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            ChoiceChips(
                label = "Where it stands",
                options = ApplicationStatus.CREATABLE,
                selected = form.status,
                labelFor = ApplicationStatus::label,
                onSelect = { status -> onEdit { it.copy(status = status) } },
            )
            if (form.status == ApplicationStatus.APPLIED) {
                Text(
                    text = "Applied today. Your response-rate insights count from this date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = form.location,
            onValueChange = { value -> onEdit { it.copy(location = value) } },
            label = { Text("Location (optional)") },
            singleLine = true,
            isError = ApplicationField.LOCATION in state.fieldErrors,
            supportingText = state.fieldErrors[ApplicationField.LOCATION]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        ChoiceChips(
            label = "Work mode",
            options = listOf(NOT_SET) + WorkMode.OPTIONS,
            selected = form.workMode ?: NOT_SET,
            labelFor = { if (it == NOT_SET) "Not set" else WorkMode.label(it) },
            onSelect = { mode -> onEdit { it.copy(workMode = mode.ifEmpty { null }) } },
        )
        OutlinedTextField(
            value = form.jobUrl,
            onValueChange = { value -> onEdit { it.copy(jobUrl = value) } },
            label = { Text("Job posting link (optional)") },
            placeholder = { Text("https://") },
            singleLine = true,
            isError = ApplicationField.JOB_URL in state.fieldErrors,
            supportingText = state.fieldErrors[ApplicationField.JOB_URL]?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.notes,
            onValueChange = { value -> onEdit { it.copy(notes = value) } },
            label = { Text("Notes (optional)") },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        state.error?.let { InlineError(it) }
        PrimaryButton(
            text = if (state.isEdit) "Save changes" else "Log application",
            onClick = onSave,
            loading = state.saving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
