package com.aiplacementos.app.data.repository

import com.aiplacementos.app.data.remote.LearningActivityDto
import com.aiplacementos.app.data.remote.LearningApi
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.LearningResourceDto
import com.aiplacementos.app.data.remote.RecordResourceAccessRequestDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.data.remote.LearningNextActionDto
import com.aiplacementos.app.data.remote.RoleLearningPlanDto
import com.aiplacementos.app.data.remote.RoleResourcesDto
import com.aiplacementos.app.data.remote.SkillResourcesDto
import com.aiplacementos.app.data.remote.TaskResourcesDto
import com.aiplacementos.app.data.remote.UpdateLearningProgressRequestDto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the repository actually hands to the API.
 *
 * The ViewModel tests use a fake *repository*, so they cannot see this layer at all -- and this
 * is the layer where a request body gets built. A `state` quietly dropped from the body, or a
 * roadmap task id attached to a call that should not carry one, would leave every ViewModel
 * test passing while the server received the wrong thing.
 */
class LearningRepositoryImplTest {

    private class RecordingApi : LearningApi {
        var skillArgs: List<Any?>? = null
        var roleArgs: Pair<Int, Int?>? = null
        var rolePlanArgs: Pair<Int, Int?>? = null
        var taskArgs: Pair<Int, Int?>? = null
        var detailId: Int? = null
        var progressArgs: Pair<Int, UpdateLearningProgressRequestDto>? = null
        var openArgs: Pair<Int, RecordResourceAccessRequestDto>? = null
        var activityArgs: List<Any?>? = null

        override suspend fun resourcesForSkill(
            skill: String,
            difficulty: String?,
            resourceType: String?,
            limit: Int?,
        ): SkillResourcesDto {
            skillArgs = listOf(skill, difficulty, resourceType, limit)
            return SkillResourcesDto(skillName = skill, canonicalName = skill)
        }

        override suspend fun resourcesForRole(roleId: Int, perSkill: Int?): RoleResourcesDto {
            roleArgs = roleId to perSkill
            return RoleResourcesDto(roleId = roleId, roleName = "Role")
        }

        override suspend fun learningPlanForRole(roleId: Int, perSkill: Int?): RoleLearningPlanDto {
            rolePlanArgs = roleId to perSkill
            return RoleLearningPlanDto(
                roleId = roleId,
                roleName = "Role",
                nextAction = LearningNextActionDto(kind = "none", reason = "Nothing outstanding."),
            )
        }

        override suspend fun resourcesForRoadmapTask(taskId: Int, limit: Int?): TaskResourcesDto {
            taskArgs = taskId to limit
            return TaskResourcesDto(
                roadmapTaskId = taskId,
                skillTag = "SQL",
                taskType = "learn",
                taskStatus = "pending",
            )
        }

        override suspend fun resourceDetail(resourceId: Int): ResourceRecommendationDto {
            detailId = resourceId
            return ResourceRecommendationDto(
                resource = LearningResourceDto(
                    id = resourceId,
                    skillName = "SQL",
                    title = "Title",
                    provider = "Provider",
                    url = "https://docs.example.org/",
                    resourceType = "documentation",
                    difficulty = "beginner",
                    language = "en",
                    pricing = "free",
                    verificationStatus = "curated",
                ),
                basis = "skill_only",
            )
        }

        override suspend fun updateProgress(
            resourceId: Int,
            request: UpdateLearningProgressRequestDto,
        ): LearningProgressDto {
            progressArgs = resourceId to request
            return LearningProgressDto(state = request.state, updatedAt = "2026-12-27T00:00:00+00:00")
        }

        override suspend fun recordOpen(
            resourceId: Int,
            request: RecordResourceAccessRequestDto,
        ): LearningProgressDto {
            openArgs = resourceId to request
            return LearningProgressDto(state = "IN_PROGRESS", updatedAt = "2026-12-27T00:00:00+00:00")
        }

        override suspend fun learningActivity(state: String?, limit: Int?, offset: Int?): LearningActivityDto {
            activityArgs = listOf(state, limit, offset)
            return LearningActivityDto(total = 0)
        }
    }

    private val api = RecordingApi()
    private val repository = LearningRepositoryImpl(api)

    @Test
    fun `a skill query is passed through exactly, slash and all`() = runTest {
        repository.resourcesForSkill("HTML/CSS", difficulty = "beginner", resourceType = "course", limit = 3)

        assertEquals(listOf<Any?>("HTML/CSS", "beginner", "course", 3), api.skillArgs)
    }

    @Test
    fun `an unfiltered skill query sends no filters rather than empty strings`() = runTest {
        repository.resourcesForSkill("SQL")

        // Nulls, so Retrofit omits the parameters entirely. An empty string would reach the
        // server as `difficulty=` and fail its own validation.
        assertEquals(listOf<Any?>("SQL", null, null, null), api.skillArgs)
    }

    @Test
    fun `a progress write carries the state and the task context into the body`() = runTest {
        repository.updateProgress(resourceId = 7, state = "COMPLETED", roadmapTaskId = 31)

        assertEquals(7, api.progressArgs?.first)
        assertEquals("COMPLETED", api.progressArgs?.second?.state)
        assertEquals(31, api.progressArgs?.second?.roadmapTaskId)
    }

    @Test
    fun `a progress write with no task context does not invent one`() = runTest {
        repository.updateProgress(resourceId = 7, state = "PAUSED")

        assertEquals("PAUSED", api.progressArgs?.second?.state)
        assertNull(api.progressArgs?.second?.roadmapTaskId)
    }

    @Test
    fun `recording an open sends only the task context, never a state`() = runTest {
        repository.recordOpen(resourceId = 7, roadmapTaskId = 31)

        assertEquals(7, api.openArgs?.first)
        assertEquals(31, api.openArgs?.second?.roadmapTaskId)
        // The request type carries no state of any kind, which is the structural half of
        // "opening a resource completes nothing" -- there is no field through which this call
        // could ever mark something finished. Asserted on the declared properties, so adding
        // one is a failing test rather than a review comment.
        val fields = RecordResourceAccessRequestDto::class.java.declaredFields
            .map { it.name }
            // Kotlin's own generated members, not part of the wire shape.
            .filterNot { it.startsWith("$") || it == "Companion" }
        assertEquals(listOf("roadmapTaskId"), fields)
    }

    @Test
    fun `role and task lookups pass their ids and limits through`() = runTest {
        repository.resourcesForRole(roleId = 8, perSkill = 2)
        repository.learningPlanForRole(roleId = 8, perSkill = 3)
        repository.resourcesForRoadmapTask(taskId = 31, limit = 5)
        repository.resourceDetail(resourceId = 7)

        assertEquals(8 to 2, api.roleArgs)
        assertEquals(8 to 3, api.rolePlanArgs)
        assertEquals(31 to 5, api.taskArgs)
        assertEquals(7, api.detailId)
    }

    @Test
    fun `an activity query passes its filter and paging through`() = runTest {
        repository.learningActivity(state = "COMPLETED", limit = 20, offset = 40)

        assertEquals(listOf<Any?>("COMPLETED", 20, 40), api.activityArgs)
    }
}
