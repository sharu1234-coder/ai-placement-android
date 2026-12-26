package com.aiplacementos.app.fakes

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
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import java.time.Instant

/**
 * Every call is answered by a handler a test sets, and recorded. An unset handler fails the
 * test loudly rather than inventing a server answer.
 */
class FakeJobApplicationsRepository : JobApplicationsRepository {
    val calls = mutableListOf<String>()

    var onList: suspend (status: String?, limit: Int, offset: Int) -> List<JobApplicationDto> = { _, _, _ -> unset("listApplications") }
    var onCreateApplication: suspend (JobApplicationCreateDto) -> JobApplicationDto = { unset("createApplication") }
    var onGetApplication: suspend (Int) -> JobApplicationDto = { unset("getApplication") }
    var onUpdateApplication: suspend (Int, JobApplicationUpdateDto) -> JobApplicationDto = { _, _ -> unset("updateApplication") }
    var onDeleteApplication: suspend (Int) -> JobApplicationDeleteResultDto = { unset("deleteApplication") }
    var onChangeStatus: suspend (Int, String, String?) -> JobApplicationDto = { _, _, _ -> unset("changeStatus") }
    var onStatusHistory: suspend (Int) -> List<JobApplicationStatusEventDto> = { unset("statusHistory") }

    var onCreateReminder: suspend (Int, ReminderCreateDto, String?) -> ApplicationReminderDto = { _, _, _ -> unset("createReminder") }
    var onApplicationReminders: suspend (Int) -> List<ApplicationReminderDto> = { unset("applicationReminders") }
    var onActiveReminders: suspend () -> ActiveRemindersDto = { unset("activeReminders") }
    var onGetReminder: suspend (Int) -> ApplicationReminderDto = { unset("getReminder") }
    var onUpdateReminder: suspend (Int, ReminderUpdateDto) -> ApplicationReminderDto = { _, _ -> unset("updateReminder") }
    var onSnoozeReminder: suspend (Int, ReminderSnoozeDto, String?) -> ApplicationReminderDto = { _, _, _ -> unset("snoozeReminder") }
    var onCompleteReminder: suspend (Int) -> ApplicationReminderDto = { unset("completeReminder") }
    var onCancelReminder: suspend (Int) -> ApplicationReminderDto = { unset("cancelReminder") }
    var onDeleteReminder: suspend (Int) -> List<Int> = { unset("deleteReminder") }

    var onCreateInterview: suspend (Int, InterviewCreateDto, String?) -> ApplicationInterviewDto = { _, _, _ -> unset("createInterview") }
    var onApplicationInterviews: suspend (Int) -> List<ApplicationInterviewDto> = { unset("applicationInterviews") }
    var onUpcomingInterviews: suspend () -> UpcomingInterviewsDto = { unset("upcomingInterviews") }
    var onGetInterview: suspend (Int) -> ApplicationInterviewDto = { unset("getInterview") }
    var onUpdateInterview: suspend (Int, InterviewUpdateDto) -> ApplicationInterviewDto = { _, _ -> unset("updateInterview") }
    var onCancelInterview: suspend (Int) -> ApplicationInterviewDto = { unset("cancelInterview") }
    var onDeleteInterview: suspend (Int) -> Unit = { unset("deleteInterview") }

    var onAnalytics: suspend (Instant?, Instant?) -> ApplicationAnalyticsDto = { _, _ -> unset("analytics") }
    var onNextActions: suspend (Int) -> NextActionsDto = { unset("nextActions") }
    var onDismissNextAction: suspend (NextActionDto) -> Unit = { unset("dismissNextAction") }

    /** The Idempotency-Key each keyed call carried, in order. */
    val idempotencyKeys = mutableListOf<String?>()

    private fun unset(name: String): Nothing = throw IllegalStateException("$name was not configured for this test")

    override suspend fun listApplications(status: String?, limit: Int, offset: Int): List<JobApplicationDto> {
        calls += "listApplications($status,$limit,$offset)"
        return onList(status, limit, offset)
    }

    override suspend fun createApplication(request: JobApplicationCreateDto): JobApplicationDto {
        calls += "createApplication"
        return onCreateApplication(request)
    }

    override suspend fun getApplication(applicationId: Int): JobApplicationDto {
        calls += "getApplication($applicationId)"
        return onGetApplication(applicationId)
    }

    override suspend fun updateApplication(applicationId: Int, update: JobApplicationUpdateDto): JobApplicationDto {
        calls += "updateApplication($applicationId)"
        return onUpdateApplication(applicationId, update)
    }

    override suspend fun deleteApplication(applicationId: Int): JobApplicationDeleteResultDto {
        calls += "deleteApplication($applicationId)"
        return onDeleteApplication(applicationId)
    }

    override suspend fun changeStatus(applicationId: Int, toStatus: String, note: String?): JobApplicationDto {
        calls += "changeStatus($applicationId,$toStatus)"
        return onChangeStatus(applicationId, toStatus, note)
    }

    override suspend fun statusHistory(applicationId: Int): List<JobApplicationStatusEventDto> {
        calls += "statusHistory($applicationId)"
        return onStatusHistory(applicationId)
    }

    override suspend fun createReminder(applicationId: Int, request: ReminderCreateDto, idempotencyKey: String?): ApplicationReminderDto {
        calls += "createReminder($applicationId)"
        idempotencyKeys += idempotencyKey
        return onCreateReminder(applicationId, request, idempotencyKey)
    }

    override suspend fun applicationReminders(applicationId: Int): List<ApplicationReminderDto> {
        calls += "applicationReminders($applicationId)"
        return onApplicationReminders(applicationId)
    }

    override suspend fun activeReminders(): ActiveRemindersDto {
        calls += "activeReminders"
        return onActiveReminders()
    }

    override suspend fun getReminder(reminderId: Int): ApplicationReminderDto {
        calls += "getReminder($reminderId)"
        return onGetReminder(reminderId)
    }

    override suspend fun updateReminder(reminderId: Int, update: ReminderUpdateDto): ApplicationReminderDto {
        calls += "updateReminder($reminderId)"
        return onUpdateReminder(reminderId, update)
    }

    override suspend fun snoozeReminder(reminderId: Int, request: ReminderSnoozeDto, idempotencyKey: String?): ApplicationReminderDto {
        calls += "snoozeReminder($reminderId)"
        idempotencyKeys += idempotencyKey
        return onSnoozeReminder(reminderId, request, idempotencyKey)
    }

    override suspend fun completeReminder(reminderId: Int): ApplicationReminderDto {
        calls += "completeReminder($reminderId)"
        return onCompleteReminder(reminderId)
    }

    override suspend fun cancelReminder(reminderId: Int): ApplicationReminderDto {
        calls += "cancelReminder($reminderId)"
        return onCancelReminder(reminderId)
    }

    override suspend fun deleteReminder(reminderId: Int): List<Int> {
        calls += "deleteReminder($reminderId)"
        return onDeleteReminder(reminderId)
    }

    override suspend fun createInterview(applicationId: Int, request: InterviewCreateDto, idempotencyKey: String?): ApplicationInterviewDto {
        calls += "createInterview($applicationId)"
        idempotencyKeys += idempotencyKey
        return onCreateInterview(applicationId, request, idempotencyKey)
    }

    override suspend fun applicationInterviews(applicationId: Int): List<ApplicationInterviewDto> {
        calls += "applicationInterviews($applicationId)"
        return onApplicationInterviews(applicationId)
    }

    override suspend fun upcomingInterviews(): UpcomingInterviewsDto {
        calls += "upcomingInterviews"
        return onUpcomingInterviews()
    }

    override suspend fun getInterview(interviewId: Int): ApplicationInterviewDto {
        calls += "getInterview($interviewId)"
        return onGetInterview(interviewId)
    }

    override suspend fun updateInterview(interviewId: Int, update: InterviewUpdateDto): ApplicationInterviewDto {
        calls += "updateInterview($interviewId)"
        return onUpdateInterview(interviewId, update)
    }

    override suspend fun cancelInterview(interviewId: Int): ApplicationInterviewDto {
        calls += "cancelInterview($interviewId)"
        return onCancelInterview(interviewId)
    }

    override suspend fun deleteInterview(interviewId: Int) {
        calls += "deleteInterview($interviewId)"
        onDeleteInterview(interviewId)
    }

    override suspend fun analytics(start: Instant?, end: Instant?): ApplicationAnalyticsDto {
        calls += "analytics"
        return onAnalytics(start, end)
    }

    override suspend fun nextActions(limit: Int): NextActionsDto {
        calls += "nextActions($limit)"
        return onNextActions(limit)
    }

    override suspend fun dismissNextAction(action: NextActionDto) {
        calls += "dismissNextAction(${action.actionId})"
        onDismissNextAction(action)
    }
}
