package com.aiplacementos.app.ui.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.aiplacementos.app.ui.common.StatusPill
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.successColor

/**
 * What the student has started, paused or finished.
 *
 * A record of their own statements, not a score: there is no percentage here and no total that
 * could be read as one, because the platform cannot see how much of somebody else's page was
 * read. The count is a count of resources, and it says so.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningActivityScreen(
    onBack: () -> Unit,
    onOpenResource: (resourceId: Int, skillName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val network = networkModule()
    val viewModel: LearningActivityViewModel = viewModel(
        factory = viewModelFactory { initializer { LearningActivityViewModel(network.learningRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val filter by viewModel.stateFilter.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = { DetailTopBar(title = "My Learning", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    PROGRESS_STATES.forEach { candidate ->
                        FilterChip(
                            selected = filter == candidate,
                            onClick = { viewModel.setFilter(candidate) },
                            label = { Text(progressStateLabel(candidate)) },
                        )
                    }
                }
            }

            when (val current = state) {
                is UiState.Loading -> item {
                    LoadingState(
                        label = "Loading your learning",
                        modifier = Modifier.fillMaxWidth().height(240.dp),
                    )
                }

                is UiState.Error -> item {
                    ErrorState(
                        message = current.message,
                        icon = if (current.isNetworkError) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                        onRetry = viewModel::load,
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                    )
                }

                is UiState.Empty -> item {
                    EmptyState(
                        title = if (filter == null) "Nothing started yet" else "Nothing in this state",
                        message = if (filter == null) {
                            "Resources you open from a skill, a role or a roadmap task appear here."
                        } else {
                            "No resource of yours is ${progressStateLabel(filter!!).lowercase()} right now."
                        },
                        icon = Icons.Filled.MenuBook,
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                    )
                }

                is UiState.Success -> {
                    item {
                        Text(
                            text = resourceCountLine(current.data.total),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(current.data.entries, key = { it.resource.id }) { entry ->
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = entry.resource.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${entry.resource.skillName} \u2022 ${entry.resource.provider}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                StatusPill(
                                    label = progressStateLabel(entry.progress.state),
                                    color = if (entry.progress.state == PROGRESS_COMPLETED) {
                                        successColor()
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                )
                            }
                            // The one date worth showing, and only when the student's own
                            // action produced it. Nothing here is derived or estimated.
                            formatVerificationDate(entry.progress.completedAt)?.let { on ->
                                Text(
                                    text = "You marked this completed on $on.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = Spacing.xs),
                                )
                            }
                            SecondaryButton(
                                text = "View resources for this skill",
                                onClick = { onOpenResource(entry.resource.id, entry.resource.skillName) },
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(Spacing.xl)) }
        }
    }
}

/** Resources, never a percentage -- the count is of things the student touched, and says so. */
internal fun resourceCountLine(total: Int): String =
    if (total == 1) "1 resource you have started" else "$total resources you have started"
