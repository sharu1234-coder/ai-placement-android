package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.data.remote.AnalyticsPeriodDto
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.ApplicationSummaryDto
import com.aiplacementos.app.data.remote.CurrentPipelineDto
import com.aiplacementos.app.data.remote.HistoricalAnalyticsDto
import com.aiplacementos.app.data.remote.MeanDurationMetricDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.data.remote.RateMetricDto
import com.aiplacementos.app.data.remote.SourcePerformanceDto
import com.aiplacementos.app.data.remote.StatusCountDto
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Server-shaped Job Hunt OS records for rendered tests. Response timestamps are UTC with no
 * offset, exactly as the backend sends them. Times are relative to the device's real clock,
 * because the screens under test read it too.
 */
object JobHuntOsSamples {
    fun wire(instant: Instant): String = LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString()

    fun summary(id: Int = 7) =
        ApplicationSummaryDto(id = id, roleTitle = "Backend Engineer", companyName = "Acme", status = "applied")

    fun reminder(
        id: Int = 11,
        status: String = "pending",
        dueAt: Instant = Instant.now().plus(Duration.ofHours(1)),
        isOverdue: Boolean = false,
        notes: String? = null,
    ): ApplicationReminderDto {
        val active = status == "pending" || status == "snoozed"
        val now = Instant.now()
        return ApplicationReminderDto(
            id = id,
            jobApplicationId = 7,
            kind = "follow_up",
            title = "Follow up with Acme",
            notes = notes,
            dueAt = wire(dueAt),
            status = status,
            snoozedUntil = null,
            completedAt = if (status == "completed") wire(now) else null,
            effectiveDueAt = if (active) wire(dueAt) else null,
            isActive = active,
            isOverdue = isOverdue,
            createdAt = wire(now.minus(Duration.ofDays(1))),
            updatedAt = wire(now.minus(Duration.ofMinutes(1))),
            application = summary(),
        )
    }

    fun interview(
        id: Int = 21,
        round: Int = 1,
        mode: String = "video",
        scheduledAt: Instant? = Instant.now().plus(Duration.ofDays(2)),
        durationMinutes: Int? = 60,
        locationOrLink: String? = null,
        meetingUrl: String? = null,
        interviewer: String? = null,
        prepNotes: String? = null,
        outcome: String = "pending",
        feedback: String? = null,
    ): ApplicationInterviewDto {
        val now = Instant.now()
        return ApplicationInterviewDto(
            id = id,
            jobApplicationId = 7,
            round = round,
            interviewType = "technical",
            mode = mode,
            scheduledAt = scheduledAt?.let(::wire),
            durationMinutes = durationMinutes,
            endsAt = if (scheduledAt != null && durationMinutes != null) {
                wire(scheduledAt.plus(Duration.ofMinutes(durationMinutes.toLong())))
            } else {
                null
            },
            locationOrLink = locationOrLink,
            meetingUrl = meetingUrl,
            interviewerName = interviewer,
            prepNotes = prepNotes,
            outcome = outcome,
            feedback = feedback,
            isUpcoming = outcome == "pending" && scheduledAt != null && scheduledAt.isAfter(now),
            createdAt = wire(now.minus(Duration.ofDays(3))),
            updatedAt = wire(now.minus(Duration.ofHours(1))),
            application = summary(),
        )
    }

    fun rate(numerator: Int, denominator: Int) = RateMetricDto(
        numerator = numerator,
        denominator = denominator,
        rate = if (denominator == 0) null else numerator.toDouble() / denominator,
    )

    fun analytics(
        submitted: Int = 24,
        eligible: Int = 23,
        responded: Int = 9,
        interviewed: Int = 4,
        offers: Int = 1,
        isSmallSample: Boolean = false,
        sampleNote: String? = null,
        bySource: List<SourcePerformanceDto> = emptyList(),
        statusDistribution: List<StatusCountDto> = listOf(StatusCountDto("applied", 6), StatusCountDto("interview", 2)),
        definitions: Map<String, String> = mapOf(
            "response_rate" to "Applications with any employer reply, divided by applications not withdrawn before a reply.",
        ),
    ): ApplicationAnalyticsDto {
        val now = Instant.now()
        return ApplicationAnalyticsDto(
            generatedAt = wire(now),
            period = AnalyticsPeriodDto(start = wire(now.minus(Duration.ofDays(90))), end = wire(now)),
            historical = HistoricalAnalyticsDto(
                applicationsSubmitted = submitted,
                withdrawnBeforeResponse = submitted - eligible,
                eligibleApplications = eligible,
                responseRate = rate(responded, eligible),
                interviewConversion = rate(interviewed, eligible),
                offerRate = rate(offers, eligible),
                meanTimeToFirstResponse = MeanDurationMetricDto(
                    meanHours = if (responded == 0) null else 52.0,
                    sampleSize = responded,
                ),
                bySource = bySource,
                isSmallSample = isSmallSample,
                sampleNote = sampleNote,
            ),
            currentPipeline = CurrentPipelineDto(
                totalApplications = statusDistribution.sumOf { it.count },
                activeApplications = statusDistribution.sumOf { it.count },
                statusDistribution = statusDistribution,
            ),
            definitions = definitions,
        )
    }

    fun nextAction(
        type: String = "follow_up_application",
        priority: String = "medium",
        applicationId: Int = 7,
        title: String = "Follow up with Acme",
        explanation: String = "You applied 9 days ago and haven't heard back.",
        fingerprint: String = "fp-1",
    ) = NextActionDto(
        actionId = "$type:application:$applicationId",
        actionType = type,
        priority = priority,
        title = title,
        explanation = explanation,
        subjectType = "application",
        subjectId = applicationId,
        jobApplicationId = applicationId,
        relevantDate = wire(Instant.now().minus(Duration.ofDays(9))),
        fingerprint = fingerprint,
    )
}
