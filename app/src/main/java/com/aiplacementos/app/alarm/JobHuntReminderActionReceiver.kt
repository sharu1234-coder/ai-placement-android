package com.aiplacementos.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.aiplacementos.app.AiPlacementApp
import com.aiplacementos.app.data.remote.OperationKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The Done and Snooze buttons on a reminder notification. Both go to the server
 * ([JobHuntAlarmSync.completeFromNotification], [JobHuntAlarmSync.snoozeFromNotification]); the
 * device never finishes or moves a reminder by itself. Not exported.
 */
class JobHuntReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ACTION_COMPLETE && action != ACTION_SNOOZE) return
        val reminderId = intent.getIntExtra(EXTRA_REMINDER_ID, -1).takeIf { it > 0 } ?: return
        val app = context.applicationContext as? AiPlacementApp ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sync = app.networkModule.jobHuntAlarmSync
                when (action) {
                    ACTION_COMPLETE -> sync.completeFromNotification(reminderId)
                    // One key per tap. A second tap is a second request, and both ask for "an hour
                    // from now" -- the same outcome, so nothing is gained by sharing a key.
                    else -> sync.snoozeFromNotification(reminderId, SNOOZE_MINUTES, OperationKey.newKey())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Job Hunt reminder action failed: ${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "JobHuntReminderAction"
        const val ACTION_COMPLETE = "com.aiplacementos.app.action.JOB_HUNT_REMINDER_COMPLETE"
        const val ACTION_SNOOZE = "com.aiplacementos.app.action.JOB_HUNT_REMINDER_SNOOZE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val SNOOZE_MINUTES = 60
    }
}
