package com.aiplacementos.app.alarm

import android.util.Log
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
import com.aiplacementos.app.database.dao.JobHuntAlarmDao
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity.NotificationState
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import com.aiplacementos.app.ui.common.ErrorKind
import com.aiplacementos.app.ui.common.classify
import com.aiplacementos.app.ui.common.isRetryable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps this device's Job Hunt OS alarms and notifications in step with the server
 * (docs/JOB_HUNT_OS_API.md, "Reconciliation").
 *
 * The server is the only source of truth for whether a reminder or interview exists and when
 * it is due. The local table ([JobHuntAlarmDao]) is a mirror that lets an alarm be re-armed
 * after a reboot with no network, and records which trigger times have already been notified
 * so a reminder alerts once per due time. Everything here can be rebuilt from
 * GET /job-applications/reminders/active and /interviews/upcoming.
 *
 * Three rules shape the class:
 *
 * 1. **Only a successful response proves absence.** A timeout, a 5xx or an expired session
 *    says nothing about whether a reminder still exists, so none of them ever deletes local
 *    state or suppresses a notification. When the server cannot vouch for an alarm that has
 *    fired, it is shown provisionally and re-checked later (by WorkManager, once a network is
 *    available), and retracted only if that check finds it gone.
 * 2. **Network calls never run under the lock.** Local state is guarded by [mutex], but the
 *    server is called outside it with a timeout. A receiver has seconds, not minutes, and a
 *    reconcile stuck on a slow network must not hold up an alarm that is firing. Acting on a
 *    response that went slightly stale while it was in flight is safe: every alarm is
 *    validated again at the moment it fires.
 * 3. **Actions go through the server.** Completing or snoozing from a notification calls the
 *    API; nothing is ever finished locally only. If the call fails, the notification comes back
 *    with a line saying so, and nothing is queued behind the student's back.
 */
class JobHuntAlarmSync(
    private val repository: JobApplicationsRepository,
    private val dao: JobHuntAlarmDao,
    private val armer: JobHuntAlarmArmer,
    private val notifier: JobHuntNotifier,
    private val syncScheduler: JobHuntSyncScheduler,
    private val isSignedIn: suspend () -> Boolean,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val networkTimeoutMillis: Long = DEFAULT_NETWORK_TIMEOUT_MILLIS,
    private val minReconcileIntervalMillis: Long = DEFAULT_MIN_RECONCILE_INTERVAL_MILLIS,
) : JobHuntAlarmUpdates {

    private val mutex = Mutex()

    sealed interface ReconcileResult {
        data class Synced(val armed: Int, val removed: Int) : ReconcileResult
        data object SignedOut : ReconcileResult

        /** The server could not be reached, or refused. [retryable] says whether trying again
         * later could help (a dead network, a timeout, a 5xx) or not (an expired session). */
        data class Unreachable(val retryable: Boolean) : ReconcileResult
    }

    enum class FireOutcome {
        /** Confirmed by the server and posted. */
        SHOWN,

        /** Posted although the server could not be asked; a background re-check is queued. */
        SHOWN_PROVISIONALLY,

        /** The server says it no longer exists (finished or deleted elsewhere). Nothing shown. */
        DISCARDED,

        /** Its time moved later (snoozed or rescheduled elsewhere). Re-armed, nothing shown. */
        REARMED,

        /** Already posted for this trigger time. */
        ALREADY_NOTIFIED,

        /** No local record -- the alarm was cancelled after this broadcast was queued. */
        STALE,
        SIGNED_OUT,
    }

    enum class ActionOutcome {
        DONE,

        /** Already finished or deleted on the server; the notification is gone either way. */
        GONE,

        /** Could not reach the server; the notification is back with a "try again" line. */
        FAILED,
    }

    // -- Reconcile --------------------------------------------------------------------------

    /** The full sync: arm what the server has, disarm and retract what it no longer has. */
    suspend fun reconcile(): ReconcileResult {
        if (!isSignedIn()) return ReconcileResult.SignedOut
        val snapshot = when (val fetched = fetch { fetchSnapshot() }) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return ReconcileResult.Unreachable(fetched.retryable)
        }
        return mutex.withLock {
            // Logout may have happened while the request was in flight; its purge has already
            // emptied the table, and nothing may be written back into it for the old account.
            if (!isSignedIn()) return@withLock ReconcileResult.SignedOut
            val at = now()
            val desired = (
                snapshot.reminders.mapNotNull(JobHuntAlarmPlanner::fromReminder) +
                    snapshot.interviews.mapNotNull(JobHuntAlarmPlanner::fromInterview)
                ).associateBy { it.key() }
            val existing = dao.getAll().associateBy { it.key() }

            var removed = 0
            existing.forEach { (key, row) ->
                if (key !in desired) {
                    removeLocked(row)
                    removed++
                }
            }
            var armed = 0
            desired.forEach { (key, incoming) ->
                if (applyLocked(existing[key], incoming, at)) armed++
            }
            ReconcileResult.Synced(armed = armed, removed = removed)
        }
    }

    private var reconcileJob: Job? = null
    private var rerunRequested = false
    private var lastReconcileStartedAt: Long? = null
    private val requestLock = Any()

    /**
     * Fire-and-forget reconcile for app resume and feed events. Coalesced: while one is running
     * a forced request queues exactly one more run, and an unforced request inside
     * [minReconcileIntervalMillis] of the last start is dropped, so rapid resumes do not turn
     * into a stream of requests. A run that fails because the device is offline hands over to
     * the network-constrained background sync.
     */
    override fun requestReconcile(force: Boolean) {
        synchronized(requestLock) {
            if (reconcileJob?.isActive == true) {
                if (force) rerunRequested = true
                return
            }
            val at = now()
            val last = lastReconcileStartedAt
            if (!force && last != null && at - last < minReconcileIntervalMillis) return
            lastReconcileStartedAt = at
            reconcileJob = scope.launch { reconcileLoop() }
        }
    }

    private suspend fun reconcileLoop() {
        while (true) {
            reconcileInBackground()
            // Decided under the same lock requestReconcile takes, so a forced request either
            // lands before this check (and is run here) or after the job is released (and
            // starts a new one) -- never in between, where it would be lost.
            val again = synchronized(requestLock) {
                if (rerunRequested) {
                    rerunRequested = false
                    lastReconcileStartedAt = now()
                    true
                } else {
                    reconcileJob = null
                    false
                }
            }
            if (!again) return
        }
    }

    private suspend fun reconcileInBackground() {
        try {
            val result = reconcile()
            if (result is ReconcileResult.Unreachable && result.retryable) syncScheduler.scheduleSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Local storage failed. Nothing a student can act on, and the next resume retries;
            // logged by type only -- reminder titles are the student's own words.
            Log.w(TAG, "Job Hunt reconcile failed: ${e.javaClass.simpleName}")
        }
    }

    /** After a reboot: re-arm from the local mirror alone (no network yet, possibly ever),
     * then queue a sync to catch up with whatever changed while the phone was off. */
    suspend fun rearmFromStore(): Int {
        if (!isSignedIn()) return 0
        val armed = mutex.withLock {
            val at = now()
            dao.getAll().count { row ->
                val armAt = JobHuntAlarmPlanner.armAt(row, at)
                if (armAt != null) armer.armJobHuntAlarm(row.kind, row.remoteId, armAt) else armer.cancelJobHuntAlarm(row.kind, row.remoteId)
                armAt != null
            }
        }
        syncScheduler.scheduleSync()
        return armed
    }

    // -- Firing -----------------------------------------------------------------------------

    /** An alarm went off. Ask the server before alerting: the reminder may have been finished
     * or moved on another device since this one armed it. */
    suspend fun onAlarmFired(kind: String, remoteId: Int): FireOutcome {
        if (!isSignedIn()) return FireOutcome.SIGNED_OUT
        val row = mutex.withLock { dao.get(kind, remoteId) } ?: return FireOutcome.STALE
        if (row.notificationState != NotificationState.NONE) return FireOutcome.ALREADY_NOTIFIED
        if (row.triggerAtMillis - now() > JobHuntAlarmPlanner.EARLY_FIRE_TOLERANCE_MILLIS) {
            armer.armJobHuntAlarm(kind, remoteId, row.triggerAtMillis)
            return FireOutcome.REARMED
        }

        val check = validate(row)

        return mutex.withLock {
            // Re-read: a student may have completed it in the app while the check was running.
            val latest = dao.get(kind, remoteId) ?: return@withLock FireOutcome.STALE
            if (latest.notificationState != NotificationState.NONE) return@withLock FireOutcome.ALREADY_NOTIFIED
            when (check) {
                is Validation.Present -> {
                    val fresh = JobHuntAlarmPlanner.merge(latest, check.alarm)
                    if (fresh.triggerAtMillis - now() > JobHuntAlarmPlanner.EARLY_FIRE_TOLERANCE_MILLIS) {
                        dao.upsert(fresh)
                        armer.armJobHuntAlarm(kind, remoteId, fresh.triggerAtMillis)
                        FireOutcome.REARMED
                    } else {
                        val shown = fresh.copy(notificationState = NotificationState.SHOWN)
                        dao.upsert(shown)
                        notifier.show(shown, JobHuntNotice.CONFIRMED)
                        FireOutcome.SHOWN
                    }
                }
                Validation.Absent -> {
                    dao.delete(kind, remoteId)
                    armer.cancelJobHuntAlarm(kind, remoteId)
                    FireOutcome.DISCARDED
                }
                Validation.Unconfirmed -> {
                    val provisional = latest.copy(notificationState = NotificationState.PROVISIONAL)
                    dao.upsert(provisional)
                    notifier.show(provisional, JobHuntNotice.PROVISIONAL)
                    syncScheduler.scheduleSync()
                    FireOutcome.SHOWN_PROVISIONALLY
                }
            }
        }
    }

    private sealed interface Validation {
        data class Present(val alarm: JobHuntAlarmEntity) : Validation
        data object Absent : Validation
        data object Unconfirmed : Validation
    }

    private suspend fun validate(row: JobHuntAlarmEntity): Validation {
        val found: Fetched<JobHuntAlarmEntity?> = when (row.kind) {
            JobHuntAlarmKind.REMINDER -> fetch {
                repository.activeReminders().reminders
                    .firstOrNull { it.id == row.remoteId }
                    ?.let(JobHuntAlarmPlanner::fromReminder)
            }
            JobHuntAlarmKind.INTERVIEW -> fetch {
                repository.upcomingInterviews().interviews
                    .firstOrNull { it.id == row.remoteId }
                    ?.let(JobHuntAlarmPlanner::fromInterview)
            }
            else -> return Validation.Absent
        }
        return when (found) {
            is Fetched.Ok -> found.value?.let { Validation.Present(it) } ?: Validation.Absent
            is Fetched.Failed -> Validation.Unconfirmed
        }
    }

    // -- Local changes the server already accepted --------------------------------------------

    override suspend fun onReminderSaved(reminder: ApplicationReminderDto) {
        applyServerView(JobHuntAlarmKind.REMINDER, reminder.id, JobHuntAlarmPlanner.fromReminder(reminder))
    }

    override suspend fun onReminderDeleted(reminderId: Int) {
        applyServerView(JobHuntAlarmKind.REMINDER, reminderId, null)
    }

    override suspend fun onInterviewSaved(interview: ApplicationInterviewDto) {
        applyServerView(JobHuntAlarmKind.INTERVIEW, interview.id, JobHuntAlarmPlanner.fromInterview(interview))
    }

    override suspend fun onInterviewDeleted(interviewId: Int) {
        applyServerView(JobHuntAlarmKind.INTERVIEW, interviewId, null)
    }

    override suspend fun onApplicationDeleted(result: JobApplicationDeleteResultDto) {
        result.deletedReminderIds.forEach { applyServerView(JobHuntAlarmKind.REMINDER, it, null) }
        result.deletedInterviewIds.forEach { applyServerView(JobHuntAlarmKind.INTERVIEW, it, null) }
    }

    private suspend fun applyServerView(kind: String, remoteId: Int, incoming: JobHuntAlarmEntity?) {
        mutex.withLock {
            val existing = dao.get(kind, remoteId)
            if (incoming == null) {
                if (existing != null) removeLocked(existing) else armer.cancelJobHuntAlarm(kind, remoteId)
            } else {
                applyLocked(existing, incoming, now())
            }
        }
    }

    // -- Notification actions -----------------------------------------------------------------

    suspend fun completeFromNotification(reminderId: Int): ActionOutcome =
        runAction(reminderId) { repository.completeReminder(reminderId) }

    suspend fun snoozeFromNotification(reminderId: Int, minutes: Int, idempotencyKey: String): ActionOutcome =
        runAction(reminderId) {
            repository.snoozeReminder(reminderId, ReminderSnoozeDto(snoozeMinutes = minutes), idempotencyKey)
        }

    private suspend fun runAction(reminderId: Int, call: suspend () -> ApplicationReminderDto): ActionOutcome {
        if (!isSignedIn()) {
            notifier.retract(JobHuntAlarmKind.REMINDER, reminderId)
            return ActionOutcome.GONE
        }
        return when (val result = fetch { call() }) {
            is Fetched.Ok -> {
                onReminderSaved(result.value)
                ActionOutcome.DONE
            }
            is Fetched.Failed -> when (result.kind) {
                // 404: deleted. 409: already finished the other way (completing a cancelled
                // reminder, snoozing a finished one). Either way it is over; take it down.
                ErrorKind.NOT_FOUND, ErrorKind.CONFLICT -> {
                    onReminderDeleted(reminderId)
                    ActionOutcome.GONE
                }
                else -> {
                    mutex.withLock { dao.get(JobHuntAlarmKind.REMINDER, reminderId) }
                        ?.let { notifier.show(it, JobHuntNotice.ACTION_FAILED) }
                    ActionOutcome.FAILED
                }
            }
        }
    }

    // -- Logout -----------------------------------------------------------------------------

    /** Disarm, retract and forget everything. Logout and account deletion. */
    suspend fun purge() {
        mutex.withLock {
            dao.getAll().forEach { row ->
                runCatching { armer.cancelJobHuntAlarm(row.kind, row.remoteId) }
                runCatching { notifier.retract(row.kind, row.remoteId) }
            }
            dao.deleteAll()
        }
    }

    // -- Internals ----------------------------------------------------------------------------

    /** Writes [incoming] over [existing] and arms it. Returns whether an alarm is armed. */
    private suspend fun applyLocked(existing: JobHuntAlarmEntity?, incoming: JobHuntAlarmEntity, at: Long): Boolean {
        val merged = JobHuntAlarmPlanner.merge(existing, incoming)
        when {
            JobHuntAlarmPlanner.supersedesPostedNotification(existing, incoming) ->
                notifier.retract(incoming.kind, incoming.remoteId)
            existing?.notificationState == NotificationState.PROVISIONAL &&
                merged.notificationState == NotificationState.SHOWN -> notifier.confirm(merged)
        }
        if (merged != existing) dao.upsert(merged)
        val armAt = JobHuntAlarmPlanner.armAt(merged, at)
        if (armAt != null) armer.armJobHuntAlarm(merged.kind, merged.remoteId, armAt) else armer.cancelJobHuntAlarm(merged.kind, merged.remoteId)
        return armAt != null
    }

    private suspend fun removeLocked(row: JobHuntAlarmEntity) {
        armer.cancelJobHuntAlarm(row.kind, row.remoteId)
        if (row.notificationState != NotificationState.NONE) notifier.retract(row.kind, row.remoteId)
        dao.delete(row.kind, row.remoteId)
    }

    private class Snapshot(
        val reminders: List<ApplicationReminderDto>,
        val interviews: List<ApplicationInterviewDto>,
    )

    private suspend fun fetchSnapshot(): Snapshot = coroutineScope {
        val reminders = async { repository.activeReminders().reminders }
        val interviews = async { repository.upcomingInterviews().interviews }
        Snapshot(reminders.await(), interviews.await())
    }

    private sealed interface Fetched<out T> {
        data class Ok<T>(val value: T) : Fetched<T>
        data class Failed(val kind: ErrorKind) : Fetched<Nothing> {
            val retryable: Boolean get() = kind.isRetryable
        }
    }

    /** Runs a server call with [networkTimeoutMillis]. A timeout is a failure like any other
     * -- the server did not answer -- and cancellation of the caller still propagates. */
    private suspend fun <T> fetch(block: suspend () -> T): Fetched<T> = try {
        val outcome = withTimeoutOrNull(networkTimeoutMillis) { Fetched.Ok(block()) }
        outcome ?: Fetched.Failed(ErrorKind.TIMEOUT)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Fetched.Failed(e.classify())
    }

    private fun JobHuntAlarmEntity.key(): Pair<String, Int> = kind to remoteId

    companion object {
        private const val TAG = "JobHuntAlarmSync"

        /** Well inside the time a broadcast receiver may run for (goAsync), so a hung request
         * still leaves room to post the provisional notification. */
        const val DEFAULT_NETWORK_TIMEOUT_MILLIS: Long = 8_000L

        const val DEFAULT_MIN_RECONCILE_INTERVAL_MILLIS: Long = 60_000L
    }
}
