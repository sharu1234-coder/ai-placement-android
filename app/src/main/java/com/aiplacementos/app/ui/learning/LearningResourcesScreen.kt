package com.aiplacementos.app.ui.learning

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.EmptyState
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.LoadingState
import com.aiplacementos.app.ui.common.SecondaryButton
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Elevation
import com.aiplacementos.app.ui.theme.Spacing

/**
 * M5.2 -- verified learning resources for a skill, a target role, or a roadmap task.
 *
 * One screen for all three scopes, reached from wherever the student noticed the gap: the
 * roadmap task they are on, a skill on their career path, or the bottleneck Career Strategy
 * named. It adds no career engine and computes no readiness of its own -- every number and
 * every reason on it came from the server that already owns those judgements.
 */
@Composable
fun LearningResourcesScreen(
    scope: LearningScope,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val network = networkModule()
    val viewModel: LearningResourcesViewModel = viewModel(
        // Keyed on the scope. Each route already has its own back-stack entry and so its own
        // ViewModelStore, which is what actually separates one skill from the next; the key is
        // belt-and-braces for any future caller that hosts two scopes under one entry.
        key = scope.toString(),
        factory = viewModelFactory {
            initializer { LearningResourcesViewModel(scope, network.learningRepository) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busyResourceIds.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(actionMessage) {
        actionMessage?.let {
            snackbar.showSnackbar(it)
            viewModel.clearActionMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { DetailTopBar(title = "Learning Resources", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            is UiState.Loading -> LoadingState(
                label = "Finding resources",
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            is UiState.Error -> ErrorState(
                message = current.message,
                icon = if (current.isNetworkError) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                onRetry = viewModel::load,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            // Not a failure and not the student's fault: nothing has been curated for this
            // skill yet, and saying so plainly beats an invented suggestion.
            is UiState.Empty -> EmptyState(
                title = "No resources yet",
                message = "Nothing has been curated for this yet. " +
                    "TALVIORA AI only lists resources a maintainer has reviewed, " +
                    "so this stays empty rather than guessing.",
                icon = Icons.Filled.MenuBook,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            is UiState.Success -> ResourceList(
                data = current.data,
                busyResourceIds = busy,
                onOpen = { url, resourceId ->
                    // The publisher's own page, in the student's own browser. The open is
                    // recorded only once the browser has actually taken it -- recording an
                    // open that never happened is a small lie the student can see.
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                        viewModel.onResourceOpened(resourceId)
                    } catch (_: ActivityNotFoundException) {
                        viewModel.reportNoBrowser()
                    }
                },
                onSetProgress = viewModel::setProgress,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@Composable
private fun ResourceList(
    data: LearningResourcesData,
    busyResourceIds: Set<Int>,
    onOpen: (url: String, resourceId: Int) -> Unit,
    onSetProgress: (resourceId: Int, state: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item {
            Text(
                text = data.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            data.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }

        // Shown in roadmap-task scope only, and it is the sentence that keeps the two features
        // honestly separate: reading something here is not the same as finishing the task.
        if (data.roadmapTaskId != null) {
            item {
                AppCard(elevation = Elevation.level0, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "Connected to your roadmap", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "These resources support this task. Opening one records that you " +
                            "opened it -- it does not mark the task done. You decide that on the " +
                            "task itself.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }
        }

        if (data.recommendations.isEmpty()) {
            item {
                AppCard(elevation = Elevation.level0, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "Nothing curated yet", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "No reviewed resource covers this yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }
        }

        items(data.recommendations, key = { it.resource.id }) { recommendation ->
            LearningResourceCard(
                resource = recommendation.resource,
                reasons = recommendation.reasons,
                progress = recommendation.progress,
                basis = recommendation.basis,
                isBusy = recommendation.resource.id in busyResourceIds,
                onOpen = { onOpen(recommendation.resource.url, recommendation.resource.id) },
                onSetProgress = { next -> onSetProgress(recommendation.resource.id, next) },
            )
        }

        // Requirements the catalogue does not cover, named rather than quietly dropped. A list
        // that looks complete while missing half the role is the failure this prevents.
        if (data.unresourcedSkills.isNotEmpty()) {
            item {
                AppCard(elevation = Elevation.level0, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Not covered yet",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "These requirements have no reviewed resource in the catalogue " +
                            "yet, so none is suggested for them:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                    data.unresourcedSkills.forEach { skill ->
                        Text(
                            text = "\u2022 $skill",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(Spacing.xl)) }
    }
}

/** A row that sends the student to the resources for one skill. Used by the screens that name a
 * skill but do not own this feature -- the roadmap task, the career-path skill, the strategy
 * bottleneck -- so each of them links in rather than growing a copy of this list. */
@Composable
fun LearningResourcesEntryCard(
    skillName: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Text(text = "Learn this skill", style = MaterialTheme.typography.titleSmall)
        Text(
            text = "Reviewed documentation, tutorials and practice for $skillName.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        SecondaryButton(
            text = "Find learning resources",
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
        )
    }
}
