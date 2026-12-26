package com.aiplacementos.app.ui.notifications

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.PendingNotificationDto
import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import com.aiplacementos.app.fakes.FakeNotificationRepository
import com.aiplacementos.app.fakes.FakeNotificationSyncRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * reminder_* feed events are how one device learns that another created, completed or
 * cancelled a reminder. They are sync signals, not news: acknowledged so they are not
 * delivered again, never added to the in-app notification list, and answered with a
 * reconcile against the server.
 */
class NotificationSyncJobHuntSignalsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun event(id: Int, kind: String, referenceId: Int? = null) = PendingNotificationDto(
        id = id, kind = kind, title = "t", body = "b", createdAt = "2026-12-26T10:00:00", referenceId = referenceId,
    )

    @Test
    fun `reminder events are acknowledged and reconciled, never shown`() {
        val sync = FakeNotificationSyncRepository().apply {
            pendingResult = {
                listOf(
                    event(1, "reminder_created", referenceId = 11),
                    event(2, "reminder_completed", referenceId = 11),
                    event(3, "reminder_cancelled", referenceId = 12),
                )
            }
        }
        val local = FakeNotificationRepository()
        val alarms = FakeJobHuntAlarmUpdates()
        val viewModel = NotificationSyncViewModel(sync, local, alarms)

        viewModel.sync()

        assertEquals(listOf(1, 2, 3), sync.lastAcknowledgedIds)
        assertTrue(local.recorded.isEmpty())
        assertTrue(viewModel.newlySynced.value.isEmpty())
        assertEquals("one forced reconcile for the batch", listOf(true), alarms.reconcileRequests)
    }

    @Test
    fun `news in the same batch is still recorded and surfaced`() {
        val sync = FakeNotificationSyncRepository().apply {
            pendingResult = { listOf(event(1, "mission_completed"), event(2, "reminder_created", referenceId = 11)) }
        }
        val local = FakeNotificationRepository()
        val alarms = FakeJobHuntAlarmUpdates()
        val viewModel = NotificationSyncViewModel(sync, local, alarms)

        viewModel.sync()

        assertEquals(listOf(1, 2), sync.lastAcknowledgedIds)
        assertEquals(1, local.recorded.size)
        assertEquals(listOf("mission_completed"), viewModel.newlySynced.value.map { it.kind })
        assertEquals(listOf(true), alarms.reconcileRequests)
    }

    @Test
    fun `a batch without reminder events does not reconcile`() {
        val sync = FakeNotificationSyncRepository().apply { pendingResult = { listOf(event(1, "readiness_milestone")) } }
        val alarms = FakeJobHuntAlarmUpdates()

        NotificationSyncViewModel(sync, FakeNotificationRepository(), alarms).sync()

        assertTrue(alarms.reconcileRequests.isEmpty())
    }

    @Test
    fun `the signal kinds are exactly the three reminder events`() {
        assertEquals(setOf("reminder_created", "reminder_completed", "reminder_cancelled"), JOB_HUNT_SYNC_SIGNALS)
    }
}
