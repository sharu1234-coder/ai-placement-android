package com.aiplacementos.app.ui.onboarding

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.PlacementPathGenerationStatusDto
import com.aiplacementos.app.fakes.FakePlacementPathRepository
import com.aiplacementos.app.fakes.FakeProfileRepository
import com.aiplacementos.app.fakes.httpException
import com.aiplacementos.app.ui.common.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** What POST /placement-path/generate answers now: the generation started, and nothing else is
 * true yet. Onboarding deliberately does not wait for it -- see the ViewModel. */
private fun accepted() = PlacementPathGenerationStatusDto(
    state = "processing",
    detail = "Still working on this -- it usually takes a couple of minutes.",
    pathId = null,
)

class OnboardingConfirmationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // --- Idempotency-Key semantics (Phase 24-C) ---

    @Test
    fun `the first placement path generation carries a key`() {
        val pathRepository = FakePlacementPathRepository().apply { generateResult = { accepted() } }
        val viewModel = OnboardingConfirmationViewModel(FakeProfileRepository(), pathRepository)

        viewModel.createRoadmap {}

        assertEquals(1, pathRepository.keys.size)
        assertNotNull(pathRepository.keys.single())
    }

    @Test
    fun `completing onboarding failing keeps the generation key for the retry`() {
        // generate() committed; completeOnboarding() did not. Tapping again has to replay the
        // generation the student already paid for, not buy a second one.
        val pathRepository = FakePlacementPathRepository().apply { generateResult = { accepted() } }
        val profileRepository = FakeProfileRepository().apply {
            completeOnboardingResult = Result.failure(java.net.UnknownHostException("reply lost"))
        }
        val viewModel = OnboardingConfirmationViewModel(profileRepository, pathRepository)

        viewModel.createRoadmap {}
        viewModel.createRoadmap {}

        assertEquals(2, pathRepository.keys.size)
        assertEquals(1, pathRepository.keys.distinct().size)
    }

    @Test
    fun `a completed onboarding consumes the key`() {
        val pathRepository = FakePlacementPathRepository().apply { generateResult = { accepted() } }
        val viewModel = OnboardingConfirmationViewModel(FakeProfileRepository(), pathRepository)

        viewModel.createRoadmap {}
        viewModel.createRoadmap {}

        assertEquals(2, pathRepository.keys.distinct().size)
    }

    @Test
    fun `loads the profile, skills, and roles for the summary`() {
        val profileRepository = FakeProfileRepository()
        val pathRepository = FakePlacementPathRepository()

        val viewModel = OnboardingConfirmationViewModel(profileRepository, pathRepository)

        assertTrue(viewModel.uiState.value is UiState.Success)
    }

    @Test
    fun `creating the roadmap generates it then marks onboarding complete`() {
        val profileRepository = FakeProfileRepository()
        val pathRepository = FakePlacementPathRepository().apply { generateResult = { accepted() } }
        val viewModel = OnboardingConfirmationViewModel(profileRepository, pathRepository)
        var done = false

        viewModel.createRoadmap(onDone = { done = true })

        assertTrue(done)
    }

    @Test
    fun `a 422 from generate shows the no-relevant-skills message`() {
        val profileRepository = FakeProfileRepository()
        val pathRepository = FakePlacementPathRepository().apply { generateResult = { throw httpException(422) } }
        val viewModel = OnboardingConfirmationViewModel(profileRepository, pathRepository)

        viewModel.createRoadmap(onDone = {})

        val state = viewModel.uiState.value
        assertTrue(state is UiState.Error)
        assertTrue((state as UiState.Error).message.contains("resume", ignoreCase = true))
    }

    @Test
    fun `a network failure during generate surfaces an error and does not advance`() {
        val profileRepository = FakeProfileRepository()
        val pathRepository = FakePlacementPathRepository().apply {
            generateResult = { throw java.io.IOException("timeout") }
        }
        val viewModel = OnboardingConfirmationViewModel(profileRepository, pathRepository)
        var done = false

        viewModel.createRoadmap(onDone = { done = true })

        assertTrue(viewModel.uiState.value is UiState.Error)
        assertTrue(!done)
    }
}
