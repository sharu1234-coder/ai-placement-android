package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.ActiveRemindersDto
import com.aiplacementos.app.data.remote.NextActionsDto
import com.aiplacementos.app.data.remote.UpcomingInterviewsDto
import com.aiplacementos.app.fakes.FakeJobApplicationsRepository
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import com.aiplacementos.app.fakes.httpExceptionWithBody
import java.io.IOException
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PipelineAndInsightsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeJobApplicationsRepository()

    private fun pipelineServer(actions: () -> List<com.aiplacementos.app.data.remote.NextActionDto>) {
        repository.onNextActions = { NextActionsDto(JobHuntFixtures.wire(NOW), actions(), totalAvailable = actions().size, dismissedCount = 0) }
        repository.onUpcomingInterviews = { UpcomingInterviewsDto(JobHuntFixtures.wire(NOW), listOf(JobHuntFixtures.interview())) }
        repository.onActiveReminders = {
            ActiveRemindersDto(
                JobHuntFixtures.wire(NOW),
                listOf(JobHuntFixtures.reminder(id = 1, isOverdue = true), JobHuntFixtures.reminder(id = 2)),
            )
        }
        repository.onAnalytics = { _, _ -> JobHuntFixtures.analytics() }
    }

    // -- Pipeline home ----------------------------------------------------------------------------

    @Test
    fun `the pipeline home shows the server's actions in the server's order`() {
        val actions = listOf(
            JobHuntFixtures.nextAction(type = "prepare_for_interview", priority = "high", fingerprint = "a"),
            JobHuntFixtures.nextAction(type = "follow_up_application", priority = "medium", fingerprint = "b"),
        )
        pipelineServer { actions }
        val viewModel = PipelineDashboardViewModel(repository)
        viewModel.load()

        val dashboard = (viewModel.uiState.value as PipelineDashboardUiState.Ready).dashboard
        assertEquals(actions, dashboard.actions)
        assertEquals(1, dashboard.overdueReminders)
        assertEquals(15, dashboard.pipeline.totalApplications)
        assertTrue(repository.calls.contains("nextActions(20)"))
    }

    @Test
    fun `dismissing sends the shown fingerprint and removes the action`() {
        val action = JobHuntFixtures.nextAction(fingerprint = "fp-shown")
        pipelineServer { listOf(action) }
        repository.onDismissNextAction = { assertEquals("fp-shown", it.fingerprint) }
        val viewModel = PipelineDashboardViewModel(repository)
        viewModel.load()

        viewModel.dismiss(action)

        val ready = viewModel.uiState.value as PipelineDashboardUiState.Ready
        assertTrue(ready.dashboard.actions.isEmpty())
        assertEquals(1, ready.dashboard.dismissedCount)
        assertTrue(ready.dismissing.isEmpty())
    }

    @Test
    fun `a stale dismissal reloads the current list and says why`() {
        var served = listOf(JobHuntFixtures.nextAction(fingerprint = "old"))
        pipelineServer { served }
        repository.onDismissNextAction = {
            served = listOf(JobHuntFixtures.nextAction(fingerprint = "new"))
            throw httpExceptionWithBody(409, """{"detail":"This suggestion has changed. Refresh to see the latest."}""")
        }
        val viewModel = PipelineDashboardViewModel(repository)
        viewModel.load()

        viewModel.dismiss(JobHuntFixtures.nextAction(fingerprint = "old"))

        val ready = viewModel.uiState.value as PipelineDashboardUiState.Ready
        assertEquals(listOf("new"), ready.dashboard.actions.map { it.fingerprint })
        assertEquals("This suggestion has changed. Refresh to see the latest.", ready.notice)
    }

    @Test
    fun `offline on first open is an offline error, offline on refresh keeps the page`() {
        repository.onNextActions = { throw IOException("offline") }
        repository.onUpcomingInterviews = { throw IOException("offline") }
        repository.onActiveReminders = { throw IOException("offline") }
        repository.onAnalytics = { _, _ -> throw IOException("offline") }
        val cold = PipelineDashboardViewModel(repository)
        cold.load()
        assertTrue((cold.uiState.value as PipelineDashboardUiState.Error).isOffline)

        pipelineServer { emptyList() }
        val warm = PipelineDashboardViewModel(repository)
        warm.load()
        repository.onNextActions = { throw IOException("offline") }
        warm.load()
        val ready = warm.uiState.value as PipelineDashboardUiState.Ready
        assertTrue(ready.notice != null)
    }

    // -- Insights ---------------------------------------------------------------------------------

    @Test
    fun `insights ask for an explicit period ending now`() {
        val asked = mutableListOf<Pair<Instant?, Instant?>>()
        repository.onAnalytics = { start, end -> asked += start to end; JobHuntFixtures.analytics() }
        val viewModel = InsightsViewModel(repository, now = { NOW })

        viewModel.load()
        viewModel.selectPeriod(InsightsPeriod.LAST_30_DAYS)

        assertEquals(NOW.minus(Duration.ofDays(90)) to NOW, asked[0])
        assertEquals(NOW.minus(Duration.ofDays(30)) to NOW, asked[1])
        assertEquals(InsightsPeriod.LAST_30_DAYS, viewModel.uiState.value.period)
    }

    @Test
    fun `the longest period stays inside the server's five-year limit`() {
        val (start, end) = InsightsPeriod.LAST_5_YEARS.range(NOW)
        assertTrue(Duration.between(start, end) <= Duration.ofDays(5L * 366))
        assertEquals(InsightsPeriod.LAST_90_DAYS, InsightsPeriod.DEFAULT)
    }

    @Test
    fun `reselecting the shown period does not refetch`() {
        repository.onAnalytics = { _, _ -> JobHuntFixtures.analytics() }
        val viewModel = InsightsViewModel(repository, now = { NOW })
        viewModel.load()
        viewModel.selectPeriod(InsightsPeriod.DEFAULT)
        assertEquals(1, repository.calls.count { it == "analytics" })
    }

    @Test
    fun `a small sample arrives flagged with its note, and a rate with nothing to measure is a dash`() {
        repository.onAnalytics = { _, _ ->
            JobHuntFixtures.analytics(submitted = 0, eligible = 0, responded = 0, smallSample = true, sampleNote = "Fewer than 10 eligible applications.")
        }
        val viewModel = InsightsViewModel(repository, now = { NOW })
        viewModel.load()

        val historical = (viewModel.uiState.value as InsightsUiState.Ready).analytics.historical
        assertTrue(historical.isSmallSample)
        assertEquals("Fewer than 10 eligible applications.", historical.sampleNote)
        assertNull(historical.responseRate.rate)
        assertEquals(JobHuntOsFormat.NO_VALUE, JobHuntOsFormat.rate(historical.responseRate))
        assertNull(InsightsViewModel.percent(historical.responseRate.rate))
    }

    @Test
    fun `a rate bar rounds the way the label does`() {
        assertEquals(36, InsightsViewModel.percent(4.0 / 11))
        assertEquals("36%", JobHuntOsFormat.rate(JobHuntFixtures.rate(4, 11)))
        assertEquals(100, InsightsViewModel.percent(1.0))
        assertEquals(0, InsightsViewModel.percent(0.0))
    }
}
