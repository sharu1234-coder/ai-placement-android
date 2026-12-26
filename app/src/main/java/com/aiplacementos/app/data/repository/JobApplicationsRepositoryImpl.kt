package com.aiplacementos.app.data.repository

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
import com.aiplacementos.app.data.remote.JobApplicationStatusUpdateDto
import com.aiplacementos.app.data.remote.JobApplicationUpdateDto
import com.aiplacementos.app.data.remote.JobApplicationsApi
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.data.remote.NextActionDismissDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.data.remote.NextActionsDto
import com.aiplacementos.app.data.remote.ReminderCreateDto
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
import com.aiplacementos.app.data.remote.ReminderUpdateDto
import com.aiplacementos.app.data.remote.UpcomingInterviewsDto
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.Instant
import retrofit2.HttpException

class JobApplicationsRepositoryImpl(private val api: JobApplicationsApi) : JobApplicationsRepository {
    override suspend fun listApplications(status: String?, limit: Int, offset: Int): List<JobApplicationDto> =
        api.listApplications(status = status, limit = limit, offset = offset)

    override suspend fun createApplication(request: JobApplicationCreateDto): JobApplicationDto =
        api.createApplication(request)

    override suspend fun getApplication(applicationId: Int): JobApplicationDto = api.getApplication(applicationId)

    override suspend fun updateApplication(applicationId: Int, update: JobApplicationUpdateDto): JobApplicationDto =
        api.updateApplication(applicationId, update)

    override suspend fun deleteApplication(applicationId: Int): JobApplicationDeleteResultDto =
        api.deleteApplication(applicationId)

    override suspend fun changeStatus(applicationId: Int, toStatus: String, note: String?): JobApplicationDto =
        api.changeStatus(applicationId, JobApplicationStatusUpdateDto(toStatus = toStatus, note = note))

    override suspend fun statusHistory(applicationId: Int): List<JobApplicationStatusEventDto> =
        api.statusHistory(applicationId)

    override suspend fun createReminder(
        applicationId: Int,
        request: ReminderCreateDto,
        idempotencyKey: String?,
    ): ApplicationReminderDto = api.createReminder(applicationId, request, idempotencyKey)

    override suspend fun applicationReminders(applicationId: Int): List<ApplicationReminderDto> =
        api.applicationReminders(applicationId)

    override suspend fun activeReminders(): ActiveRemindersDto = api.activeReminders()

    override suspend fun getReminder(reminderId: Int): ApplicationReminderDto = api.getReminder(reminderId)

    override suspend fun updateReminder(reminderId: Int, update: ReminderUpdateDto): ApplicationReminderDto =
        api.updateReminder(reminderId, update)

    override suspend fun snoozeReminder(
        reminderId: Int,
        request: ReminderSnoozeDto,
        idempotencyKey: String?,
    ): ApplicationReminderDto = api.snoozeReminder(reminderId, request, idempotencyKey)

    override suspend fun completeReminder(reminderId: Int): ApplicationReminderDto = api.completeReminder(reminderId)

    override suspend fun cancelReminder(reminderId: Int): ApplicationReminderDto = api.cancelReminder(reminderId)

    override suspend fun deleteReminder(reminderId: Int): List<Int> = try {
        api.deleteReminder(reminderId).deletedReminderIds
    } catch (e: HttpException) {
        // A retry of a delete that already succeeded, or a delete from another device first.
        if (e.code() == 404) listOf(reminderId) else throw e
    }

    override suspend fun createInterview(
        applicationId: Int,
        request: InterviewCreateDto,
        idempotencyKey: String?,
    ): ApplicationInterviewDto = api.createInterview(applicationId, request, idempotencyKey)

    override suspend fun applicationInterviews(applicationId: Int): List<ApplicationInterviewDto> =
        api.applicationInterviews(applicationId)

    override suspend fun upcomingInterviews(): UpcomingInterviewsDto = api.upcomingInterviews()

    override suspend fun getInterview(interviewId: Int): ApplicationInterviewDto = api.getInterview(interviewId)

    override suspend fun updateInterview(interviewId: Int, update: InterviewUpdateDto): ApplicationInterviewDto =
        api.updateInterview(interviewId, update)

    override suspend fun cancelInterview(interviewId: Int): ApplicationInterviewDto = api.cancelInterview(interviewId)

    override suspend fun deleteInterview(interviewId: Int) {
        try {
            api.deleteInterview(interviewId)
        } catch (e: HttpException) {
            if (e.code() != 404) throw e
        }
    }

    override suspend fun analytics(start: Instant?, end: Instant?): ApplicationAnalyticsDto =
        api.analytics(start = start?.let(JobHuntTime::format), end = end?.let(JobHuntTime::format))

    override suspend fun nextActions(limit: Int): NextActionsDto = api.nextActions(limit)

    override suspend fun dismissNextAction(action: NextActionDto) {
        api.dismissNextAction(
            NextActionDismissDto(
                actionType = action.actionType,
                subjectType = action.subjectType,
                subjectId = action.subjectId,
                fingerprint = action.fingerprint,
            ),
        )
    }
}
