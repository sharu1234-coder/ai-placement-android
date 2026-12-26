package com.aiplacementos.app.domain.repository

import com.aiplacementos.app.data.remote.ActiveRemindersDto
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.InterviewCreateDto
import com.aiplacementos.app.data.remote.InterviewUpdateDto
import com.aiplacementos.app.data.remote.JobApplicationCreateDto
import com.aiplacementos.app.data.remote.JobApplicationDeleteResultDto
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.data.remote.JobApplicationStatusEventDto
import com.aiplacementos.app.data.remote.JobApplicationUpdateDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.data.remote.NextActionsDto
import com.aiplacementos.app.data.remote.ReminderCreateDto
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
import com.aiplacementos.app.data.remote.ReminderUpdateDto
import com.aiplacementos.app.data.remote.UpcomingInterviewsDto
import java.time.Instant

/**
 * TALVIORA AI M4 Job Hunt OS. Every call goes to the backend, which owns every rule: status
 * transitions, reminder lifecycle, analytics definitions and which Next Actions exist. Nothing
 * here decides any of that, and failures propagate as the Retrofit exception the screen
 * classifies (the same contract as every other repository in the app).
 *
 * Calls that create something take an [idempotencyKey] naming the student's one tap, reused by
 * that tap's retries (OperationKeyHolder), so a flaky connection cannot double-create.
 */
interface JobApplicationsRepository {
    /** One page, newest first. [limit] is capped at [MAX_PAGE_SIZE] by the server. */
    suspend fun listApplications(
        status: String? = null,
        limit: Int = MAX_PAGE_SIZE,
        offset: Int = 0,
    ): List<JobApplicationDto>
    suspend fun createApplication(request: JobApplicationCreateDto): JobApplicationDto
    suspend fun getApplication(applicationId: Int): JobApplicationDto
    suspend fun updateApplication(applicationId: Int, update: JobApplicationUpdateDto): JobApplicationDto
    suspend fun deleteApplication(applicationId: Int): JobApplicationDeleteResultDto
    suspend fun changeStatus(applicationId: Int, toStatus: String, note: String? = null): JobApplicationDto
    suspend fun statusHistory(applicationId: Int): List<JobApplicationStatusEventDto>

    suspend fun createReminder(
        applicationId: Int,
        request: ReminderCreateDto,
        idempotencyKey: String? = null,
    ): ApplicationReminderDto
    suspend fun applicationReminders(applicationId: Int): List<ApplicationReminderDto>
    suspend fun activeReminders(): ActiveRemindersDto
    suspend fun getReminder(reminderId: Int): ApplicationReminderDto
    suspend fun updateReminder(reminderId: Int, update: ReminderUpdateDto): ApplicationReminderDto
    suspend fun snoozeReminder(
        reminderId: Int,
        request: ReminderSnoozeDto,
        idempotencyKey: String? = null,
    ): ApplicationReminderDto
    suspend fun completeReminder(reminderId: Int): ApplicationReminderDto
    suspend fun cancelReminder(reminderId: Int): ApplicationReminderDto

    /** Returns the deleted ids. A reminder that is already gone (404) is reported as deleted:
     * the student's intent -- "this should not exist" -- already holds. */
    suspend fun deleteReminder(reminderId: Int): List<Int>

    suspend fun createInterview(
        applicationId: Int,
        request: InterviewCreateDto,
        idempotencyKey: String? = null,
    ): ApplicationInterviewDto
    suspend fun applicationInterviews(applicationId: Int): List<ApplicationInterviewDto>
    suspend fun upcomingInterviews(): UpcomingInterviewsDto
    suspend fun getInterview(interviewId: Int): ApplicationInterviewDto
    suspend fun updateInterview(interviewId: Int, update: InterviewUpdateDto): ApplicationInterviewDto
    suspend fun cancelInterview(interviewId: Int): ApplicationInterviewDto
    suspend fun deleteInterview(interviewId: Int)

    /** [start]/[end] are an explicit [start, end) period; both null means the server's default
     * (the 90 days ending now). */
    suspend fun analytics(start: Instant? = null, end: Instant? = null): ApplicationAnalyticsDto
    suspend fun nextActions(limit: Int = 20): NextActionsDto
    suspend fun dismissNextAction(action: NextActionDto)

    companion object {
        /** The server's `le=100` on every Job Hunt OS list. */
        const val MAX_PAGE_SIZE = 100
    }
}
