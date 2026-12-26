package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.UpcomingInterviewsDto
import com.aiplacementos.app.fakes.FakeJobApplicationsRepository
import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import com.aiplacementos.app.fakes.httpException
import com.aiplacementos.app.fakes.httpExceptionWithBody
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InterviewViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeJobApplicationsRepository()
    private val alarms = FakeJobHuntAlarmUpdates()

    // -- Form rules ----------------------------------------------------------------------------

    @Test
    fun `an interview time must be inside the server's window`() {
        assertTrue(InterviewFormRules.validate(InterviewForm(scheduledAt = null), NOW).isEmpty())
        assertTrue(InterviewFormRules.validate(InterviewForm(scheduledAt = NOW.minusSeconds(86_400)), NOW).isEmpty())
        val tooFar = InterviewForm(scheduledAt = NOW.plusSeconds(4L * 365 * 86_400))
        assertEquals(setOf(InterviewField.SCHEDULED_AT), InterviewFormRules.validate(tooFar, NOW).keys)
    }

    @Test
    fun `length is blank or 5 to 1440 minutes`() {
        fun errors(minutes: String) = InterviewFormRules.validate(InterviewForm(durationMinutes = minutes), NOW).keys
        assertTrue(errors("").isEmpty())
        assertTrue(errors("5").isEmpty())
        assertTrue(errors("1440").isEmpty())
        assertEquals(setOf(InterviewField.DURATION), errors("4"))
        assertEquals(setOf(InterviewField.DURATION), errors("1441"))
    }

    @Test
    fun `script and local-file links are refused before sending, plain addresses are not`() {
        fun errors(location: String) = InterviewFormRules.validate(InterviewForm(locationOrLink = location), NOW)
        assertEquals(InterviewFormRules.UNSAFE_LINK_MESSAGE, errors("javascript:alert(1)")[InterviewField.LOCATION])
        assertEquals(InterviewFormRules.UNSAFE_LINK_MESSAGE, errors("  INTENT://x#Intent;end")[InterviewField.LOCATION])
        assertEquals(InterviewFormRules.UNSAFE_LINK_MESSAGE, errors("file:///sdcard/x")[InterviewField.LOCATION])
        assertTrue(errors("Tower B, Floor 4").isEmpty())
        assertTrue(errors("https://meet.example.com/abc").isEmpty())
        assertTrue(errors("Room 4: main hall").isEmpty())
    }

    @Test
    fun `a new round omits empty fields and lets the server number it`() {
        val request = InterviewFormRules.create(
            InterviewForm(interviewType = "hr", mode = "phone", scheduledAt = Instant.parse("2026-12-28T09:30:00Z"), durationMinutes = "30"),
        )
        assertNull(request.round)
        assertEquals("hr", request.interviewType)
        assertEquals("2026-12-28T09:30:00Z", request.scheduledAt)
        assertEquals(30, request.durationMinutes)
        assertNull(request.locationOrLink)
        assertNull(request.outcome)
    }

    @Test
    fun `an edit sends only what changed and clears what was emptied`() {
        val original = JobHuntFixtures.interview(locationOrLink = "https://meet.example.com/abc", prepNotes = "Revise graphs", durationMinutes = 60)
        val untouched = InterviewFormRules.formOf(original)
        val none = InterviewFormRules.update(original, untouched)
        assertNull(none.interviewType)
        assertNull(none.scheduledAt)
        assertNull(none.locationOrLink)
        assertNull(none.outcome)
        assertFalse(none.clearLocationOrLink || none.clearPrepNotes || none.clearDurationMinutes || none.clearScheduledAt)

        val edited = InterviewFormRules.update(
            original,
            untouched.copy(prepNotes = "", durationMinutes = "", scheduledAt = null, outcome = "passed", feedback = "Went well"),
        )
        assertTrue(edited.clearPrepNotes)
        assertTrue(edited.clearDurationMinutes)
        assertTrue(edited.clearScheduledAt)
        assertEquals("passed", edited.outcome)
        assertEquals("Went well", edited.feedback)
    }

    // -- Editor -------------------------------------------------------------------------------

    @Test
    fun `scheduling a round is keyed per tap and arms its heads-up`() {
        repository.onGetApplication = { JobHuntFixtures.application(id = it) }
        var attempts = 0
        repository.onCreateInterview = { appId, request, _ ->
            attempts++
            if (attempts == 1) throw IOException("dropped")
            JobHuntFixtures.interview(applicationId = appId, type = request.interviewType)
        }
        val viewModel = InterviewEditorViewModel(repository, alarms, applicationId = 7, interviewId = null, now = { NOW })
        assertNull((viewModel.uiState.value as InterviewEditorUiState.Editing).round)

        viewModel.edit { it.copy(scheduledAt = NOW.plusSeconds(86_400)) }
        viewModel.save()
        viewModel.save()

        assertEquals(InterviewEditorUiState.Saved, viewModel.uiState.value)
        assertEquals(2, repository.idempotencyKeys.size)
        assertEquals(1, repository.idempotencyKeys.toSet().size)
        assertEquals(1, alarms.savedInterviews.size)
    }

    @Test
    fun `a refused link shows the server's message and arms nothing`() {
        repository.onGetApplication = { JobHuntFixtures.application(id = it) }
        repository.onCreateInterview = { _, _, _ ->
            throw httpExceptionWithBody(422, """{"detail":"That meeting link could not be saved. Enter a full https:// link, or the address as text."}""")
        }
        val viewModel = InterviewEditorViewModel(repository, alarms, applicationId = 7, interviewId = null, now = { NOW })

        viewModel.edit { it.copy(locationOrLink = "https://10.0.0.5/meet") }
        viewModel.save()

        val editing = viewModel.uiState.value as InterviewEditorUiState.Editing
        assertEquals(InterviewFormRules.UNSAFE_LINK_MESSAGE, editing.error)
        assertTrue(alarms.savedInterviews.isEmpty())
    }

    @Test
    fun `editing a round shows its number and records an outcome`() {
        val interview = JobHuntFixtures.interview(id = 21, round = 2)
        repository.onGetInterview = { interview }
        repository.onUpdateInterview = { _, update ->
            assertEquals("passed", update.outcome)
            interview.copy(outcome = "passed", isUpcoming = false)
        }
        val viewModel = InterviewEditorViewModel(repository, alarms, applicationId = 7, interviewId = 21, now = { NOW })
        assertEquals(2, (viewModel.uiState.value as InterviewEditorUiState.Editing).round)

        viewModel.edit { it.copy(outcome = "passed") }
        viewModel.save()

        assertEquals(InterviewEditorUiState.Saved, viewModel.uiState.value)
        assertEquals("passed", alarms.savedInterviews.single().outcome)
    }

    // -- Detail -------------------------------------------------------------------------------

    @Test
    fun `cancelling a round goes through the server and disarms it`() {
        repository.onGetInterview = { JobHuntFixtures.interview(id = it) }
        repository.onCancelInterview = { JobHuntFixtures.interview(id = it, outcome = "cancelled") }
        val viewModel = InterviewDetailViewModel(repository, alarms, interviewId = 21)
        viewModel.load()

        viewModel.cancelRound()

        val ready = viewModel.uiState.value as InterviewDetailUiState.Ready
        assertEquals("cancelled", ready.interview.outcome)
        assertFalse(ready.busy)
        assertEquals("cancelled", alarms.savedInterviews.single().outcome)
    }

    @Test
    fun `a round whose outcome is recorded cannot be cancelled, and the page says why`() {
        var gets = 0
        repository.onGetInterview = { gets++; JobHuntFixtures.interview(id = it, outcome = if (gets == 1) "pending" else "passed") }
        repository.onCancelInterview = { throw httpExceptionWithBody(409, """{"detail":"This interview's outcome is already recorded as passed."}""") }
        val viewModel = InterviewDetailViewModel(repository, alarms, interviewId = 21)
        viewModel.load()

        viewModel.cancelRound()

        val ready = viewModel.uiState.value as InterviewDetailUiState.Ready
        assertEquals("passed", ready.interview.outcome)
        assertEquals("This interview's outcome is already recorded as passed.", ready.notice)
        assertFalse(InterviewDetailViewModel.canCancel(ready.interview))
    }

    @Test
    fun `deleting a round disarms it and leaves the page`() {
        repository.onGetInterview = { JobHuntFixtures.interview(id = it) }
        repository.onDeleteInterview = { }
        val viewModel = InterviewDetailViewModel(repository, alarms, interviewId = 21)
        viewModel.load()

        viewModel.delete()

        assertEquals(InterviewDetailUiState.Deleted, viewModel.uiState.value)
        assertEquals(listOf(21), alarms.deletedInterviews)
    }

    @Test
    fun `a round deleted elsewhere is not found, and its alarm goes`() {
        repository.onGetInterview = { throw httpException(404) }
        val viewModel = InterviewDetailViewModel(repository, alarms, interviewId = 21)
        viewModel.load()

        assertTrue((viewModel.uiState.value as InterviewDetailUiState.Error).notFound)
        assertEquals(listOf(21), alarms.deletedInterviews)
    }

    @Test
    fun `only a started round still marked scheduled asks for its outcome`() {
        assertTrue(InterviewDetailViewModel.awaitsOutcome(JobHuntFixtures.interview(scheduledAt = NOW.minusSeconds(3_600)), NOW))
        assertFalse(InterviewDetailViewModel.awaitsOutcome(JobHuntFixtures.interview(scheduledAt = NOW.plusSeconds(3_600)), NOW))
        assertFalse(InterviewDetailViewModel.awaitsOutcome(JobHuntFixtures.interview(scheduledAt = null), NOW))
        assertFalse(InterviewDetailViewModel.awaitsOutcome(JobHuntFixtures.interview(scheduledAt = NOW.minusSeconds(3_600), outcome = "passed"), NOW))
    }

    @Test
    fun `recording an outcome only accepts what can be recorded`() {
        repository.onGetInterview = { JobHuntFixtures.interview(id = it, scheduledAt = NOW.minusSeconds(3_600)) }
        repository.onUpdateInterview = { id, update -> JobHuntFixtures.interview(id = id, outcome = update.outcome!!, scheduledAt = NOW.minusSeconds(3_600)) }
        val viewModel = InterviewDetailViewModel(repository, alarms, interviewId = 21)
        viewModel.load()

        viewModel.recordOutcome("cancelled") // goes through the cancel endpoint, never here
        assertFalse(repository.calls.any { it.startsWith("updateInterview") })

        viewModel.recordOutcome("no_show")
        assertEquals("no_show", (viewModel.uiState.value as InterviewDetailUiState.Ready).interview.outcome)
    }

    // -- Agenda -------------------------------------------------------------------------------

    @Test
    fun `the agenda groups rounds by the local day they start`() {
        val kolkata = ZoneId.of("Asia/Kolkata")
        val interviews = listOf(
            JobHuntFixtures.interview(id = 3, scheduledAt = Instant.parse("2026-12-27T20:00:00Z")), // 28 Dec, 01:30 local
            JobHuntFixtures.interview(id = 1, scheduledAt = Instant.parse("2026-12-27T04:00:00Z")), // 27 Dec, 09:30 local
            JobHuntFixtures.interview(id = 2, scheduledAt = Instant.parse("2026-12-27T10:00:00Z")), // 27 Dec, 15:30 local
        )
        val days = InterviewAgendaViewModel.byDay(interviews, kolkata)
        assertEquals(listOf(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28)), days.map { it.date })
        assertEquals(listOf(listOf(1, 2), listOf(3)), days.map { day -> day.interviews.map { it.id } })
    }

    @Test
    fun `the agenda loads upcoming rounds and keeps them through a failed refresh`() {
        var calls = 0
        repository.onUpcomingInterviews = {
            calls++
            if (calls > 1) throw IOException("offline")
            UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), listOf(JobHuntFixtures.interview(id = 21)))
        }
        val viewModel = InterviewAgendaViewModel(repository)
        viewModel.load()
        viewModel.load()

        val ready = viewModel.uiState.value as InterviewAgendaUiState.Ready
        assertEquals(listOf(21), ready.interviews.map { it.id })
        assertTrue(ready.notice != null)
    }

    @Test
    fun `a wall-clock interview time is sent as its UTC instant`() {
        val start = JobHuntTime.fromLocal(LocalDate.of(2026, 12, 28), java.time.LocalTime.of(15, 0), ZoneId.of("Asia/Kolkata"))
        assertEquals("2026-12-28T09:30:00Z", InterviewFormRules.create(InterviewForm(scheduledAt = start)).scheduledAt)
    }
}
