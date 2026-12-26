package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.data.remote.CurrentPipelineDto
import com.aiplacementos.app.data.remote.HistoricalAnalyticsDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.RateMetricDto
import com.aiplacementos.app.data.remote.SourcePerformanceDto
import com.aiplacementos.app.domain.model.ApplicationSource
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.humanize
import com.aiplacementos.app.ui.common.AccentCard
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.FilterChipRow
import com.aiplacementos.app.ui.common.MetricBar
import com.aiplacementos.app.ui.common.SectionHeader
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.StatTile
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.successColor
import com.aiplacementos.app.ui.theme.warningColor
import java.time.ZoneId

@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val network = networkModule()
    val viewModel: InsightsViewModel = viewModel(
        factory = viewModelFactory { initializer { InsightsViewModel(network.jobApplicationsRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val notice = (state as? InsightsUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = {
            DetailTopBar(title = "Insights", onBack = onBack, actions = {
                IconButton(onClick = viewModel::load) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            val periods = InsightsPeriod.entries
            FilterChipRow(
                options = periods.map { it.label },
                selected = state.period.label,
                onSelect = { label -> periods.firstOrNull { it.label == label }?.let(viewModel::selectPeriod) },
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
            when (val current = state) {
                is InsightsUiState.Loading ->
                    SkeletonList(count = 3, modifier = Modifier.fillMaxSize().padding(Spacing.md))
                is InsightsUiState.Error -> ErrorState(
                    message = current.message,
                    icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                    onRetry = viewModel::load,
                )
                is InsightsUiState.Ready -> {
                    if (current.refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    InsightsContent(current.analytics)
                }
            }
        }
    }
}

@Composable
internal fun InsightsContent(analytics: ApplicationAnalyticsDto) {
    val historical = analytics.historical
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        PeriodCaption(analytics)
        if (historical.isSmallSample) {
            AccentCard(accent = warningColor(), containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                Text("Early signal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = historical.sampleNote
                        ?: "Fewer than 10 applications are counted, so these rates can still change a lot.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        HistoricalCard(historical)
        if (historical.bySource.isNotEmpty()) {
            SectionHeader(title = "By where you found the role")
            historical.bySource.forEach { SourceCard(it, historical.isSmallSample) }
        }
        CurrentPipelineCard(analytics.currentPipeline)
        Definitions(analytics.definitions)
    }
}

@Composable
private fun PeriodCaption(analytics: ApplicationAnalyticsDto) {
    val zone = remember { ZoneId.systemDefault() }
    val start = JobHuntTime.parse(analytics.period.start)
    val end = JobHuntTime.parse(analytics.period.end)
    if (start != null && end != null) {
        Text(
            text = "Applications sent from ${JobHuntOsFormat.date(start, zone)} to ${JobHuntOsFormat.date(end, zone)}. " +
                "Replies that came later still count.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoricalCard(historical: HistoricalAnalyticsDto) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        StatTile(label = "Sent", value = historical.applicationsSubmitted.toString(), modifier = Modifier.weight(1f))
        StatTile(label = "Counted", value = historical.eligibleApplications.toString(), modifier = Modifier.weight(1f))
    }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            RateBar("Response rate", historical.responseRate, MaterialTheme.colorScheme.primary)
            RateBar("Interview conversion", historical.interviewConversion, MaterialTheme.colorScheme.secondary)
            RateBar("Offer rate", historical.offerRate, successColor())
            val wait = historical.meanTimeToFirstResponse
            MetricBar(
                label = "Average wait for a first reply",
                valueText = JobHuntOsFormat.meanWait(wait),
                percent = null,
                trailing = if (wait.sampleSize == 0) {
                    "No replies yet in this period"
                } else {
                    "Across ${JobHuntOsFormat.plural(wait.sampleSize, "response")}"
                },
            )
        }
        if (historical.withdrawnBeforeResponse > 0) {
            Text(
                text = "${JobHuntOsFormat.plural(historical.withdrawnBeforeResponse, "application")} withdrawn before a reply " +
                    "${if (historical.withdrawnBeforeResponse == 1) "isn't" else "aren't"} counted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}

@Composable
private fun RateBar(label: String, metric: RateMetricDto, color: Color) {
    MetricBar(
        label = label,
        valueText = JobHuntOsFormat.rate(metric),
        percent = InsightsViewModel.percent(metric.rate),
        color = color,
        trailing = if (metric.denominator == 0) "Nothing to measure yet" else JobHuntOsFormat.fraction(metric),
    )
}

@Composable
private fun SourceCard(source: SourcePerformanceDto, smallSample: Boolean) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Text(ApplicationSource.label(source.source), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            text = "${JobHuntOsFormat.plural(source.applicationsSubmitted, "application")} sent" +
                if (smallSample) " · early signal" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            RateBar("Response rate", source.responseRate, MaterialTheme.colorScheme.primary)
            RateBar("Interview conversion", source.interviewConversion, MaterialTheme.colorScheme.secondary)
            RateBar("Offer rate", source.offerRate, successColor())
        }
    }
}

/** Where every application stands today -- deliberately set apart from the period's cohort. */
@Composable
private fun CurrentPipelineCard(pipeline: CurrentPipelineDto) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = "Where things stand now",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Every application you're tracking, whatever the period above.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                StatTile(label = "Tracked", value = pipeline.totalApplications.toString(), modifier = Modifier.weight(1f))
                StatTile(label = "Still open", value = pipeline.activeApplications.toString(), modifier = Modifier.weight(1f))
            }
            val total = pipeline.totalApplications
            pipeline.statusDistribution.filter { it.count > 0 }.forEach { entry ->
                MetricBar(
                    label = ApplicationStatus.label(entry.status),
                    valueText = entry.count.toString(),
                    percent = if (total > 0) entry.count * 100 / total else null,
                    color = applicationStatusColor(entry.status),
                )
            }
        }
    }
}

/** The server's own definitions, shown word for word. */
@Composable
private fun Definitions(definitions: Map<String, String>) {
    if (definitions.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide how these are counted" else "How these are counted")
    }
    if (expanded) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                definitions.forEach { (key, text) ->
                    Column {
                        Text(humanize(key), style = MaterialTheme.typography.labelLarge)
                        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
