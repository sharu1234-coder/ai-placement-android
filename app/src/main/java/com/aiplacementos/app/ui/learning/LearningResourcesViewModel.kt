package com.aiplacementos.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.domain.repository.LearningRepository
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What this screen was opened about.
 *
 * One ViewModel serves all three because the student is asking the same question each time --
 * "what should I read for this?" -- and only the server endpoint that answers it differs. Three
 * near-identical ViewModels would have been three places for the progress rules to drift apart.
 */
sealed interface LearningScope {
    data class Skill(val skillName: String) : LearningScope
    data class Role(val roleId: Int) : LearningScope
    data class RoadmapTask(val taskId: Int) : LearningScope

    /**
     * One resource on its own, by id.
     *
     * The detail view is this same screen under a single-resource scope rather than a screen of
     * its own, because everything it would render -- the card, the verification sentence, the
     * progress controls, the open action -- already exists here, and a second copy would drift
     * away from this one the first time either changed.
     */
    data class Resource(val resourceId: Int) : LearningScope
}

data class LearningResourcesData(
    val title: String,
    val subtitle: String?,
    val recommendations: List<ResourceRecommendationDto>,
    /** Named rather than omitted: a shorter list that looks complete is the failure mode here. */
    val unresourcedSkills: List<String> = emptyList(),
    /** Non-null only in roadmap-task scope; carried into progress writes as context. */
    val roadmapTaskId: Int? = null,
    /** The task's own status, straight from the server. Nothing on this screen changes it. */
    val roadmapTaskStatus: String? = null,
)

class LearningResourcesViewModel(
    private val scope: LearningScope,
    private val learningRepository: LearningRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<LearningResourcesData>>(UiState.Loading)
    val uiState: StateFlow<UiState<LearningResourcesData>> = _uiState.asStateFlow()

    /** Resource ids with a progress or open call in flight, so each row can show its own spinner. */
    private val _busyResourceIds = MutableStateFlow<Set<Int>>(emptySet())
    val busyResourceIds: StateFlow<Set<Int>> = _busyResourceIds.asStateFlow()

    /**
     * A failure that belongs to one action rather than to the screen.
     *
     * Kept apart from [uiState] deliberately: a failed "mark as completed" must not blank out a
     * list the student can still read. The loaded content stays, and the message appears beside
     * it.
     */
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    init {
        load()
    }

    fun load() {
        // Set outside the coroutine on purpose. Inside, the state does not change until the
        // dispatcher runs the body, so a retry leaves the old error on screen for a frame and
        // the student sees nothing happen when they tap. Announcing the attempt is synchronous
        // with the tap that caused it.
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                _uiState.value = fetch()
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.toUserMessage("load learning resources"))
            }
        }
    }

    private suspend fun fetch(): UiState<LearningResourcesData> = when (scope) {
        is LearningScope.Skill -> {
            val body = learningRepository.resourcesForSkill(scope.skillName)
            val canonical = body.canonicalName.ifBlank { body.skillName }
            settle(
                LearningResourcesData(
                    title = canonical.ifBlank { scope.skillName },
                    // Only when the vocabulary answered under a different spelling, so the
                    // student can see which skill was actually looked up.
                    subtitle = if (!canonical.equals(body.skillName, ignoreCase = true)) {
                        "Looked up as \u201C${body.skillName}\u201D"
                    } else {
                        null
                    },
                    recommendations = body.recommendations,
                ),
            )
        }

        is LearningScope.Role -> {
            val body = learningRepository.resourcesForRole(scope.roleId)
            settle(
                LearningResourcesData(
                    title = body.roleName,
                    subtitle = "Curated requirements for this role, most important first",
                    recommendations = body.recommendations,
                    unresourcedSkills = body.unresourcedSkills,
                ),
            )
        }

        is LearningScope.Resource -> {
            val recommendation = learningRepository.resourceDetail(scope.resourceId)
            settle(
                LearningResourcesData(
                    title = recommendation.resource.title,
                    subtitle = recommendation.resource.skillName,
                    recommendations = listOf(recommendation),
                ),
            )
        }

        is LearningScope.RoadmapTask -> {
            val body = learningRepository.resourcesForRoadmapTask(scope.taskId)
            settle(
                LearningResourcesData(
                    title = body.skillTag,
                    subtitle = "${resourceTypeLabel(body.taskType)} task \u2022 " +
                        body.taskStatus.replaceFirstChar { it.uppercase() },
                    recommendations = body.recommendations,
                    roadmapTaskId = body.roadmapTaskId,
                    roadmapTaskStatus = body.taskStatus,
                ),
            )
        }
    }

    /**
     * Empty only when there is genuinely nothing to show.
     *
     * A role with no curated resources still has named requirements to report, and that list is
     * the honest answer -- hiding it behind a blanket empty state would tell the student less
     * than the server actually said.
     */
    private fun settle(data: LearningResourcesData): UiState<LearningResourcesData> =
        if (data.recommendations.isEmpty() && data.unresourcedSkills.isEmpty()) {
            UiState.Empty
        } else {
            UiState.Success(data)
        }

    /** The student's own statement about their work. Never inferred from anything they tapped. */
    fun setProgress(resourceId: Int, state: String) {
        runResourceAction(resourceId, "update your progress") {
            learningRepository.updateProgress(
                resourceId = resourceId,
                state = state,
                roadmapTaskId = currentData()?.roadmapTaskId,
            )
        }
    }

    /**
     * Records that the student opened the resource.
     *
     * Called by the UI only after the browser has actually launched -- recording an open that
     * never happened would be a small lie the student can see. It starts an untouched resource
     * and nothing more: it cannot complete the resource, and it never touches the roadmap task,
     * which is why this ViewModel holds no roadmap repository to touch it with.
     */
    fun onResourceOpened(resourceId: Int) {
        runResourceAction(resourceId, "record that you opened this") {
            learningRepository.recordOpen(
                resourceId = resourceId,
                roadmapTaskId = currentData()?.roadmapTaskId,
            )
        }
    }

    /** No browser on the device. Saying nothing would make the button look broken. */
    fun reportNoBrowser() {
        _actionMessage.value = "No app on this device can open a web link."
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private fun currentData(): LearningResourcesData? = (_uiState.value as? UiState.Success)?.data

    private fun runResourceAction(
        resourceId: Int,
        genericAction: String,
        block: suspend () -> LearningProgressDto,
    ) {
        // Claimed before the coroutine is launched, and that ordering is the guard itself.
        // Set inside the body it would not take effect until the dispatcher ran, so a double
        // tap would pass the check twice and write twice -- which on a PUT is harmless but on
        // the open counter is a second access the student never made.
        if (resourceId in _busyResourceIds.value) return
        _busyResourceIds.update { it + resourceId }
        _actionMessage.value = null
        viewModelScope.launch {
            try {
                applyProgress(resourceId, block())
            } catch (e: Exception) {
                _actionMessage.value = e.toUserMessage(genericAction)
            } finally {
                _busyResourceIds.update { it - resourceId }
            }
        }
    }

    /**
     * Writes the server's own answer back into the loaded list.
     *
     * The returned row is authoritative, so it replaces the local copy rather than the client
     * guessing what the new state should be -- and only the one resource's progress changes,
     * which keeps the list order and the task context exactly as the server last reported them.
     */
    private fun applyProgress(resourceId: Int, progress: LearningProgressDto) {
        _uiState.update { current ->
            if (current !is UiState.Success) return@update current
            val updated = current.data.recommendations.map { recommendation ->
                if (recommendation.resource.id == resourceId) {
                    recommendation.copy(progress = progress)
                } else {
                    recommendation
                }
            }
            UiState.Success(current.data.copy(recommendations = updated))
        }
    }
}
