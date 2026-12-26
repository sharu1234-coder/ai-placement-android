package com.aiplacementos.app.fakes

import com.aiplacementos.app.alarm.JobHuntAlarmArmer
import com.aiplacementos.app.alarm.JobHuntAlarmUpdates
import com.aiplacementos.app.alarm.JobHuntNotice
import com.aiplacementos.app.alarm.JobHuntNotifier
import com.aiplacementos.app.alarm.JobHuntSyncScheduler
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.database.dao.JobHuntAlarmDao
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity

/** An in-memory job_hunt_alarms table keyed like the real one: (kind, remoteId). */
class FakeJobHuntAlarmDao : JobHuntAlarmDao {
    val rows = linkedMapOf<Pair<String, Int>, JobHuntAlarmEntity>()

    override suspend fun getAll(): List<JobHuntAlarmEntity> = rows.values.toList()
    override suspend fun get(kind: String, remoteId: Int): JobHuntAlarmEntity? = rows[kind to remoteId]
    override suspend fun upsert(alarm: JobHuntAlarmEntity) {
        rows[alarm.kind to alarm.remoteId] = alarm
    }
    override suspend fun delete(kind: String, remoteId: Int) {
        rows.remove(kind to remoteId)
    }
    override suspend fun deleteAll() {
        rows.clear()
    }
}

/** What AlarmManager would hold: one pending alarm per (kind, remoteId). */
class RecordingArmer : JobHuntAlarmArmer {
    val armed = linkedMapOf<Pair<String, Int>, Long>()
    val cancelled = mutableListOf<Pair<String, Int>>()

    override fun armJobHuntAlarm(kind: String, remoteId: Int, triggerAtMillis: Long) {
        armed[kind to remoteId] = triggerAtMillis
    }

    override fun cancelJobHuntAlarm(kind: String, remoteId: Int) {
        armed.remove(kind to remoteId)
        cancelled += kind to remoteId
    }
}

/** What the notification shade would hold. */
class RecordingNotifier : JobHuntNotifier {
    val posted = linkedMapOf<Pair<String, Int>, Pair<JobHuntAlarmEntity, JobHuntNotice>>()
    val shown = mutableListOf<Pair<JobHuntAlarmEntity, JobHuntNotice>>()
    val confirmed = mutableListOf<JobHuntAlarmEntity>()
    val retracted = mutableListOf<Pair<String, Int>>()

    override fun show(alarm: JobHuntAlarmEntity, notice: JobHuntNotice) {
        shown += alarm to notice
        posted[alarm.kind to alarm.remoteId] = alarm to notice
    }

    override fun confirm(alarm: JobHuntAlarmEntity) {
        confirmed += alarm
        if (posted.containsKey(alarm.kind to alarm.remoteId)) {
            posted[alarm.kind to alarm.remoteId] = alarm to JobHuntNotice.CONFIRMED
        }
    }

    override fun retract(kind: String, remoteId: Int) {
        retracted += kind to remoteId
        posted.remove(kind to remoteId)
    }
}

class CountingSyncScheduler : JobHuntSyncScheduler {
    var scheduled = 0
    override fun scheduleSync() {
        scheduled++
    }
}

/** Records what a screen told the alarm layer after a server-accepted change. */
class FakeJobHuntAlarmUpdates : JobHuntAlarmUpdates {
    val savedReminders = mutableListOf<ApplicationReminderDto>()
    val deletedReminders = mutableListOf<Int>()
    val savedInterviews = mutableListOf<ApplicationInterviewDto>()
    val deletedInterviews = mutableListOf<Int>()
    val deletedApplications = mutableListOf<JobApplicationDeleteResultDto>()
    val reconcileRequests = mutableListOf<Boolean>()

    override suspend fun onReminderSaved(reminder: ApplicationReminderDto) {
        savedReminders += reminder
    }
    override suspend fun onReminderDeleted(reminderId: Int) {
        deletedReminders += reminderId
    }
    override suspend fun onInterviewSaved(interview: ApplicationInterviewDto) {
        savedInterviews += interview
    }
    override suspend fun onInterviewDeleted(interviewId: Int) {
        deletedInterviews += interviewId
    }
    override suspend fun onApplicationDeleted(result: JobApplicationDeleteResultDto) {
        deletedApplications += result
    }
    override fun requestReconcile(force: Boolean) {
        reconcileRequests += force
    }
}
