package com.aiplacementos.app.ui.placementpath

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.OperationKey
import com.aiplacementos.app.data.remote.PlacementPathDto
import com.aiplacementos.app.data.remote.PlacementPathTopicDto
import com.aiplacementos.app.domain.repository.PlacementPathRepository
import com.aiplacementos.app.ui.common.isNetworkError
import com.aiplacementos.app.ui.common.isTimeoutError
import com.aiplacementos.app.ui.common.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * A placement-path screen has more sub-phases than the generic UiState<T> can model -- "not
 * generated yet" is a real, user-facing state distinct from a network error, and a running
 * generate action should keep showing the current path rather than flashing a blank loading
 * screen. Deliberate exception to UiState<T>, same as RoadmapUiState/TestTakingUiState.
 */
sealed interface PlacementPathUiState {
    data object Loading : PlacementPathUiState
    data object NoPath : PlacementPathUiState

    /**
     * A roadmap is being generated right now.
     *
     * Separate from [Loading] because the two waits are nothing alike: a load is a fetch of
     * something that already exists, while a generation is an AI call that can take tens of
     * seconds. Rendering both as the same skeleton told a student that content was arriving
     * imminently when it was not, which is the complaint that reads as -- the app is stuck.
     */
    data object Generating : PlacementPathUiState
    data class Error(val message: String, val isNetworkError: Boolean = false) : PlacementPathUiState
    data class Success(val path: PlacementPathDto, val isBusy: Boolean = false) : PlacementPathUiState
}

class PlacementPathViewModel(private val placementPathRepository: PlacementPathRepository) : ViewModel() {
    private val _uiState = MutableStateFlow<PlacementPathUiState>(PlacementPathUiState.Loading)
    val uiState: StateFlow<PlacementPathUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = PlacementPathUiState.Loading
            try {
                val current = placementPathRepository.getCurrent()
                if (current != null) {
                    _uiState.value = PlacementPathUiState.Success(current)
                } else {
                    // No path is no longer the same as "never generated". Onboarding starts a
                    // generation and does not wait for it, and the app can be killed while one
                    // is running, so the honest answer to "there is no path" is to ask what
                    // happened to the generation before offering a Generate button that would
                    // start a second one.
                    resumeOrOfferGeneration()
                }
            } catch (e: Exception) {
                _uiState.value = PlacementPathUiState.Error(
                    e.toUserMessage("load your roadmap"),
                    // A timeout is technically an IOException too, but it gets its own
                    // "taking too long" message above -- showing the WifiOff icon for it
                    // would contradict that message, so it's deliberately excluded here.
                    isNetworkError = e.isNetworkError() && !e.isTimeoutError(),
                )
            }
        }
    }

    // ~163s of inference per call, measured, and it supersedes the student's current path, so
    // a replay is the most expensive duplicate in the app.
    private var pendingGenerateKey: String? = null

    /** Used for both first-time generation and explicit regeneration -- the backend treats
     * them as the same operation (see placement_path_service.generate_placement_path). */
    fun generate() {
        viewModelScope.launch {
            _uiState.value = PlacementPathUiState.Generating
            try {
                val key = pendingGenerateKey ?: OperationKey.newKey().also { pendingGenerateKey = it }
                // 202 with a state, never the path: the generation runs on the server after the
                // response. What comes back is only the fact that it started.
                placementPathRepository.generate(key)
                // Cleared once the server has accepted it, not once it has finished. The claim
                // now lives on the server for the whole generation, so a retransmission of this
                // same request is already collapsed there; holding the key past acceptance would
                // make the next deliberate regeneration reuse it and be answered with this one's
                // path instead of generating.
                pendingGenerateKey = null
                watchGeneration()
            } catch (e: HttpException) {
                _uiState.value = PlacementPathUiState.Error(
                    if (e.code() == 422) {
                        "Upload a resume with placement-relevant skills to generate your roadmap."
                    } else {
                        "Couldn't generate your roadmap (${e.code()})."
                    }
                )
            } catch (e: Exception) {
                _uiState.value = PlacementPathUiState.Error(e.toUserMessage("generate your placement path"))
            }
        }
    }

    /**
     * Ask the server what happened to a generation this client may not have been running for.
     *
     * Called when there is no current path. A generation still in flight keeps the Generating
     * state and is watched to completion; one that finished without this client seeing it is
     * picked up by [showFinishedPath], which reads the path directly rather than reloading --
     * see its note on why reloading here does not terminate. Anything else is genuinely "no
     * path yet" and gets the prompt.
     */
    private suspend fun resumeOrOfferGeneration() {
        val status = try {
            placementPathRepository.getGenerationStatus()
        } catch (e: Exception) {
            // The status read failing is not itself a reason to hide the Generate button. The
            // worst case is offering a generation while one is running, which the server's own
            // business claim collapses rather than paying for twice.
            null
        }
        when (status?.state) {
            GENERATION_PROCESSING -> {
                _uiState.value = PlacementPathUiState.Generating
                watchGeneration()
            }
            GENERATION_COMPLETED -> showFinishedPath()
            GENERATION_FAILED -> _uiState.value = PlacementPathUiState.Error(
                "Your roadmap couldn't be generated. You can try again.",
            )
            GENERATION_UNCONFIRMED -> _uiState.value = PlacementPathUiState.Error(
                // Not "failed". The server does not know that it failed, and saying so would be
                // inventing an outcome -- see async_operations' unconfirmed state.
                "We lost track of your roadmap while it was being built. Try generating it again.",
            )
            else -> _uiState.value = PlacementPathUiState.NoPath
        }
    }

    /**
     * The server says a generation finished, so read the roadmap it produced -- once.
     *
     * Deliberately not [load]. `load` calls [resumeOrOfferGeneration] when there is no current
     * path, and `completed` with no path would then ask the status again, be told `completed`
     * again, and read again, without end. That is not a theoretical cycle: it ran for three and
     * a half hours at full CPU in a unit test, through 1.6 billion coroutines, because each turn
     * launches a fresh coroutine instead of growing the stack -- so there is no
     * StackOverflowError to stop it and nothing in the loop ever waits. On a phone that is a hot
     * device and a flat battery, with the roadmap screen apparently just loading.
     *
     * `completed` with nothing to show is also not "no path yet". Offering the Generate button
     * there would invite a second generation -- ~163s of inference -- for a roadmap the server
     * believes it has already built, so it is reported as what it is instead.
     */
    private suspend fun showFinishedPath() {
        val path = try {
            placementPathRepository.getCurrent()
        } catch (e: Exception) {
            _uiState.value = PlacementPathUiState.Error(
                e.toUserMessage("load your roadmap"),
                isNetworkError = e.isNetworkError() && !e.isTimeoutError(),
            )
            return
        }
        _uiState.value = if (path != null) {
            PlacementPathUiState.Success(path)
        } else {
            PlacementPathUiState.Error(
                "Your roadmap finished building but couldn't be loaded. Try again.",
            )
        }
    }

    private var watchJob: Job? = null

    /**
     * Poll the generation to a settled state, then show the path it produced.
     *
     * Bounded by an attempt count rather than a wall-clock deadline, deliberately: `delay` is
     * virtual under `runTest`, so a deadline would make the tests pretend to wait for minutes
     * while a count makes the bound the thing under test. One immediate read then 99 x 3s is
     * ~5 minutes of real time, comfortably past the ~163s a generation was measured at.
     *
     * A failed poll is a `return@repeat`, not an error: one dropped request during a
     * five-minute wait is not news, and surfacing it would replace a working roadmap-in-progress
     * with an error screen the student would have to dismiss.
     */
    private fun watchGeneration() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            repeat(MAX_GENERATION_POLLS) { attempt ->
                // Read before waiting, not after. The generation may already be finished -- a
                // regeneration of a small path can beat the first interval, and a screen
                // reopened after one completed would otherwise sit on Generating for three
                // seconds showing a spinner for work that was already done.
                if (attempt > 0) delay(GENERATION_POLL_INTERVAL_MILLIS)
                val status = try {
                    placementPathRepository.getGenerationStatus()
                } catch (e: Exception) {
                    return@repeat
                }
                when (status.state) {
                    GENERATION_PROCESSING -> return@repeat
                    GENERATION_COMPLETED -> {
                        showFinishedPath()
                        return@launch
                    }
                    GENERATION_FAILED -> {
                        _uiState.value = PlacementPathUiState.Error(
                            "Your roadmap couldn't be generated. You can try again.",
                        )
                        return@launch
                    }
                    else -> {
                        _uiState.value = PlacementPathUiState.Error(
                            "We lost track of your roadmap while it was being built. " +
                                "Try generating it again.",
                        )
                        return@launch
                    }
                }
            }
            // Out of attempts with the server still reporting `processing`. Said as what it is
            // -- we stopped watching -- rather than as a failure we have no evidence of.
            _uiState.value = PlacementPathUiState.Error(
                "Your roadmap is taking longer than expected. Reopen this screen to check again.",
            )
        }
    }

    fun startTopic(topicId: Int) {
        val successState = _uiState.value as? PlacementPathUiState.Success ?: return
        viewModelScope.launch {
            try {
                val updatedTopic = placementPathRepository.startTopic(topicId)
                _uiState.value = successState.copy(path = successState.path.replacing(updatedTopic))
            } catch (e: Exception) {
                // A single topic-start failing isn't worth a full error screen -- the topic
                // simply keeps showing its previous status.
            }
        }
    }

    /** Unlike startTopic, completing a topic can unlock its successor in the same track --
     * a local single-field patch would leave that successor showing a stale "locked" badge
     * until the next reload, so this reloads the whole path from the server instead of
     * patching in place. */
    fun markComplete(topicId: Int) {
        if (_uiState.value !is PlacementPathUiState.Success) return
        viewModelScope.launch {
            try {
                placementPathRepository.markComplete(topicId)
                load()
            } catch (e: Exception) {
                // A single completion failing isn't worth a full error screen -- the topic
                // simply keeps showing its previous status, and the user can retry.
            }
        }
    }
}

/** Patches a single topic in place across every stage -- used for optimistic partial updates
 * that don't affect any other topic's lock state (see startTopic). */
private fun PlacementPathDto.replacing(updatedTopic: PlacementPathTopicDto): PlacementPathDto = copy(
    stages = stages.map { stage ->
        stage.copy(topics = stage.topics.map { if (it.id == updatedTopic.id) updatedTopic else it })
    },
)

/** The server's generation states, matched rather than assumed -- an unrecognised one is
 * treated as "we do not know", never as success. */
internal const val GENERATION_PROCESSING = "processing"
internal const val GENERATION_COMPLETED = "completed"
internal const val GENERATION_FAILED = "failed"
internal const val GENERATION_UNCONFIRMED = "unconfirmed"

internal const val GENERATION_POLL_INTERVAL_MILLIS = 3_000L
internal const val MAX_GENERATION_POLLS = 100
