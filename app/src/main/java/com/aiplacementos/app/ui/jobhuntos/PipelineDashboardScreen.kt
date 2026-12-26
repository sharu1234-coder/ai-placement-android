package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.domain.model.NextActionType
import com.aiplacementos.app.ui.common.AccentCard
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.SectionHeader
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.StatTile
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.accentCyanColor
import com.aiplacementos.app.ui.theme.warningColor
import java.time.Instant

/** Where a Next Action leads. Its subject decides: an interview opens the round, anything tied
 * to an application opens that application, and the pipeline-wide actions open the list or the
 * form that starts one. */
sealed interface NextActionTarget {
    data class Application(val applicationId: Int) : NextActionTarget
    data class Interview(val interviewId: Int) : NextActionTarget
    data object Applications : NextActionTarget
    data object NewApplication : NextActionTarget
}

fun NextActionDto.target(): NextActionTarget = when {
    actionType == NextActionType.START_PIPELINE -> NextActionTarget.NewApplication
    actionType == NextActionType.REVISIT_PIPELINE -> NextActionTarget.Applications
    interviewId != null -> NextActionTarget.Interview(interviewId)
    jobApplicationId != null -> NextActionTarget.Application(jobApplicationId)
    else -> NextActionTarget.Applications
}

@Composable
fun PipelineDashboardScreen(
    onBack: () -> Unit,
    onOpenApplication: (Int) -> Unit,
    onOpenInterview: (Int) -> Unit,
    onOpenApplications: () -> Unit,
    onNewApplication: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenInterviews: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val network = networkModule()
    val viewModel: PipelineDashboardViewModel = viewModel(
        factory = viewModelFactory { initializer { PipelineDashboardViewModel(network.jobApplicationsRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    // Loads on every resume -- the first one included -- so coming back from an application
    // or a form shows the pipeline as it is now.
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }

    val notice = (state as? PipelineDashboardUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    val openTarget: (NextActionTarget) -> Unit = { target ->
        when (target) {
            is NextActionTarget.Application -> onOpenApplication(target.applicationId)
            is NextActionTarget.Interview -> onOpenInterview(target.interviewId)
            NextActionTarget.Applications -> onOpenApplications()
            NextActionTarget.NewApplication -> onNewApplication()
        }
    }

    Scaffold(
        topBar = {
            DetailTopBar(title = "Application pipeline", onBack = onBack, actions = {
                IconButton(onClick = viewModel::load) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewApplication,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Log application") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            PipelineDashboardUiState.Loading ->
                SkeletonList(count = 4, modifier = Modifier.fillMaxSize().padding(padding).padding(Spacing.md))

            is PipelineDashboardUiState.Error -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.fillMaxSize().padding(padding),
                onRetry = viewModel::load,
            )

            is PipelineDashboardUiState.Ready -> DashboardContent(
                state = current,
                contentPadding = padding,
                onOpenTarget = openTarget,
                onDismiss = viewModel::dismiss,
                onOpenInterview = onOpenInterview,
                onOpenApplication = onOpenApplication,
                onOpenApplications = onOpenApplications,
                onOpenReminders = onOpenReminders,
                onOpenInterviews = onOpenInterviews,
                onOpenInsights = onOpenInsights,
            )
        }
    }
}

@Composable
internal fun DashboardContent(
    state: PipelineDashboardUiState.Ready,
    contentPadding: PaddingValues,
    onOpenTarget: (NextActionTarget) -> Unit,
    onDismiss: (NextActionDto) -> Unit,
    onOpenInterview: (Int) -> Unit,
    onOpenApplication: (Int) -> Unit,
    onOpenApplications: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenInterviews: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val dashboard = state.dashboard
    val now = remember(dashboard) { Instant.now() }
    Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        if (state.refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.md, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item { PipelineSummary(dashboard) }

            item {
                SectionHeader(
                    title = "Next actions",
                    eyebrow = "From your pipeline",
                    supporting = "Worked out from your own applications, reminders and interviews.",
                )
            }
            if (dashboard.actions.isEmpty()) {
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (dashboard.dismissedCount > 0) {
                                "You're all caught up. ${dashboard.dismissedCount} dismissed " +
                                    "suggestion${if (dashboard.dismissedCount == 1) "" else "s"} will come back if anything changes."
                            } else {
                                "You're all caught up. Nothing needs your attention right now."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                items(dashboard.actions, key = { it.actionId }) { action ->
                    NextActionCard(
                        action = action,
                        now = now,
                        dismissing = action.actionId in state.dismissing,
                        onOpen = { onOpenTarget(action.target()) },
                        onDismiss = { onDismiss(action) },
                    )
                }
            }

            if (dashboard.upcomingInterviews.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Coming up",
                        supporting = "Your next interview rounds.",
                        action = { TextButton(onClick = onOpenInterviews) { Text("All interviews") } },
                    )
                }
                items(dashboard.upcomingInterviews.take(3), key = { "interview-${it.id}" }) { interview ->
                    InterviewCard(interview = interview, now = now, onClick = { onOpenInterview(interview.id) })
                }
            }

            if (dashboard.activeReminders.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Reminders",
                        supporting = if (dashboard.overdueReminders > 0) {
                            "${dashboard.overdueReminders} overdue"
                        } else {
                            "Next up"
                        },
                        action = { TextButton(onClick = onOpenReminders) { Text("All reminders") } },
                    )
                }
                items(dashboard.activeReminders.take(3), key = { "reminder-${it.id}" }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        now = now,
                        onOpen = { onOpenApplication(reminder.jobApplicationId) },
                    )
                }
            }

            item { SectionHeader(title = "Explore") }
            item {
                QuickLinks(
                    onOpenApplications = onOpenApplications,
                    onOpenReminders = onOpenReminders,
                    onOpenInterviews = onOpenInterviews,
                    onOpenInsights = onOpenInsights,
                )
            }
        }
    }
}

@Composable
private fun PipelineSummary(dashboard: PipelineDashboard) {
    AppCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            text = if (dashboard.isEmpty) "Start your pipeline" else "Your pipeline today",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = if (dashboard.isEmpty) {
                "Log each role you apply for. Reminders, interview rounds and insights all build on it."
            } else {
                "${dashboard.pipeline.activeApplications} open of ${dashboard.pipeline.totalApplications} applications"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StatTile(
                label = "Open",
                value = dashboard.pipeline.activeApplications.toString(),
                icon = Icons.Filled.WorkOutline,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Interviews",
                value = dashboard.upcomingInterviews.size.toString(),
                icon = Icons.Filled.Event,
                tint = accentCyanColor(),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Overdue",
                value = dashboard.overdueReminders.toString(),
                icon = Icons.Filled.AlarmOn,
                tint = if (dashboard.overdueReminders > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NextActionCard(
    action: NextActionDto,
    now: Instant,
    dismissing: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = when (action.priority) {
        "high" -> MaterialTheme.colorScheme.error
        "medium" -> warningColor()
        else -> MaterialTheme.colorScheme.secondary
    }
    AccentCard(modifier = Modifier.fillMaxWidth(), accent = accent, containerColor = MaterialTheme.colorScheme.surface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PriorityPill(priority = action.priority)
            Spacer(Modifier.weight(1f))
            JobHuntTime.parse(action.relevantDate)?.let { at ->
                Text(
                    text = JobHuntOsFormat.relative(at, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(text = action.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(Spacing.xs))
        Text(text = action.explanation, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(Spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextButton(onClick = onOpen) { Text("Open") }
            TextButton(onClick = onDismiss, enabled = !dismissing) { Text(if (dismissing) "Dismissing…" else "Dismiss") }
        }
    }
}

@Composable
private fun QuickLinks(
    onOpenApplications: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenInterviews: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            QuickLink("Applications", Icons.AutoMirrored.Filled.ViewList, onOpenApplications, Modifier.weight(1f))
            QuickLink("Reminders", Icons.Filled.AlarmOn, onOpenReminders, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            QuickLink("Interviews", Icons.Filled.Event, onOpenInterviews, Modifier.weight(1f))
            QuickLink("Insights", Icons.Filled.Insights, onOpenInsights, Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuickLink(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier.cardClickable(onClick, CardDefaults.shape)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.sm))
            Text(text = label, style = MaterialTheme.typography.titleSmall)
        }
    }
}

