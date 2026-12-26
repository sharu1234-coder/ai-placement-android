package com.aiplacementos.app.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aiplacementos.app.MainActivity
import com.aiplacementos.app.R
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import com.aiplacementos.app.navigation.JobHuntDeepLinks

/**
 * Posts and retracts Job Hunt OS notifications: a reminder falling due (with Done and Snooze
 * actions) and the heads-up before an interview.
 *
 * Its own channel, so a student can silence these without silencing everything else, or the
 * other way round, from system settings. They are not subject to the in-app push mute
 * (NotificationPreferences): that switch is about events the server noticed, while these are
 * alerts the student set for themselves -- the same reason the Placement Alarm ignores it.
 *
 * Each notification is addressed by tag (the kind) and id (the server id), so it can be
 * replaced or retracted later -- by a reconcile that finds the reminder finished elsewhere, by
 * a provisional notification failing its re-check, or by the student acting on it.
 */
class JobHuntNotifications(context: Context) : JobHuntNotifier {
    private val context: Context = context.applicationContext

    override fun show(alarm: JobHuntAlarmEntity, notice: JobHuntNotice) {
        if (!canPost()) return
        ensureChannel()
        val content = JobHuntNotificationContent.of(alarm)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.text))
            .setCategory(
                if (alarm.kind == JobHuntAlarmKind.REMINDER) NotificationCompat.CATEGORY_REMINDER
                else NotificationCompat.CATEGORY_EVENT,
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(alarm.eventAtMillis)
            .setShowWhen(true)
            .setAutoCancel(true)
            // A confirmation or a retry note replaces the notification in place; it must not
            // ring a second time for the same reminder.
            .setOnlyAlertOnce(true)
            .setContentIntent(openApplication(alarm))
        when (notice) {
            JobHuntNotice.CONFIRMED -> Unit
            JobHuntNotice.PROVISIONAL -> builder.setSubText("Offline · not yet confirmed")
            JobHuntNotice.ACTION_FAILED -> builder.setSubText("Couldn't update · try again")
        }
        if (alarm.kind == JobHuntAlarmKind.REMINDER) {
            builder.addAction(0, "Done", reminderAction(JobHuntReminderActionReceiver.ACTION_COMPLETE, alarm.remoteId))
            builder.addAction(0, "Snooze 1 hour", reminderAction(JobHuntReminderActionReceiver.ACTION_SNOOZE, alarm.remoteId))
        }
        try {
            NotificationManagerCompat.from(context).notify(tagFor(alarm.kind), alarm.remoteId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked between the check above and this call. Nothing to show then.
        }
    }

    override fun confirm(alarm: JobHuntAlarmEntity) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val stillShowing = manager.activeNotifications.any { it.tag == tagFor(alarm.kind) && it.id == alarm.remoteId }
        if (stillShowing) show(alarm, JobHuntNotice.CONFIRMED)
    }

    override fun retract(kind: String, remoteId: Int) {
        NotificationManagerCompat.from(context).cancel(tagFor(kind), remoteId)
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Job Hunt reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminders and interview heads-ups you set in Job Hunt."
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Opens the application the alarm belongs to. One PendingIntent per alarm -- the request
     * code is the server id and the action names the kind, so reminder 5 and interview 5 never
     * overwrite each other's target. */
    private fun openApplication(alarm: JobHuntAlarmEntity): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = if (alarm.kind == JobHuntAlarmKind.INTERVIEW) {
                JobHuntDeepLinks.ACTION_OPEN_FROM_INTERVIEW
            } else {
                JobHuntDeepLinks.ACTION_OPEN_FROM_REMINDER
            }
            putExtra(JobHuntDeepLinks.EXTRA_APPLICATION_ID, alarm.applicationId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            alarm.remoteId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun reminderAction(action: String, reminderId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            reminderId,
            Intent(context, JobHuntReminderActionReceiver::class.java).apply {
                this.action = action
                putExtra(JobHuntReminderActionReceiver.EXTRA_REMINDER_ID, reminderId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_ID = "job_hunt_reminders"

        fun tagFor(kind: String): String = "job-hunt-$kind"
    }
}
