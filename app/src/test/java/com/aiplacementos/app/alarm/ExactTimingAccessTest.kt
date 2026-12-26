package com.aiplacementos.app.alarm

import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the Job Hunt screens offer exact alarm timing, and what a grant does.
 *
 * Measured on an Android 16 emulator without the access: a reminder armed three hours out was
 * given a one-hour delivery window and fired at the end of it. With the access, the same
 * alarms were exact. So the access is offered -- but only where it would change something.
 */
class ExactTimingAccessTest {

    private var granted = false
    private val alarms = FakeJobHuntAlarmUpdates()
    private fun access() = ExactTimingAccess(canScheduleExact = { granted }, jobHuntAlarms = alarms)

    @Test
    fun `offered only while the access is missing and something is waiting on an alarm`() {
        assertTrue(ExactTimingAccess.shouldOffer(allowed = false, hasScheduled = true))
        assertFalse("nothing scheduled, nothing to ask for", ExactTimingAccess.shouldOffer(allowed = false, hasScheduled = false))
        assertFalse("already exact", ExactTimingAccess.shouldOffer(allowed = true, hasScheduled = true))
    }

    /**
     * Reconcile re-arms every alarm, so the ones armed inexact become exact. Forced, so the
     * resume throttle cannot drop it: the student comes back from the system page within
     * seconds of whatever last reconciled.
     */
    @Test
    fun `a grant noticed on resume re-arms everything at once`() {
        val access = access()
        assertFalse(access.allowed)

        granted = true

        assertTrue(access.refresh())
        assertTrue(access.allowed)
        assertEquals(listOf(true), alarms.reconcileRequests)
    }

    @Test
    fun `a grant is acted on once, not on every later resume`() {
        val access = access()
        granted = true

        access.refresh()
        access.refresh()
        access.refresh()

        assertEquals(listOf(true), alarms.reconcileRequests)
    }

    @Test
    fun `no change in the access, no re-arm`() {
        val denied = access()
        assertFalse(denied.refresh())
        assertFalse(denied.refresh())

        granted = true
        val alreadyAllowed = access()
        assertTrue(alreadyAllowed.refresh())

        assertEquals(emptyList<Boolean>(), alarms.reconcileRequests)
    }

    /** Revoking the access makes Android cancel the app's exact alarms and stop the process;
     * the next launch's resume reconcile re-arms them inexact. Nothing to force here. */
    @Test
    fun `a revoked access is reported without a re-arm`() {
        granted = true
        val access = access()

        granted = false

        assertFalse(access.refresh())
        assertEquals(emptyList<Boolean>(), alarms.reconcileRequests)
    }
}
