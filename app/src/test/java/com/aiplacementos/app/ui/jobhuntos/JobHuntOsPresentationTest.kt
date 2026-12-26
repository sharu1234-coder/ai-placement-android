package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.data.remote.MeanDurationMetricDto
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.model.InterviewType
import com.aiplacementos.app.fakes.JobHuntFixtures
import com.aiplacementos.app.fakes.JobHuntFixtures.NOW
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words and numbers the Job Hunt OS screens put in front of a student. */
class JobHuntOsPresentationTest {
    // -- Server error details ------------------------------------------------------------------

    @Test
    fun `a server detail string is shown as the server wrote it`() {
        assertEquals("Can't move from rejected to interview.", parseDetail("""{"detail":"Can't move from rejected to interview."}"""))
        assertEquals("Already finished.", parseDetail("""{"detail":{"code":"reminder_finished","message":"Already finished."}}"""))
    }

    @Test
    fun `validation lists, blanks, junk and essays fall back to the app's own words`() {
        assertNull(parseDetail("""{"detail":[{"loc":["body","due_at"],"msg":"Input should have timezone info"}]}"""))
        assertNull(parseDetail("""{"detail":"   "}"""))
        assertNull(parseDetail("<html>502</html>"))
        assertNull(parseDetail(null))
        assertNull(parseDetail("""{"detail":"${"x".repeat(301)}"}"""))
    }

    // -- Dates and times ------------------------------------------------------------------------

    @Test
    fun `days are named relative to today`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals("Today", JobHuntOsFormat.day(today, today, Locale.UK))
        assertEquals("Tomorrow", JobHuntOsFormat.day(today.plusDays(1), today, Locale.UK))
        assertEquals("Yesterday", JobHuntOsFormat.day(today.minusDays(1), today, Locale.UK))
        assertEquals("Wed 30 Dec", JobHuntOsFormat.day(today.plusDays(4), today, Locale.UK))
        assertEquals("Fri 1 Jan 2027", JobHuntOsFormat.day(LocalDate.of(2027, 1, 1), today, Locale.UK))
    }

    @Test
    fun `the agenda heading names the day in full`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals("Today · Saturday, 26 December", JobHuntOsFormat.dayHeading(today, today, Locale.UK))
        assertEquals("Monday, 28 December", JobHuntOsFormat.dayHeading(today.plusDays(2), today, Locale.UK))
    }

    @Test
    fun `a due time is read in the student's zone`() {
        // 20:00 UTC on 26 Dec is already the 27th in Kolkata.
        val instant = java.time.Instant.parse("2026-12-26T20:00:00Z")
        assertEquals("Tomorrow", JobHuntOsFormat.dayOf(instant, ZoneId.of("Asia/Kolkata"), NOW, Locale.UK))
        assertEquals("Today", JobHuntOsFormat.dayOf(instant, ZoneId.of("UTC"), NOW, Locale.UK))
    }

    @Test
    fun `relative times are coarse and say which way`() {
        assertEquals("just now", JobHuntOsFormat.relative(NOW.plusSeconds(20), NOW))
        assertEquals("in 5 min", JobHuntOsFormat.relative(NOW.plusSeconds(300), NOW))
        assertEquals("3 hours ago", JobHuntOsFormat.relative(NOW.minusSeconds(3 * 3_600), NOW))
        assertEquals("in 1 hour", JobHuntOsFormat.relative(NOW.plusSeconds(3_600), NOW))
        assertEquals("in 3 days", JobHuntOsFormat.relative(NOW.plusSeconds(3L * 86_400), NOW))
    }

    @Test
    fun `snooze offers include tomorrow morning in the student's zone`() {
        val kolkata = ZoneId.of("Asia/Kolkata")
        val options = snoozeOptions(NOW, kolkata)
        assertEquals(listOf(60, 180), options.take(2).map { (it.second as SnoozeChoice.Minutes).minutes })
        val tomorrow = (options[2].second as SnoozeChoice.Until).instant.atZone(kolkata)
        assertEquals(LocalDate.of(2026, 12, 27), tomorrow.toLocalDate())
        assertEquals(LocalTime.of(9, 0), tomorrow.toLocalTime())
        assertEquals(7 * 24 * 60, (options[3].second as SnoozeChoice.Minutes).minutes)
    }

    // -- Numbers ---------------------------------------------------------------------------------

    @Test
    fun `rates show the fraction they came from`() {
        assertEquals("3 of 10 applications", JobHuntOsFormat.fraction(JobHuntFixtures.rate(3, 10)))
        assertEquals("1 of 1 application", JobHuntOsFormat.fraction(JobHuntFixtures.rate(1, 1)))
        assertEquals("30%", JobHuntOsFormat.rate(JobHuntFixtures.rate(3, 10)))
    }

    @Test
    fun `a mean wait reads naturally and is a dash without a sample`() {
        assertEquals(JobHuntOsFormat.NO_VALUE, JobHuntOsFormat.meanWait(MeanDurationMetricDto(meanHours = null, sampleSize = 0)))
        assertEquals("under an hour", JobHuntOsFormat.meanWait(MeanDurationMetricDto(meanHours = 0.4, sampleSize = 2)))
        assertEquals("18 hours", JobHuntOsFormat.meanWait(MeanDurationMetricDto(meanHours = 18.2, sampleSize = 2)))
        assertEquals("2.7 days", JobHuntOsFormat.meanWait(MeanDurationMetricDto(meanHours = 64.0, sampleSize = 2)))
        assertEquals("3 days", JobHuntOsFormat.meanWait(MeanDurationMetricDto(meanHours = 72.0, sampleSize = 2)))
    }

    // -- Vocabulary ------------------------------------------------------------------------------

    @Test
    fun `status moves mirror the server's transition table exactly`() {
        // Copied from app/services/job_applications/transitions.py. The server enforces these;
        // the app only uses them to decide which buttons to show.
        val server = mapOf(
            "saved" to listOf("interested", "preparing", "applied", "withdrawn", "on_hold"),
            "interested" to listOf("preparing", "applied", "withdrawn", "on_hold"),
            "preparing" to listOf("applied", "withdrawn", "on_hold"),
            "applied" to listOf("assessment", "interview", "offer", "rejected", "withdrawn", "on_hold"),
            "assessment" to listOf("interview", "offer", "rejected", "withdrawn", "on_hold"),
            "interview" to listOf("assessment", "offer", "rejected", "withdrawn", "on_hold"),
            "offer" to listOf("rejected", "withdrawn", "on_hold"),
            "on_hold" to listOf("interested", "preparing", "applied", "assessment", "interview", "offer", "rejected", "withdrawn"),
            "rejected" to emptyList(),
            "withdrawn" to emptyList(),
        )
        assertEquals(server, ApplicationStatus.TRANSITIONS)
        assertEquals(server.keys, ApplicationStatus.ALL.toSet())
        assertFalse(ApplicationStatus.isOpen("rejected"))
        assertTrue(ApplicationStatus.isOpen("on_hold"))
    }

    @Test
    fun `the editor offers the six round types and keeps an older one selectable`() {
        assertEquals(listOf("technical", "hr", "managerial", "behavioral", "assessment", "other"), InterviewType.OFFERED)
        assertEquals(InterviewType.OFFERED + "panel", InterviewType.optionsFor("panel"))
        assertEquals(InterviewType.OFFERED, InterviewType.optionsFor("hr"))
        assertFalse(InterviewOutcome.CANCELLED in InterviewOutcome.RECORDABLE)
    }

    @Test
    fun `unknown server values are shown readably rather than raw`() {
        assertEquals("Final round", InterviewType.label("final"))
        assertEquals("Take home", InterviewType.label("take_home"))
        assertEquals("Interviewing", ApplicationStatus.label("interview"))
    }
}
