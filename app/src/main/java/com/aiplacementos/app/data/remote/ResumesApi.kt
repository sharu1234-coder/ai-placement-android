package com.aiplacementos.app.data.remote

import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Streaming

interface ResumesApi {
    @Multipart
    @POST("resumes")
    suspend fun uploadResume(
        @Part file: MultipartBody.Part,
        @Header("Idempotency-Key") idempotencyKey: String? = null,
    ): ResumeUploadResponseDto

    /**
     * Where the client goes after [uploadResume] returns 202. The upload is accepted in the time
     * a file write takes; reading the resume takes a language model 98-183s, so the outcome is
     * polled from here rather than waited for on the upload connection.
     */
    @GET("resumes/{id}/status")
    suspend fun getParseStatus(@Path("id") id: Int): ResumeParseStatusDto

    /** Empty until the student uploads a resume -- see [NullableBody]. */
    @GET("resumes/me/latest")
    suspend fun getMyLatestResume(): NullableBody<ResumeSummaryDto>

    /** @Streaming so the PDF is handed over as a stream instead of being fully buffered by
     * Retrofit before we see it -- the caller writes it straight to a cache file. */
    @Streaming
    @GET("resumes/{id}/file")
    suspend fun getResumeFile(@Path("id") id: Int): ResponseBody

    @DELETE("resumes/{id}")
    suspend fun deleteResume(@Path("id") id: Int)
}
