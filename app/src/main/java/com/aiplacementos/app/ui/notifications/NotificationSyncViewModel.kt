package com.aiplacementos.app.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.data.remote.PendingNotificationDto
import com.aiplacementos.app.domain.repository.NotificationRepository
import com.aiplacementos.app.domain.repository.NotificationSyncRepository
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Feed kinds that only tell this device to reconcile its Job Hunt alarms. */
internal val JOB_HUNT_SYNC_SIGNALS = setOf("reminder_created", "reminder_completed", "reminder_cancelled")

private fun parseReceivedAt(createdAt: String): Long = try {
    OffsetDateTime.parse(createdAt).toInstant().toEpochMilli()
} catch (e: DateTimeParseException) {
    System.currentTimeMillis()
}

/**
 * Stands in for a backend push-send path that doesn't exist yet (see notification_service's
 * module docstring) -- polls GET /notifications/pending on every resume, records each event
 * into the same local Room feed the real FCM receiver writes to, then acks them so they're
 * never re-delivered. Deliberately does NOT post the system tray notification itself (that
 * needs a Context, which a ViewModel shouldn't hold) -- [newlySynced] exposes what was just
 * synced so the composable layer can do that, then call [consumed] to clear it.
 */
class NotificationSyncViewModel(
    private val notificationSyncRepository: NotificationSyncRepository,
    private val notificationRepository: NotificationRepository,
    private val jobHuntAlarms: JobHuntAlarmUpdates = JobHuntAlarmUpdates.None,
) : ViewModel() {
    private val _newlySynced = MutableStateFlow<List<PendingNotificationDto>>(emptyList())
    val newlySynced: StateFlow<List<PendingNotificationDto>> = _newlySynced.asStateFlow()

    fun sync() {
        viewModelScope.launch {
            val pending = runCatching { notificationSyncRepository.getPending() }.getOrDefault(emptyList())
            if (pending.isEmpty()) return@launch

            // Job Hunt OS reminder events are sync signals, not news (docs/JOB_HUNT_OS_API.md,
            // "Notification feed"): the student just did the thing on some device, and the
            // feed's delivery flag is shared by every device, so it cannot be relied on to
            // reach this one anyway. They are acknowledged with the rest so they are not
            // fetched again, kept out of the inbox and the tray, and turned into a reconcile,
            // which is what actually brings this device's alarms up to date.
            val (signals, news) = pending.partition { it.kind in JOB_HUNT_SYNC_SIGNALS }

            news.forEach { notificationRepository.record(it.title, it.body, parseReceivedAt(it.createdAt)) }
            // Best-effort ack -- if this fails, the same events are simply fetched again next
            // resume; record() above is itself idempotent-safe to call twice (a duplicate local
            // row is a minor cosmetic issue, never a correctness one), so a failed ack here
            // never loses a notification.
            runCatching { notificationSyncRepository.acknowledge(pending.map { it.id }) }

            if (signals.isNotEmpty()) jobHuntAlarms.requestReconcile(force = true)
            if (news.isNotEmpty()) _newlySynced.value = news
        }
    }

    fun consumed() {
        _newlySynced.value = emptyList()
    }
}
