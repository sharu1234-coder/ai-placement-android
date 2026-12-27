package com.aiplacementos.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * M5.2 -- the wire shapes of the verified learning-resource APIs.
 *
 * Two fields the backend deliberately does not send, and that this client therefore cannot
 * invent: a boolean `verified`, and a completion percentage. `verificationStatus` carries the
 * real state instead (`curated` or `link_checked`), and progress is one of four named states.
 * Flattening either into a tick or a number would be the exact claim M5.2 exists to avoid, so
 * neither has a field to be flattened into.
 */
@Serializable
data class LearningResourceDto(
    val id: Int,
    @SerialName("skill_name") val skillName: String,
    val title: String,
    val provider: String,
    val url: String,
    @SerialName("resource_type") val resourceType: String,
    val difficulty: String,
    val language: String,
    /**
     * Absent when the publisher states no duration. Null and zero are different facts, which is
     * why this stays nullable rather than defaulting to 0 -- the UI shows nothing for a null,
     * never an estimate of its own.
     */
    @SerialName("estimated_minutes") val estimatedMinutes: Int? = null,
    val pricing: String,
    val description: String? = null,
    /** `curated`, `link_checked` or `inactive`. Never the word "verified" on its own. */
    @SerialName("verification_status") val verificationStatus: String,
    /** Set only when someone actually fetched the link. Null for a `curated` row. */
    @SerialName("last_verified_at") val lastVerifiedAt: String? = null,
    /** A claim about provenance (a technology's own docs), not about reachability. */
    @SerialName("is_official_source") val isOfficialSource: Boolean = false,
)

/** The student's own state on one resource. Absent entirely when they have none. */
@Serializable
data class LearningProgressDto(
    val state: String,
    @SerialName("last_accessed_at") val lastAccessedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("roadmap_task_id") val roadmapTaskId: Int? = null,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class ResourceRecommendationDto(
    val resource: LearningResourceDto,
    /** `skill_only`, `role_requirement`, `roadmap_task` or `skill_gap`. */
    val basis: String,
    /** Assembled server-side from stored values only -- never model output. */
    val reasons: List<String> = emptyList(),
    @SerialName("role_weight") val roleWeight: Double? = null,
    val progress: LearningProgressDto? = null,
)

@Serializable
data class SkillResourcesDto(
    @SerialName("skill_name") val skillName: String,
    @SerialName("canonical_name") val canonicalName: String,
    @SerialName("insufficient_data") val insufficientData: Boolean = false,
    val recommendations: List<ResourceRecommendationDto> = emptyList(),
)

@Serializable
data class RoleResourcesDto(
    @SerialName("role_id") val roleId: Int,
    @SerialName("role_name") val roleName: String,
    /** Requirements with nothing curated, named rather than omitted. */
    @SerialName("unresourced_skills") val unresourcedSkills: List<String> = emptyList(),
    @SerialName("insufficient_data") val insufficientData: Boolean = false,
    val recommendations: List<ResourceRecommendationDto> = emptyList(),
)

@Serializable
data class TaskResourcesDto(
    @SerialName("roadmap_task_id") val roadmapTaskId: Int,
    @SerialName("skill_tag") val skillTag: String,
    @SerialName("task_type") val taskType: String,
    @SerialName("task_status") val taskStatus: String,
    @SerialName("insufficient_data") val insufficientData: Boolean = false,
    val recommendations: List<ResourceRecommendationDto> = emptyList(),
)

@Serializable
data class LearningActivityEntryDto(
    val resource: LearningResourceDto,
    val progress: LearningProgressDto,
)

@Serializable
data class LearningActivityDto(
    val total: Int,
    val entries: List<LearningActivityEntryDto> = emptyList(),
)

/** An explicit statement by the student about their own work. */
@Serializable
data class UpdateLearningProgressRequestDto(
    val state: String,
    @SerialName("roadmap_task_id") val roadmapTaskId: Int? = null,
)

/**
 * Notes that the student opened the resource.
 *
 * Deliberately carries no state: opening a link starts an untouched resource and records the
 * time, and that is the whole of it. It does not complete the resource and it does not move
 * the roadmap task -- a task is only ever completed through the roadmap's own endpoint.
 */
@Serializable
data class RecordResourceAccessRequestDto(
    @SerialName("roadmap_task_id") val roadmapTaskId: Int? = null,
)
