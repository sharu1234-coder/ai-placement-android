package com.aiplacementos.app.navigation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Job Hunt OS routes and the notification-tap deep link. */
class JobHuntOsNavigationTest {
    @After
    fun tearDown() {
        JobHuntDeepLinks.pending.value?.let(JobHuntDeepLinks::consume)
    }

    @Test
    fun `route helpers fill the patterns the graph declares`() {
        assertEquals("job-hunt-os/applications/7", jobApplicationDetailRoute(7))
        assertEquals(fill(Screen.JobApplicationDetail.route, "applicationId" to 7), jobApplicationDetailRoute(7))
        assertEquals(fill(Screen.JobApplicationEdit.route, "applicationId" to 7), jobApplicationEditRoute(7))
        assertEquals(
            fill(Screen.JobApplicationReminderEditor.route, "applicationId" to 7, "reminderId" to 11),
            jobApplicationReminderEditorRoute(7, 11),
        )
        assertEquals(
            fill(Screen.JobApplicationInterviewEditor.route, "applicationId" to 7, "interviewId" to 21),
            jobApplicationInterviewEditorRoute(7, 21),
        )
        assertEquals(fill(Screen.JobInterviewDetail.route, "interviewId" to 21), jobInterviewDetailRoute(21))
    }

    @Test
    fun `a new reminder or round is id 0, which the graph reads as create`() {
        assertEquals("job-hunt-os/applications/7/reminders/0", jobApplicationReminderEditorRoute(7))
        assertEquals("job-hunt-os/applications/7/interviews/0", jobApplicationInterviewEditorRoute(7))
    }

    @Test
    fun `job hunt os routes are distinct from every other route`() {
        val all = listOf(
            Screen.JobHuntPipeline, Screen.JobApplications, Screen.JobApplicationCreate, Screen.JobApplicationDetail,
            Screen.JobApplicationEdit, Screen.JobApplicationReminderEditor, Screen.JobApplicationInterviewEditor,
            Screen.JobInterviewDetail, Screen.JobHuntReminders, Screen.JobHuntInterviewAgenda, Screen.JobHuntInsights,
        ).map { it.route }
        assertEquals(all.size, all.toSet().size)
        assertEquals(emptyList<String>(), all.filter { it == Screen.JobHunt.route || it == Screen.JobHuntTracker.route })
    }

    @Test
    fun `a notification tap is accepted only with its own action and a real id`() {
        assertEquals(7, JobHuntDeepLinks.parse(JobHuntDeepLinks.ACTION_OPEN_FROM_REMINDER, 7))
        assertEquals(7, JobHuntDeepLinks.parse(JobHuntDeepLinks.ACTION_OPEN_FROM_INTERVIEW, 7))
        assertNull(JobHuntDeepLinks.parse("android.intent.action.MAIN", 7))
        assertNull(JobHuntDeepLinks.parse(null, 7))
        assertNull(JobHuntDeepLinks.parse(JobHuntDeepLinks.ACTION_OPEN_FROM_REMINDER, 0))
        assertNull(JobHuntDeepLinks.parse(JobHuntDeepLinks.ACTION_OPEN_FROM_REMINDER, -1))
    }

    @Test
    fun `a tap waits until navigated to, and a newer tap is not lost`() {
        assertNull(JobHuntDeepLinks.offer("android.intent.action.MAIN", 7))
        assertNull(JobHuntDeepLinks.pending.value)

        assertEquals(7, JobHuntDeepLinks.offer(JobHuntDeepLinks.ACTION_OPEN_FROM_REMINDER, 7))
        assertEquals(7, JobHuntDeepLinks.pending.value)

        // A second tap lands before the first was handled: consuming the first keeps the second.
        JobHuntDeepLinks.offer(JobHuntDeepLinks.ACTION_OPEN_FROM_INTERVIEW, 9)
        JobHuntDeepLinks.consume(7)
        assertEquals(9, JobHuntDeepLinks.pending.value)

        JobHuntDeepLinks.consume(9)
        assertNull(JobHuntDeepLinks.pending.value)
    }

    private fun fill(pattern: String, vararg args: Pair<String, Int>): String =
        args.fold(pattern) { route, (name, value) -> route.replace("{$name}", value.toString()) }
}
