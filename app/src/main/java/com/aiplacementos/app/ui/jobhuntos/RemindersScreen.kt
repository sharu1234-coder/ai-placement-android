package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.ui.common.ConfirmationDialog
import com.aiplacementos.app.ui.common.DetailTopBar
import com.aiplacementos.app.ui.common.EmptyState
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.SectionHeader
import com.aiplacementos.app.ui.common.SkeletonList
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId

@Composable
fun RemindersScreen(
    onBack: () -> Unit,
    onOpenApplication: (Int) -> Unit,
    onEditReminder: (applicationId: Int, reminderId: Int) -> Unit,
) {
    val network = networkModule()
    val viewModel: RemindersViewModel = viewModel(
        factory = viewModelFactory {
            initializer { RemindersViewModel(network.jobApplicationsRepository, network.jobHuntAlarmSync) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var snoozing by rememberSaveable { mutableStateOf<Int?>(null) }
    var cancelling by rememberSaveable { mutableStateOf<Int?>(null) }
    val exactTiming = rememberExactTiming()

    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val notice = (state as? RemindersUiState.Ready)?.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = { DetailTopBar(title = "Reminders", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            RemindersUiState.Loading ->
                SkeletonList(count = 4, modifier = Modifier.fillMaxSize().padding(padding).padding(Spacing.md))
            is RemindersUiState.Error -> ErrorState(
                message = current.message,
                icon = if (current.isOffline) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                modifier = Modifier.padding(padding),
                onRetry = viewModel::load,
            )
            is RemindersUiState.Ready -> Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (current.refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (current.reminders.isEmpty()) {
                    EmptyState(
                        title = "No reminders",
                        message = "Add one from an application to be nudged when it's time to follow up or meet a deadline.",
                        icon = Icons.Filled.AlarmOn,
                    )
                } else {
                    val zone = remember { ZoneId.systemDefault() }
                    val now = remember(current.reminders) { Instant.now() }
                    val groups = remember(current.reminders) { RemindersViewModel.group(current.reminders, now, zone) }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        if (exactTiming.offerFor(hasScheduled = current.reminders.any { it.isActive })) {
                            item(key = "exact-timing") { ExactTimingNotice(onAllow = exactTiming.request) }
                        }
                        groups.forEach { group ->
                            item(key = "header-${group.title}") {
                                SectionHeader(title = group.title, supporting = "${group.reminders.size}")
                            }
                            items(group.reminders, key = { it.id }) { reminder ->
                                ReminderCard(
                                    reminder = reminder,
                                    now = now,
                                    busy = reminder.id in current.busy,
                                    onOpen = { onOpenApplication(reminder.jobApplicationId) },
                                    onComplete = { viewModel.complete(reminder.id) },
                                    onSnooze = { snoozing = reminder.id },
                                    onEdit = { onEditReminder(reminder.jobApplicationId, reminder.id) },
                                    onCancel = { cancelling = reminder.id },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    snoozing?.let { reminderId ->
        SnoozeDialog(
            onSnooze = { choice ->
                viewModel.snooze(reminderId, choice)
                snoozing = null
            },
            onDismiss = { snoozing = null },
        )
    }
    cancelling?.let { reminderId ->
        ConfirmationDialog(
            title = "Cancel this reminder?",
            message = "It stays in the application's history as cancelled, and won't alert you.",
            confirmText = "Cancel reminder",
            dismissText = "Keep it",
            onConfirm = {
                viewModel.cancel(reminderId)
                cancelling = null
            },
            onDismiss = { cancelling = null },
        )
    }
}
