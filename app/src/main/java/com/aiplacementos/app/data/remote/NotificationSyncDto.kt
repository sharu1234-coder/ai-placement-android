package com.aiplacementos.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PendingNotificationDto(
    val id: Int,
    // mission_completed | weakness_improved | evidence_verified | readiness_milestone |
    // reminder_created | reminder_completed | reminder_cancelled (Job Hunt OS sync signals)
    val kind: String,
    val title: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    /** The reminder id for a reminder_* event; null for every other kind. Optional on the
     * wire so a server that predates it still decodes. */
    @SerialName("reference_id") val referenceId: Int? = null,
)

@Serializable
data class AcknowledgeNotificationsRequestDto(val ids: List<Int>)
