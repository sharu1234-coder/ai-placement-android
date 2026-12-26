package com.aiplacementos.app.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A tap on a Job Hunt reminder or interview notification, waiting to be turned into
 * navigation.
 *
 * MainActivity hands the launch intent's action and extra over here; NavGraph collects
 * [pending] once a signed-in graph exists and opens the application. Kept as state rather than
 * acted on inside the Activity because the Activity cannot navigate until the graph has
 * resolved its start destination (session restore), which happens later and asynchronously.
 *
 * MainActivity is exported -- it is the launcher -- so any app on the device can start it with
 * these extras. What that can achieve is bounded on purpose: only an action this app's own
 * notifications use is accepted, the id must be a positive int, and the only effect is opening
 * an application screen, which loads through the API with the signed-in student's token. An id
 * that is not theirs gets a 404 from the server and the screen says it was not found. Nothing is
 * read from the intent beyond that one number.
 */
object JobHuntDeepLinks {
    const val ACTION_OPEN_FROM_REMINDER = "com.aiplacementos.app.action.OPEN_JOB_APPLICATION_FROM_REMINDER"
    const val ACTION_OPEN_FROM_INTERVIEW = "com.aiplacementos.app.action.OPEN_JOB_APPLICATION_FROM_INTERVIEW"
    const val EXTRA_APPLICATION_ID = "com.aiplacementos.app.extra.JOB_APPLICATION_ID"

    private val _pending = MutableStateFlow<Int?>(null)
    val pending: StateFlow<Int?> = _pending.asStateFlow()

    /** Records a notification tap, if [action]/[applicationId] are one. Returns the accepted
     * id, or null when the intent was not a Job Hunt notification tap. */
    fun offer(action: String?, applicationId: Int): Int? {
        val accepted = parse(action, applicationId) ?: return null
        _pending.value = accepted
        return accepted
    }

    /** Clears [applicationId] once navigated to -- only if it is still the pending one, so a
     * second tap that arrived meanwhile is not lost. */
    fun consume(applicationId: Int) {
        _pending.compareAndSet(applicationId, null)
    }

    internal fun parse(action: String?, applicationId: Int): Int? {
        if (action != ACTION_OPEN_FROM_REMINDER && action != ACTION_OPEN_FROM_INTERVIEW) return null
        return applicationId.takeIf { it > 0 }
    }
}
