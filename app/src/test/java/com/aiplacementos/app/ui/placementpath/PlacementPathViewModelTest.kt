package com.aiplacementos.app.ui.placementpath

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.NextBestActionDto
import com.aiplacementos.app.data.remote.PlacementPathDto
import com.aiplacementos.app.data.remote.PlacementPathGenerationStatusDto
import com.aiplacementos.app.data.remote.PlacementPathStageDto
import com.aiplacementos.app.data.remote.PlacementPathTopicDto
import com.aiplacementos.app.fakes.FakePlacementPathRepository
import com.aiplacementos.app.fakes.httpException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private fun topic(
    id: Int,
    status: String = "not_started",
    priority: String = "medium",
    trackKey: String = "sql",
) = PlacementPathTopicDto(
    id = id,
    stage = "core_technical",
    trackKey = trackKey,
    topicKey = "topic_$id",
    title = "Topic $id",
    whyItMatters = "Because.",
    skillTag = "Skill $id",
    status = status,
    priority = priority,
    prerequisiteTopicId = null,
    hasPractice = true,
    completedVia = null,
)

/** The 202 handoff: a generation has started and there is nothing else true to say yet. */
private fun accepted() = PlacementPathGenerationStatusDto(
    state = "processing",
    detail = "Still working on this -- it usually takes a couple of minutes.",
    pathId = null,
)

/** What the server says about a student who has never started a generation. */
private fun nothingRunning() = PlacementPathGenerationStatusDto(
    state = "none",
    detail = "Nothing is running.",
    pathId = null,
)

private fun completed(pathId: Int) = PlacementPathGenerationStatusDto(
    state = "completed",
    detail = "Finished.",
    pathId = pathId,
)

private fun pathDto(topics: List<PlacementPathTopicDto>, id: Int = 1) = PlacementPathDto(
    id = id,
    status = "active",
    createdAt = "2026-08-01T00:00:00Z",
    completedTopics = topics.count { it.status == "completed" },
    totalTopics = topics.size,
    stages = listOf(PlacementPathStageDto(stage = "core_technical", topics = topics)),
    nextBestAction = NextBestActionDto(topicId = topics.first().id, title = topics.first().title, reason = "Start here."),
)

class PlacementPathViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads NoPath state when getCurrent returns null`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
        }
        val viewModel = PlacementPathViewModel(repository)

        assertEquals(PlacementPathUiState.NoPath, viewModel.uiState.value)
    }

    @Test
    fun `loads Success state with stages and topics when a path exists`() {
        val path = pathDto(listOf(topic(1)))
        val repository = FakePlacementPathRepository().apply {
            currentResult = { path }
        }
        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value
        assertTrue(state is PlacementPathUiState.Success)
        assertEquals(1, (state as PlacementPathUiState.Success).path.totalTopics)
    }

    @Test
    fun `network failure on load shows Error state`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { throw RuntimeException("boom") }
        }
        val viewModel = PlacementPathViewModel(repository)

        assertTrue(viewModel.uiState.value is PlacementPathUiState.Error)
    }

    // Real-device finding: load() previously caught every Exception identically and always
    // showed "Check your connection", even for a 401 (expired session) or a 500 (server
    // bug) -- indistinguishable from an actual dropped Wi-Fi connection. These four cases
    // pin down the classification now expected of load()'s catch block.

    @Test
    fun `genuine connectivity failure on load is flagged as a network error`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { throw UnknownHostException("no route to host") }
        }
        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value as PlacementPathUiState.Error
        assertTrue(state.isNetworkError)
        assertTrue(state.message.contains("connection", ignoreCase = true))
    }

    @Test
    fun `timeout on load gets a distinct message, not the connectivity message`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { throw SocketTimeoutException("timeout") }
        }
        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value as PlacementPathUiState.Error
        assertFalse(state.isNetworkError)
        assertTrue(state.message.contains("too long", ignoreCase = true))
    }

    @Test
    fun `expired session on load shows a sign-in message, not a connectivity message`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { throw httpException(401) }
        }
        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value as PlacementPathUiState.Error
        assertFalse(state.isNetworkError)
        assertTrue(state.message.contains("session", ignoreCase = true))
    }

    @Test
    fun `server error on load is reported as a server problem, not a connectivity problem`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { throw httpException(500) }
        }
        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value as PlacementPathUiState.Error
        assertFalse(state.isNetworkError)
        assertTrue(state.message.contains("our server", ignoreCase = true))
    }

    @Test
    fun `generate transitions to Success on completion`() {
        val path = pathDto(listOf(topic(1)))
        var generated = false
        val repository = FakePlacementPathRepository().apply {
            // Null until the generation has been accepted, then the path -- which is what the
            // server does now that /generate answers 202 and the path arrives via /current.
            currentResult = { if (generated) path else null }
            generateResult = {
                generated = true
                accepted()
            }
            // In order: what the server says before anything has been asked of it, then
            // what it says once the deferred generation has finished. Scripting only
            // `completed` claimed a finished generation existed before generate() was ever
            // called, which is not a state the server can be in.
            generationStatuses = listOf(nothingRunning(), completed(path.id))
        }
        val viewModel = PlacementPathViewModel(repository)
        assertEquals(PlacementPathUiState.NoPath, viewModel.uiState.value)

        viewModel.generate()

        val state = viewModel.uiState.value
        assertTrue("state was $state", state is PlacementPathUiState.Success)
        assertEquals(path.id, (state as PlacementPathUiState.Success).path.id)
    }

    @Test
    fun `a generation reported as finished with no roadmap to show does not loop`() {
        // Pins the cycle that cost three and a half hours of CPU in this very suite, and which
        // the suite reported as nothing at all, because a hung test is not a failing test:
        // `completed` with no current path closed a loop through load() ->
        // resumeOrOfferGeneration() -> load(), and each turn launched a coroutine rather than
        // recursing, so there was no StackOverflowError to end it. On a phone that is a hot
        // device and a flat battery behind a roadmap screen that looks like it is just loading.
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
            generationStatuses = listOf(completed(pathId = 7))
        }

        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value
        assertTrue("state was $state", state is PlacementPathUiState.Error)
        // Deliberately not NoPath. The server believes it built a roadmap, so a Generate button
        // here would buy a second ~163s generation for one that is supposed to already exist.
        assertTrue(
            "message was ${(state as PlacementPathUiState.Error).message}",
            state.message.contains("finished building"),
        )
        // Exactly two path reads -- the load that found nothing, and the one read that followed
        // `completed` -- and one status read. The bound is the point of the test.
        assertEquals(2, repository.currentReads)
        assertEquals(1, repository.generationStatusReads)
    }

    @Test
    fun `generate reports a failed generation rather than an empty roadmap`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
            generateResult = { accepted() }
            generationStatuses = listOf(
                PlacementPathGenerationStatusDto(state = "failed", detail = "It broke.", pathId = null),
            )
        }
        val viewModel = PlacementPathViewModel(repository)

        viewModel.generate()

        val state = viewModel.uiState.value
        assertTrue("state was $state", state is PlacementPathUiState.Error)
        assertTrue((state as PlacementPathUiState.Error).message.contains("try again", ignoreCase = true))
    }

    @Test
    fun `an unconfirmed generation is never described as a failure`() {
        // The distinction the state exists for. The server does not know it failed, so the app
        // must not say it did -- and must still tell the student what to do next.
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
            generateResult = { accepted() }
            generationStatuses = listOf(
                PlacementPathGenerationStatusDto(
                    state = "unconfirmed",
                    detail = "Started, never reported back.",
                    pathId = null,
                ),
            )
        }
        val viewModel = PlacementPathViewModel(repository)

        viewModel.generate()

        val message = (viewModel.uiState.value as PlacementPathUiState.Error).message
        assertFalse(message.contains("failed", ignoreCase = true))
        assertTrue(message.contains("lost track", ignoreCase = true))
    }

    @Test
    fun `a generation running from before this screen opened is picked up, not restarted`() {
        // Onboarding starts the generation and does not wait for it, and the app can be killed
        // mid-generation. Either way the student arrives with no path and one running, and the
        // screen must show Generating rather than a Generate button that would start a second.
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
            generationStatuses = listOf(
                PlacementPathGenerationStatusDto(
                    state = "processing",
                    detail = "Still working on this.",
                    pathId = null,
                ),
            )
        }

        val viewModel = PlacementPathViewModel(repository)

        assertEquals(PlacementPathUiState.Generating, viewModel.uiState.value)
        assertTrue("the screen must not have started its own generation", repository.keys.isEmpty())
    }

    @Test
    fun `a student with no path and no generation still gets the prompt`() {
        val repository = FakePlacementPathRepository().apply { currentResult = { null } }

        val viewModel = PlacementPathViewModel(repository)

        assertEquals(PlacementPathUiState.NoPath, viewModel.uiState.value)
        assertEquals(1, repository.generationStatusReads)
    }

    @Test
    fun `a generation that finished while the app was closed is loaded, not regenerated`() {
        val path = pathDto(listOf(topic(1)))
        var reads = 0
        val repository = FakePlacementPathRepository().apply {
            // Absent on the first read, present on the reload the completed status triggers.
            currentResult = { if (reads++ == 0) null else path }
            generationStatuses = listOf(completed(path.id))
        }

        val viewModel = PlacementPathViewModel(repository)

        val state = viewModel.uiState.value
        assertTrue("state was $state", state is PlacementPathUiState.Success)
        assertTrue("no second generation may be paid for", repository.keys.isEmpty())
    }

    @Test
    fun `generate on 422 shows the no-relevant-skills message`() {
        val repository = FakePlacementPathRepository().apply {
            currentResult = { null }
            generateResult = { throw httpException(422) }
        }
        val viewModel = PlacementPathViewModel(repository)

        viewModel.generate()

        val state = viewModel.uiState.value
        assertTrue(state is PlacementPathUiState.Error)
        assertTrue((state as PlacementPathUiState.Error).message.contains("resume", ignoreCase = true))
    }

    @Test
    fun `startTopic patches only the affected topic in local state`() {
        val original = listOf(topic(1, status = "not_started"), topic(2, status = "locked"))
        val path = pathDto(original)
        val updatedTopic1 = topic(1, status = "in_progress")
        val repository = FakePlacementPathRepository().apply {
            currentResult = { path }
            startTopicResult = { updatedTopic1 }
        }
        val viewModel = PlacementPathViewModel(repository)

        viewModel.startTopic(1)

        val state = viewModel.uiState.value as PlacementPathUiState.Success
        val topics = state.path.stages.flatMap { it.topics }
        assertEquals("in_progress", topics.first { it.id == 1 }.status)
        assertEquals("locked", topics.first { it.id == 2 }.status) // untouched
    }

    @Test
    fun `markComplete reloads the full path instead of patching locally`() {
        val original = listOf(topic(1, status = "in_progress"), topic(2, status = "locked"))
        var loadCallCount = 0
        val repository = FakePlacementPathRepository().apply {
            currentResult = {
                loadCallCount++
                if (loadCallCount == 1) {
                    pathDto(original)
                } else {
                    // Second load reflects the server-side unlock cascade.
                    pathDto(listOf(topic(1, status = "completed"), topic(2, status = "not_started")))
                }
            }
            markCompleteResult = { topic(1, status = "completed") }
        }
        val viewModel = PlacementPathViewModel(repository)
        assertEquals(1, loadCallCount)

        viewModel.markComplete(1)

        assertEquals(2, loadCallCount)
        val state = viewModel.uiState.value as PlacementPathUiState.Success
        val topics = state.path.stages.flatMap { it.topics }
        assertEquals("not_started", topics.first { it.id == 2 }.status) // unlocked, not stale "locked"
    }

    @Test
    fun `PlacementPathViewModel has no dependency on CareerPathRepository -- structurally unaffected by Career Path`() {
        // Reciprocal of CareerPathDetailViewModelTest's independence check -- Roadmap flows
        // must stay correct whether or not the student ever touches Career Path, and this is
        // enforced at the type level (this class has no reference to call), not just asserted
        // behaviorally.
        val constructorParamTypeNames = PlacementPathViewModel::class.java.declaredConstructors
            .flatMap { it.parameterTypes.toList() }
            .map { it.name }
        assertFalse(constructorParamTypeNames.any { it.contains("CareerPath") })
    }
}
