package com.aiplacementos.app.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * M5.2 -- the verified learning-resource endpoints.
 *
 * Every call is authenticated by the shared interceptor chain, and every id the client supplies
 * is re-checked server-side against the authenticated profile. A resource or roadmap task that
 * belongs to somebody else comes back 404, never 403, so a failure here cannot be used to work
 * out what exists.
 */
interface LearningApi {

    /**
     * Resources for one skill, by name.
     *
     * The skill travels as a query parameter and not as a path segment, which the data forces:
     * canonical skill names include "HTML/CSS" and "CI/CD", and AI-generated career paths
     * produce names like "LangChain / LlamaIndex". A slash inside a path segment would be read
     * as a separator by the router and the request would never match, so those skills would be
     * unreachable. Retrofit percent-encodes a @Query value, which is what makes the slash
     * survive the trip intact.
     */
    @GET("learning/resources")
    suspend fun resourcesForSkill(
        @Query("skill") skill: String,
        @Query("difficulty") difficulty: String? = null,
        @Query("resource_type") resourceType: String? = null,
        @Query("limit") limit: Int? = null,
    ): SkillResourcesDto

    /**
     * A role's resources as one flat list, heaviest requirement first.
     *
     * No production caller since M5.3-C: the role screen moved to [learningPlanForRole], which
     * returns these same recommendations grouped under their requirements. Kept because the
     * endpoint is live and tested and a future screen wanting the plain list should bind to it
     * rather than re-deriving one -- but it is a binding, not a code path in use. Anything that
     * reads like a feature and has no caller is a bug; this is neither.
     */
    @GET("learning/roles/{roleId}/resources")
    suspend fun resourcesForRole(
        @Path("roleId") roleId: Int,
        @Query("per_skill") perSkill: Int? = null,
    ): RoleResourcesDto

    /**
     * M5.3-C -- this student's plan for a role, not just its resource list.
     *
     * A superset of [resourcesForRole]: the same recommendations, grouped under the requirement
     * each one serves, with the student's evidence state and one next action. The resource-only
     * call is kept because the roadmap and skill screens still want a flat list.
     */
    @GET("learning/roles/{roleId}/plan")
    suspend fun learningPlanForRole(
        @Path("roleId") roleId: Int,
        @Query("per_skill") perSkill: Int? = null,
    ): RoleLearningPlanDto

    @GET("learning/roadmap-tasks/{taskId}/resources")
    suspend fun resourcesForRoadmapTask(
        @Path("taskId") taskId: Int,
        @Query("limit") limit: Int? = null,
    ): TaskResourcesDto

    @GET("learning/resources/{resourceId}")
    suspend fun resourceDetail(@Path("resourceId") resourceId: Int): ResourceRecommendationDto

    /** Idempotent by design -- the same state twice leaves the same single row, hence PUT. */
    @PUT("learning/resources/{resourceId}/progress")
    suspend fun updateProgress(
        @Path("resourceId") resourceId: Int,
        @Body request: UpdateLearningProgressRequestDto,
    ): LearningProgressDto

    @POST("learning/resources/{resourceId}/open")
    suspend fun recordOpen(
        @Path("resourceId") resourceId: Int,
        @Body request: RecordResourceAccessRequestDto,
    ): LearningProgressDto

    @GET("learning/activity")
    suspend fun learningActivity(
        @Query("state") state: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): LearningActivityDto
}
