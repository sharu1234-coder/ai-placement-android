package com.aiplacementos.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * TALVIORA AI M4 -- the Job Hunt OS wire contract (backend docs/JOB_HUNT_OS_API.md).
 *
 * Applications here are the backend's JobApplication: "I formally applied", with its own
 * interviews, reminders and analytics. They are deliberately separate from Job Discovery's
 * saved jobs (JobHuntDto.kt), which record interest in a listing -- the backend's approved
 * Phase 1 decision, mirrored rather than merged on the client.
 *
 * Timestamps stay Strings on the wire, exactly as every other DTO in this package does, and are
 * interpreted by JobHuntTime: a response timestamp is UTC *without* an offset, and a request
 * timestamp must carry one.
 *
 * Nullability follows the server schema field for field. Anything the server may send as null
 * is nullable here, so "no value" survives to the screen instead of being coerced to a default
 * (see ApiJson for why coercion is deliberately off).
 */

@Serializable
data class ApplicationSummaryDto(
    val id: Int,
    @SerialName("role_title") val roleTitle: String,
    @SerialName("company_name") val companyName: String,
    val status: String,
)

@Serializable
data class JobApplicationDto(
    val id: Int,
    @SerialName("job_listing_id") val jobListingId: Int? = null,
    @SerialName("job_description_id") val jobDescriptionId: Int? = null,
    @SerialName("job_resume_analysis_id") val jobResumeAnalysisId: Int? = null,
    @SerialName("resume_id") val resumeId: Int? = null,
    @SerialName("company_id") val companyId: Int? = null,
    @SerialName("role_title") val roleTitle: String,
    @SerialName("company_name") val companyName: String,
    val location: String? = null,
    @SerialName("work_mode") val workMode: String? = null,
    @SerialName("job_url") val jobUrl: String? = null,
    val status: String,
    val source: String,
    @SerialName("applied_at") val appliedAt: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

/** Fields left null are not sent (ApiJson does not encode defaults), so the server applies its
 * own defaults -- status "saved", source "manual". */
@Serializable
data class JobApplicationCreateDto(
    @SerialName("role_title") val roleTitle: String,
    @SerialName("company_name") val companyName: String,
    val status: String? = null,
    val source: String? = null,
    @SerialName("job_listing_id") val jobListingId: Int? = null,
    val location: String? = null,
    @SerialName("work_mode") val workMode: String? = null,
    @SerialName("job_url") val jobUrl: String? = null,
    val notes: String? = null,
)

/** The server's set-or-clear convention: a value replaces, a clear flag empties, an absent
 * field is left alone. */
@Serializable
data class JobApplicationUpdateDto(
    val notes: String? = null,
    val location: String? = null,
    @SerialName("work_mode") val workMode: String? = null,
    @SerialName("job_url") val jobUrl: String? = null,
    @SerialName("clear_notes") val clearNotes: Boolean = false,
    @SerialName("clear_location") val clearLocation: Boolean = false,
    @SerialName("clear_work_mode") val clearWorkMode: Boolean = false,
    @SerialName("clear_job_url") val clearJobUrl: Boolean = false,
)

@Serializable
data class JobApplicationStatusUpdateDto(
    @SerialName("to_status") val toStatus: String,
    val note: String? = null,
)

@Serializable
data class JobApplicationStatusEventDto(
    val id: Int,
    @SerialName("from_status") val fromStatus: String? = null,
    @SerialName("to_status") val toStatus: String,
    val note: String? = null,
    @SerialName("changed_at") val changedAt: String,
)

/** Every reminder and interview the delete took with it, so their local alarms can be
 * cancelled -- the server cannot reach this device's AlarmManager. */
@Serializable
data class JobApplicationDeleteResultDto(
    @SerialName("deleted_reminder_ids") val deletedReminderIds: List<Int> = emptyList(),
    @SerialName("deleted_interview_ids") val deletedInterviewIds: List<Int> = emptyList(),
)

// -- Reminders --------------------------------------------------------------------------------

@Serializable
data class ApplicationReminderDto(
    val id: Int,
    @SerialName("job_application_id") val jobApplicationId: Int,
    val kind: String,
    val title: String,
    val notes: String? = null,
    @SerialName("due_at") val dueAt: String,
    val status: String,
    @SerialName("snoozed_until") val snoozedUntil: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    /** When this reminder should next alert; null once it is finished. Alarms arm from this. */
    @SerialName("effective_due_at") val effectiveDueAt: String? = null,
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("is_overdue") val isOverdue: Boolean,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    val application: ApplicationSummaryDto,
)

@Serializable
data class ReminderCreateDto(
    val kind: String,
    val title: String,
    val notes: String? = null,
    @SerialName("due_at") val dueAt: String,
)

@Serializable
data class ReminderUpdateDto(
    val kind: String? = null,
    val title: String? = null,
    val notes: String? = null,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("clear_notes") val clearNotes: Boolean = false,
)

/** Exactly one of the two; the server refuses both or neither with a 422. */
@Serializable
data class ReminderSnoozeDto(
    @SerialName("snooze_minutes") val snoozeMinutes: Int? = null,
    @SerialName("snoozed_until") val snoozedUntil: String? = null,
)

@Serializable
data class ActiveRemindersDto(
    @SerialName("generated_at") val generatedAt: String,
    val reminders: List<ApplicationReminderDto>,
)

@Serializable
data class ReminderDeleteResultDto(
    @SerialName("deleted_reminder_ids") val deletedReminderIds: List<Int> = emptyList(),
)

// -- Interviews -------------------------------------------------------------------------------

@Serializable
data class ApplicationInterviewDto(
    val id: Int,
    @SerialName("job_application_id") val jobApplicationId: Int,
    val round: Int,
    @SerialName("interview_type") val interviewType: String,
    val mode: String,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Int? = null,
    @SerialName("ends_at") val endsAt: String? = null,
    @SerialName("location_or_link") val locationOrLink: String? = null,
    /** The only field ever opened as a link: non-null only when the server judged
     * [locationOrLink] a safe public http(s) URL. Plain-text locations are never linkified. */
    @SerialName("meeting_url") val meetingUrl: String? = null,
    @SerialName("interviewer_name") val interviewerName: String? = null,
    @SerialName("recruiter_contact_id") val recruiterContactId: Int? = null,
    @SerialName("prep_notes") val prepNotes: String? = null,
    val outcome: String,
    val feedback: String? = null,
    @SerialName("is_upcoming") val isUpcoming: Boolean,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    val application: ApplicationSummaryDto,
)

@Serializable
data class InterviewCreateDto(
    val round: Int? = null,
    @SerialName("interview_type") val interviewType: String,
    val mode: String,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Int? = null,
    @SerialName("location_or_link") val locationOrLink: String? = null,
    @SerialName("interviewer_name") val interviewerName: String? = null,
    @SerialName("prep_notes") val prepNotes: String? = null,
    val outcome: String? = null,
    val feedback: String? = null,
)

@Serializable
data class InterviewUpdateDto(
    val round: Int? = null,
    @SerialName("interview_type") val interviewType: String? = null,
    val mode: String? = null,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Int? = null,
    @SerialName("location_or_link") val locationOrLink: String? = null,
    @SerialName("interviewer_name") val interviewerName: String? = null,
    @SerialName("prep_notes") val prepNotes: String? = null,
    val outcome: String? = null,
    val feedback: String? = null,
    @SerialName("clear_scheduled_at") val clearScheduledAt: Boolean = false,
    @SerialName("clear_duration_minutes") val clearDurationMinutes: Boolean = false,
    @SerialName("clear_location_or_link") val clearLocationOrLink: Boolean = false,
    @SerialName("clear_interviewer_name") val clearInterviewerName: Boolean = false,
    @SerialName("clear_prep_notes") val clearPrepNotes: Boolean = false,
    @SerialName("clear_feedback") val clearFeedback: Boolean = false,
)

@Serializable
data class UpcomingInterviewsDto(
    @SerialName("generated_at") val generatedAt: String,
    val interviews: List<ApplicationInterviewDto>,
)

// -- Analytics --------------------------------------------------------------------------------

/** [rate] is null when [denominator] is 0 -- "nothing to measure", which a screen must show
 * as a dash, never as 0%. */
@Serializable
data class RateMetricDto(
    val numerator: Int,
    val denominator: Int,
    val rate: Double? = null,
)

@Serializable
data class MeanDurationMetricDto(
    @SerialName("mean_hours") val meanHours: Double? = null,
    @SerialName("sample_size") val sampleSize: Int,
)

@Serializable
data class SourcePerformanceDto(
    val source: String,
    @SerialName("applications_submitted") val applicationsSubmitted: Int,
    @SerialName("eligible_applications") val eligibleApplications: Int,
    @SerialName("response_rate") val responseRate: RateMetricDto,
    @SerialName("interview_conversion") val interviewConversion: RateMetricDto,
    @SerialName("offer_rate") val offerRate: RateMetricDto,
)

@Serializable
data class AnalyticsPeriodDto(val start: String, val end: String)

@Serializable
data class HistoricalAnalyticsDto(
    @SerialName("applications_submitted") val applicationsSubmitted: Int,
    @SerialName("withdrawn_before_response") val withdrawnBeforeResponse: Int,
    @SerialName("eligible_applications") val eligibleApplications: Int,
    @SerialName("response_rate") val responseRate: RateMetricDto,
    @SerialName("interview_conversion") val interviewConversion: RateMetricDto,
    @SerialName("offer_rate") val offerRate: RateMetricDto,
    @SerialName("mean_time_to_first_response") val meanTimeToFirstResponse: MeanDurationMetricDto,
    @SerialName("by_source") val bySource: List<SourcePerformanceDto> = emptyList(),
    @SerialName("is_small_sample") val isSmallSample: Boolean,
    @SerialName("sample_note") val sampleNote: String? = null,
)

@Serializable
data class StatusCountDto(val status: String, val count: Int)

@Serializable
data class CurrentPipelineDto(
    @SerialName("total_applications") val totalApplications: Int,
    @SerialName("active_applications") val activeApplications: Int,
    @SerialName("status_distribution") val statusDistribution: List<StatusCountDto> = emptyList(),
)

@Serializable
data class ApplicationAnalyticsDto(
    @SerialName("generated_at") val generatedAt: String,
    val period: AnalyticsPeriodDto,
    val historical: HistoricalAnalyticsDto,
    @SerialName("current_pipeline") val currentPipeline: CurrentPipelineDto,
    val definitions: Map<String, String> = emptyMap(),
)

// -- Next Actions -----------------------------------------------------------------------------

@Serializable
data class NextActionDto(
    @SerialName("action_id") val actionId: String,
    @SerialName("action_type") val actionType: String,
    val priority: String,
    val title: String,
    val explanation: String,
    @SerialName("explanation_source") val explanationSource: String = "rules",
    @SerialName("subject_type") val subjectType: String,
    @SerialName("subject_id") val subjectId: Int,
    @SerialName("job_application_id") val jobApplicationId: Int? = null,
    @SerialName("interview_id") val interviewId: Int? = null,
    @SerialName("reminder_id") val reminderId: Int? = null,
    @SerialName("relevant_date") val relevantDate: String? = null,
    val fingerprint: String,
)

@Serializable
data class NextActionsDto(
    @SerialName("generated_at") val generatedAt: String,
    val actions: List<NextActionDto>,
    @SerialName("total_available") val totalAvailable: Int,
    @SerialName("dismissed_count") val dismissedCount: Int,
)

/** Copied verbatim from the action being dismissed; the server re-derives the action and
 * refuses (409) if its fingerprint no longer matches. */
@Serializable
data class NextActionDismissDto(
    @SerialName("action_type") val actionType: String,
    @SerialName("subject_type") val subjectType: String,
    @SerialName("subject_id") val subjectId: Int,
    val fingerprint: String,
)
