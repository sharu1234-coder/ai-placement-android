package com.aiplacementos.app.alarm

import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.ApplicationSummaryDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity.NotificationState
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import com.aiplacementos.app.domain.model.InterviewMode
import com.aiplacementos.app.domain.model.InterviewType
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The pure rules for Job Hunt OS alarms: which server records get an alarm, when it fires, and
 * whether a notification already posted still stands. No Android types, so every rule is a
 * plain JVM test (JobHuntAlarmPlannerTest).
 *
 * Times are instants (epoch millis), never wall-clock values. The server sends UTC and
 * [JobHuntTime.parse] pins it to UTC, so an alarm fires at the same instant whatever the device
 * zone is or becomes -- including across a DST change or a flight to another zone. Wall-clock
 * time appears only where a person reads it ([JobHuntNotificationContent]).
 */
object JobHuntAlarmPlanner {
    /** How long before an interview its heads-up fires. */
    const val INTERVIEW_LEAD_MILLIS: Long = 60L * 60L * 1000L

    /**
     * How late a never-notified alarm may still be posted. Covers a reminder created "now" (the
     * server allows a due time up to five minutes back for clock skew), a short reboot across
     * the due time, and Doze delaying the alarm. Anything older is not posted: a phone that was
     * off all afternoon must not fire every reminder it missed at once when it comes back, and
     * the app itself still shows the reminder as overdue.
     */
    const val CATCH_UP_MILLIS: Long = 15L * 60L * 1000L

    /** An alarm firing this much before its trigger is stale (the trigger moved later); it is
     * re-armed rather than shown. */
    const val EARLY_FIRE_TOLERANCE_MILLIS: Long = 60L * 1000L

    private const val MAX_LINE = 200

    /** The alarm a reminder needs, or null when it needs none (finished, or no due time). */
    fun fromReminder(reminder: ApplicationReminderDto): JobHuntAlarmEntity? {
        if (!reminder.isActive) return null
        val due = JobHuntTime.parseMillis(reminder.effectiveDueAt) ?: return null
        return JobHuntAlarmEntity(
            kind = JobHuntAlarmKind.REMINDER,
            remoteId = reminder.id,
            applicationId = reminder.jobApplicationId,
            triggerAtMillis = due,
            eventAtMillis = due,
            title = reminder.title.take(MAX_LINE),
            subtitle = applicationLine(reminder.application),
        )
    }

    /** The heads-up an interview needs, or null when it needs none: not upcoming (the server's
     * own judgement -- pending outcome, start still ahead) or not scheduled. */
    fun fromInterview(interview: ApplicationInterviewDto): JobHuntAlarmEntity? {
        if (!interview.isUpcoming) return null
        val start = JobHuntTime.parseMillis(interview.scheduledAt) ?: return null
        return JobHuntAlarmEntity(
            kind = JobHuntAlarmKind.INTERVIEW,
            remoteId = interview.id,
            applicationId = interview.jobApplicationId,
            triggerAtMillis = start - INTERVIEW_LEAD_MILLIS,
            eventAtMillis = start,
            title = applicationLine(interview.application),
            subtitle = interviewLine(interview),
        )
    }

    /**
     * Folds a fresh server view of an alarm into what this device already holds.
     *
     * A notification belongs to one trigger time. While the trigger is unchanged, whatever was
     * posted for it still stands (a provisional one is now confirmed, since the server has just
     * vouched for it). A new trigger -- a snooze, a reschedule, a moved interview -- starts
     * over, so the new time alerts once.
     */
    fun merge(existing: JobHuntAlarmEntity?, incoming: JobHuntAlarmEntity): JobHuntAlarmEntity {
        if (existing == null || existing.triggerAtMillis != incoming.triggerAtMillis) {
            return incoming.copy(notificationState = NotificationState.NONE)
        }
        val state = when (existing.notificationState) {
            NotificationState.PROVISIONAL -> NotificationState.SHOWN
            else -> existing.notificationState
        }
        return incoming.copy(notificationState = state)
    }

    /** Whether a notification posted for [existing]'s trigger is out of date now that the
     * alarm is [incoming] -- so it has to come down. */
    fun supersedesPostedNotification(existing: JobHuntAlarmEntity?, incoming: JobHuntAlarmEntity): Boolean =
        existing != null &&
            existing.notificationState != NotificationState.NONE &&
            existing.triggerAtMillis != incoming.triggerAtMillis

    /**
     * When to arm [alarm], or null to leave it unarmed.
     *
     * - Already notified for this trigger: never again.
     * - An interview that has started: nothing left to warn about.
     * - Trigger ahead: at the trigger.
     * - Trigger just passed (within [CATCH_UP_MILLIS]): now.
     * - Trigger long past: not at all; the app shows it as overdue instead.
     */
    fun armAt(alarm: JobHuntAlarmEntity, now: Long): Long? {
        if (alarm.notificationState != NotificationState.NONE) return null
        if (alarm.kind == JobHuntAlarmKind.INTERVIEW && alarm.eventAtMillis <= now) return null
        if (alarm.triggerAtMillis > now) return alarm.triggerAtMillis
        return if (now - alarm.triggerAtMillis <= CATCH_UP_MILLIS) now else null
    }

    /** "Backend Engineer at Acme". */
    fun applicationLine(application: ApplicationSummaryDto): String =
        "${application.roleTitle} at ${application.companyName}".take(MAX_LINE)

    /** "Round 2 · Technical · Video call". */
    fun interviewLine(interview: ApplicationInterviewDto): String =
        "Round ${interview.round} · ${InterviewType.label(interview.interviewType)} · ${InterviewMode.label(interview.mode)}"
}

/** What a posted notification says. Wall-clock times are rendered in the device zone at the
 * moment of posting, which is the only point a zone matters. */
data class JobHuntNotificationContent(val title: String, val text: String) {
    companion object {
        fun of(
            alarm: JobHuntAlarmEntity,
            zone: ZoneId = ZoneId.systemDefault(),
            locale: Locale = Locale.getDefault(),
        ): JobHuntNotificationContent = when (alarm.kind) {
            JobHuntAlarmKind.INTERVIEW -> {
                val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                    .withLocale(locale)
                    .format(java.time.Instant.ofEpochMilli(alarm.eventAtMillis).atZone(zone))
                JobHuntNotificationContent(
                    title = "Interview at $time · ${alarm.title}",
                    text = alarm.subtitle,
                )
            }
            else -> JobHuntNotificationContent(title = alarm.title, text = alarm.subtitle)
        }
    }
}
