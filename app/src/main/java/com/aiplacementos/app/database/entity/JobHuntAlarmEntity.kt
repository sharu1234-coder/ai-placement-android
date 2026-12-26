package com.aiplacementos.app.database.entity

import androidx.room.Entity

/**
 * One locally armed Job Hunt OS alarm: an application reminder, or the heads-up before an
 * interview. A sibling of [AlarmConfigEntity] in the same database rather than a reuse of it:
 * a placement alarm is a repeating wall-clock time owned by the device, while this is a single
 * instant owned by the server and only mirrored here, so the two share no columns that mean the
 * same thing.
 *
 * The server stays the source of truth -- this row exists so an alarm can be re-armed after a
 * reboot without a network round trip, and so reconciliation can tell what is armed now. Every
 * row is replaceable from GET /job-applications/reminders/active and /interviews/upcoming.
 *
 * Holds the minimum needed to show the notification offline (a title and one line of context),
 * and is purged with the rest of the local data on logout and account deletion.
 */
@Entity(tableName = "job_hunt_alarms", primaryKeys = ["kind", "remoteId"])
data class JobHuntAlarmEntity(
    /** [JobHuntAlarmKind.REMINDER] or [JobHuntAlarmKind.INTERVIEW]. */
    val kind: String,
    /** The server's reminder or interview id. */
    val remoteId: Int,
    val applicationId: Int,
    /** When the alarm fires, epoch millis. */
    val triggerAtMillis: Long,
    /** The moment the alarm is about: a reminder's due time, an interview's start. */
    val eventAtMillis: Long,
    val title: String,
    /** "Backend Engineer at Acme". */
    val subtitle: String,
    /** Whether a notification for this trigger time has been posted: [NotificationState]. */
    val notificationState: String = NotificationState.NONE,
) {
    object NotificationState {
        const val NONE = "none"
        const val SHOWN = "shown"

        /** Shown while the server could not be reached; retracted if the reminder turns out to
         * be gone once it can. */
        const val PROVISIONAL = "provisional"
    }
}

object JobHuntAlarmKind {
    const val REMINDER = "reminder"
    const val INTERVIEW = "interview"
}
