package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.ActiveRemindersDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.fakes.FakeJobApplicationsRepository
import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import com.aiplacementos.app.fakes.httpException
import com.aiplacementos.app.fakes.httpExceptionWithBody
import java.io.IOException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReminderViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeJobApplicationsRepository()
    private val alarms = FakeJobHuntAlarmUpdates()
    private val kolkata = ZoneId.of("Asia/Kolkata")

    // -- Form rules ----------------------------------------------------------------------------

    @Test
    fun `a reminder needs a title and a time that has not passed`() {
        val errors = ReminderFormRules.validate(ReminderForm(title = " ", dueAt = null), NOW)
        assertEquals(setOf(ReminderField.TITLE, ReminderField.DUE_AT), errors.keys)
        val past = ReminderFormRules.validate(ReminderForm(title = "Call", dueAt = NOW.minusSeconds(3_600)), NOW)
        assertEquals(setOf(ReminderField.DUE_AT), past.keys)
        assertTrue(ReminderFormRules.validate(ReminderForm(title = "Call", dueAt = NOW.plusSeconds(60)), NOW).isEmpty())
    }

    @Test
    fun `the form enforces the server's length limits`() {
        val long = ReminderForm(title = "x".repeat(301), notes = "y".repeat(2_001), dueAt = NOW.plusSeconds(60))
        assertEquals(setOf(ReminderField.TITLE, ReminderField.NOTES), ReminderFormRules.validate(long, NOW).keys)
    }

    @Test
    fun `presets are nine in the morning in the student's own zone`() {
        val presets = ReminderFormRules.presets(NOW, kolkata)
        assertEquals(listOf("Tomorrow, 9 AM", "In 3 days", "Next week"), presets.map { it.first })
        presets.forEach { (_, at) -> assertEquals(LocalTime.of(9, 0), at.atZone(kolkata).toLocalTime()) }
    }

    @Test
    fun `an edit sends only what changed, and an emptied note is cleared`() {
        val original = JobHuntFixtures.reminder(title = "Follow up", notes = "Ask about the team")
        val untouched = ReminderForm(kind = original.kind, title = original.title, notes = "Ask about the team", dueAt = JobHuntTime.parse(original.dueAt))
        val none = ReminderFormRules.update(original, untouched)
        assertNull(none.title)
        assertNull(none.dueAt)
        assertFalse(none.clearNotes)

        val moved = NOW.plusSeconds(86_400)
        val changed = ReminderFormRules.update(original, untouched.copy(notes = "", dueAt = moved))
        assertTrue(changed.clearNotes)
        assertEquals(JobHuntTime.format(moved), changed.dueAt)
    }

    // -- Editor -------------------------------------------------------------------------------

    @Test
    fun `a new reminder starts from the application, saves once per tap, and arms its alarm`() {
        repository.onGetApplication = { JobHuntFixtures.application(id = it, company = "Acme") }
        val due = NOW.plusSeconds(86_400)
        var attempts = 0
        repository.onCreateReminder = { appId, request, _ ->
            attempts++
            if (attempts == 1) throw IOException("dropped")
            JobHuntFixtures.reminder(applicationId = appId, title = request.title, dueAt = due)
        }
        val viewModel = ReminderEditorViewModel(repository, alarms, applicationId = 7, reminderId = null, now = { NOW })

        val editing = viewModel.uiState.value as ReminderEditorUiState.Editing
        assertEquals("Follow up with Acme", editing.form.title)
        assertEquals("Backend Engineer at Acme", editing.applicationLabel)

        viewModel.edit { it.copy(dueAt = due) }
        viewModel.save() // the response is lost
        assertNotNull((viewModel.uiState.value as ReminderEditorUiState.Editing).error)
        viewModel.save() // the student taps again

        assertEquals(ReminderEditorUiState.Saved, viewModel.uiState.value)
        assertEquals("the retry replays the same operation", 1, repository.idempotencyKeys.toSet().size)
        assertEquals(1, alarms.savedReminders.size)
    }

    @Test
    fun `an invalid form is not sent`() {
        repository.onGetApplication = { JobHuntFixtures.application(id = it) }
        val viewModel = ReminderEditorViewModel(repository, alarms, applicationId = 7, reminderId = null, now = { NOW })

        viewModel.save()

        val editing = viewModel.uiState.value as ReminderEditorUiState.Editing
        assertTrue(ReminderField.DUE_AT in editing.fieldErrors)
        assertFalse(repository.calls.any { it.startsWith("createReminder") })
    }

    @Test
    fun `editing loads the reminder and sends a partial update`() {
        val reminder = JobHuntFixtures.reminder(id = 11, title = "Follow up")
        repository.onGetReminder = { reminder }
        repository.onUpdateReminder = { _, update ->
            assertEquals("Send portfolio", update.title)
            assertNull(update.dueAt)
            reminder.copy(title = "Send portfolio")
        }
        val viewModel = ReminderEditorViewModel(repository, alarms, applicationId = 7, reminderId = 11, now = { NOW })

        viewModel.edit { it.copy(title = "Send portfolio") }
        viewModel.save()

        assertEquals(ReminderEditorUiState.Saved, viewModel.uiState.value)
        assertEquals("Send portfolio", alarms.savedReminders.single().title)
    }

    @Test
    fun `the server's own validation message is shown on a 422`() {
        repository.onGetApplication = { JobHuntFixtures.application(id = it) }
        repository.onCreateReminder = { _, _, _ -> throw httpExceptionWithBody(422, """{"detail":"Choose a due time within the next 3 years."}""") }
        val viewModel = ReminderEditorViewModel(repository, alarms, applicationId = 7, reminderId = null, now = { NOW })

        viewModel.edit { it.copy(dueAt = NOW.plusSeconds(60)) }
        viewModel.save()

        assertEquals("Choose a due time within the next 3 years.", (viewModel.uiState.value as ReminderEditorUiState.Editing).error)
        assertTrue(alarms.savedReminders.isEmpty())
    }

    @Test
    fun `a reminder that no longer exists cannot be edited`() {
        repository.onGetReminder = { throw httpException(404) }
        val viewModel = ReminderEditorViewModel(repository, alarms, applicationId = 7, reminderId = 11, now = { NOW })
        assertTrue(viewModel.uiState.value is ReminderEditorUiState.LoadError)
    }

    // -- Active list ---------------------------------------------------------------------------

    private fun activeList(vararg ids: Int) = ActiveRemindersDto(
        JobHuntFixtures.wire(NOW),
        ids.map { JobHuntFixtures.reminder(id = it, dueAt = NOW.plusSeconds(it * 600L)) },
    )

    @Test
    fun `completing a reminder takes it off the list and disarms it`() {
        repository.onActiveReminders = { activeList(1, 2) }
        repository.onCompleteReminder = { JobHuntFixtures.reminder(id = it, status = "completed") }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()

        viewModel.complete(1)

        val ready = viewModel.uiState.value as RemindersUiState.Ready
        assertEquals(listOf(2), ready.reminders.map { it.id })
        assertEquals("completed", alarms.savedReminders.single().status)
        assertTrue(ready.busy.isEmpty())
    }

    @Test
    fun `snoozing moves a reminder to its new place and reuses its key on retry`() {
        repository.onActiveReminders = { activeList(1, 2) }
        var attempts = 0
        repository.onSnoozeReminder = { id, request, _ ->
            attempts++
            if (attempts == 1) throw IOException("dropped")
            assertEquals(180, request.snoozeMinutes)
            JobHuntFixtures.reminder(id = id, status = "snoozed", dueAt = NOW, snoozedUntil = NOW.plusSeconds(10_800))
        }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()

        viewModel.snooze(1, SnoozeChoice.Minutes(180))
        viewModel.snooze(1, SnoozeChoice.Minutes(180))

        assertEquals(listOf(2, 1), (viewModel.uiState.value as RemindersUiState.Ready).reminders.map { it.id })
        assertEquals(1, repository.idempotencyKeys.toSet().size)
    }

    @Test
    fun `a reminder finished on another device is dropped and its alarm reconciled`() {
        var listCalls = 0
        repository.onActiveReminders = { listCalls++; if (listCalls == 1) activeList(1, 2) else activeList(2) }
        repository.onCompleteReminder = { throw httpExceptionWithBody(409, """{"detail":"This reminder is already cancelled."}""") }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()

        viewModel.complete(1)

        assertEquals(listOf(true), alarms.reconcileRequests)
        val ready = viewModel.uiState.value as RemindersUiState.Ready
        assertEquals(listOf(2), ready.reminders.map { it.id })
        assertEquals("the reason survives the reload", "This reminder is already cancelled.", ready.notice)
    }

    @Test
    fun `a deleted reminder is disarmed locally`() {
        repository.onActiveReminders = { activeList(1) }
        repository.onCancelReminder = { throw httpException(404) }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()

        viewModel.cancel(1)

        assertEquals(listOf(1), alarms.deletedReminders)
    }

    @Test
    fun `a failed refresh keeps the list and says so`() {
        var listCalls = 0
        repository.onActiveReminders = { listCalls++; if (listCalls == 1) activeList(1) else throw IOException("offline") }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()
        viewModel.load()

        val ready = viewModel.uiState.value as RemindersUiState.Ready
        assertEquals(listOf(1), ready.reminders.map { it.id })
        assertNotNull(ready.notice)
        assertFalse(ready.refreshing)
    }

    @Test
    fun `offline on first load is an offline error`() {
        repository.onActiveReminders = { throw IOException("offline") }
        val viewModel = RemindersViewModel(repository, alarms)
        viewModel.load()
        assertTrue((viewModel.uiState.value as RemindersUiState.Error).isOffline)
    }

    @Test
    fun `reminders group into overdue, today, this week and later in the student's zone`() {
        val zone = ZoneId.of("Asia/Kolkata") // NOW is 15:30 there
        val reminders = listOf(
            JobHuntFixtures.reminder(id = 1, dueAt = NOW.minusSeconds(3_600), isOverdue = true),
            JobHuntFixtures.reminder(id = 2, dueAt = NOW.plusSeconds(3_600)),
            JobHuntFixtures.reminder(id = 3, dueAt = NOW.plusSeconds(3L * 86_400)),
            JobHuntFixtures.reminder(id = 4, dueAt = NOW.plusSeconds(30L * 86_400)),
        )
        val groups = RemindersViewModel.group(reminders, NOW, zone)
        assertEquals(listOf("Overdue", "Today", "Next 7 days", "Later"), groups.map { it.title })
        assertEquals(listOf(listOf(1), listOf(2), listOf(3), listOf(4)), groups.map { g -> g.reminders.map { it.id } })
    }

    @Test
    fun `a reminder due late tonight in UTC can be tomorrow in the student's zone`() {
        // 20:00 UTC on 26 Dec is 01:30 on 27 Dec in Kolkata: "Next 7 days", not "Today".
        val reminder = JobHuntFixtures.reminder(id = 1, dueAt = Instant.parse("2026-12-26T20:00:00Z"))
        val groups = RemindersViewModel.group(listOf(reminder), NOW, kolkata)
        assertEquals("Next 7 days", groups.single().title)
        assertEquals("Today", RemindersViewModel.group(listOf(reminder), NOW, ZoneId.of("UTC")).single().title)
    }

    @Test
    fun `empty groups are left out`() {
        val groups = RemindersViewModel.group(listOf(JobHuntFixtures.reminder(dueAt = NOW.plusSeconds(60))), NOW, kolkata)
        assertEquals(listOf("Today"), groups.map { it.title })
    }
}
