package com.aiplacementos.app.ui.jobprep

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.AtsIntelligenceAnalysisDto
import com.aiplacementos.app.data.remote.AtsIntelligenceComparisonDto
import com.aiplacementos.app.data.remote.AtsIntelligenceListItemDto
import com.aiplacementos.app.data.remote.OperationKey
import com.aiplacementos.app.data.remote.JobPreparationPlanDto
import com.aiplacementos.app.data.remote.OperationKeyHolder
import com.aiplacementos.app.domain.repository.AssessmentRepository
import com.aiplacementos.app.domain.repository.CareerPathRepository
import com.aiplacementos.app.domain.repository.JobRepository
import com.aiplacementos.app.domain.repository.ResumeRepository
import com.aiplacementos.app.domain.repository.RoadmapRepository
import com.aiplacementos.app.ui.common.toUserMessage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** A results screen has more sub-phases than UiState<T> can model -- a busy roadmap generation
 * must keep the plan on screen rather than flashing a blank loading state. Same deliberate
 * exception as RoadmapUiState/PlacementPathUiState. */
sealed interface JobMatchPrepResultUiState {
    data object Loading : JobMatchPrepResultUiState
    data class Error(val message: String) : JobMatchPrepResultUiState
    data class Success(
        val plan: JobPreparationPlanDto,
        val isGeneratingRoadmap: Boolean = false,
        val isUpdatingCareerPath: Boolean = false,
        val isStartingPractice: Boolean = false,
        val actionError: String? = null,
    ) : JobMatchPrepResultUiState
}

/**
 * TALVIORA AI M3 -- the job-specific ATS Intelligence analysis for this jd, shown alongside
 * (never merged into) the existing preparation plan above.
 *
 * Deliberately its own StateFlow rather than a field nested in [JobMatchPrepResultUiState]:
 * the plan load and the ATS Intelligence load are two independent server calls with
 * independent failure modes, exactly like updatedCareerPathId is kept separate from uiState
 * for the same reason.
 */
sealed interface AtsIntelligenceUiState {
    /** Checked for history, found none yet -- shows the "Run" prompt. */
    data object NotStarted : AtsIntelligenceUiState
    data object Loading : AtsIntelligenceUiState

    /** No resume exists to run against, and no prior analysis exists to show instead. */
    data object NeedsResume : AtsIntelligenceUiState
    data class Error(val message: String) : AtsIntelligenceUiState

    data class Ready(
        val analysis: AtsIntelligenceAnalysisDto,
        val history: List<AtsIntelligenceListItemDto>,
        val comparison: AtsIntelligenceComparisonDto? = null,
        val isBusy: Boolean = false,
        val error: String? = null,
    ) : AtsIntelligenceUiState
}

/**
 * The result half of Job Match & Prep.
 *
 * Absorbs both halves of what used to be two features: the analyzer's plan, roadmap and
 * career-path actions, and the old Job Preparation flow's handoff into the real assessment
 * engine. Neither engine is reimplemented here -- this only starts them.
 */
class JobMatchPrepResultViewModel(
    private val jdId: Int,
    private val jobRepository: JobRepository,
    private val roadmapRepository: RoadmapRepository,
    private val assessmentRepository: AssessmentRepository,
    // Career Path is an independent feature; this is the one integration point the product
    // calls for ("fold this job into my Career Path"), reached only through its public API.
    private val careerPathRepository: CareerPathRepository,
    // Only read for its id, to run ATS Intelligence against an explicit resume version --
    // never used to infer "the" resume server-side (see createAtsIntelligenceAnalysis).
    private val resumeRepository: ResumeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<JobMatchPrepResultUiState>(JobMatchPrepResultUiState.Loading)
    val uiState: StateFlow<JobMatchPrepResultUiState> = _uiState.asStateFlow()

    /**
     * The Career Path to open once this job has been merged into it, until the screen opens it.
     *
     * State rather than the callback this used to take. The callback was captured when the button
     * was tapped, so it held the NavController of whichever composition was current then -- and a
     * configuration change replaces both. Navigating with the dead one throws, inside the request's
     * own try block, which reported a successful update as "Couldn't reach the server" (the same
     * class of failure Phase 14 found on the role-selection screen). Whichever composition is
     * current reads this instead, and navigating happens outside the network try/catch entirely.
     */
    private val _updatedCareerPathId = MutableStateFlow<Int?>(null)
    val updatedCareerPathId: StateFlow<Int?> = _updatedCareerPathId.asStateFlow()

    /** The Career Path update currently in flight, if any. Only read to tell "still running" from
     * "finished and navigated away" -- see [onScreenResumed]. */
    private var careerPathUpdateJob: Job? = null

    /**
     * One key per roadmap generation asked for from this screen; see OperationKey.
     *
     * Keyed by jd id and duration, the pair the server fingerprints. A single slot meant that
     * asking for 30 days, failing, and then asking for 60 sent the 30-day key with a 60-day
     * body -- a 409 on a request the student had every right to make.
     *
     * Separate from JobMatchPrepViewModel's own roadmap key deliberately: that screen generates
     * as the last step of one analysis, this one generates on demand afterwards, and they are
     * different operations with different lifecycles even when the numbers coincide.
     */
    private val roadmapKeys = OperationKeyHolder()

    /**
     * Keys for this screen's other two mutations. Both take a single identity: the jd id is
     * fixed for the screen, and neither request carries anything else the server fingerprints.
     *
     * The plan key covers load()'s 404 branch. Reading first already stops a *reopened* screen
     * from generating a second plan, and surviving process death is handled the same way -- but
     * neither helps inside a single attempt whose reply is lost after the plan was committed,
     * which is what the key is for.
     *
     * startPractice is the second caller of /assessments/blueprint. Phase 24-B counted that
     * endpoint as fully keyed on the strength of the Test Center's caller; this one was sending
     * no key at all.
     */
    private val planKeys = OperationKeyHolder()
    private val practiceKeys = OperationKeyHolder()

    init {
        load()
    }

    /**
     * Reads the saved plan, generating one only if none exists.
     *
     * The order matters: GET first, POST only on a 404. Generating on every open would spend
     * an AI call -- and one of the student's hourly allowance -- every time they reopened a
     * saved analysis or rotated the screen.
     */
    fun load() {
        viewModelScope.launch {
            _uiState.value = JobMatchPrepResultUiState.Loading
            try {
                val plan = try {
                    jobRepository.getPreparationPlan(jdId)
                } catch (e: HttpException) {
                    // Reopening an analysis whose plan generation never finished, or one saved
                    // before plans existed at all.
                    if (e.code() == 404) {
                        jobRepository.generatePreparationPlan(
                            jdId, null, null, idempotencyKey = planKeys.keyFor(),
                        ).also { planKeys.consume() }
                    } else {
                        throw e
                    }
                }
                _uiState.value = JobMatchPrepResultUiState.Success(plan)
            } catch (e: Exception) {
                // Deliberately no 422 branch any more: the server used to refuse to build a
                // plan without a resume, and now returns one that names what it could not
                // assess instead. A 422 here would be a genuine server problem, not a
                // missing resume, so it is classified like any other failure.
                _uiState.value = JobMatchPrepResultUiState.Error(e.toUserMessage("load this analysis"))
            }
        }
    }

    /** [onReady] fires only once the roadmap genuinely exists server-side -- not a
     * StateFlow-driven navigation event, which this codebase deliberately avoids. */
    fun generateRoadmap(durationDays: Int, onReady: () -> Unit) {
        val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return
        if (current.isGeneratingRoadmap) return
        viewModelScope.launch {
            _uiState.value = current.copy(isGeneratingRoadmap = true, actionError = null)
            try {
                val identity = "$jdId\u0000$durationDays"
                roadmapRepository.generateRoadmap(jdId, durationDays, roadmapKeys.keyFor(identity))
                roadmapKeys.consume(identity)
                onReady()
            } catch (e: Exception) {
                _uiState.value = current.copy(
                    isGeneratingRoadmap = false,
                    actionError = e.toUserMessage("build your preparation plan"),
                )
            }
        }
    }

    /**
     * Starts practice for this job, using the existing assessment engine.
     *
     * This is the old Job Preparation flow's one genuinely useful step, carried over: a
     * blueprint built from THIS job's requirements, handed to the same test flow every other
     * practice entry point uses.
     */
    fun startPractice(onReady: (blueprintId: Int) -> Unit) {
        val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return
        if (current.isStartingPractice) return
        viewModelScope.launch {
            _uiState.value = current.copy(isStartingPractice = true, actionError = null)
            try {
                val blueprint = assessmentRepository.createBlueprint(
                    roleId = null,
                    jdId = jdId,
                    idempotencyKey = practiceKeys.keyFor(),
                )
                practiceKeys.consume()
                onReady(blueprint.id)
                _uiState.value = current.copy(isStartingPractice = false)
            } catch (e: Exception) {
                _uiState.value = current.copy(
                    isStartingPractice = false,
                    actionError = e.toUserMessage("start practice for this job"),
                )
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                jobRepository.deleteJobDescription(jdId)
                onDeleted()
            } catch (e: Exception) {
                val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return@launch
                _uiState.value = current.copy(actionError = e.toUserMessage("delete this analysis"))
            }
        }
    }

    /** Merges this job's requirements into the student's current Career Path. With none
     * selected, says so rather than silently doing nothing or guessing a role. */
    fun updateCareerPath() {
        val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return
        // A second tap while one update is in flight would send a second POST for one intention
        // and spend two of the ten the backend allows an hour. Uses the isUpdatingCareerPath this
        // screen already shows rather than adding a second piece of state to hold a lock -- and
        // because the flag outlives the success (below), it also covers the taps that can land on
        // the outgoing screen while the Career Path is sliding in over it.
        if (current.isUpdatingCareerPath) return
        careerPathUpdateJob = viewModelScope.launch {
            _uiState.value = current.copy(isUpdatingCareerPath = true, actionError = null)
            try {
                val currentPath = careerPathRepository.getCurrent()
                if (currentPath == null) {
                    _uiState.value = current.copy(
                        isUpdatingCareerPath = false,
                        actionError = "Select a Career Path first, then update it with this job.",
                    )
                    return@launch
                }
                careerPathRepository.applyJd(currentPath.id, jdId)
                // isUpdatingCareerPath stays true on purpose: the screen is about to leave, and
                // re-enabling the button here would both flicker its label over the outgoing
                // screen and re-open the window a duplicate tap could get through.
                // onScreenResumed retires it when the student comes back.
                _updatedCareerPathId.value = currentPath.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = current.copy(
                    isUpdatingCareerPath = false,
                    actionError = e.toUserMessage("update your Career Path"),
                )
            }
        }
    }

    /** The screen opened [updatedCareerPathId]; it must not be opened again. */
    fun onUpdatedCareerPathOpened() {
        _updatedCareerPathId.value = null
    }

    /**
     * The screen became visible again.
     *
     * A successful Career Path update deliberately does not clear isUpdatingCareerPath where it
     * happens -- see updateCareerPath. But nothing cleared it afterwards either, and NavGraph
     * navigates to the Career Path detail screen without popUpTo, which is what the product wants:
     * Back has to come back here. So this screen's back-stack entry -- and this view model with it
     * -- outlives the navigation. The observed result was a screen that returned on Back with
     * "Add to my Career Path" reading "Updating...", disabled, permanently, for an update that had
     * already succeeded; tapping it sent nothing (F12-04).
     *
     * Resuming is the right moment because it is the first point at which the screen is both
     * visible and no longer mid-transition. The job check is what keeps this honest: a student who
     * backgrounds the app while an update is genuinely still running and comes back must still see
     * "Updating...", and must still be unable to send a second one.
     *
     * Only isUpdatingCareerPath is retired. isGeneratingRoadmap needs no equivalent because its
     * destination pops this screen off the back stack, and isStartingPractice is cleared where it
     * finishes; the audit checked both and neither is this defect.
     */
    fun onScreenResumed() {
        val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return
        if (!current.isUpdatingCareerPath) return
        if (careerPathUpdateJob?.isActive == true) return
        _uiState.value = current.copy(isUpdatingCareerPath = false)
    }

    fun clearActionError() {
        val current = _uiState.value as? JobMatchPrepResultUiState.Success ?: return
        _uiState.value = current.copy(actionError = null)
    }

    // -- M3 ATS Intelligence -------------------------------------------------------------

    private val _atsIntelligence = MutableStateFlow<AtsIntelligenceUiState>(AtsIntelligenceUiState.NotStarted)
    val atsIntelligence: StateFlow<AtsIntelligenceUiState> = _atsIntelligence.asStateFlow()

    /** One key per "Run" tap. jdId is fixed for the screen and resume_id is read fresh each
     * tap, so (unlike jdKeys/planKeys above) a single identity is enough: two deliberate runs
     * in one screen session are two different intents and should both go through, which is
     * exactly what re-fetching a fresh key per tap (via consume()) gives. */
    private val atsIntelligenceKeys = OperationKeyHolder()

    /**
     * Loads this jd's most recent ATS Intelligence analysis, if one exists.
     *
     * Guarded to run at most once per NotStarted state: the screen calls this from a
     * LaunchedEffect(Unit), and a GET is harmless to repeat, but there is nothing to gain by
     * re-checking history every recomposition once an answer -- empty or not -- is in hand.
     */
    fun loadAtsIntelligence() {
        if (_atsIntelligence.value !is AtsIntelligenceUiState.NotStarted) return
        viewModelScope.launch {
            _atsIntelligence.value = AtsIntelligenceUiState.Loading
            try {
                val history = jobRepository.listAtsIntelligenceAnalyses(jdId)
                val latest = history.firstOrNull()
                if (latest == null) {
                    _atsIntelligence.value = AtsIntelligenceUiState.NotStarted
                    return@launch
                }
                val analysis = jobRepository.getAtsIntelligenceAnalysis(jdId, latest.id)
                _atsIntelligence.value = AtsIntelligenceUiState.Ready(analysis = analysis, history = history)
            } catch (e: Exception) {
                _atsIntelligence.value = AtsIntelligenceUiState.Error(e.toUserMessage("load ATS match intelligence"))
            }
        }
    }

    /** Retries after a failed [loadAtsIntelligence] -- distinct from [runAtsIntelligence]: a
     * load failure means the history check itself never completed, so it must be re-attempted
     * rather than treated as a request to create a brand new analysis. */
    fun retryAtsIntelligenceLoad() {
        _atsIntelligence.value = AtsIntelligenceUiState.NotStarted
        loadAtsIntelligence()
    }

    /**
     * Runs a brand new ATS Intelligence analysis against the student's current resume.
     *
     * resume_id is always sent explicitly (per the M3 design, never inferred server-side), so
     * it is read here, client-side, from the one resume the rest of this feature already
     * treats as "the" resume (see JobMatchPrepViewModel's own ResumeStatusCard). A resume
     * deleted between analyses surfaces as NeedsResume (first run) or an inline error that
     * preserves whatever analysis is already on screen (re-run).
     */
    fun runAtsIntelligence() {
        val currentReady = _atsIntelligence.value as? AtsIntelligenceUiState.Ready
        if (currentReady?.isBusy == true) return
        viewModelScope.launch {
            val resume = try {
                resumeRepository.getLatestResume()
            } catch (e: Exception) {
                null
            }
            if (resume == null) {
                _atsIntelligence.value = currentReady?.copy(
                    isBusy = false,
                    error = "Upload a resume first, then run ATS Match Intelligence.",
                ) ?: AtsIntelligenceUiState.NeedsResume
                return@launch
            }

            _atsIntelligence.value = currentReady?.copy(isBusy = true, error = null) ?: AtsIntelligenceUiState.Loading
            try {
                val created = jobRepository.createAtsIntelligenceAnalysis(
                    jdId,
                    resume.id,
                    idempotencyKey = atsIntelligenceKeys.keyFor(),
                )
                atsIntelligenceKeys.consume()
                val history = jobRepository.listAtsIntelligenceAnalyses(jdId)
                _atsIntelligence.value = AtsIntelligenceUiState.Ready(analysis = created, history = history)
            } catch (e: HttpException) {
                val message = if (e.code() == 422) {
                    "This resume hasn't finished analysing yet. Try again shortly."
                } else {
                    e.toUserMessage("run ATS match intelligence")
                }
                _atsIntelligence.value = currentReady?.copy(isBusy = false, error = message)
                    ?: AtsIntelligenceUiState.Error(message)
            } catch (e: Exception) {
                val message = e.toUserMessage("run ATS match intelligence")
                _atsIntelligence.value = currentReady?.copy(isBusy = false, error = message)
                    ?: AtsIntelligenceUiState.Error(message)
            }
        }
    }

    /** Feature H: before/after. Compares the run just before the latest against the latest --
     * the two most recent rows in this jd's own history, never a user-picked arbitrary pair. */
    fun compareWithPrevious() {
        val current = _atsIntelligence.value as? AtsIntelligenceUiState.Ready ?: return
        if (current.isBusy) return
        val latest = current.history.firstOrNull() ?: return
        val previous = current.history.getOrNull(1) ?: return
        viewModelScope.launch {
            _atsIntelligence.value = current.copy(isBusy = true, error = null)
            try {
                val comparison = jobRepository.compareAtsIntelligenceAnalyses(
                    jdId,
                    fromId = previous.id,
                    toId = latest.id,
                )
                _atsIntelligence.value = current.copy(isBusy = false, comparison = comparison)
            } catch (e: Exception) {
                _atsIntelligence.value = current.copy(isBusy = false, error = e.toUserMessage("compare these analyses"))
            }
        }
    }

    fun dismissAtsComparison() {
        val current = _atsIntelligence.value as? AtsIntelligenceUiState.Ready ?: return
        _atsIntelligence.value = current.copy(comparison = null)
    }

    fun clearAtsIntelligenceError() {
        val current = _atsIntelligence.value as? AtsIntelligenceUiState.Ready ?: return
        _atsIntelligence.value = current.copy(error = null)
    }
}
