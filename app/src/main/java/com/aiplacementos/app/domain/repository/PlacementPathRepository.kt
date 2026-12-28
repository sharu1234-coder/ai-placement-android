package com.aiplacementos.app.domain.repository

import com.aiplacementos.app.data.remote.PlacementPathDto
import com.aiplacementos.app.data.remote.PlacementPathGenerationStatusDto
import com.aiplacementos.app.data.remote.PlacementPathTopicDto

interface PlacementPathRepository {
    /** [idempotencyKey] names the logical operation, so a transport replay of it is free. */
    /** Starts a generation and returns its state. The path arrives via [getCurrent]. */
    suspend fun generate(idempotencyKey: String? = null): PlacementPathGenerationStatusDto

    suspend fun getGenerationStatus(): PlacementPathGenerationStatusDto
    suspend fun getCurrent(): PlacementPathDto?
    suspend fun getHistory(): List<PlacementPathDto>
    suspend fun startTopic(topicId: Int): PlacementPathTopicDto
    suspend fun practice(topicId: Int): Int // returns blueprintId
    suspend fun markComplete(topicId: Int): PlacementPathTopicDto
}
