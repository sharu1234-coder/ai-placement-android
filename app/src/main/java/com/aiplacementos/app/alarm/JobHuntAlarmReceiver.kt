package com.aiplacementos.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.aiplacementos.app.AiPlacementApp
import com.aiplacementos.app.database.entity.JobHuntAlarmKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * A Job Hunt OS alarm went off. Hands it to [JobHuntAlarmSync.onAlarmFired], which asks the
 * server before alerting (see its class doc for the three outcomes).
 *
 * Not exported: only this app's own PendingIntents reach it. The extras are still checked --
 * a kind this build knows and a positive id -- because the cost is one line and the receiver
 * runs with no UI to show a malformed intent to.
 */
class JobHuntAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val target = parseTarget(intent.getStringExtra(EXTRA_KIND), intent.getIntExtra(EXTRA_REMOTE_ID, -1)) ?: return
        val app = context.applicationContext as? AiPlacementApp ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.networkModule.jobHuntAlarmSync.onAlarmFired(target.first, target.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Job Hunt alarm handling failed: ${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "JobHuntAlarmReceiver"
        const val ACTION_FIRE = "com.aiplacementos.app.action.JOB_HUNT_ALARM"
        const val EXTRA_KIND = "kind"
        const val EXTRA_REMOTE_ID = "remote_id"

        internal fun parseTarget(kind: String?, remoteId: Int): Pair<String, Int>? {
            if (kind != JobHuntAlarmKind.REMINDER && kind != JobHuntAlarmKind.INTERVIEW) return null
            if (remoteId <= 0) return null
            return kind to remoteId
        }
    }
}
