package com.aiplacementos.app.data.remote

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * TALVIORA AI M4 Job Hunt OS: applications, reminders, interviews, analytics and Next Actions,
 * as published in the backend's docs/JOB_HUNT_OS_API.md.
 *
 * Every id in a path is resolved server-side against the signed-in profile; another student's
 * id is a 404, so nothing here needs (or could add) its own ownership check.
 *
 * An `Idempotency-Key` names one *operation* -- one tap -- and is reused by that tap's retries,
 * so a dropped connection cannot create a second reminder or interview. Retrofit omits the
 * header when the key is null, which the server treats as an operation of its own.
 */
interface JobApplicationsApi {
    // -- Applications (Phase 2) ---------------------------------------------------------------

    @GET("job-applications")
    suspend fun listApplications(
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
    ): List<JobApplicationDto>

    @POST("job-applications")
    suspend fun createApplication(@Body body: JobApplicationCreateDto): JobApplicationDto

    @GET("job-applications/{applicationId}")
    suspend fun getApplication(@Path("applicationId") applicationId: Int): JobApplicationDto

    @PATCH("job-applications/{applicationId}")
    suspend fun updateApplication(
        @Path("applicationId") applicationId: Int,
        @Body body: JobApplicationUpdateDto,
    ): JobApplicationDto

    @DELETE("job-applications/{applicationId}")
    suspend fun deleteApplication(@Path("applicationId") applicationId: Int): JobApplicationDeleteResultDto

    /** The one path that changes status; the server writes the append-only history row and
     * refuses an illegal transition with a 409. */
    @POST("job-applications/{applicationId}/status")
    suspend fun changeStatus(
        @Path("applicationId") applicationId: Int,
        @Body body: JobApplicationStatusUpdateDto,
    ): JobApplicationDto

    @GET("job-applications/{applicationId}/status-history")
    suspend fun statusHistory(@Path("applicationId") applicationId: Int): List<JobApplicationStatusEventDto>

    // -- Reminders ----------------------------------------------------------------------------

    @POST("job-applications/{applicationId}/reminders")
    suspend fun createReminder(
        @Path("applicationId") applicationId: Int,
        @Body body: ReminderCreateDto,
        @Header("Idempotency-Key") idempotencyKey: String? = null,
    ): ApplicationReminderDto

    /** Every reminder on one application, in every state -- its history. */
    @GET("job-applications/{applicationId}/reminders")
    suspend fun applicationReminders(@Path("applicationId") applicationId: Int): List<ApplicationReminderDto>

    /** Pending and snoozed reminders across every application: the reconciliation source. */
    @GET("job-applications/reminders/active")
    suspend fun activeReminders(): ActiveRemindersDto

    @GET("job-applications/reminders/{reminderId}")
    suspend fun getReminder(@Path("reminderId") reminderId: Int): ApplicationReminderDto

    @PATCH("job-applications/reminders/{reminderId}")
    suspend fun updateReminder(
        @Path("reminderId") reminderId: Int,
        @Body body: ReminderUpdateDto,
    ): ApplicationReminderDto

    @POST("job-applications/reminders/{reminderId}/snooze")
    suspend fun snoozeReminder(
        @Path("reminderId") reminderId: Int,
        @Body body: ReminderSnoozeDto,
        @Header("Idempotency-Key") idempotencyKey: String? = null,
    ): ApplicationReminderDto

    /** Repeatable: completing a completed reminder returns it unchanged. */
    @POST("job-applications/reminders/{reminderId}/complete")
    suspend fun completeReminder(@Path("reminderId") reminderId: Int): ApplicationReminderDto

    /** Repeatable: cancelling a cancelled reminder returns it unchanged. */
    @POST("job-applications/reminders/{reminderId}/cancel")
    suspend fun cancelReminder(@Path("reminderId") reminderId: Int): ApplicationReminderDto

    @DELETE("job-applications/reminders/{reminderId}")
    suspend fun deleteReminder(@Path("reminderId") reminderId: Int): ReminderDeleteResultDto

    // -- Interviews ---------------------------------------------------------------------------

    @POST("job-applications/{applicationId}/interviews")
    suspend fun createInterview(
        @Path("applicationId") applicationId: Int,
        @Body body: InterviewCreateDto,
        @Header("Idempotency-Key") idempotencyKey: String? = null,
    ): ApplicationInterviewDto

    @GET("job-applications/{applicationId}/interviews")
    suspend fun applicationInterviews(@Path("applicationId") applicationId: Int): List<ApplicationInterviewDto>

    /** Pending, future interviews across every application: the interview-alarm source. */
    @GET("job-applications/interviews/upcoming")
    suspend fun upcomingInterviews(): UpcomingInterviewsDto

    @GET("job-applications/interviews/{interviewId}")
    suspend fun getInterview(@Path("interviewId") interviewId: Int): ApplicationInterviewDto

    @PATCH("job-applications/interviews/{interviewId}")
    suspend fun updateInterview(
        @Path("interviewId") interviewId: Int,
        @Body body: InterviewUpdateDto,
    ): ApplicationInterviewDto

    @POST("job-applications/interviews/{interviewId}/cancel")
    suspend fun cancelInterview(@Path("interviewId") interviewId: Int): ApplicationInterviewDto

    @DELETE("job-applications/interviews/{interviewId}")
    suspend fun deleteInterview(@Path("interviewId") interviewId: Int)

    // -- Insights -----------------------------------------------------------------------------

    /** [start]/[end] carry an offset; JobHuntTime formats them in UTC with a "Z", so there is
     * no "+" for a query string to misread as a space. */
    @GET("job-applications/analytics")
    suspend fun analytics(
        @Query("start") start: String? = null,
        @Query("end") end: String? = null,
    ): ApplicationAnalyticsDto

    @GET("job-applications/next-actions")
    suspend fun nextActions(@Query("limit") limit: Int = 20): NextActionsDto

    @POST("job-applications/next-actions/dismissals")
    suspend fun dismissNextAction(@Body body: NextActionDismissDto)
}
