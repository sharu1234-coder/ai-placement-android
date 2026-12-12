package com.aiplacementos.app.fakes

import com.aiplacementos.app.data.remote.AtsIntelligenceAnalysisDto
import com.aiplacementos.app.data.remote.AtsIntelligenceComparisonDto
import com.aiplacementos.app.data.remote.AtsIntelligenceListItemDto
import com.aiplacementos.app.data.remote.JobDescriptionListItemDto
import com.aiplacementos.app.data.remote.JobDescriptionParseResponseDto
import com.aiplacementos.app.data.remote.JobMatchDto
import com.aiplacementos.app.data.remote.JobPreparationPlanDto
import com.aiplacementos.app.domain.repository.JobRepository

class FakeJobRepository : JobRepository {
    /** Every Idempotency-Key this fake was handed, in order. A test asserting these are
     * equal across retries is what proves the caller holds one key per logical operation,
     * and a test asserting they differ is what proves a deliberate new action gets a new one. */
    val keys = mutableListOf<String?>()

    var listResult: (suspend () -> List<JobDescriptionListItemDto>)? = null
    var parseResult: (suspend (String) -> JobDescriptionParseResponseDto)? = null
    var matchResult: (suspend (Int) -> JobMatchDto)? = null
    var generatePlanResult: (suspend (Int, String?, String?) -> JobPreparationPlanDto)? = null
    var getPlanResult: (suspend (Int) -> JobPreparationPlanDto)? = null
    var deleteResult: (suspend (Int) -> Unit)? = null
    var uploadResult: (suspend (String, ByteArray) -> JobDescriptionParseResponseDto)? = null

    var lastParsedText: String? = null
    var lastUploadedFileName: String? = null
    var lastUploadedBytes: ByteArray? = null
    var parseCallCount: Int = 0
    var generatePlanCallCount: Int = 0
    var lastGeneratePlanArgs: Triple<Int, String?, String?>? = null
    var lastGetPlanJdId: Int? = null
    var lastDeletedJdId: Int? = null

    var createAtsIntelligenceResult: (suspend (Int, Int) -> AtsIntelligenceAnalysisDto)? = null
    var listAtsIntelligenceResult: (suspend (Int) -> List<AtsIntelligenceListItemDto>)? = null
    var getAtsIntelligenceResult: (suspend (Int, Int) -> AtsIntelligenceAnalysisDto)? = null
    var compareAtsIntelligenceResult: (suspend (Int, Int, Int) -> AtsIntelligenceComparisonDto)? = null
    var lastCreateAtsIntelligenceArgs: Pair<Int, Int>? = null
    var createAtsIntelligenceCallCount: Int = 0

    override suspend fun listJobDescriptions(): List<JobDescriptionListItemDto> {
        val fn = requireNotNull(listResult) { "listResult not configured" }
        return fn()
    }

    override suspend fun parseJobDescription(
        rawText: String,
        idempotencyKey: String?,
    ): JobDescriptionParseResponseDto {
        keys += idempotencyKey
        lastParsedText = rawText
        parseCallCount++
        val fn = requireNotNull(parseResult) { "parseResult not configured" }
        return fn(rawText)
    }

    override suspend fun uploadJobDescription(
        fileName: String,
        bytes: ByteArray,
        idempotencyKey: String?,
    ): JobDescriptionParseResponseDto {
        keys += idempotencyKey
        lastUploadedFileName = fileName
        lastUploadedBytes = bytes
        val fn = requireNotNull(uploadResult) { "uploadResult not configured" }
        return fn(fileName, bytes)
    }

    override suspend fun matchJob(
        jdId: Int,
        idempotencyKey: String?,
    ): JobMatchDto {
        val fn = requireNotNull(matchResult) { "matchResult not configured" }
        return fn(jdId)
    }

    override suspend fun generatePreparationPlan(
        jdId: Int,
        companyName: String?,
        jobTitle: String?,
        idempotencyKey: String?,
    ): JobPreparationPlanDto {
        keys += idempotencyKey
        lastGeneratePlanArgs = Triple(jdId, companyName, jobTitle)
        generatePlanCallCount++
        val fn = requireNotNull(generatePlanResult) { "generatePlanResult not configured" }
        return fn(jdId, companyName, jobTitle)
    }

    override suspend fun getPreparationPlan(jdId: Int): JobPreparationPlanDto {
        lastGetPlanJdId = jdId
        val fn = requireNotNull(getPlanResult) { "getPlanResult not configured" }
        return fn(jdId)
    }

    override suspend fun deleteJobDescription(jdId: Int) {
        lastDeletedJdId = jdId
        val fn = requireNotNull(deleteResult) { "deleteResult not configured" }
        fn(jdId)
    }

    override suspend fun createAtsIntelligenceAnalysis(
        jdId: Int,
        resumeId: Int,
        idempotencyKey: String?,
    ): AtsIntelligenceAnalysisDto {
        keys += idempotencyKey
        lastCreateAtsIntelligenceArgs = jdId to resumeId
        createAtsIntelligenceCallCount++
        val fn = requireNotNull(createAtsIntelligenceResult) { "createAtsIntelligenceResult not configured" }
        return fn(jdId, resumeId)
    }

    override suspend fun listAtsIntelligenceAnalyses(jdId: Int): List<AtsIntelligenceListItemDto> {
        val fn = requireNotNull(listAtsIntelligenceResult) { "listAtsIntelligenceResult not configured" }
        return fn(jdId)
    }

    override suspend fun getAtsIntelligenceAnalysis(jdId: Int, analysisId: Int): AtsIntelligenceAnalysisDto {
        val fn = requireNotNull(getAtsIntelligenceResult) { "getAtsIntelligenceResult not configured" }
        return fn(jdId, analysisId)
    }

    override suspend fun compareAtsIntelligenceAnalyses(
        jdId: Int,
        fromId: Int,
        toId: Int,
    ): AtsIntelligenceComparisonDto {
        val fn = requireNotNull(compareAtsIntelligenceResult) { "compareAtsIntelligenceResult not configured" }
        return fn(jdId, fromId, toId)
    }
}
