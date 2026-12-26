package com.aiplacementos.app.alarm

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aiplacementos.app.AiPlacementApp
import java.util.concurrent.TimeUnit

/**
 * Runs [JobHuntAlarmSync.reconcile] once a network is available. Queued when an alarm fired
 * offline (to confirm or retract its provisional notification), after a reboot, and when a
 * foreground reconcile found the device offline.
 *
 * Gives up after [MAX_ATTEMPTS] runs -- about four hours of exponential backoff from 30 seconds
 * (30 s x (2^9 - 1)), not counting time spent waiting for a network -- or on
 * a failure retrying cannot fix (an expired session), because the next app launch reconciles
 * anyway and a worker retrying forever helps nobody.
 */
class JobHuntSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AiPlacementApp ?: return Result.success()
        val result = app.networkModule.jobHuntAlarmSync.reconcile()
        return if (shouldRetry(result, runAttemptCount)) Result.retry() else Result.success()
    }

    companion object {
        const val MAX_ATTEMPTS = 10

        internal fun shouldRetry(result: JobHuntAlarmSync.ReconcileResult, runAttemptCount: Int): Boolean =
            result is JobHuntAlarmSync.ReconcileResult.Unreachable &&
                result.retryable &&
                runAttemptCount < MAX_ATTEMPTS - 1
    }
}

/** Queues [JobHuntSyncWorker] behind a network constraint. One at a time: a new request
 * replaces a waiting one, and the run that follows reconciles everything, so nothing is lost. */
class WorkManagerJobHuntSyncScheduler(context: Context) : JobHuntSyncScheduler {
    private val appContext: Context = context.applicationContext

    override fun scheduleSync() {
        val request = OneTimeWorkRequestBuilder<JobHuntSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "job-hunt-sync"
    }
}
