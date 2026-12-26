package com.aiplacementos.app.data.repository

import com.aiplacementos.app.data.remote.InterviewCreateDto
import com.aiplacementos.app.data.remote.JobApplicationsApi
import com.aiplacementos.app.data.remote.ReminderCreateDto
import com.aiplacementos.app.data.remote.ReminderSnoozeDto
import com.aiplacementos.app.data.remote.addApiConverters
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.create

/** What actually goes over the wire for the Job Hunt OS calls that have rules beyond "GET it". */
class JobApplicationsRepositoryImplTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: JobApplicationsRepositoryImpl

    private val summary = """{"id":7,"role_title":"Backend Engineer","company_name":"Acme","status":"applied"}"""
    private val reminderJson = """
        {"id":11,"job_application_id":7,"kind":"follow_up","title":"Follow up","due_at":"2026-12-27T03:30:00",
         "status":"pending","effective_due_at":"2026-12-27T03:30:00","is_active":true,"is_overdue":false,
         "created_at":"2026-12-26T10:00:00","updated_at":"2026-12-26T10:00:00","application":$summary}
    """.trimIndent()
    private val interviewJson = """
        {"id":21,"job_application_id":7,"round":1,"interview_type":"technical","mode":"video",
         "outcome":"pending","is_upcoming":false,"created_at":"2026-12-26T10:00:00",
         "updated_at":"2026-12-26T10:00:00","application":$summary}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val api: JobApplicationsApi = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build())
            .addApiConverters()
            .build()
            .create()
        repository = JobApplicationsRepositoryImpl(api)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun respond(code: Int = 200, body: String = "{}") {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body).setHeader("Content-Type", "application/json"))
    }

    @Test
    fun `creating a reminder carries the tap's idempotency key and an offset due time`() = runBlocking {
        respond(201, reminderJson)
        repository.createReminder(
            7,
            ReminderCreateDto(kind = "follow_up", title = "Follow up", dueAt = "2026-12-27T03:30:00Z"),
            idempotencyKey = "tap-1",
        )
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/job-applications/7/reminders", request.path)
        assertEquals("tap-1", request.getHeader("Idempotency-Key"))
        assertTrue(request.body.readUtf8().contains("\"due_at\":\"2026-12-27T03:30:00Z\""))
    }

    @Test
    fun `snoozing and scheduling an interview are keyed too`() = runBlocking {
        respond(200, reminderJson)
        repository.snoozeReminder(11, ReminderSnoozeDto(snoozeMinutes = 60), idempotencyKey = "tap-2")
        val snooze = server.takeRequest()
        assertEquals("/job-applications/reminders/11/snooze", snooze.path)
        assertEquals("tap-2", snooze.getHeader("Idempotency-Key"))

        respond(201, interviewJson)
        repository.createInterview(7, InterviewCreateDto(interviewType = "technical", mode = "video"), idempotencyKey = "tap-3")
        val interview = server.takeRequest()
        assertEquals("/job-applications/7/interviews", interview.path)
        assertEquals("tap-3", interview.getHeader("Idempotency-Key"))
    }

    @Test
    fun `an unkeyed call sends no idempotency header at all`() = runBlocking {
        respond(200, reminderJson)
        repository.completeReminder(11)
        val request = server.takeRequest()
        assertEquals("/job-applications/reminders/11/complete", request.path)
        assertNull(request.getHeader("Idempotency-Key"))
    }

    @Test
    fun `the application list asks for one bounded page`() = runBlocking {
        respond(200, "[]")
        repository.listApplications(status = "interview", offset = 100)
        assertEquals("/job-applications?status=interview&limit=100&offset=100", server.takeRequest().path)
    }

    @Test
    fun `analytics sends an explicit period in UTC with offsets`() = runBlocking {
        respond(500)
        runCatching {
            repository.analytics(Instant.parse("2026-09-27T10:00:00.500Z"), Instant.parse("2026-12-26T10:00:00Z"))
        }
        val path = server.takeRequest().path!!
        assertEquals(
            "/job-applications/analytics?start=2026-09-27T10%3A00%3A00Z&end=2026-12-26T10%3A00%3A00Z",
            path,
        )
    }

    @Test
    fun `deleting a reminder that is already gone counts as deleted`() = runBlocking {
        respond(404, """{"detail":"Reminder not found"}""")
        assertEquals(listOf(11), repository.deleteReminder(11))
    }

    @Test
    fun `deleting an interview that is already gone succeeds quietly`() = runBlocking {
        respond(404, """{"detail":"Interview not found"}""")
        repository.deleteInterview(21)
        assertEquals("/job-applications/interviews/21", server.takeRequest().path)
    }

    @Test
    fun `an interview delete answers 204 with no body`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        repository.deleteInterview(21)
        assertEquals("DELETE", server.takeRequest().method)
    }

    @Test
    fun `other delete failures still surface`() = runBlocking {
        respond(500)
        val failure = runCatching { repository.deleteReminder(11) }.exceptionOrNull()
        assertTrue(failure is HttpException && failure.code() == 500)
    }
}
