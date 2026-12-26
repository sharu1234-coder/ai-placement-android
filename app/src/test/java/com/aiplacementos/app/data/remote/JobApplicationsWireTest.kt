package com.aiplacementos.app.data.remote

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The DTOs against payloads shaped exactly like docs/JOB_HUNT_OS_API.md: what the server sends
 * decodes field for field, and what the app sends contains only what it means to change.
 */
class JobApplicationsWireTest {
    private val summary = """{"id":7,"role_title":"Backend Engineer","company_name":"Acme","status":"applied"}"""

    @Test
    fun `a snoozed reminder decodes with its effective due time and flags`() {
        val json = """
            {"id":11,"job_application_id":7,"kind":"follow_up","title":"Follow up","notes":null,
             "due_at":"2026-12-26T09:00:00","status":"snoozed","snoozed_until":"2026-12-26T12:00:00",
             "completed_at":null,"effective_due_at":"2026-12-26T12:00:00","is_active":true,"is_overdue":false,
             "created_at":"2026-12-25T09:00:00","updated_at":"2026-12-26T09:05:00","application":$summary,
             "some_future_field":1}
        """.trimIndent()
        val reminder = ApiJson.decodeFromString<ApplicationReminderDto>(json)
        assertEquals("snoozed", reminder.status)
        assertEquals("2026-12-26T12:00:00", reminder.effectiveDueAt)
        assertTrue(reminder.isActive)
        assertFalse(reminder.isOverdue)
        assertEquals("Acme", reminder.application.companyName)
    }

    @Test
    fun `an interview decodes its derived fields, with a plain location left unlinked`() {
        val json = """
            {"id":21,"job_application_id":7,"round":2,"interview_type":"technical","mode":"onsite",
             "scheduled_at":"2026-12-28T09:30:00","duration_minutes":45,"ends_at":"2026-12-28T10:15:00",
             "location_or_link":"Tower B, Floor 4","meeting_url":null,"interviewer_name":null,
             "recruiter_contact_id":null,"prep_notes":null,"outcome":"pending","feedback":null,
             "is_upcoming":true,"created_at":"2026-12-25T09:00:00","updated_at":"2026-12-25T09:00:00",
             "application":$summary}
        """.trimIndent()
        val interview = ApiJson.decodeFromString<ApplicationInterviewDto>(json)
        assertEquals("2026-12-28T10:15:00", interview.endsAt)
        assertEquals("Tower B, Floor 4", interview.locationOrLink)
        assertNull(interview.meetingUrl)
        assertTrue(interview.isUpcoming)
    }

    @Test
    fun `analytics decode null rates as null, not zero`() {
        val json = """
            {"generated_at":"2026-12-26T10:00:00","period":{"start":"2026-09-27T10:00:00","end":"2026-12-26T10:00:00"},
             "historical":{"applications_submitted":0,"withdrawn_before_response":0,"eligible_applications":0,
               "response_rate":{"numerator":0,"denominator":0,"rate":null},
               "interview_conversion":{"numerator":0,"denominator":0,"rate":null},
               "offer_rate":{"numerator":0,"denominator":0,"rate":null},
               "mean_time_to_first_response":{"mean_hours":null,"sample_size":0},
               "by_source":[],"is_small_sample":true,"sample_note":"Fewer than 10 eligible applications."},
             "current_pipeline":{"total_applications":3,"active_applications":2,
               "status_distribution":[{"status":"applied","count":2},{"status":"rejected","count":1}]},
             "definitions":{"response_rate":"Eligible applications with an employer response, divided by eligible applications."}}
        """.trimIndent()
        val analytics = ApiJson.decodeFromString<ApplicationAnalyticsDto>(json)
        assertNull(analytics.historical.responseRate.rate)
        assertNull(analytics.historical.meanTimeToFirstResponse.meanHours)
        assertTrue(analytics.historical.isSmallSample)
        assertEquals(2, analytics.currentPipeline.statusDistribution.first().count)
        assertEquals(1, analytics.definitions.size)
    }

    @Test
    fun `a next action decodes its stable id and fingerprint`() {
        val json = """
            {"generated_at":"2026-12-26T10:00:00","total_available":1,"dismissed_count":0,
             "actions":[{"action_id":"follow_up_application:application:7","action_type":"follow_up_application",
               "priority":"medium","title":"Follow up with Acme","explanation":"Applied 9 days ago.",
               "explanation_source":"rules","subject_type":"application","subject_id":7,"job_application_id":7,
               "interview_id":null,"reminder_id":null,"relevant_date":"2026-12-17T10:00:00","fingerprint":"abc123"}]}
        """.trimIndent()
        val action = ApiJson.decodeFromString<NextActionsDto>(json).actions.single()
        assertEquals("follow_up_application:application:7", action.actionId)
        assertEquals("abc123", action.fingerprint)
        assertEquals("rules", action.explanationSource)
    }

    @Test
    fun `an update sends only the fields it changes`() {
        assertEquals("""{"outcome":"passed"}""", ApiJson.encodeToString(InterviewUpdateDto(outcome = "passed")))
        assertEquals("""{"clear_notes":true}""", ApiJson.encodeToString(ReminderUpdateDto(clearNotes = true)))
        assertEquals("""{"snooze_minutes":60}""", ApiJson.encodeToString(ReminderSnoozeDto(snoozeMinutes = 60)))
    }

    @Test
    fun `a create sends an offset timestamp and leaves server defaults to the server`() {
        val body = ApiJson.encodeToString(
            ReminderCreateDto(kind = "follow_up", title = "Follow up", dueAt = JobHuntTime.format(java.time.Instant.parse("2026-12-27T03:30:00Z"))),
        )
        assertEquals("""{"kind":"follow_up","title":"Follow up","due_at":"2026-12-27T03:30:00Z"}""", body)
        assertEquals(
            """{"role_title":"SDE","company_name":"Acme"}""",
            ApiJson.encodeToString(JobApplicationCreateDto(roleTitle = "SDE", companyName = "Acme")),
        )
    }

    @Test
    fun `a feed event decodes its reference id, and an older server without it still decodes`() {
        val withRef = ApiJson.decodeFromString<PendingNotificationDto>(
            """{"id":1,"kind":"reminder_created","title":"t","body":"b","created_at":"2026-12-26T10:00:00","reference_id":11}""",
        )
        assertEquals(11, withRef.referenceId)
        val without = ApiJson.decodeFromString<PendingNotificationDto>(
            """{"id":2,"kind":"mission_completed","title":"t","body":"b","created_at":"2026-12-26T10:00:00"}""",
        )
        assertNull(without.referenceId)
    }
}
