package com.aiplacementos.app.fakes

import com.aiplacementos.app.data.remote.ResumeParseStatusDto
import com.aiplacementos.app.data.remote.ResumeSummaryDto
import com.aiplacementos.app.data.remote.ResumeUploadResponseDto
import com.aiplacementos.app.domain.repository.ResumeRepository

class FakeResumeRepository : ResumeRepository {
    var uploadResult: Result<ResumeUploadResponseDto>? = null
    var latestResumeResult: Result<ResumeSummaryDto?> = Result.success(null)
    var deleteResult: Result<Unit> = Result.success(Unit)
    var downloadResult: Result<ByteArray> = Result.success(ByteArray(0))

    /** What each successive poll of the deferred parse returns, consumed in order. The last
     * entry is repeated once the list runs out, so a test can describe "processing, then
     * processing, then completed" without also having to describe when polling stops. */
    var parseStatuses: List<Result<ResumeParseStatusDto>> = emptyList()

    /** Every resume id whose parse status was polled, in order -- so a test can prove the
     * client polled the resume it just uploaded, and polled it only while it was unsettled. */
    val polledResumeIds = mutableListOf<Int>()

    var downloadCount: Int = 0
    var lastDownloadedResumeId: Int? = null

    var lastDeletedResumeId: Int? = null

    /** Every Idempotency-Key this fake was handed, in order. A test asserting these are
     * equal across retries is what proves the caller holds one key per operation. */
    val keys = mutableListOf<String?>()

    override suspend fun uploadResume(
        fileName: String,
        bytes: ByteArray,
        idempotencyKey: String?,
    ): ResumeUploadResponseDto {
        keys += idempotencyKey
        return requireNotNull(uploadResult) { "uploadResult not configured" }.getOrThrow()
    }

    override suspend fun getParseStatus(resumeId: Int): ResumeParseStatusDto {
        polledResumeIds += resumeId
        require(parseStatuses.isNotEmpty()) { "parseStatuses not configured" }
        val index = (polledResumeIds.size - 1).coerceAtMost(parseStatuses.size - 1)
        return parseStatuses[index].getOrThrow()
    }

    override suspend fun getLatestResume(): ResumeSummaryDto? = latestResumeResult.getOrThrow()

    override suspend fun downloadResumeFile(resumeId: Int): ByteArray {
        downloadCount++
        lastDownloadedResumeId = resumeId
        return downloadResult.getOrThrow()
    }

    override suspend fun deleteResume(resumeId: Int) {
        lastDeletedResumeId = resumeId
        deleteResult.getOrThrow()
    }
}
