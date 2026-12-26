package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.fakes.FakeJobApplicationsRepository
import com.aiplacementos.app.fakes.FakeJobHuntAlarmUpdates
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.httpException
import com.aiplacementos.app.fakes.httpExceptionWithBody
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ApplicationViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeJobApplicationsRepository()
    private val alarms = FakeJobHuntAlarmUpdates()

    private fun detailServer(
        status: () -> String = { "applied" },
        reminders: () -> List<com.aiplacementos.app.data.remote.ApplicationReminderDto> = { listOf(JobHuntFixtures.reminder(id = 11)) },
    ) {
        repository.onGetApplication = { JobHuntFixtures.application(id = it, status = status()) }
        repository.onApplicationReminders = { reminders() }
        repository.onApplicationInterviews = { listOf(JobHuntFixtures.interview(id = 21)) }
        repository.onStatusHistory = { listOf(JobHuntFixtures.statusEvent()) }
    }

    // -- Detail -------------------------------------------------------------------------------

    @Test
    fun `the detail page loads the application with its reminders, rounds and history`() {
        detailServer()
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        val detail = (viewModel.uiState.value as ApplicationDetailUiState.Ready).detail
        assertEquals(7, detail.application.id)
        assertEquals(listOf(11), detail.reminders.map { it.id })
        assertEquals(listOf(21), detail.interviews.map { it.id })
        assertEquals(1, detail.history.size)
    }

    @Test
    fun `another student's application is simply not found`() {
        repository.onGetApplication = { throw httpException(404) }
        repository.onApplicationReminders = { throw httpException(404) }
        repository.onApplicationInterviews = { throw httpException(404) }
        repository.onStatusHistory = { throw httpException(404) }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 999)
        viewModel.load()

        val error = viewModel.uiState.value as ApplicationDetailUiState.Error
        assertTrue(error.notFound)
    }

    @Test
    fun `a status change goes through the server and re-reads the append-only history`() {
        detailServer()
        repository.onChangeStatus = { id, to, note ->
            assertEquals("Recruiter called", note)
            JobHuntFixtures.application(id = id, status = to)
        }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()
        repository.onStatusHistory = { listOf(JobHuntFixtures.statusEvent(1), JobHuntFixtures.statusEvent(2, from = "applied", to = "interview")) }

        viewModel.changeStatus(ApplicationStatus.INTERVIEW, "  Recruiter called ")

        val ready = viewModel.uiState.value as ApplicationDetailUiState.Ready
        assertEquals("interview", ready.detail.application.status)
        assertEquals(2, ready.detail.history.size)
        assertFalse(ready.busy)
    }

    @Test
    fun `a refused transition reloads the real status and says why`() {
        var status = "applied"
        detailServer(status = { status })
        repository.onChangeStatus = { _, _, _ ->
            status = "rejected" // moved on another device
            throw httpExceptionWithBody(409, """{"detail":"Can't move from rejected to interview."}""")
        }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        viewModel.changeStatus(ApplicationStatus.INTERVIEW, null)

        val ready = viewModel.uiState.value as ApplicationDetailUiState.Ready
        assertEquals("rejected", ready.detail.application.status)
        assertEquals("Can't move from rejected to interview.", ready.notice)
    }

    @Test
    fun `deleting the application disarms every alarm the server deleted with it`() {
        detailServer()
        val result = JobApplicationDeleteResultDto(deletedReminderIds = listOf(11, 12), deletedInterviewIds = listOf(21))
        repository.onDeleteApplication = { result }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        viewModel.deleteApplication()

        assertEquals(ApplicationDetailUiState.Deleted, viewModel.uiState.value)
        assertEquals(listOf(result), alarms.deletedApplications)
    }

    @Test
    fun `a failed delete keeps the page and arms nothing differently`() {
        detailServer()
        repository.onDeleteApplication = { throw IOException("offline") }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        viewModel.deleteApplication()

        val ready = viewModel.uiState.value as ApplicationDetailUiState.Ready
        assertFalse(ready.busy)
        assertTrue(ready.notice != null)
        assertTrue(alarms.deletedApplications.isEmpty())
    }

    @Test
    fun `completing a reminder from the application page updates it in place`() {
        detailServer()
        repository.onCompleteReminder = { JobHuntFixtures.reminder(id = it, status = "completed") }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        viewModel.completeReminder(11)

        val detail = (viewModel.uiState.value as ApplicationDetailUiState.Ready).detail
        assertEquals("completed", detail.reminders.single().status)
        assertEquals(listOf(11), alarms.savedReminders.map { it.id })
    }

    @Test
    fun `deleting a reminder removes it and its alarm`() {
        detailServer()
        repository.onDeleteReminder = { listOf(it) }
        val viewModel = ApplicationDetailViewModel(repository, alarms, applicationId = 7)
        viewModel.load()

        viewModel.deleteReminder(11)

        assertTrue((viewModel.uiState.value as ApplicationDetailUiState.Ready).detail.reminders.isEmpty())
        assertEquals(listOf(11), alarms.deletedReminders)
    }

    // -- Editor -------------------------------------------------------------------------------

    @Test
    fun `logging an application needs a role and company and only a web link`() {
        val errors = ApplicationFormRules.validate(ApplicationForm(jobUrl = "javascript:alert(1)"), isEdit = false)
        assertEquals(setOf(ApplicationField.ROLE_TITLE, ApplicationField.COMPANY_NAME, ApplicationField.JOB_URL), errors.keys)
        assertTrue(ApplicationFormRules.validate(ApplicationForm("SDE", "Acme", jobUrl = "https://acme.dev/jobs/1"), isEdit = false).isEmpty())
    }

    @Test
    fun `an edit never sends role, company or status, and clears emptied fields`() {
        val original = JobHuntFixtures.application(location = "Pune", notes = "Referral", workMode = "hybrid")
        val update = ApplicationFormRules.update(
            original,
            ApplicationForm(roleTitle = "Changed", companyName = "Changed", status = "offer", location = "", notes = "Referral", workMode = "remote"),
        )
        assertTrue(update.clearLocation)
        assertNull(update.notes)
        assertFalse(update.clearNotes)
        assertEquals("remote", update.workMode)
    }

    @Test
    fun `a new application is created with the chosen starting status`() {
        repository.onCreateApplication = { request ->
            assertEquals("applied", request.status)
            assertEquals("Acme", request.companyName)
            assertNull(request.jobUrl)
            JobHuntFixtures.application(id = 42)
        }
        val viewModel = ApplicationEditorViewModel(repository, applicationId = null)

        viewModel.edit { it.copy(roleTitle = " SDE ", companyName = "Acme") }
        viewModel.save()

        assertEquals(ApplicationEditorUiState.Saved(42), viewModel.uiState.value)
    }

    // -- List ---------------------------------------------------------------------------------

    @Test
    fun `the list pages by offset and never shows a row twice`() {
        repository.onList = { _, limit, offset ->
            when (offset) {
                0 -> (1..limit).map { JobHuntFixtures.application(id = it) }
                else -> listOf(JobHuntFixtures.application(id = limit), JobHuntFixtures.application(id = limit + 1))
            }
        }
        val viewModel = ApplicationsListViewModel(repository, pageSize = 3)
        viewModel.load()
        assertTrue((viewModel.uiState.value as ApplicationsListUiState.Ready).canLoadMore)

        viewModel.loadMore()

        val ready = viewModel.uiState.value as ApplicationsListUiState.Ready
        assertEquals(listOf(1, 2, 3, 4), ready.applications.map { it.id })
        assertFalse("a short page is the last page", ready.canLoadMore)
        assertEquals(listOf("listApplications(null,3,0)", "listApplications(null,3,3)"), repository.calls)
    }

    @Test
    fun `filtering is done by the server`() {
        repository.onList = { status, _, _ -> listOf(JobHuntFixtures.application(id = 5, status = status ?: "applied")) }
        val viewModel = ApplicationsListViewModel(repository)
        viewModel.load()

        viewModel.setFilter(ApplicationStatus.OFFER)

        val ready = viewModel.uiState.value as ApplicationsListUiState.Ready
        assertEquals("offer", ready.filter)
        assertEquals("listApplications(offer,100,0)", repository.calls.last())
    }
}
