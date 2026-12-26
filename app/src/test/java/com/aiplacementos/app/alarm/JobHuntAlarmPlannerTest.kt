package com.aiplacementos.app.alarm

import com.aiplacementos.app.database.entity.JobHuntAlarmEntity.NotificationState
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobHuntAlarmPlannerTest {
    private val now = NOW.toEpochMilli()
    private val minute = 60_000L

    @Test
    fun `an active reminder alarms at its effective due time`() {
        val due = NOW.plusSeconds(3_600)
        val alarm = JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder(id = 11, dueAt = due))!!
        assertEquals(JobHuntAlarmKind.REMINDER, alarm.kind)
        assertEquals(11, alarm.remoteId)
        assertEquals(7, alarm.applicationId)
        assertEquals(due.toEpochMilli(), alarm.triggerAtMillis)
        assertEquals(due.toEpochMilli(), alarm.eventAtMillis)
        assertEquals("Follow up with Acme", alarm.title)
        assertEquals("Backend Engineer at Acme", alarm.subtitle)
        assertEquals(NotificationState.NONE, alarm.notificationState)
    }

    @Test
    fun `a snoozed reminder alarms at its snooze end, not its original due time`() {
        val until = NOW.plusSeconds(7_200)
        val alarm = JobHuntAlarmPlanner.fromReminder(
            JobHuntFixtures.reminder(status = "snoozed", dueAt = NOW.minusSeconds(600), snoozedUntil = until),
        )!!
        assertEquals(until.toEpochMilli(), alarm.triggerAtMillis)
    }

    @Test
    fun `finished reminders need no alarm`() {
        assertNull(JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder(status = "completed")))
        assertNull(JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder(status = "cancelled")))
    }

    @Test
    fun `an upcoming interview alarms an hour before it starts`() {
        val start = NOW.plusSeconds(86_400)
        val alarm = JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(id = 21, round = 2, scheduledAt = start))!!
        assertEquals(JobHuntAlarmKind.INTERVIEW, alarm.kind)
        assertEquals(start.toEpochMilli() - JobHuntAlarmPlanner.INTERVIEW_LEAD_MILLIS, alarm.triggerAtMillis)
        assertEquals(start.toEpochMilli(), alarm.eventAtMillis)
        assertEquals("Backend Engineer at Acme", alarm.title)
        assertEquals("Round 2 · Technical · Video call", alarm.subtitle)
    }

    @Test
    fun `interviews the server does not call upcoming need no alarm`() {
        assertNull(JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(outcome = "cancelled")))
        assertNull(JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(scheduledAt = null)))
        assertNull(JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(scheduledAt = NOW.minusSeconds(60))))
    }

    @Test
    fun `merge keeps what was posted while the trigger is unchanged and confirms a provisional post`() {
        val incoming = JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder())!!
        val shown = incoming.copy(notificationState = NotificationState.SHOWN)
        val provisional = incoming.copy(notificationState = NotificationState.PROVISIONAL)
        assertEquals(NotificationState.SHOWN, JobHuntAlarmPlanner.merge(shown, incoming).notificationState)
        assertEquals(NotificationState.SHOWN, JobHuntAlarmPlanner.merge(provisional, incoming).notificationState)
        assertEquals(NotificationState.NONE, JobHuntAlarmPlanner.merge(null, incoming).notificationState)
    }

    @Test
    fun `merge starts over when the trigger moved, so the new time alerts once`() {
        val old = JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder())!!.copy(notificationState = NotificationState.SHOWN)
        val moved = old.copy(triggerAtMillis = old.triggerAtMillis + 30 * minute, notificationState = NotificationState.NONE)
        val merged = JobHuntAlarmPlanner.merge(old, moved)
        assertEquals(NotificationState.NONE, merged.notificationState)
        assertEquals(moved.triggerAtMillis, merged.triggerAtMillis)
        assertTrue(JobHuntAlarmPlanner.supersedesPostedNotification(old, moved))
        assertFalse(JobHuntAlarmPlanner.supersedesPostedNotification(old, old))
        assertFalse(JobHuntAlarmPlanner.supersedesPostedNotification(null, moved))
    }

    @Test
    fun `armAt arms ahead, catches up a just-missed trigger, and drops a long-missed one`() {
        val base = JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder())!!
        assertEquals(now + 10 * minute, JobHuntAlarmPlanner.armAt(base.copy(triggerAtMillis = now + 10 * minute), now))
        assertEquals(now, JobHuntAlarmPlanner.armAt(base.copy(triggerAtMillis = now - 5 * minute), now))
        assertEquals(now, JobHuntAlarmPlanner.armAt(base.copy(triggerAtMillis = now - JobHuntAlarmPlanner.CATCH_UP_MILLIS), now))
        assertNull(JobHuntAlarmPlanner.armAt(base.copy(triggerAtMillis = now - JobHuntAlarmPlanner.CATCH_UP_MILLIS - 1), now))
    }

    @Test
    fun `armAt never re-arms an alarm already notified for this trigger`() {
        val base = JobHuntAlarmPlanner.fromReminder(JobHuntFixtures.reminder())!!
        assertNull(JobHuntAlarmPlanner.armAt(base.copy(notificationState = NotificationState.SHOWN), now))
        assertNull(JobHuntAlarmPlanner.armAt(base.copy(notificationState = NotificationState.PROVISIONAL), now))
    }

    @Test
    fun `an interview that has already started is not armed even within catch-up`() {
        val alarm = JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(scheduledAt = NOW.plusSeconds(3_600)))!!
        val started = alarm.copy(triggerAtMillis = now - 2 * minute, eventAtMillis = now - minute)
        assertNull(JobHuntAlarmPlanner.armAt(started, now))
    }

    @Test
    fun `alarm instants do not depend on the device zone, across a DST change`() {
        // 2026-03-08 is the US spring-forward day; the server's UTC instant is the alarm instant.
        val reminder = JobHuntFixtures.reminder(dueAt = Instant.parse("2026-03-08T07:30:00Z"))
        val alarm = JobHuntAlarmPlanner.fromReminder(reminder)!!
        assertEquals(Instant.parse("2026-03-08T07:30:00Z").toEpochMilli(), alarm.triggerAtMillis)
        val newYork = JobHuntNotificationContent.of(alarm, ZoneId.of("America/New_York"), Locale.US)
        assertEquals("Follow up with Acme", newYork.title)
    }

    @Test
    fun `an interview notification names its local start time`() {
        val start = Instant.parse("2026-12-28T09:30:00Z")
        val alarm = JobHuntAlarmPlanner.fromInterview(JobHuntFixtures.interview(scheduledAt = start))!!
        val kolkata = JobHuntNotificationContent.of(alarm, ZoneId.of("Asia/Kolkata"), Locale.UK)
        assertEquals("Interview at 15:00 · Backend Engineer at Acme", kolkata.title)
        assertEquals("Round 1 · Technical · Video call", kolkata.text)
    }
}
