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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.WorkMode
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.AppFab
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.EmptyState
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.FilterChipRow
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant

private const val ALL = "All"

@Composable
fun ApplicationsListScreen(
    onBack: () -> Unit,
    onOpenApplication: (Int) -> Unit,
    onNewApplication: () -> Unit,
) {
    val network = networkModule()
    val viewModel: ApplicationsListViewModel = viewModel(
        factory = viewModelFactory { initializer { ApplicationsListViewModel(network.jobApplicationsRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val notice = (state as? ApplicationsListUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    // Labels on the chips, statuses on the wire.
    val labels = listOf(ALL) + ApplicationStatus.ALL.map(ApplicationStatus::label)
    val selectedLabel = state.filter?.let(ApplicationStatus::label) ?: ALL

    Scaffold(
        topBar = { DetailTopBar(title = "Applications", onBack = onBack) },
        floatingActionButton = { AppFab(onClick = onNewApplication, contentDescription = "Log application") },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            FilterChipRow(
                options = labels,
                selected = selectedLabel,
                onSelect = { label ->
                    viewModel.setFilter(ApplicationStatus.ALL.firstOrNull { ApplicationStatus.label(it) == label })
                },
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
            when (val current = state) {
                is ApplicationsListUiState.Loading ->
                    SkeletonList(count = 5, modifier = Modifier.fillMaxSize().padding(Spacing.md))

                is ApplicationsListUiState.Error -> ErrorState(
                    message = current.message,
                    icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                    onRetry = viewModel::load,
                )

                is ApplicationsListUiState.Ready -> {
                    if (current.refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (current.applications.isEmpty()) {
                        EmptyState(
                            title = if (current.filter == null) "No applications yet" else "Nothing here",
                            message = if (current.filter == null) {
                                "Log each role you apply for to track its status, reminders and interviews."
                            } else {
                                "No applications are ${ApplicationStatus.label(current.filter).lowercase()} right now."
                            },
                            icon = Icons.Filled.WorkOutline,
                            actionLabel = if (current.filter == null) "Log application" else null,
                            onAction = if (current.filter == null) onNewApplication else null,
                        )
                    } else {
                        ApplicationList(current, onOpenApplication, viewModel::loadMore)
                    }
                }
            }
        }
    }
}

@Composable
private fun ApplicationList(
    state: ApplicationsListUiState.Ready,
    onOpenApplication: (Int) -> Unit,
    onLoadMore: () -> Unit,
) {
    val now = remember(state.applications) { Instant.now() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        items(state.applications, key = { it.id }) { application ->
            ApplicationRow(application, now, onClick = { onOpenApplication(application.id) })
        }
        if (state.canLoadMore) {
            item {
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !state.loadingMore,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.loadingMore) "Loading…" else "Load more") }
            }
        }
    }
}

@Composable
fun ApplicationRow(application: JobApplicationDto, now: Instant, onClick: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth().cardClickable(onClick, CardDefaults.shape)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = application.roleTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = application.companyName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            ApplicationStatusPill(application.status)
        }
        Spacer(Modifier.height(Spacing.xs))
        val details = buildList {
            JobHuntTime.parse(application.appliedAt)?.let { add("Applied ${JobHuntOsFormat.dayOf(it, now = now)}") }
            application.location?.takeIf { it.isNotBlank() }?.let(::add)
            application.workMode?.takeIf { it.isNotBlank() }?.let { add(WorkMode.label(it)) }
        }
        if (details.isNotEmpty()) {
            Text(
                text = details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
