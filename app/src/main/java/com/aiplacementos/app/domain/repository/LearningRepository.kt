package com.aiplacementos.app.domain.repository

import com.aiplacementos.app.data.remote.LearningActivityDto
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.data.remote.RoleLearningPlanDto
import com.aiplacementos.app.data.remote.RoleResourcesDto
import com.aiplacementos.app.data.remote.SkillResourcesDto
import com.aiplacementos.app.data.remote.TaskResourcesDto

/**
 * M5.2 -- verified learning resources and the student's own progress on them.
 *
 * Read-only about the catalogue and write-only about the student: there is no method here that
 * edits a resource, because the catalogue is shared reference data a maintainer curates. The
 * only thing a student writes is a statement about their own work.
 */
interface LearningRepository {
    suspend fun resourcesForSkill(
        skill: String,
        difficulty: String? = null,
        resourceType: String? = null,
        limit: Int? = null,
    ): SkillResourcesDto

    suspend fun resourcesForRole(roleId: Int, perSkill: Int? = null): RoleResourcesDto

    /** M5.3-C -- the same recommendations grouped under the requirement each one serves. */
    suspend fun learningPlanForRole(roleId: Int, perSkill: Int? = null): RoleLearningPlanDto

    suspend fun resourcesForRoadmapTask(taskId: Int, limit: Int? = null): TaskResourcesDto

    suspend fun resourceDetail(resourceId: Int): ResourceRecommendationDto

    /** [state] is one of NOT_STARTED, IN_PROGRESS, COMPLETED, PAUSED. */
    suspend fun updateProgress(
        resourceId: Int,
        state: String,
        roadmapTaskId: Int? = null,
    ): LearningProgressDto

    /**
     * Notes that the student opened the resource. Completes nothing, and never moves the
     * roadmap task it was reached from.
     */
    suspend fun recordOpen(resourceId: Int, roadmapTaskId: Int? = null): LearningProgressDto

    suspend fun learningActivity(
        state: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): LearningActivityDto
}
