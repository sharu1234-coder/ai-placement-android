package com.aiplacementos.app.alarm

import com.aiplacementos.app.alarm.JobHuntAlarmSync.ReconcileResult
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small pure decisions at the Android edges: what a fired broadcast names, when the
 * background re-check tries again, and the alarm identity each record gets. */
class JobHuntAlarmEdgesTest {
    @Test
    fun `a fired broadcast must name a known kind and a real id`() {
        assertEquals(JobHuntAlarmKind.REMINDER to 11, JobHuntAlarmReceiver.parseTarget("reminder", 11))
        assertEquals(JobHuntAlarmKind.INTERVIEW to 21, JobHuntAlarmReceiver.parseTarget("interview", 21))
        assertNull(JobHuntAlarmReceiver.parseTarget(null, 11))
        assertNull(JobHuntAlarmReceiver.parseTarget("placement", 11))
        assertNull(JobHuntAlarmReceiver.parseTarget("reminder", 0))
        assertNull(JobHuntAlarmReceiver.parseTarget("reminder", -1))
    }

    @Test
    fun `the background re-check retries only what trying again could fix`() {
        assertTrue(JobHuntSyncWorker.shouldRetry(ReconcileResult.Unreachable(retryable = true), runAttemptCount = 0))
        assertFalse(JobHuntSyncWorker.shouldRetry(ReconcileResult.Unreachable(retryable = false), runAttemptCount = 0))
        assertFalse(JobHuntSyncWorker.shouldRetry(ReconcileResult.Synced(armed = 1, removed = 0), runAttemptCount = 0))
        assertFalse(JobHuntSyncWorker.shouldRetry(ReconcileResult.SignedOut, runAttemptCount = 0))
    }

    @Test
    fun `the background re-check gives up after its last attempt`() {
        val offline = ReconcileResult.Unreachable(retryable = true)
        assertTrue(JobHuntSyncWorker.shouldRetry(offline, runAttemptCount = JobHuntSyncWorker.MAX_ATTEMPTS - 2))
        assertFalse(JobHuntSyncWorker.shouldRetry(offline, runAttemptCount = JobHuntSyncWorker.MAX_ATTEMPTS - 1))
    }

    @Test
    fun `reminder and interview alarms with the same id never share a PendingIntent identity`() {
        val reminder = AlarmScheduler.jobHuntAlarmUri(JobHuntAlarmKind.REMINDER, 5)
        val interview = AlarmScheduler.jobHuntAlarmUri(JobHuntAlarmKind.INTERVIEW, 5)
        assertEquals("aiplacementos-alarm://job-hunt/reminder/5", reminder)
        assertFalse(reminder == interview)
    }
}
