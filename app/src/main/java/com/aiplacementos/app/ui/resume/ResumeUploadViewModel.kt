package com.aiplacementos.app.ui.resume

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.security.MessageDigest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.data.remote.ResumeAnalysisDto
import com.aiplacementos.app.domain.repository.ResumeRepository
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

private const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024 // matches the backend's own cap

/** The server's parse states, verbatim -- see ResumeParseStatusDto. */
const val PARSE_PROCESSING = "processing"
const val PARSE_COMPLETED = "completed"
const val PARSE_FAILED = "failed"
const val PARSE_UNCONFIRMED = "unconfirmed"

/**
 * How the phone waits for a parse it no longer holds a connection to.
 *
 * Three seconds between reads, for up to four minutes. The parse was measured at 98-183s against
 * a real model, so four minutes is that with headroom rather than a number picked for feeling
 * generous; the read itself is a single indexed primary-key lookup, so the cost of polling it is
 * not what bounds this.
 *
 * The bound is a count of attempts, not a wall-clock deadline, and that is deliberate: `delay`
 * is virtual under `runTest`, so a test reaches the deadline instantly and the give-up path is
 * actually exercised rather than skipped. A wall-clock deadline would have needed an injected
 * clock to be testable at all, and an untested give-up path is the one that fails in the field.
 */
private const val POLL_INTERVAL_MILLIS = 3_000L
private const val MAX_POLL_ATTEMPTS = 80

/**
 * An upload and the parse that follows it, as one thing the screen can render.
 *
 * [state] is the server's own vocabulary, passed through. [detail] is the server's sentence for
 * it, used verbatim rather than restated here so the phone and the backend cannot describe one
 * situation two ways -- and so "we can't confirm whether it finished" never gets softened into
 * "something went wrong", which would be a different and less true claim.
 */
data class ResumeUploadResult(
    val resumeId: Int,
    val state: String,
    val detail: String,
    val analysis: ResumeAnalysisDto? = null,
) {
    /** Whether the screen should still be showing a spinner. */
    val isSettled: Boolean get() = state != PARSE_PROCESSING

    /** Whether re-uploading is the useful next move. A completed parse is done; a failed or
     * unconfirmed one is worth another go. */
    val canRetry: Boolean get() = state == PARSE_FAILED || state == PARSE_UNCONFIRMED
}

/**
 * This upload's operation identity: the file name, and a digest of the bytes being sent.
 *
 * Exactly the two things the server hashes into its request fingerprint, so the client's notion
 * of "the same upload" and the server's cannot drift apart. The digest is the identity; the file
 * itself is never stored anywhere but the request body.
 *
 * `internal` rather than private so it can be tested directly. upload() needs a real
 * ContentResolver and Uri, and this module has no Robolectric and no mocking library, so the
 * identity rule would otherwise have had no test at all -- and an untested identity rule is the
 * thing this phase exists to fix.
 */
internal fun resumeUploadIdentity(fileName: String, bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    return "$fileName\u0000$digest"
}

class ResumeUploadViewModel(private val resumeRepository: ResumeRepository) : ViewModel() {
    // One key per upload the student picked, kept until it succeeds. In memory, not
    // SavedStateHandle: the chosen file is held in memory too, so the operation cannot
    // outlive this view model -- after process death the student picks a file again, and
    // that is a new upload rather than a resumption of this one.
    //
    // Keyed by the file name and a digest of its bytes, which is exactly what the server
    // fingerprints for this operation. reset() exists so a student can pick a *different* file
    // after a failed upload, and that is precisely the case a single slot got wrong: the new
    // file was sent under the old file's key, and the server answered 409 because the
    // fingerprint no longer matched.
    private val uploadKeys = OperationKeyHolder()
    private val _uiState = MutableStateFlow<UiState<ResumeUploadResult>>(UiState.Empty)
    val uiState: StateFlow<UiState<ResumeUploadResult>> = _uiState.asStateFlow()

    /** Cancelled when a new upload starts, so a second upload's parse cannot be overwritten by
     * the first one's still-running poll. */
    private var pollJob: Job? = null

    /** Lets the screen return to the "pick/upload" UI after a failed upload -- without this,
     * picking a new file after an Error has nothing to reset _uiState back to Empty, so the
     * Error card (and its Retry action) would show forever regardless of what's re-picked. */
    fun reset() {
        pollJob?.cancel()
        _uiState.value = UiState.Empty
    }

    fun upload(contentResolver: ContentResolver, uri: Uri, fileName: String) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                // Check the picked file's size before reading it into memory -- the file
                // picker only restricts MIME type, not size, so without this a very large
                // PDF gets fully read into a ByteArray (risking OutOfMemoryError) before
                // the server's own 10MB limit is ever consulted.
                val declaredSize = querySize(contentResolver, uri)
                if (declaredSize != null && declaredSize > MAX_UPLOAD_BYTES) {
                    _uiState.value = UiState.Error("File is too large (max 10MB)")
                    return@launch
                }

                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not read the selected file")
                val identity = resumeUploadIdentity(fileName, bytes)
                val uploaded = resumeRepository.uploadResume(fileName, bytes, uploadKeys.keyFor(identity))
                uploadKeys.consume(identity)
                // The upload is accepted; the parse has not run yet. Shown as the processing
                // state it genuinely is, rather than as a finished upload with no analysis --
                // which is what this screen used to render, and which read as "we couldn't
                // analyze it" for every single successful upload once the parse moved off the
                // request.
                _uiState.value = UiState.Success(
                    ResumeUploadResult(
                        resumeId = uploaded.id,
                        state = uploaded.parseStatus,
                        detail = "Reading your resume. This usually takes a minute or two.",
                        analysis = uploaded.analysis,
                    )
                )
                if (uploaded.parseStatus == PARSE_PROCESSING) {
                    watchParse(uploaded.id)
                }
            } catch (e: HttpException) {
                _uiState.value = UiState.Error(
                    when (e.code()) {
                        415 -> "Only PDF files are supported"
                        413 -> "File is too large (max 10MB)"
                        422 -> "Couldn't read that PDF -- it may be scanned or empty"
                        else -> "Upload failed (${e.code()})"
                    }
                )
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.toUserMessage("upload your resume"))
            }
        }
    }

    /**
     * Watch the deferred parse until it settles, or until we stop being willing to wait.
     *
     * `internal` so it has a test. upload() cannot be unit-tested in this module -- it needs a
     * real ContentResolver and Uri, and there is no Robolectric and no mocking library here, a
     * documented pre-existing gap -- so a polling loop reachable only through upload() would
     * have shipped with its give-up path never once executed. That path is the whole reason the
     * loop is careful, so it is the one that most needs proving.
     *
     * A failure to *read* the status is not a failure of the parse, so a dropped poll does not
     * become an error on screen: the loop keeps the last known state and tries again. Only two
     * things end it -- a settled state from the server, or running out of attempts, which is
     * reported as `unconfirmed` because that is exactly what it is. The resume is uploaded and
     * stored either way; what we cannot say is whether it has been read.
     */
    internal fun watchParse(resumeId: Int) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            repeat(MAX_POLL_ATTEMPTS) {
                delay(POLL_INTERVAL_MILLIS)
                val status = try {
                    resumeRepository.getParseStatus(resumeId)
                } catch (e: Exception) {
                    // One unreachable read says nothing about the parse. Keep waiting.
                    return@repeat
                }
                _uiState.value = UiState.Success(
                    ResumeUploadResult(
                        resumeId = status.id,
                        state = status.state,
                        detail = status.detail,
                        analysis = status.analysis,
                    )
                )
                if (status.state != PARSE_PROCESSING) return@launch
            }
            // Out of attempts. Not an error -- the upload succeeded and the resume is stored;
            // we simply stopped waiting to hear how the reading went.
            val last = _uiState.value
            if (last is UiState.Success && last.data.state == PARSE_PROCESSING) {
                _uiState.value = UiState.Success(
                    last.data.copy(
                        state = PARSE_UNCONFIRMED,
                        detail = "Your resume is saved, but it's taking longer than expected to " +
                            "read. Check your profile in a few minutes.",
                    )
                )
            }
        }
    }
}

/** Null if the content provider doesn't report a size (some don't) -- callers fall back to
 * the server-side check in that case rather than blocking a legitimate upload. */
private fun querySize(contentResolver: ContentResolver, uri: Uri): Long? {
    contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (sizeIndex >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
            return cursor.getLong(sizeIndex)
        }
    }
    return null
}
