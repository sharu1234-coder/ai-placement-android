package com.aiplacementos.app.data.repository

import com.aiplacementos.app.data.remote.LearningActivityDto
import com.aiplacementos.app.data.remote.LearningApi
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.RecordResourceAccessRequestDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.data.remote.RoleLearningPlanDto
import com.aiplacementos.app.data.remote.RoleResourcesDto
import com.aiplacementos.app.data.remote.SkillResourcesDto
import com.aiplacementos.app.data.remote.TaskResourcesDto
import com.aiplacementos.app.data.remote.UpdateLearningProgressRequestDto
import com.aiplacementos.app.domain.repository.LearningRepository

class LearningRepositoryImpl(private val learningApi: LearningApi) : LearningRepository {

    override suspend fun resourcesForSkill(
        skill: String,
        difficulty: String?,
        resourceType: String?,
        limit: Int?,
    ): SkillResourcesDto = learningApi.resourcesForSkill(
        skill = skill,
        difficulty = difficulty,
        resourceType = resourceType,
        limit = limit,
    )

    override suspend fun resourcesForRole(roleId: Int, perSkill: Int?): RoleResourcesDto =
        learningApi.resourcesForRole(roleId, perSkill)

    override suspend fun learningPlanForRole(roleId: Int, perSkill: Int?): RoleLearningPlanDto =
        learningApi.learningPlanForRole(roleId, perSkill)

    override suspend fun resourcesForRoadmapTask(taskId: Int, limit: Int?): TaskResourcesDto =
        learningApi.resourcesForRoadmapTask(taskId, limit)

    override suspend fun resourceDetail(resourceId: Int): ResourceRecommendationDto =
        learningApi.resourceDetail(resourceId)

    override suspend fun updateProgress(
        resourceId: Int,
        state: String,
        roadmapTaskId: Int?,
    ): LearningProgressDto = learningApi.updateProgress(
        resourceId,
        UpdateLearningProgressRequestDto(state = state, roadmapTaskId = roadmapTaskId),
    )

    override suspend fun recordOpen(resourceId: Int, roadmapTaskId: Int?): LearningProgressDto =
        learningApi.recordOpen(resourceId, RecordResourceAccessRequestDto(roadmapTaskId = roadmapTaskId))

    override suspend fun learningActivity(state: String?, limit: Int?, offset: Int?): LearningActivityDto =
        learningApi.learningActivity(state = state, limit = limit, offset = offset)
}
