package com.aiplacementos.app.fakes

import com.aiplacementos.app.data.remote.AnalyticsPeriodDto
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.ApplicationSummaryDto
import com.aiplacementos.app.data.remote.CurrentPipelineDto
import com.aiplacementos.app.data.remote.HistoricalAnalyticsDto
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.data.remote.JobApplicationStatusEventDto
import com.aiplacementos.app.data.remote.MeanDurationMetricDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.data.remote.RateMetricDto
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Server-shaped Job Hunt OS records for tests. Response timestamps are UTC without an offset,
 * exactly as the backend sends them. */
object JobHuntFixtures {
    /** A fixed "now" so every relative time in a test is deterministic. */
    val NOW: Instant = Instant.parse("2026-12-26T10:00:00Z")

    /** The wire form of a response timestamp: naive UTC, no offset. */
    fun wire(instant: Instant): String = LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString()

    fun summary(id: Int = 7, role: String = "Backend Engineer", company: String = "Acme", status: String = "applied") =
        ApplicationSummaryDto(id = id, roleTitle = role, companyName = company, status = status)

    fun application(
        id: Int = 7,
        role: String = "Backend Engineer",
        company: String = "Acme",
        status: String = "applied",
        source: String = "manual",
        location: String? = null,
        workMode: String? = null,
        jobUrl: String? = null,
        notes: String? = null,
        appliedAt: Instant? = NOW.minusSeconds(86_400),
    ) = JobApplicationDto(
        id = id,
        roleTitle = role,
        companyName = company,
        location = location,
        workMode = workMode,
        jobUrl = jobUrl,
        status = status,
        source = source,
        appliedAt = appliedAt?.let(::wire),
        notes = notes,
        createdAt = wire(NOW.minusSeconds(86_400)),
        updatedAt = wire(NOW.minusSeconds(3_600)),
    )

    fun reminder(
        id: Int = 11,
        applicationId: Int = 7,
        title: String = "Follow up with Acme",
        kind: String = "follow_up",
        status: String = "pending",
        dueAt: Instant = NOW.plusSeconds(3_600),
        snoozedUntil: Instant? = null,
        notes: String? = null,
        isOverdue: Boolean = false,
    ): ApplicationReminderDto {
        val active = status == "pending" || status == "snoozed"
        return ApplicationReminderDto(
            id = id,
            jobApplicationId = applicationId,
            kind = kind,
            title = title,
            notes = notes,
            dueAt = wire(dueAt),
            status = status,
            snoozedUntil = snoozedUntil?.let(::wire),
            completedAt = if (status == "completed") wire(NOW) else null,
            effectiveDueAt = if (active) wire(snoozedUntil ?: dueAt) else null,
            isActive = active,
            isOverdue = isOverdue,
            createdAt = wire(NOW.minusSeconds(7_200)),
            updatedAt = wire(NOW.minusSeconds(60)),
            application = summary(id = applicationId),
        )
    }

    fun interview(
        id: Int = 21,
        applicationId: Int = 7,
        round: Int = 1,
        type: String = "technical",
        mode: String = "video",
        scheduledAt: Instant? = NOW.plusSeconds(2 * 86_400),
        durationMinutes: Int? = 60,
        locationOrLink: String? = null,
        meetingUrl: String? = null,
        interviewer: String? = null,
        prepNotes: String? = null,
        outcome: String = "pending",
        feedback: String? = null,
        isUpcoming: Boolean = outcome == "pending" && scheduledAt != null && scheduledAt.isAfter(NOW),
    ) = ApplicationInterviewDto(
        id = id,
        jobApplicationId = applicationId,
        round = round,
        interviewType = type,
        mode = mode,
        scheduledAt = scheduledAt?.let(::wire),
        durationMinutes = durationMinutes,
        endsAt = if (scheduledAt != null && durationMinutes != null) wire(scheduledAt.plusSeconds(durationMinutes * 60L)) else null,
        locationOrLink = locationOrLink,
        meetingUrl = meetingUrl,
        interviewerName = interviewer,
        prepNotes = prepNotes,
        outcome = outcome,
        feedback = feedback,
        isUpcoming = isUpcoming,
        createdAt = wire(NOW.minusSeconds(86_400)),
        updatedAt = wire(NOW.minusSeconds(3_600)),
        application = summary(id = applicationId),
    )

    fun statusEvent(id: Int = 1, from: String? = null, to: String = "applied") = JobApplicationStatusEventDto(
        id = id,
        fromStatus = from,
        toStatus = to,
        changedAt = wire(NOW.minusSeconds(86_400)),
    )

    fun rate(numerator: Int, denominator: Int) = RateMetricDto(
        numerator = numerator,
        denominator = denominator,
        rate = if (denominator == 0) null else numerator.toDouble() / denominator,
    )

    fun analytics(
        submitted: Int = 12,
        eligible: Int = 11,
        responded: Int = 4,
        smallSample: Boolean = false,
        sampleNote: String? = null,
        start: Instant = NOW.minusSeconds(90L * 86_400),
        end: Instant = NOW,
    ) = ApplicationAnalyticsDto(
        generatedAt = wire(NOW),
        period = AnalyticsPeriodDto(start = wire(start), end = wire(end)),
        historical = HistoricalAnalyticsDto(
            applicationsSubmitted = submitted,
            withdrawnBeforeResponse = submitted - eligible,
            eligibleApplications = eligible,
            responseRate = rate(responded, eligible),
            interviewConversion = rate(2, eligible),
            offerRate = rate(1, eligible),
            meanTimeToFirstResponse = MeanDurationMetricDto(meanHours = 52.0, sampleSize = responded),
            isSmallSample = smallSample,
            sampleNote = sampleNote,
        ),
        currentPipeline = CurrentPipelineDto(totalApplications = 15, activeApplications = 9),
        definitions = mapOf("response_rate" to "Eligible applications with an employer response, divided by eligible applications."),
    )

    fun nextAction(
        type: String = "follow_up_application",
        priority: String = "medium",
        applicationId: Int? = 7,
        fingerprint: String = "fp-1",
    ) = NextActionDto(
        actionId = "$type:application:${applicationId ?: 0}",
        actionType = type,
        priority = priority,
        title = "Follow up with Acme",
        explanation = "You applied 9 days ago and haven't heard back.",
        subjectType = "application",
        subjectId = applicationId ?: 0,
        jobApplicationId = applicationId,
        relevantDate = wire(NOW.minusSeconds(9L * 86_400)),
        fingerprint = fingerprint,
    )
}
