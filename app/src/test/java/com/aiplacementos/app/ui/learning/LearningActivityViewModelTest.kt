package com.aiplacementos.app.ui.learning

import com.aiplacementos.app.data.remote.LearningActivityDto
import com.aiplacementos.app.data.remote.LearningActivityEntryDto
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.LearningResourceDto
import com.aiplacementos.app.fakes.FakeLearningRepository
import com.aiplacementos.app.ui.common.UiState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearningActivityViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeLearningRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun entry(id: Int, state: String) = LearningActivityEntryDto(
        resource = LearningResourceDto(
            id = id,
            skillName = "SQL",
            title = "Resource $id",
            provider = "Provider",
            url = "https://docs.example.org/$id",
            resourceType = TYPE_DOCUMENTATION,
            difficulty = "beginner",
            language = "en",
            pricing = "free",
            verificationStatus = VERIFICATION_CURATED,
        ),
        progress = LearningProgressDto(
            state = state,
            lastAccessedAt = "2026-12-26T10:00:00+00:00",
            completedAt = if (state == PROGRESS_COMPLETED) "2026-12-26T12:00:00+00:00" else null,
            roadmapTaskId = null,
            updatedAt = "2026-12-26T12:00:00+00:00",
        ),
    )

    @Test
    fun `a student who has started nothing sees an empty state, not an error`() = runTest(dispatcher) {
        repository.activityResult = { LearningActivityDto(total = 0, entries = emptyList()) }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Empty)
    }

    @Test
    fun `the first load asks for everything, unfiltered`() = runTest(dispatcher) {
        repository.activityResult = { LearningActivityDto(total = 1, entries = listOf(entry(1, PROGRESS_PAUSED))) }

        LearningActivityViewModel(repository)
        advanceUntilIdle()

        assertEquals(listOf<String?>(null), repository.activityFilters)
    }

    @Test
    fun `the server's total is reported rather than the page being counted`() = runTest(dispatcher) {
        // 40 rows exist; one page of 2 arrived. Counting the page would under-report the student's
        // own work back to them.
        repository.activityResult = {
            LearningActivityDto(total = 40, entries = listOf(entry(1, PROGRESS_PAUSED), entry(2, PROGRESS_COMPLETED)))
        }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertEquals(40, data.total)
        assertEquals(2, data.entries.size)
    }

    @Test
    fun `selecting a state filters the request`() = runTest(dispatcher) {
        repository.activityResult = { state ->
            LearningActivityDto(
                total = 1,
                entries = listOf(entry(1, state ?: PROGRESS_PAUSED)),
            )
        }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()
        vm.setFilter(PROGRESS_COMPLETED)
        advanceUntilIdle()

        assertEquals(listOf(null, PROGRESS_COMPLETED), repository.activityFilters)
        assertEquals(PROGRESS_COMPLETED, vm.stateFilter.value)
    }

    @Test
    fun `tapping the active filter again clears it`() = runTest(dispatcher) {
        repository.activityResult = { LearningActivityDto(total = 1, entries = listOf(entry(1, PROGRESS_PAUSED))) }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()
        vm.setFilter(PROGRESS_COMPLETED)
        advanceUntilIdle()
        vm.setFilter(PROGRESS_COMPLETED)
        advanceUntilIdle()

        assertNull(vm.stateFilter.value)
        assertEquals(listOf(null, PROGRESS_COMPLETED, null), repository.activityFilters)
    }

    @Test
    fun `a filter that matches nothing is empty and keeps the filter in view`() = runTest(dispatcher) {
        repository.activityResult = { state ->
            if (state == null) {
                LearningActivityDto(total = 1, entries = listOf(entry(1, PROGRESS_PAUSED)))
            } else {
                LearningActivityDto(total = 0, entries = emptyList())
            }
        }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()
        vm.setFilter(PROGRESS_COMPLETED)
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Empty)
        // The filter stays selected, so the student can see *why* the list is empty.
        assertEquals(PROGRESS_COMPLETED, vm.stateFilter.value)
    }

    @Test
    fun `a failure can be retried`() = runTest(dispatcher) {
        var attempts = 0
        repository.activityResult = {
            attempts++
            if (attempts == 1) throw IOException("offline")
            LearningActivityDto(total = 1, entries = listOf(entry(1, PROGRESS_IN_PROGRESS)))
        }

        val vm = LearningActivityViewModel(repository)
        advanceUntilIdle()
        assertTrue(vm.uiState.value is UiState.Error)

        vm.load()
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Success)
    }

    @Test
    fun `the count line counts resources and never reads as a score`() {
        assertEquals("1 resource you have started", resourceCountLine(1))
        assertEquals("4 resources you have started", resourceCountLine(4))
        assertFalse(resourceCountLine(4).contains("%"))
    }
}
