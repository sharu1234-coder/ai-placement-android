package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.model.InterviewMode
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.model.InterviewType
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.ConfirmationDialog
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.StatusPill
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.successColor
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId

private enum class InterviewConfirmation { CANCEL, DELETE }

@Composable
fun InterviewDetailScreen(
    interviewId: Int,
    onBack: () -> Unit,
    onEdit: (applicationId: Int) -> Unit,
    onOpenApplication: (Int) -> Unit,
) {
    val network = networkModule()
    val viewModel: InterviewDetailViewModel = viewModel(
        key = "interview-detail-$interviewId",
        factory = viewModelFactory {
            initializer { InterviewDetailViewModel(network.jobApplicationsRepository, network.jobHuntAlarmSync, interviewId) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirming by rememberSaveable { mutableStateOf<InterviewConfirmation?>(null) }

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    LaunchedEffect(state) {
        if (state is InterviewDetailUiState.Deleted) onBack()
    }
    val notice = (state as? InterviewDetailUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = {
            DetailTopBar(title = "Interview", onBack = onBack, actions = {
                val ready = state as? InterviewDetailUiState.Ready
                if (ready != null) {
                    IconButton(onClick = { onEdit(ready.interview.jobApplicationId) }, enabled = !ready.busy) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit interview")
                    }
                }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            InterviewDetailUiState.Loading, InterviewDetailUiState.Deleted ->
                SkeletonList(count = 3, modifier = Modifier.fillMaxSize().padding(padding).padding(Spacing.md))
            is InterviewDetailUiState.Error -> ErrorState(
                message = current.message,
                icon = when {
                    current.notFound -> Icons.Filled.SearchOff
                    current.isOffline -> Icons.Filled.WifiOff
                    else -> Icons.Filled.ErrorOutline
                },
                modifier = Modifier.padding(padding),
                onRetry = if (current.notFound) null else viewModel::load,
                secondaryLabel = if (current.notFound) "Go back" else null,
                onSecondary = if (current.notFound) onBack else null,
            )
            is InterviewDetailUiState.Ready -> Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (current.refreshing || current.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                InterviewDetailContent(
                    interview = current.interview,
                    busy = current.busy,
                    onOpenApplication = { onOpenApplication(current.interview.jobApplicationId) },
                    onRecordOutcome = viewModel::recordOutcome,
                    onCancel = { confirming = InterviewConfirmation.CANCEL },
                    onDelete = { confirming = InterviewConfirmation.DELETE },
                )
            }
        }
    }

    when (confirming) {
        null -> Unit
        InterviewConfirmation.CANCEL -> ConfirmationDialog(
            title = "Cancel this round?",
            message = "It stays on the application as cancelled, and its notification is removed.",
            confirmText = "Cancel round",
            dismissText = "Keep it",
            onConfirm = {
                viewModel.cancelRound()
                confirming = null
            },
            onDismiss = { confirming = null },
        )
        InterviewConfirmation.DELETE -> ConfirmationDialog(
            title = "Delete this round?",
            message = "It will be removed from the application completely. It can't be undone.",
            confirmText = "Delete",
            isDestructive = true,
            onConfirm = {
                viewModel.delete()
                confirming = null
            },
            onDismiss = { confirming = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InterviewDetailContent(
    interview: ApplicationInterviewDto,
    busy: Boolean,
    onOpenApplication: () -> Unit,
    onRecordOutcome: (String) -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember(interview) { Instant.now() }
    val uriHandler = LocalUriHandler.current
    val start = JobHuntTime.parse(interview.scheduledAt)
    val end = JobHuntTime.parse(interview.endsAt)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Round ${interview.round} · ${InterviewType.label(interview.interviewType)}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "${interview.application.roleTitle} at ${interview.application.companyName}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                OutcomePill(interview.outcome)
            }
            TextButton(onClick = onOpenApplication) { Text("Open application") }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                FactRow(
                    icon = Icons.Filled.Event,
                    title = start?.let { JobHuntOsFormat.dateTime(it, zone, now = now) } ?: "Not scheduled yet",
                    detail = when {
                        start == null -> "Add the time when it's confirmed."
                        end != null -> "Until ${JobHuntOsFormat.time(end, zone)} · ${JobHuntOsFormat.relative(start, now)}"
                        else -> JobHuntOsFormat.relative(start, now)
                    },
                )
                FactRow(
                    icon = Icons.Filled.Place,
                    title = InterviewMode.label(interview.mode),
                    // Shown as text only. A plain location is never turned into a link.
                    detail = interview.locationOrLink?.takeIf { it.isNotBlank() },
                )
                // meeting_url is the server's vetted, public http(s) form of the location; it is the
                // only value ever opened. The scheme is checked again before launching.
                interview.meetingUrl?.takeIf(WebLinks::isWebLink)?.let { url ->
                    OutlinedButton(onClick = { runCatching { uriHandler.openUri(url) } }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Join meeting")
                    }
                }
                interview.interviewerName?.takeIf { it.isNotBlank() }?.let {
                    FactRow(icon = Icons.Filled.Person, title = it, detail = "Interviewer")
                }
            }
        }

        interview.prepNotes?.takeIf { it.isNotBlank() }?.let { notes ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text("Prep notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(Spacing.xs))
                Text(notes, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (InterviewDetailViewModel.awaitsOutcome(interview, now)) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text("How did it go?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                Text(
                    text = "Recording the outcome keeps your pipeline and insights accurate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    listOf(InterviewOutcome.PASSED, InterviewOutcome.FAILED, InterviewOutcome.NO_SHOW).forEach { outcome ->
                        OutlinedButton(onClick = { onRecordOutcome(outcome) }, enabled = !busy) {
                            Text(InterviewOutcome.label(outcome))
                        }
                    }
                }
            }
        } else {
            interview.feedback?.takeIf { it.isNotBlank() }?.let { feedback ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Text("How it went", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    Text(feedback, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (InterviewDetailViewModel.canCancel(interview)) {
                TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel round") }
            }
            TextButton(onClick = onDelete, enabled = !busy) {
                Text("Delete round", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun OutcomePill(outcome: String) {
    val color = when (outcome) {
        InterviewOutcome.PASSED -> successColor()
        InterviewOutcome.FAILED, InterviewOutcome.NO_SHOW -> MaterialTheme.colorScheme.error
        InterviewOutcome.CANCELLED -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.primary
    }
    StatusPill(label = InterviewOutcome.label(outcome), color = color)
}

@Composable
private fun FactRow(icon: ImageVector, title: String, detail: String?) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.sm))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
