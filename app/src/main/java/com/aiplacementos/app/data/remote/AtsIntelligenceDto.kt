package com.aiplacementos.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * M3 ATS Intelligence -- mirrors app/schemas/ats_intelligence.py on the backend exactly.
 *
 * resume_id is always sent explicitly (never inferred server-side as "the latest resume"), so
 * every analysis names exactly the resume version it was run against and a later before/after
 * comparison is comparing what it says it is.
 */
@Serializable
data class CreateAtsIntelligenceRequestDto(@SerialName("resume_id") val resumeId: Int)

/** One JD requirement's four-state match outcome. MATCHED/NEEDS_REVIEW/PARTIAL/NOT_FOUND are
 * decided deterministically on the server; the AI never sets or overrides matchState. */
@Serializable
data class RequirementMatchDto(
    @SerialName("requirement_id") val requirementId: Int,
    val category: String,
    val value: String,
    @SerialName("is_explicit") val isExplicit: Boolean,
    val importance: String,
    @SerialName("match_state") val matchState: String,
    @SerialName("resume_evidence") val resumeEvidence: List<String>,
    val explanation: String,
    @SerialName("recommended_action") val recommendedAction: String,
)

@Serializable
data class DateIntelligenceEntryDto(
    @SerialName("entry_index") val entryIndex: Int,
    @SerialName("source_type") val sourceType: String,
    val label: String,
    @SerialName("raw_text") val rawText: String?,
    @SerialName("normalized_start") val normalizedStart: String?,
    @SerialName("normalized_end") val normalizedEnd: String?,
    @SerialName("is_current") val isCurrent: Boolean,
    val status: String,
    val notes: String,
)

@Serializable
data class DateOverlapDto(
    @SerialName("first_entry_index") val firstEntryIndex: Int,
    @SerialName("second_entry_index") val secondEntryIndex: Int,
    val note: String,
)

@Serializable
data class RecommendationItemV2Dto(
    val id: String,
    val title: String,
    val explanation: String,
    val priority: String,
    @SerialName("supporting_resume_evidence") val supportingResumeEvidence: List<String>,
    @SerialName("relevant_jd_evidence") val relevantJdEvidence: String,
    @SerialName("suggested_action") val suggestedAction: String,
    @SerialName("requires_confirmation") val requiresConfirmation: Boolean,
    @SerialName("is_actionable") val isActionable: Boolean,
    @SerialName("missing_vs_unclear") val missingVsUnclear: String,
    // Phase 5 -- AI-worded elaboration on top of `explanation` above, never a replacement for
    // it. `explanation` is deterministic and always present; this is additive, may be null (no
    // AI provider, an AI failure, or nothing the model could safely ground all leave it null),
    // and the recommendation is fully complete without it.
    @SerialName("ai_insight") val aiInsight: String? = null,
)

/** Job match score and resume quality score are always independent -- never blended into one
 * number. A null score means "nothing to score", never a worst-possible 0. */
@Serializable
data class ComponentScoresDto(
    @SerialName("job_match_score") val jobMatchScore: Double?,
    @SerialName("job_match_matching_skills") val jobMatchMatchingSkills: List<String>,
    @SerialName("job_match_missing_skills") val jobMatchMissingSkills: List<String>,
    @SerialName("resume_quality_score") val resumeQualityScore: Int?,
    @SerialName("resume_quality_category_scores") val resumeQualityCategoryScores: Map<String, Int>? = null,
)

@Serializable
data class AtsIntelligenceAnalysisDto(
    val id: Int,
    @SerialName("jd_id") val jdId: Int?,
    @SerialName("resume_id") val resumeId: Int?,
    @SerialName("resume_label") val resumeLabel: String,
    @SerialName("scoring_version") val scoringVersion: String,
    @SerialName("created_at") val createdAt: String,
    val scores: ComponentScoresDto,
    @SerialName("requirement_matches") val requirementMatches: List<RequirementMatchDto>,
    @SerialName("date_intelligence") val dateIntelligence: List<DateIntelligenceEntryDto>,
    @SerialName("date_overlaps") val dateOverlaps: List<DateOverlapDto>,
    val recommendations: List<RecommendationItemV2Dto>,
)

@Serializable
data class AtsIntelligenceListItemDto(
    val id: Int,
    @SerialName("resume_id") val resumeId: Int?,
    @SerialName("resume_label") val resumeLabel: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("job_match_score") val jobMatchScore: Double?,
    @SerialName("resume_quality_score") val resumeQualityScore: Int?,
)

/** Feature H -- computed on read from two existing, immutable analyses. Never persisted as its
 * own row server-side, so this DTO is never cached beyond the screen that requested it. */
@Serializable
data class AtsIntelligenceComparisonDto(
    val original: AtsIntelligenceAnalysisDto,
    val updated: AtsIntelligenceAnalysisDto,
    @SerialName("job_match_score_delta") val jobMatchScoreDelta: Double?,
    @SerialName("resume_quality_score_delta") val resumeQualityScoreDelta: Int?,
    @SerialName("newly_matched") val newlyMatched: List<String>,
    @SerialName("improved_partial_matches") val improvedPartialMatches: List<String>,
    @SerialName("still_missing") val stillMissing: List<String>,
    @SerialName("newly_introduced_issues") val newlyIntroducedIssues: List<String>,
    @SerialName("unresolved_recommendation_ids") val unresolvedRecommendationIds: List<String>,
)
