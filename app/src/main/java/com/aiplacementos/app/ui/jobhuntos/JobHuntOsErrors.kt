package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.ui.common.isNetworkError
import com.aiplacementos.app.ui.common.isTimeoutError
import com.aiplacementos.app.ui.common.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException

/**
 * A failure as a sentence for a Job Hunt OS screen.
 *
 * The Job Hunt OS API writes its refusals for the student ("A profile can have at most 100
 * active reminders", "This reminder is already completed") -- the contract says so, and the
 * backend tests pin those messages. For exactly those two cases, a 409 (the state forbids it)
 * and a 422 that carries a sentence (an invalid value), the server's own words say what to do
 * far better than a generic "that changed" could, so they are shown. Every other failure gets
 * the app's shared message ([toUserMessage]), which never shows server text.
 *
 * A 422 from request validation (FastAPI's list of field errors) has no sentence to show and
 * falls back too, as does anything long or empty.
 *
 * Throws on cancellation, like [toUserMessage].
 */
fun Throwable.jobHuntOsMessage(action: String): String {
    if (this is CancellationException) throw this
    if (this is HttpException && (code() == 409 || code() == 422)) {
        val detail = runCatching { response()?.errorBody()?.string() }.getOrNull()
        parseDetail(detail)?.let { return it }
    }
    return toUserMessage(action)
}

/** Whether a failure is the device being offline -- shown with the offline icon. */
fun Throwable.isOffline(): Boolean = isNetworkError() && !isTimeoutError()

private const val MAX_DETAIL_LENGTH = 300
private val detailJson = Json { ignoreUnknownKeys = true }

/** The student-readable `detail` of an error body: a string, or an object's `message`. */
internal fun parseDetail(body: String?): String? {
    if (body.isNullOrBlank()) return null
    val root = runCatching { detailJson.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
    val text = when (val detail = root["detail"]) {
        is JsonPrimitive -> detail.takeIf { it.isString }?.content
        is JsonObject -> (detail["message"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        else -> null
    }
    return text?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_DETAIL_LENGTH }
}
