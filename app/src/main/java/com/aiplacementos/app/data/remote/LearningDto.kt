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


/**
 * M5.3-C -- one role requirement inside a learning plan, with this student's position on it.
 *
 * `priority` is a band (`focus_now`, `build_next`, `maintain`, `satisfied`) and not a score, and
 * `evidenceState` / `confidenceBand` are the backend evidence engine's own vocabulary passed
 * through unchanged. The client renders them; it does not recompute them, so this screen cannot
 * drift away from what the Skill Passport says about the same skill.
 */
@Serializable
data class PlanRequirementDto(
    @SerialName("skill_name") val skillName: String,
    val weight: Double,
    @SerialName("assessment_type") val assessmentType: String,
    @SerialName("evidence_state") val evidenceState: String,
    @SerialName("confidence_band") val confidenceBand: String,
    val priority: String,
    val objective: String,
    val reasons: List<String> = emptyList(),
    /** False means nothing verified has been curated for this skill yet. Shown, not hidden. */
    @SerialName("has_resources") val hasResources: Boolean = false,
    val resources: List<ResourceRecommendationDto> = emptyList(),
    /**
     * The student's own projects demonstrating this skill, and the practice assessment their
     * Career Path already attached to it.
     *
     * Reading material teaches a skill; these two are how it gets applied and proved, which is
     * why a plan offering only resources was a third of a plan. Empty and null for a student
     * with no Career Path -- these are *their* rows, so there is genuinely nothing to show
     * until one exists, and a generic list would be invented.
     */
    val projects: List<PlanProjectDto> = emptyList(),
    @SerialName("practice_blueprint_id") val practiceBlueprintId: Int? = null,
)

/** A project from the student's own Career Path that demonstrates a skill. */
@Serializable
data class PlanProjectDto(
    val id: Int,
    val title: String,
    val difficulty: String,
    /** not_started | in_progress | completed. Completing one is evidence, never proof -- the
     * evidence engine counts it as a self-asserted source and stops at "supported". */
    val status: String,
)

/** The single next step. `kind` is `learn`, `prove` or `none`. */
@Serializable
data class LearningNextActionDto(
    val kind: String,
    @SerialName("skill_name") val skillName: String? = null,
    @SerialName("resource_id") val resourceId: Int? = null,
    @SerialName("resource_title") val resourceTitle: String? = null,
    val reason: String,
    /** Set only on a `prove` action whose skill already has a practice assessment. Without it
     * "prove this next" is advice; with it, it is a button. Never minted for the occasion. */
    @SerialName("blueprint_id") val blueprintId: Int? = null,
)

@Serializable
data class RoleLearningPlanDto(
    @SerialName("role_id") val roleId: Int,
    @SerialName("role_name") val roleName: String,
    val requirements: List<PlanRequirementDto> = emptyList(),
    /** Requirements of this role that no curated resource serves. */
    @SerialName("unresourced_skills") val unresourcedSkills: List<String> = emptyList(),
    @SerialName("insufficient_data") val insufficientData: Boolean = false,
    @SerialName("insufficient_data_reason") val insufficientDataReason: String? = null,
    /** Priority band -> how many requirements sit in it. Counts, never a percentage. */
    val counts: Map<String, Int> = emptyMap(),
    @SerialName("next_action") val nextAction: LearningNextActionDto,
)
