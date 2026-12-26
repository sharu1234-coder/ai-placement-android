package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.aiplacementos.app.data.remote.JobApplicationStatusEventDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.model.ApplicationSource
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.WorkMode
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.ConfirmationDialog
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.SectionHeader
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant

/** Something on this screen waiting for the student to confirm. */
private sealed interface PendingConfirmation {
    data class Status(val toStatus: String) : PendingConfirmation
    data class CancelReminder(val reminderId: Int) : PendingConfirmation
    data class DeleteReminder(val reminderId: Int) : PendingConfirmation
    data object DeleteApplication : PendingConfirmation
}

@Composable
fun ApplicationDetailScreen(
    applicationId: Int,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddReminder: () -> Unit,
    onEditReminder: (Int) -> Unit,
    onScheduleInterview: () -> Unit,
    onOpenInterview: (Int) -> Unit,
) {
    val network = networkModule()
    val viewModel: ApplicationDetailViewModel = viewModel(
        key = "application-detail-$applicationId",
        factory = viewModelFactory {
            initializer {
                ApplicationDetailViewModel(network.jobApplicationsRepository, network.jobHuntAlarmSync, applicationId)
            }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirming by remember { mutableStateOf<PendingConfirmation?>(null) }
    var snoozing by rememberSaveable { mutableStateOf<Int?>(null) }
    val exactTiming = rememberExactTiming()

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    LaunchedEffect(state) {
        if (state is ApplicationDetailUiState.Deleted) onBack()
    }
    val notice = (state as? ApplicationDetailUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = {
            DetailTopBar(title = "Application", onBack = onBack, actions = {
                if (state is ApplicationDetailUiState.Ready) {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Edit details") }
                }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            ApplicationDetailUiState.Loading, ApplicationDetailUiState.Deleted ->
                SkeletonList(count = 4, modifier = Modifier.fillMaxSize().padding(padding).padding(Spacing.md))

            is ApplicationDetailUiState.Error -> ErrorState(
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

            is ApplicationDetailUiState.Ready -> DetailContent(
                state = current,
                contentPadding = padding,
                exactTiming = exactTiming,
                onMoveTo = { confirming = PendingConfirmation.Status(it) },
                onAddReminder = onAddReminder,
                onEditReminder = onEditReminder,
                onCompleteReminder = viewModel::completeReminder,
                onSnoozeReminder = { snoozing = it },
                onCancelReminder = { confirming = PendingConfirmation.CancelReminder(it) },
                onDeleteReminder = { confirming = PendingConfirmation.DeleteReminder(it) },
                onScheduleInterview = onScheduleInterview,
                onOpenInterview = onOpenInterview,
                onDelete = { confirming = PendingConfirmation.DeleteApplication },
            )
        }
    }

    snoozing?.let { reminderId ->
        SnoozeDialog(
            onSnooze = { choice ->
                viewModel.snoozeReminder(reminderId, choice)
                snoozing = null
            },
            onDismiss = { snoozing = null },
        )
    }

    when (val pending = confirming) {
        null -> Unit
        is PendingConfirmation.Status -> StatusChangeDialog(
            toStatus = pending.toStatus,
            onConfirm = { note ->
                viewModel.changeStatus(pending.toStatus, note)
                confirming = null
            },
            onDismiss = { confirming = null },
        )
        is PendingConfirmation.CancelReminder -> ConfirmationDialog(
            title = "Cancel this reminder?",
            message = "It stays in this application's history as cancelled, and won't alert you.",
            confirmText = "Cancel reminder",
            dismissText = "Keep it",
            onConfirm = {
                viewModel.cancelReminder(pending.reminderId)
                confirming = null
            },
            onDismiss = { confirming = null },
        )
        is PendingConfirmation.DeleteReminder -> ConfirmationDialog(
            title = "Delete this reminder?",
            message = "It will be removed completely, including from this application's history.",
            confirmText = "Delete",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteReminder(pending.reminderId)
                confirming = null
            },
            onDismiss = { confirming = null },
        )
        PendingConfirmation.DeleteApplication -> {
            val detail = (state as? ApplicationDetailUiState.Ready)?.detail
            ConfirmationDialog(
                title = "Delete this application?",
                message = buildString {
                    append("This permanently deletes the application")
                    if (detail != null && (detail.reminders.isNotEmpty() || detail.interviews.isNotEmpty())) {
                        append(", its ${JobHuntOsFormat.plural(detail.reminders.size, "reminder")}")
                        append(" and ${JobHuntOsFormat.plural(detail.interviews.size, "interview round")}")
                    }
                    append(". It can't be undone.")
                },
                confirmText = "Delete",
                isDestructive = true,
                onConfirm = {
                    viewModel.deleteApplication()
                    confirming = null
                },
                onDismiss = { confirming = null },
            )
        }
    }
}

@Composable
private fun DetailContent(
    state: ApplicationDetailUiState.Ready,
    contentPadding: PaddingValues,
    exactTiming: ExactTimingState,
    onMoveTo: (String) -> Unit,
    onAddReminder: () -> Unit,
    onEditReminder: (Int) -> Unit,
    onCompleteReminder: (Int) -> Unit,
    onSnoozeReminder: (Int) -> Unit,
    onCancelReminder: (Int) -> Unit,
    onDeleteReminder: (Int) -> Unit,
    onScheduleInterview: () -> Unit,
    onOpenInterview: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val detail = state.detail
    val now = remember(detail) { Instant.now() }
    Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        if (state.refreshing || state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item { ApplicationHeader(state, now) }
            item { StatusMoves(status = detail.application.status, enabled = !state.busy, onMoveTo = onMoveTo) }

            val hasScheduled = detail.activeReminders.isNotEmpty() || detail.interviews.any { it.isUpcoming }
            if (exactTiming.offerFor(hasScheduled)) {
                item(key = "exact-timing") { ExactTimingNotice(onAllow = exactTiming.request) }
            }

            item {
                SectionHeader(
                    title = "Reminders",
                    supporting = if (detail.activeReminders.isEmpty()) "Nothing scheduled" else "${detail.activeReminders.size} active",
                    action = { TextButton(onClick = onAddReminder) { Icon(Icons.Filled.Add, null); Text("Add") } },
                )
            }
            items(detail.activeReminders, key = { "active-${it.id}" }) { reminder ->
                ReminderCard(
                    reminder = reminder,
                    now = now,
                    showApplication = false,
                    busy = reminder.id in state.busyReminders,
                    onComplete = { onCompleteReminder(reminder.id) },
                    onSnooze = { onSnoozeReminder(reminder.id) },
                    onEdit = { onEditReminder(reminder.id) },
                    onCancel = { onCancelReminder(reminder.id) },
                )
            }
            if (detail.finishedReminders.isNotEmpty()) {
                item {
                    Text(
                        text = "Finished",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(detail.finishedReminders, key = { "finished-${it.id}" }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        now = now,
                        showApplication = false,
                        busy = reminder.id in state.busyReminders,
                        onDelete = { onDeleteReminder(reminder.id) },
                    )
                }
            }

            item {
                SectionHeader(
                    title = "Interview rounds",
                    supporting = if (detail.interviews.isEmpty()) "None yet" else JobHuntOsFormat.plural(detail.interviews.size, "round"),
                    action = { TextButton(onClick = onScheduleInterview) { Icon(Icons.Filled.Add, null); Text("Schedule") } },
                )
            }
            items(detail.interviews, key = { "interview-${it.id}" }) { interview ->
                InterviewCard(interview = interview, now = now, showApplication = false, onClick = { onOpenInterview(interview.id) })
            }

            if (detail.history.isNotEmpty()) {
                item { SectionHeader(title = "History") }
                item { StatusTimeline(detail.history, now) }
            }

            item {
                TextButton(onClick = onDelete, enabled = !state.busy) {
                    Text("Delete application", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ApplicationHeader(state: ApplicationDetailUiState.Ready, now: Instant) {
    val application = state.detail.application
    val uriHandler = LocalUriHandler.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = application.roleTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() },
                )
                Text(text = application.companyName, style = MaterialTheme.typography.titleMedium)
            }
            ApplicationStatusPill(application.status)
        }
        Spacer(Modifier.height(Spacing.sm))
        val facts = buildList {
            JobHuntTime.parse(application.appliedAt)?.let { add("Applied ${JobHuntOsFormat.dayOf(it, now = now)}") }
            application.location?.takeIf { it.isNotBlank() }?.let(::add)
            application.workMode?.takeIf { it.isNotBlank() }?.let { add(WorkMode.label(it)) }
            add(ApplicationSource.label(application.source))
        }
        Text(
            text = facts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Opened only when it is a web link; anything else is shown as text and never launched.
        application.jobUrl?.takeIf(WebLinks::isWebLink)?.let { url ->
            TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(Spacing.xs))
                Text("Open job posting")
            }
        }
        application.notes?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(Spacing.sm))
            Text(text = it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusMoves(status: String, enabled: Boolean, onMoveTo: (String) -> Unit) {
    val next = ApplicationStatus.nextStatuses(status)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = if (next.isEmpty()) "This application is closed." else "Move to",
            style = MaterialTheme.typography.labelLarge,
        )
        if (next.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                next.forEach { target ->
                    AssistChip(
                        onClick = { onMoveTo(target) },
                        enabled = enabled,
                        label = { Text(ApplicationStatus.label(target)) },
                    )
                }
            }
        } else {
            Text(
                text = "To apply again, log a new application. This one keeps its history.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusChangeDialog(toStatus: String, onConfirm: (String?) -> Unit, onDismiss: () -> Unit) {
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to ${ApplicationStatus.label(toStatus)}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (toStatus in ApplicationStatus.TERMINAL) {
                    Text("This closes the application. Its history is kept.")
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(note) }) { Text("Move") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The append-only status history, oldest at the top, drawn as a timeline. */
@Composable
private fun StatusTimeline(events: List<JobApplicationStatusEventDto>, now: Instant) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            events.forEach { event ->
                Row(verticalAlignment = Alignment.Top) {
                    Surface(
                        modifier = Modifier.padding(top = 6.dp).size(10.dp),
                        shape = CircleShape,
                        color = applicationStatusColor(event.toStatus),
                    ) {}
                    Spacer(Modifier.width(Spacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = event.fromStatus?.let {
                                "${ApplicationStatus.label(it)} → ${ApplicationStatus.label(event.toStatus)}"
                            } ?: "Logged as ${ApplicationStatus.label(event.toStatus)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        JobHuntTime.parse(event.changedAt)?.let {
                            Text(
                                text = JobHuntOsFormat.dateTime(it, now = now),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        event.note?.takeIf { it.isNotBlank() }?.let {
                            Text(text = it, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
