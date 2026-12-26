package com.aiplacementos.app.alarm

import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity

/*
 * The Android edges of the Job Hunt OS alarm runtime, as interfaces. JobHuntAlarmSync holds the
 * logic and talks only to these, so the whole runtime -- reconcile, fire-time validation,
 * provisional notifications and their retraction -- runs as plain JVM tests with fakes. The
 * implementations are thin: AlarmScheduler (AlarmManager), JobHuntNotifications
 * (NotificationManager) and WorkManagerJobHuntSyncScheduler (WorkManager).
 */

/** Arms and disarms one alarm per (kind, remote id). Arming again replaces the earlier time. */
interface JobHuntAlarmArmer {
    fun armJobHuntAlarm(kind: String, remoteId: Int, triggerAtMillis: Long)
    fun cancelJobHuntAlarm(kind: String, remoteId: Int)
}

enum class JobHuntNotice {
    /** The server confirmed it. */
    CONFIRMED,

    /** Posted while the server could not be reached; retracted later if it turns out gone. */
    PROVISIONAL,

    /** A notification action (complete, snooze) could not reach the server; re-posted so the
     * student can try again, with a line saying why. */
    ACTION_FAILED,
}

interface JobHuntNotifier {
    fun show(alarm: JobHuntAlarmEntity, notice: JobHuntNotice)

    /** Re-posts a provisional notification as confirmed, but only if it is still on screen: a
     * student who already swiped it away must not have it brought back. */
    fun confirm(alarm: JobHuntAlarmEntity)

    fun retract(kind: String, remoteId: Int)
}

/** Runs JobHuntAlarmSync.reconcile in the background once a network is available. */
interface JobHuntSyncScheduler {
    fun scheduleSync()
}

/**
 * What the Job Hunt screens tell the alarm runtime after the server accepted a change, so the
 * device's alarms follow immediately instead of at the next reconcile. Always called with the
 * server's response, never with what the student typed: the server's view is the one alarms
 * arm from.
 */
interface JobHuntAlarmUpdates {
    suspend fun onReminderSaved(reminder: ApplicationReminderDto)
    suspend fun onReminderDeleted(reminderId: Int)
    suspend fun onInterviewSaved(interview: ApplicationInterviewDto)
    suspend fun onInterviewDeleted(interviewId: Int)
    suspend fun onApplicationDeleted(result: JobApplicationDeleteResultDto)

    /** Ask for a reconcile soon (feed event, app resume). Never blocks the caller. */
    fun requestReconcile(force: Boolean = false)

    /** For screens and tests that need no alarm side effects. */
    object None : JobHuntAlarmUpdates {
        override suspend fun onReminderSaved(reminder: ApplicationReminderDto) = Unit
        override suspend fun onReminderDeleted(reminderId: Int) = Unit
        override suspend fun onInterviewSaved(interview: ApplicationInterviewDto) = Unit
        override suspend fun onInterviewDeleted(interviewId: Int) = Unit
        override suspend fun onApplicationDeleted(result: JobApplicationDeleteResultDto) = Unit
        override fun requestReconcile(force: Boolean) = Unit
    }
}
