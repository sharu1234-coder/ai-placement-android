package com.aiplacementos.app.fakes

import com.aiplacementos.app.data.remote.LearningActivityDto
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.data.remote.RoleLearningPlanDto
import com.aiplacementos.app.data.remote.RoleResourcesDto
import com.aiplacementos.app.data.remote.SkillResourcesDto
import com.aiplacementos.app.data.remote.TaskResourcesDto
import com.aiplacementos.app.domain.repository.LearningRepository

/**
 * Records every call as well as answering it.
 *
 * The recorded arguments are the point for several of these tests: that a skill name containing
 * a slash reaches the repository unmangled, and that opening a resource asks for exactly one
 * thing and never touches a roadmap task, are both claims about *what was called*, which a fake
 * that only returned data could not support.
 */
class FakeLearningRepository : LearningRepository {

    var skillResult: (suspend (String) -> SkillResourcesDto)? = null
    var roleResult: (suspend (Int) -> RoleResourcesDto)? = null
    var rolePlanResult: (suspend (Int) -> RoleLearningPlanDto)? = null
    var taskResult: (suspend (Int) -> TaskResourcesDto)? = null
    var detailResult: (suspend (Int) -> ResourceRecommendationDto)? = null
    var updateProgressResult: (suspend (Int, String, Int?) -> LearningProgressDto)? = null
    var recordOpenResult: (suspend (Int, Int?) -> LearningProgressDto)? = null
    var activityResult: (suspend (String?) -> LearningActivityDto)? = null

    /** Every skill name this fake was handed, exactly as it arrived. */
    val requestedSkills = mutableListOf<String>()
    val requestedRoleIds = mutableListOf<Int>()
    /** Role ids the *plan* endpoint was asked for, kept apart from the resource-list ids. */
    val requestedPlanRoleIds = mutableListOf<Int>()
    val requestedTaskIds = mutableListOf<Int>()
    /** (resourceId, state, roadmapTaskId) for each progress write. */
    val progressWrites = mutableListOf<Triple<Int, String, Int?>>()
    /** (resourceId, roadmapTaskId) for each recorded open. */
    val opens = mutableListOf<Pair<Int, Int?>>()
    val activityFilters = mutableListOf<String?>()

    override suspend fun resourcesForSkill(
        skill: String,
        difficulty: String?,
        resourceType: String?,
        limit: Int?,
    ): SkillResourcesDto {
        requestedSkills += skill
        val fn = requireNotNull(skillResult) { "skillResult not configured" }
        return fn(skill)
    }

    override suspend fun resourcesForRole(roleId: Int, perSkill: Int?): RoleResourcesDto {
        requestedRoleIds += roleId
        val fn = requireNotNull(roleResult) { "roleResult not configured" }
        return fn(roleId)
    }

    override suspend fun learningPlanForRole(roleId: Int, perSkill: Int?): RoleLearningPlanDto {
        requestedPlanRoleIds += roleId
        val fn = requireNotNull(rolePlanResult) { "rolePlanResult not configured" }
        return fn(roleId)
    }

    override suspend fun resourcesForRoadmapTask(taskId: Int, limit: Int?): TaskResourcesDto {
        requestedTaskIds += taskId
        val fn = requireNotNull(taskResult) { "taskResult not configured" }
        return fn(taskId)
    }

    override suspend fun resourceDetail(resourceId: Int): ResourceRecommendationDto {
        val fn = requireNotNull(detailResult) { "detailResult not configured" }
        return fn(resourceId)
    }

    override suspend fun updateProgress(
        resourceId: Int,
        state: String,
        roadmapTaskId: Int?,
    ): LearningProgressDto {
        progressWrites += Triple(resourceId, state, roadmapTaskId)
        val fn = requireNotNull(updateProgressResult) { "updateProgressResult not configured" }
        return fn(resourceId, state, roadmapTaskId)
    }

    override suspend fun recordOpen(resourceId: Int, roadmapTaskId: Int?): LearningProgressDto {
        opens += resourceId to roadmapTaskId
        val fn = requireNotNull(recordOpenResult) { "recordOpenResult not configured" }
        return fn(resourceId, roadmapTaskId)
    }

    override suspend fun learningActivity(state: String?, limit: Int?, offset: Int?): LearningActivityDto {
        activityFilters += state
        val fn = requireNotNull(activityResult) { "activityResult not configured" }
        return fn(state)
    }
}
