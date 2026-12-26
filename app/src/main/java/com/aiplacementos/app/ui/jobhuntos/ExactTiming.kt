package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.aiplacementos.app.alarm.ExactTimingAccess
import com.aiplacementos.app.ui.common.AccentCard
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.warningColor

/**
 * Says that Job Hunt alerts may arrive late, and offers the fix. Shown above scheduled
 * reminders and interview rounds only -- [ExactTimingAccess] says when, and why.
 *
 * A caution card in the same form as Insights' "Early signal", not a dialog: nothing has gone
 * wrong yet, and the student can carry on without answering it.
 */
@Composable
internal fun ExactTimingNotice(onAllow: () -> Unit, modifier: Modifier = Modifier) {
    AccentCard(
        modifier = modifier.fillMaxWidth(),
        accent = warningColor(),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = "Alerts may arrive up to an hour late",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            // Names the toggle the system page shows, so the student knows what to switch on.
            text = "Android can delay reminders and interview heads-ups unless this app is " +
                "allowed to set alarms and reminders.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onAllow) { Text("Allow exact timing") }
    }
}

/** Whether a screen should show [ExactTimingNotice] for what it has scheduled, and how to ask. */
internal class ExactTimingState(private val allowed: Boolean, val request: () -> Unit) {
    fun offerFor(hasScheduled: Boolean): Boolean =
        ExactTimingAccess.shouldOffer(allowed = allowed, hasScheduled = hasScheduled)
}

/**
 * Re-checks the access on every resume -- which is how a grant made on the system page is
 * noticed, and re-armed at once by [ExactTimingAccess.refresh] -- and opens that page when the
 * student asks.
 */
@Composable
internal fun rememberExactTiming(): ExactTimingState {
    val network = networkModule()
    val context = LocalContext.current
    val access = remember(network) {
        ExactTimingAccess(network.alarmScheduler::canScheduleExactAlarms, network.jobHuntAlarmSync)
    }
    var allowed by remember(access) { mutableStateOf(access.allowed) }
    LifecycleResumeEffect(access) {
        allowed = access.refresh()
        onPauseOrDispose {}
    }
    return ExactTimingState(allowed) {
        context.startActivity(network.alarmScheduler.requestExactAlarmPermissionIntent())
    }
}
