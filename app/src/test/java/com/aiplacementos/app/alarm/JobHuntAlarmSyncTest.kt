package com.aiplacementos.app.alarm

import com.aiplacementos.app.data.remote.ActiveRemindersDto
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.data.remote.UpcomingInterviewsDto
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity.NotificationState
import com.aiplacementos.app.database.entity.JobHuntAlarmKind.INTERVIEW
import com.aiplacementos.app.database.entity.JobHuntAlarmKind.REMINDER
import com.aiplacementos.app.fakes.CountingSyncScheduler
import com.aiplacementos.app.fakes.FakeJobApplicationsRepository
import com.aiplacementos.app.fakes.FakeJobHuntAlarmDao
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import com.aiplacementos.app.fakes.RecordingArmer
import com.aiplacementos.app.fakes.RecordingNotifier
import com.aiplacementos.app.fakes.httpException
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JobHuntAlarmSyncTest {
    private val repository = FakeJobApplicationsRepository()
    private val dao = FakeJobHuntAlarmDao()
    private val armer = RecordingArmer()
    private val notifier = RecordingNotifier()
    private val scheduler = CountingSyncScheduler()
    private var signedIn = true
    private var clock = NOW.toEpochMilli()

    private fun sync(scope: CoroutineScope) = JobHuntAlarmSync(
        repository = repository,
        dao = dao,
        armer = armer,
        notifier = notifier,
        syncScheduler = scheduler,
        isSignedIn = { signedIn },
        scope = scope,
        now = { clock },
    )

    private fun serverHas(reminders: List<ApplicationReminderDto> = emptyList(), interviews: List<ApplicationInterviewDto> = emptyList()) {
        repository.onActiveReminders = { ActiveRemindersDto(JobHuntFixtures.wire(NOW), reminders) }
        repository.onUpcomingInterviews = { UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), interviews) }
    }

    private fun serverUnreachable() {
        repository.onActiveReminders = { throw IOException("offline") }
        repository.onUpcomingInterviews = { throw IOException("offline") }
    }

    private fun stored(reminder: ApplicationReminderDto, state: String = NotificationState.NONE): JobHuntAlarmEntity =
        JobHuntAlarmPlanner.fromReminder(reminder)!!.copy(notificationState = state)

    private suspend fun store(alarm: JobHuntAlarmEntity) = dao.upsert(alarm)

    // -- Reconcile ---------------------------------------------------------------------------

    @Test
    fun `reconcile arms every active reminder and upcoming interview`() = runTest {
        val reminder = JobHuntFixtures.reminder(id = 11, dueAt = NOW.plusSeconds(3_600))
        val interview = JobHuntFixtures.interview(id = 21, scheduledAt = NOW.plusSeconds(86_400))
        serverHas(listOf(reminder), listOf(interview))

        val result = sync(this).reconcile()

        assertEquals(JobHuntAlarmSync.ReconcileResult.Synced(armed = 2, removed = 0), result)
        assertEquals(NOW.plusSeconds(3_600).toEpochMilli(), armer.armed[REMINDER to 11])
        assertEquals(NOW.plusSeconds(86_400).toEpochMilli() - JobHuntAlarmPlanner.INTERVIEW_LEAD_MILLIS, armer.armed[INTERVIEW to 21])
        assertEquals(setOf(REMINDER to 11, INTERVIEW to 21), dao.rows.keys)
    }

    @Test
    fun `reconcile removes and retracts what the server no longer has`() = runTest {
        val gone = JobHuntFixtures.reminder(id = 12, dueAt = NOW.minusSeconds(60))
        store(stored(gone, NotificationState.SHOWN))
        armer.armed[REMINDER to 12] = 0L
        serverHas()

        val result = sync(this).reconcile()

        assertEquals(JobHuntAlarmSync.ReconcileResult.Synced(armed = 0, removed = 1), result)
        assertTrue(dao.rows.isEmpty())
        assertNull(armer.armed[REMINDER to 12])
        assertEquals(listOf(REMINDER to 12), notifier.retracted)
    }

    @Test
    fun `a reminder snoozed elsewhere retracts the posted notification and re-arms for the new time`() = runTest {
        val original = JobHuntFixtures.reminder(id = 11, dueAt = NOW.minusSeconds(120))
        store(stored(original, NotificationState.SHOWN))
        val until = NOW.plusSeconds(3_600)
        serverHas(listOf(JobHuntFixtures.reminder(id = 11, status = "snoozed", dueAt = NOW.minusSeconds(120), snoozedUntil = until)))

        sync(this).reconcile()

        assertEquals(listOf(REMINDER to 11), notifier.retracted)
        assertEquals(until.toEpochMilli(), armer.armed[REMINDER to 11])
        assertEquals(NotificationState.NONE, dao.rows[REMINDER to 11]!!.notificationState)
    }

    @Test
    fun `a provisional notification the server vouches for is confirmed, not re-posted`() = runTest {
        val reminder = JobHuntFixtures.reminder(id = 11, dueAt = NOW.minusSeconds(60))
        store(stored(reminder, NotificationState.PROVISIONAL))
        serverHas(listOf(reminder))

        sync(this).reconcile()

        assertEquals(1, notifier.confirmed.size)
        assertTrue(notifier.shown.isEmpty())
        assertTrue(notifier.retracted.isEmpty())
        assertEquals(NotificationState.SHOWN, dao.rows[REMINDER to 11]!!.notificationState)
        assertNull("an alarm already notified is never re-armed", armer.armed[REMINDER to 11])
    }

    @Test
    fun `a provisional notification for a reminder finished elsewhere is retracted`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW.minusSeconds(60)), NotificationState.PROVISIONAL))
        serverHas()

        sync(this).reconcile()

        assertEquals(listOf(REMINDER to 11), notifier.retracted)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `an unreachable server never deletes local alarms`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11)))
        serverUnreachable()

        val result = sync(this).reconcile()

        assertEquals(JobHuntAlarmSync.ReconcileResult.Unreachable(retryable = true), result)
        assertEquals(setOf(REMINDER to 11), dao.rows.keys)
        assertTrue(armer.cancelled.isEmpty())
        assertTrue(notifier.retracted.isEmpty())
    }

    @Test
    fun `an expired session is unreachable but not worth retrying`() = runTest {
        repository.onActiveReminders = { throw httpException(401) }
        repository.onUpcomingInterviews = { throw httpException(401) }
        store(stored(JobHuntFixtures.reminder(id = 11)))

        val result = sync(this).reconcile()

        assertEquals(JobHuntAlarmSync.ReconcileResult.Unreachable(retryable = false), result)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `reconcile does nothing signed out`() = runTest {
        signedIn = false
        serverHas(listOf(JobHuntFixtures.reminder()))

        assertEquals(JobHuntAlarmSync.ReconcileResult.SignedOut, sync(this).reconcile())
        assertTrue(dao.rows.isEmpty())
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `a sign-out during the request writes nothing back for the old account`() = runTest {
        repository.onActiveReminders = {
            signedIn = false // logout raced the request; its purge already emptied the table
            ActiveRemindersDto(JobHuntFixtures.wire(NOW), listOf(JobHuntFixtures.reminder()))
        }
        repository.onUpcomingInterviews = { UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), emptyList()) }

        assertEquals(JobHuntAlarmSync.ReconcileResult.SignedOut, sync(this).reconcile())
        assertTrue(dao.rows.isEmpty())
        assertTrue(armer.armed.isEmpty())
    }

    // -- Firing ------------------------------------------------------------------------------

    @Test
    fun `a fired reminder the server still has is shown, once`() = runTest {
        val reminder = JobHuntFixtures.reminder(id = 11, dueAt = NOW)
        store(stored(reminder))
        serverHas(listOf(reminder))
        val sync = sync(this)

        assertEquals(JobHuntAlarmSync.FireOutcome.SHOWN, sync.onAlarmFired(REMINDER, 11))
        assertEquals(JobHuntNotice.CONFIRMED, notifier.shown.single().second)
        assertEquals(NotificationState.SHOWN, dao.rows[REMINDER to 11]!!.notificationState)
        assertEquals(JobHuntAlarmSync.FireOutcome.ALREADY_NOTIFIED, sync.onAlarmFired(REMINDER, 11))
        assertEquals(1, notifier.shown.size)
    }

    @Test
    fun `a fired reminder the server no longer has is discarded silently`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        serverHas()

        assertEquals(JobHuntAlarmSync.FireOutcome.DISCARDED, sync(this).onAlarmFired(REMINDER, 11))
        assertTrue(notifier.shown.isEmpty())
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `offline at fire time shows provisionally and queues a network-constrained re-check`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        serverUnreachable()

        assertEquals(JobHuntAlarmSync.FireOutcome.SHOWN_PROVISIONALLY, sync(this).onAlarmFired(REMINDER, 11))
        assertEquals(JobHuntNotice.PROVISIONAL, notifier.shown.single().second)
        assertEquals(NotificationState.PROVISIONAL, dao.rows[REMINDER to 11]!!.notificationState)
        assertEquals(1, scheduler.scheduled)
    }

    @Test
    fun `a hung server at fire time is a timeout, not a hang`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        repository.onActiveReminders = { awaitCancellation() }

        assertEquals(JobHuntAlarmSync.FireOutcome.SHOWN_PROVISIONALLY, sync(this).onAlarmFired(REMINDER, 11))
    }

    @Test
    fun `provisional then the re-check finds it gone, so it is retracted`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        val sync = sync(this)
        serverUnreachable()
        sync.onAlarmFired(REMINDER, 11)

        serverHas() // completed on another device meanwhile
        sync.reconcile()

        assertEquals(listOf(REMINDER to 11), notifier.retracted)
        assertTrue(notifier.posted.isEmpty())
    }

    @Test
    fun `a fired reminder whose time moved later is re-armed, not shown`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        val later = NOW.plusSeconds(1_800)
        serverHas(listOf(JobHuntFixtures.reminder(id = 11, status = "snoozed", dueAt = NOW, snoozedUntil = later)))

        assertEquals(JobHuntAlarmSync.FireOutcome.REARMED, sync(this).onAlarmFired(REMINDER, 11))
        assertTrue(notifier.shown.isEmpty())
        assertEquals(later.toEpochMilli(), armer.armed[REMINDER to 11])
    }

    @Test
    fun `an alarm firing early is re-armed without asking the server`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW.plusSeconds(600))))

        assertEquals(JobHuntAlarmSync.FireOutcome.REARMED, sync(this).onAlarmFired(REMINDER, 11))
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `a broadcast for an alarm with no local record is stale`() = runTest {
        assertEquals(JobHuntAlarmSync.FireOutcome.STALE, sync(this).onAlarmFired(REMINDER, 99))
    }

    @Test
    fun `nothing fires signed out`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW)))
        signedIn = false
        assertEquals(JobHuntAlarmSync.FireOutcome.SIGNED_OUT, sync(this).onAlarmFired(REMINDER, 11))
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `an interview heads-up is validated against the upcoming list`() = runTest {
        val interview = JobHuntFixtures.interview(id = 21, scheduledAt = NOW.plusSeconds(3_600))
        dao.upsert(JobHuntAlarmPlanner.fromInterview(interview)!!)
        serverHas(interviews = listOf(interview))

        assertEquals(JobHuntAlarmSync.FireOutcome.SHOWN, sync(this).onAlarmFired(INTERVIEW, 21))
        assertEquals(INTERVIEW to 21, notifier.shown.single().first.let { it.kind to it.remoteId })
    }

    // -- After reboot ------------------------------------------------------------------------

    @Test
    fun `after a reboot alarms are re-armed from the local table and a sync is queued`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW.plusSeconds(600))))
        store(stored(JobHuntFixtures.reminder(id = 12, dueAt = NOW.minusSeconds(60))))
        store(stored(JobHuntFixtures.reminder(id = 13, dueAt = NOW.minusSeconds(86_400))))
        store(stored(JobHuntFixtures.reminder(id = 14, dueAt = NOW.minusSeconds(60)), NotificationState.SHOWN))

        val armed = sync(this).rearmFromStore()

        assertEquals(2, armed)
        assertEquals(NOW.plusSeconds(600).toEpochMilli(), armer.armed[REMINDER to 11])
        assertEquals("missed by a minute: caught up now", clock, armer.armed[REMINDER to 12])
        assertNull("missed by a day: left to the app's overdue list", armer.armed[REMINDER to 13])
        assertNull("already notified", armer.armed[REMINDER to 14])
        assertEquals(1, scheduler.scheduled)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `nothing is re-armed after a reboot when signed out`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW.plusSeconds(600))))
        signedIn = false
        assertEquals(0, sync(this).rearmFromStore())
        assertTrue(armer.armed.isEmpty())
    }

    // -- Changes made in the app ---------------------------------------------------------------

    @Test
    fun `a saved reminder is armed and a deleted one disarmed`() = runTest {
        val sync = sync(this)
        sync.onReminderSaved(JobHuntFixtures.reminder(id = 11))
        assertTrue(armer.armed.containsKey(REMINDER to 11))

        sync.onReminderDeleted(11)
        assertFalse(armer.armed.containsKey(REMINDER to 11))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `a completed reminder disarms and takes down its notification`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW), NotificationState.SHOWN))
        sync(this).onReminderSaved(JobHuntFixtures.reminder(id = 11, status = "completed"))
        assertTrue(dao.rows.isEmpty())
        assertEquals(listOf(REMINDER to 11), notifier.retracted)
    }

    @Test
    fun `deleting an application disarms every reminder and interview it took with it`() = runTest {
        val sync = sync(this)
        sync.onReminderSaved(JobHuntFixtures.reminder(id = 11))
        sync.onInterviewSaved(JobHuntFixtures.interview(id = 21))

        sync.onApplicationDeleted(JobApplicationDeleteResultDto(deletedReminderIds = listOf(11), deletedInterviewIds = listOf(21)))

        assertTrue(armer.armed.isEmpty())
        assertTrue(dao.rows.isEmpty())
    }

    // -- Notification actions --------------------------------------------------------------------

    @Test
    fun `done from the notification goes through the server`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW), NotificationState.SHOWN))
        repository.onCompleteReminder = { JobHuntFixtures.reminder(id = it, status = "completed") }

        assertEquals(JobHuntAlarmSync.ActionOutcome.DONE, sync(this).completeFromNotification(11))
        assertEquals(listOf("completeReminder(11)"), repository.calls)
        assertTrue(dao.rows.isEmpty())
        assertEquals(listOf(REMINDER to 11), notifier.retracted)
    }

    @Test
    fun `snooze from the notification carries its idempotency key and re-arms`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW), NotificationState.SHOWN))
        val until = NOW.plusSeconds(3_600)
        repository.onSnoozeReminder = { id, request, _ ->
            assertEquals(60, request.snoozeMinutes)
            JobHuntFixtures.reminder(id = id, status = "snoozed", dueAt = NOW, snoozedUntil = until)
        }

        assertEquals(JobHuntAlarmSync.ActionOutcome.DONE, sync(this).snoozeFromNotification(11, 60, "key-1"))
        assertEquals(listOf<String?>("key-1"), repository.idempotencyKeys)
        assertEquals(until.toEpochMilli(), armer.armed[REMINDER to 11])
    }

    @Test
    fun `an action on a reminder finished elsewhere takes the notification down`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW), NotificationState.SHOWN))
        repository.onCompleteReminder = { throw httpException(409) }

        assertEquals(JobHuntAlarmSync.ActionOutcome.GONE, sync(this).completeFromNotification(11))
        assertEquals(listOf(REMINDER to 11), notifier.retracted)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `an action that cannot reach the server is never done locally`() = runTest {
        store(stored(JobHuntFixtures.reminder(id = 11, dueAt = NOW), NotificationState.SHOWN))
        repository.onCompleteReminder = { throw IOException("offline") }

        assertEquals(JobHuntAlarmSync.ActionOutcome.FAILED, sync(this).completeFromNotification(11))
        assertEquals(JobHuntNotice.ACTION_FAILED, notifier.shown.single().second)
        assertEquals("still there to try again", 1, dao.rows.size)
    }

    // -- Logout --------------------------------------------------------------------------------

    @Test
    fun `purge disarms, retracts and forgets everything`() = runTest {
        val sync = sync(this)
        sync.onReminderSaved(JobHuntFixtures.reminder(id = 11))
        sync.onInterviewSaved(JobHuntFixtures.interview(id = 21))

        sync.purge()

        assertTrue(dao.rows.isEmpty())
        assertTrue(armer.armed.isEmpty())
        assertEquals(setOf(REMINDER to 11, INTERVIEW to 21), notifier.retracted.toSet())
    }

    // -- Coalescing --------------------------------------------------------------------------

    @Test
    fun `rapid unforced requests are throttled to one run`() = runTest {
        var fetches = 0
        repository.onActiveReminders = { fetches++; ActiveRemindersDto(JobHuntFixtures.wire(NOW), emptyList()) }
        repository.onUpcomingInterviews = { UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), emptyList()) }
        val sync = sync(this)

        sync.requestReconcile()
        advanceUntilIdle()
        sync.requestReconcile()
        sync.requestReconcile()
        advanceUntilIdle()

        assertEquals(1, fetches)
    }

    @Test
    fun `a forced request during a run queues exactly one more run`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var fetches = 0
        repository.onActiveReminders = {
            fetches++
            if (fetches == 1) gate.await()
            ActiveRemindersDto(JobHuntFixtures.wire(NOW), emptyList())
        }
        repository.onUpcomingInterviews = { UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), emptyList()) }
        val sync = sync(this)

        sync.requestReconcile(force = true)
        runCurrent()
        sync.requestReconcile(force = true)
        sync.requestReconcile(force = true)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, fetches)
    }

    @Test
    fun `an offline background reconcile hands over to the network-constrained sync`() = runTest {
        serverUnreachable()
        sync(this).requestReconcile(force = true)
        advanceUntilIdle()
        assertEquals(1, scheduler.scheduled)
    }

    @Test
    fun `an expired session does not queue background retries`() = runTest {
        repository.onActiveReminders = { throw httpException(401) }
        repository.onUpcomingInterviews = { throw httpException(401) }
        sync(this).requestReconcile(force = true)
        advanceUntilIdle()
        assertEquals(0, scheduler.scheduled)
    }
}
