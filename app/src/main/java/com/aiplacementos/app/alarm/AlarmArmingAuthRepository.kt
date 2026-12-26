package com.aiplacementos.app.alarm

import com.aiplacementos.app.domain.repository.AuthRepository

/**
 * Arms the signed-in student's Job Hunt alarms as soon as a sign-in succeeds.
 *
 * The alarm runtime otherwise reconciles on app resume, boot, an in-app reminder change and a
 * feed signal. Signing in is none of those -- the activity never pauses -- so without this a
 * student who signed in on a new phone, after an account switch or after their session ran
 * out, and then left the app, had reminders and interview heads-ups showing as scheduled with
 * no alarm behind them until they next opened it.
 *
 * A decorator rather than a line in [com.aiplacementos.app.data.repository.AuthRepositoryImpl]
 * so the data layer keeps no dependency on the alarm runtime (the account cleaner gets its
 * alarm purge the same way, as something handed in), and so the rule can be tested without
 * the real token store. Every other call passes straight through.
 */
class AlarmArmingAuthRepository(
    private val delegate: AuthRepository,
    private val jobHuntAlarms: JobHuntAlarmUpdates,
) : AuthRepository by delegate {

    /**
     * The delegate signs in -- purging another account's local data and saving the session --
     * and only then is a reconcile requested, so it runs as the new account. A sign-in the
     * server rejects throws before reaching it.
     *
     * Forced, because the first resume of a signed-out app has already started the window in
     * which [JobHuntAlarmSync.requestReconcile] drops unforced requests.
     */
    override suspend fun login(email: String, password: String) {
        delegate.login(email, password)
        jobHuntAlarms.requestReconcile(force = true)
    }
}
