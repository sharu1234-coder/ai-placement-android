package com.aiplacementos.app.alarm

import com.aiplacementos.app.domain.repository.AuthRepository
import com.aiplacementos.app.fakes.FakeAuthRepository
import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import com.aiplacementos.app.fakes.httpException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signing in arms the signed-in student's Job Hunt alarms straight away.
 *
 * The defect, found on an Android 16 emulator: after a sign-in nothing armed the account's
 * reminders and interview heads-ups. The alarm runtime reconciled on app resume, boot, an
 * in-app reminder change and a feed signal, and signing in is none of those -- the activity
 * never pauses -- so a student who signed in and then left the app had reminders showing
 * "Scheduled" with no alarm behind them until they next opened it.
 */
class AlarmArmingAuthRepositoryTest {

    /**
     * Forced, because the first resume of a signed-out app has already started the window in
     * which [JobHuntAlarmSync.requestReconcile] drops unforced requests. And after the session
     * is saved, or the reconcile would run without one and arm nothing.
     */
    @Test
    fun `a successful sign-in asks for a forced reconcile once the session is saved`() = runTest {
        val events = mutableListOf<String>()
        val auth = AlarmArmingAuthRepository(
            delegate = object : AuthRepository by FakeAuthRepository() {
                override suspend fun login(email: String, password: String) {
                    events += "session saved"
                }
            },
            jobHuntAlarms = object : JobHuntAlarmUpdates by JobHuntAlarmUpdates.None {
                override fun requestReconcile(force: Boolean) {
                    events += "reconcile(force=$force)"
                }
            },
        )

        auth.login("student@example.com", "supersecret123")

        assertEquals(listOf("session saved", "reconcile(force=true)"), events)
    }

    @Test
    fun `a sign-in the server rejects arms nothing`() = runTest {
        val alarms = FakeJobHuntAlarmUpdates()
        val auth = AlarmArmingAuthRepository(
            FakeAuthRepository().apply { loginResult = Result.failure(httpException(401)) },
            alarms,
        )

        val outcome = runCatching { auth.login("student@example.com", "wrong-password") }

        assertTrue(outcome.isFailure)
        assertEquals(emptyList<Boolean>(), alarms.reconcileRequests)
    }

    /** Sign-up does not sign in on its own (the sign-up screen calls login next, which arms),
     * and sign-out empties the alarms through the account cleaner, not through here. */
    @Test
    fun `every other call passes straight through and arms nothing`() = runTest {
        val alarms = FakeJobHuntAlarmUpdates()
        val repository = FakeAuthRepository().apply { loggedIn = true }
        val auth = AlarmArmingAuthRepository(repository, alarms)

        assertTrue(auth.isLoggedIn())
        auth.signup("new@example.com", "supersecret123")
        auth.forgotPassword("new@example.com")
        auth.logout()

        assertEquals("new@example.com" to "supersecret123", repository.lastSignupArgs)
        assertEquals("new@example.com", repository.lastForgotPasswordEmail)
        assertTrue(repository.logoutCalled)
        assertEquals(emptyList<Boolean>(), alarms.reconcileRequests)
    }
}
