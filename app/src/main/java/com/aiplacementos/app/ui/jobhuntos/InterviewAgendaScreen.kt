package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.EmptyState
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun InterviewAgendaScreen(
    onBack: () -> Unit,
    onOpenInterview: (Int) -> Unit,
) {
    val network = networkModule()
    val viewModel: InterviewAgendaViewModel = viewModel(
        factory = viewModelFactory { initializer { InterviewAgendaViewModel(network.jobApplicationsRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val exactTiming = rememberExactTiming()

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val notice = (state as? InterviewAgendaUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = { DetailTopBar(title = "Upcoming interviews", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            InterviewAgendaUiState.Loading ->
                SkeletonList(count = 3, modifier = Modifier.fillMaxSize().padding(padding).padding(Spacing.md))
            is InterviewAgendaUiState.Error -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.padding(padding),
                onRetry = viewModel::load,
            )
            is InterviewAgendaUiState.Ready -> Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (current.refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (current.interviews.isEmpty()) {
                    EmptyState(
                        title = "No interviews coming up",
                        message = "Schedule a round from an application. It shows up here, and you get a notification an hour before.",
                        icon = Icons.Filled.EventAvailable,
                    )
                } else {
                    // Above the agenda rather than in its list: the week strip scrolls to each
                    // day's heading by list index, and an extra first item would shift them all.
                    if (exactTiming.offerFor(hasScheduled = current.interviews.any { it.isUpcoming })) {
                        ExactTimingNotice(
                            onAllow = exactTiming.request,
                            modifier = Modifier.padding(start = Spacing.md, end = Spacing.md, top = Spacing.md),
                        )
                    }
                    Agenda(current, onOpenInterview)
                }
            }
        }
    }
}

@Composable
private fun Agenda(state: InterviewAgendaUiState.Ready, onOpenInterview: (Int) -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember(state.interviews) { Instant.now() }
    val today = now.atZone(zone).toLocalDate()
    val days = remember(state.interviews) { InterviewAgendaViewModel.byDay(state.interviews, zone) }
    // Index of each day's heading in the list below: one heading plus its rounds per day.
    val headingIndex = remember(days) {
        var index = 0
        days.associate { day -> (day.date to index).also { index += 1 + day.interviews.size } }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    WeekStrip(
        today = today,
        counts = days.associate { it.date to it.interviews.size },
        onSelect = { date -> headingIndex[date]?.let { scope.launch { listState.animateScrollToItem(it) } } },
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        days.forEach { day ->
            item(key = "day-${day.date}") {
                Text(
                    text = JobHuntOsFormat.dayHeading(day.date, today),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Spacing.sm).semantics { heading() },
                )
            }
            items(day.interviews, key = { it.id }) { interview ->
                InterviewCard(interview = interview, now = now, onClick = { onOpenInterview(interview.id) })
            }
        }
    }
}

/** The next seven days at a glance; a day with rounds carries a count and jumps to them. */
@Composable
private fun WeekStrip(today: LocalDate, counts: Map<LocalDate, Int>, onSelect: (LocalDate) -> Unit) {
    val locale = Locale.getDefault()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        (0L until 7L).forEach { offset ->
            val date = today.plusDays(offset)
            val count = counts[date] ?: 0
            val busy = count > 0
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            Surface(
                onClick = { onSelect(date) },
                enabled = busy,
                shape = MaterialTheme.shapes.medium,
                color = if (busy) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                // Added to the day's own text, so the dot is not the only signal.
                modifier = Modifier.weight(1f).semantics {
                    stateDescription = if (busy) JobHuntOsFormat.plural(count, "interview") else "No interviews"
                },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = Spacing.sm),
                ) {
                    Text(
                        text = weekday,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (busy) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (offset == 0L) FontWeight.Bold else FontWeight.Normal,
                        color = if (busy) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(modifier = Modifier.padding(top = 2.dp).size(6.dp)) {
                        if (busy) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(6.dp)) {}
                        }
                    }
                }
            }
        }
    }
}
