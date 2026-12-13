package com.aiplacementos.app.domain.repository

import com.aiplacementos.app.data.remote.AtsIntelligenceAnalysisDto
import com.aiplacementos.app.data.remote.AtsIntelligenceComparisonDto
import com.aiplacementos.app.data.remote.AtsIntelligenceListItemDto
import com.aiplacementos.app.data.remote.JobDescriptionListItemDto
import com.aiplacementos.app.data.remote.JobDescriptionParseResponseDto
import com.aiplacementos.app.data.remote.JobMatchDto
import com.aiplacementos.app.data.remote.JobPreparationPlanDto

interface JobRepository {
    suspend fun listJobDescriptions(): List<JobDescriptionListItemDto>
    suspend fun parseJobDescription(
        rawText: String,
        idempotencyKey: String? = null,
    ): JobDescriptionParseResponseDto

    /** Analyse a job description the student has as a PDF. Produces the same result as
     * parseJobDescription -- the file is only a delivery mechanism and is never stored. */
    suspend fun uploadJobDescription(
        fileName: String,
        bytes: ByteArray,
        idempotencyKey: String? = null,
    ): JobDescriptionParseResponseDto
    suspend fun matchJob(
        jdId: Int,
        idempotencyKey: String? = null,
    ): JobMatchDto
    suspend fun generatePreparationPlan(
        jdId: Int,
        companyName: String?,
        jobTitle: String?,
        idempotencyKey: String? = null,
    ): JobPreparationPlanDto
    suspend fun getPreparationPlan(jdId: Int): JobPreparationPlanDto
    suspend fun deleteJobDescription(jdId: Int)

    /** Runs a fresh M3 ATS Intelligence analysis of [resumeId] against [jdId]. Never collapsed
     * per (jdId, resumeId) like generatePreparationPlan is -- every call creates a new,
     * immutable analysis row, by design, so a resume update can always be re-analysed and
     * compared against the one before it. idempotencyKey only protects against a retried
     * request being double-spent, not against two deliberate calls. */
    suspend fun createAtsIntelligenceAnalysis(
        jdId: Int,
        resumeId: Int,
        idempotencyKey: String? = null,
    ): AtsIntelligenceAnalysisDto

    suspend fun listAtsIntelligenceAnalyses(jdId: Int): List<AtsIntelligenceListItemDto>
    suspend fun getAtsIntelligenceAnalysis(jdId: Int, analysisId: Int): AtsIntelligenceAnalysisDto
    suspend fun compareAtsIntelligenceAnalyses(
        jdId: Int,
        fromId: Int,
        toId: Int,
    ): AtsIntelligenceComparisonDto
}
