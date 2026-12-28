package com.aiplacementos.app.ui.resume

import com.aiplacementos.app.MainDispatcherRule
import com.aiplacementos.app.data.remote.ResumeAnalysisDto
import com.aiplacementos.app.data.remote.ResumeParseStatusDto
import com.aiplacementos.app.fakes.FakeResumeRepository
import com.aiplacementos.app.ui.common.UiState
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** upload()'s own HTTP-error-code branching (413/415/422/etc.) takes a real ContentResolver
 * + Uri, which this project's plain-JVM (no Robolectric, no mocking library) unit tests
 * can't drive without a real Android runtime -- a known, pre-existing gap (see the
 * production-readiness checklist's item 9 notes). reset() itself has no Android framework
 * dependency, so it's covered directly here. */
class ResumeUploadViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // --- operation-key identity (Phase 24-D) ---

    @Test
    fun `the same file is the same upload identity`() {
        val once = resumeUploadIdentity("resume.pdf", byteArrayOf(1, 2, 3))
        val again = resumeUploadIdentity("resume.pdf", byteArrayOf(1, 2, 3))

        assertEquals(once, again)
    }

    @Test
    fun `a different file picked after a failure is a different identity`() {
        // reset() exists so the student can pick another file after a failed upload, and that is
        // exactly what a single key slot got wrong: the new file went out under the old file's
        // key, and the server answered 409 because it fingerprints the name and the bytes.
        val first = resumeUploadIdentity("one.pdf", byteArrayOf(1, 2, 3))
        val second = resumeUploadIdentity("two.pdf", byteArrayOf(9, 9, 9))

        assertNotEquals(first, second)
    }

    @Test
    fun `the same name with different content is a different identity`() {
        assertNotEquals(
            resumeUploadIdentity("resume.pdf", byteArrayOf(1)),
            resumeUploadIdentity("resume.pdf", byteArrayOf(2)),
        )
    }

    @Test
    fun `a renamed file with identical content is a different identity, as the server sees it`() {
        // The server fingerprints filename alongside the body digest, so this really is a
        // different request and must not be answered with the first one's result.
        assertNotEquals(
            resumeUploadIdentity("resume.pdf", byteArrayOf(1)),
            resumeUploadIdentity("resume-final.pdf", byteArrayOf(1)),
        )
    }

    @Test
    fun `the identity never carries the file contents`() {
        val marker = "SECRET-RESUME-BODY".toByteArray()
        val identity = resumeUploadIdentity("resume.pdf", marker)

        assertFalse("a digest, not the document", identity.contains("SECRET-RESUME-BODY"))
    }

    @Test
    fun `starts at Empty`() {
        val viewModel = ResumeUploadViewModel(FakeResumeRepository())
        assertEquals(UiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `reset returns to Empty -- lets the screen offer Upload again after a failure`() {
        val viewModel = ResumeUploadViewModel(FakeResumeRepository())
        viewModel.reset()
        assertEquals(UiState.Empty, viewModel.uiState.value)
    }

    // --- the deferred parse (M5.3) -------------------------------------------------------
    //
    // The parse moved off the upload request, so the upload response legitimately arrives with
    // no analysis for a minute or two. The screen used to render exactly that as "we couldn't
    // analyze it automatically", which once the split landed would have been shown for *every*
    // successful upload. These tests pin the states apart, and pin the give-up path -- the one
    // that only runs when something has gone wrong, and so the one most likely to ship broken.

    private fun status(
        state: String,
        detail: String = "detail",
        analysis: ResumeAnalysisDto? = null,
        id: Int = 7,
    ) = Result.success(ResumeParseStatusDto(id = id, state = state, detail = detail, analysis = analysis))

    private fun analysis() = ResumeAnalysisDto(
        id = 1,
        resumeId = 7,
        skills = listOf("Python"),
        education = emptyList(),
        experience = emptyList(),
        projects = emptyList(),
        certifications = emptyList(),
        atsScore = 72.0,
        weakSections = emptyList(),
        extractionConfidence = 0.9,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a completed parse surfaces the analysis`() = runTest {
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_COMPLETED, analysis = analysis()))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_COMPLETED, state.data.state)
        assertEquals(72.0, state.data.analysis!!.atsScore, 0.001)
        assertTrue(state.data.isSettled)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `polling stops as soon as the parse settles`() = runTest {
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_COMPLETED, analysis = analysis()))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        // One read, not eighty. A settled state is final, and continuing to ask would be the
        // phone polling a server that has already answered.
        assertEquals(listOf(7), repository.polledResumeIds)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `it keeps waiting while the parse is still running`() = runTest {
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(
            status(PARSE_PROCESSING),
            status(PARSE_PROCESSING),
            status(PARSE_COMPLETED, analysis = analysis()),
        )
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        assertEquals(listOf(7, 7, 7), repository.polledResumeIds)
        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_COMPLETED, state.data.state)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a failed parse is reported as failed, and offers a retry`() = runTest {
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_FAILED, detail = "That didn't finish."))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_FAILED, state.data.state)
        assertNull(state.data.analysis)
        assertTrue(state.data.canRetry)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an unconfirmed parse is not shown as a failure`() = runTest {
        // The server could not confirm whether the parse finished. It may well have, so calling
        // it a failure asserts something nobody knows -- and sends the student to re-upload a
        // resume that is already read.
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_UNCONFIRMED))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_UNCONFIRMED, state.data.state)
        assertNotEquals(PARSE_FAILED, state.data.state)
        // Success, not Error: the upload worked and the resume is stored.
        assertTrue(viewModel.uiState.value is UiState.Success)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a dropped poll does not become an error on screen`() = runTest {
        // One unreachable read says nothing about the parse. Turning a flaky network into "your
        // resume failed" would be the phone inventing a server answer it never received.
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(
            Result.failure(IOException("offline")),
            status(PARSE_COMPLETED, analysis = analysis()),
        )
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_COMPLETED, state.data.state)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a parse that never settles is given up on as unconfirmed, not left spinning`() = runTest {
        // The give-up path. Reached here instantly because runTest makes delay virtual, which is
        // exactly why the loop counts attempts instead of watching the clock.
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_PROCESSING))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        advanceUntilIdle()

        val state = viewModel.uiState.value as UiState.Success<ResumeUploadResult>
        assertEquals(PARSE_UNCONFIRMED, state.data.state)
        assertTrue(state.data.isSettled)
        assertTrue(state.data.canRetry)
        assertFalse("polling is bounded", repository.polledResumeIds.size > 200)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `reset stops an in-flight poll`() = runTest {
        val repository = FakeResumeRepository()
        repository.parseStatuses = listOf(status(PARSE_PROCESSING))
        val viewModel = ResumeUploadViewModel(repository)

        viewModel.watchParse(7)
        viewModel.reset()
        advanceUntilIdle()

        assertEquals(UiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `every parse state has a label, and none of them is blank`() {
        // Nothing on this screen is communicated by colour alone, so the pill always has a word.
        for (state in listOf(PARSE_PROCESSING, PARSE_COMPLETED, PARSE_FAILED, PARSE_UNCONFIRMED)) {
            assertTrue(state, parseStateLabel(state).isNotBlank())
        }
    }

    @Test
    fun `the four parse states read differently from one another`() {
        val labels = listOf(PARSE_PROCESSING, PARSE_COMPLETED, PARSE_FAILED, PARSE_UNCONFIRMED)
            .map(::parseStateLabel)
        assertEquals(labels.size, labels.toSet().size)
    }
}