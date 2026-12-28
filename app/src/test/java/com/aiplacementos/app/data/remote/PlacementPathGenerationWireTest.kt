package com.aiplacementos.app.data.remote

import com.aiplacementos.app.ui.placementpath.GENERATION_COMPLETED
import com.aiplacementos.app.ui.placementpath.GENERATION_FAILED
import com.aiplacementos.app.ui.placementpath.GENERATION_PROCESSING
import com.aiplacementos.app.ui.placementpath.GENERATION_UNCONFIRMED
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The placement-path generation wire contract, pinned against bodies copied from the backend's
 * own `PlacementPathGenerationStatusRead` and its `_DETAIL` table.
 *
 * ## Why this file exists
 *
 * `POST placement-path/generate` changed shape in M5.3. It used to answer `201` with the whole
 * `PlacementPathRead`, built synchronously inside the request; it now answers `202` with the
 * generation's state, because the work is ~163 seconds of inference that no longer runs there.
 * [PlacementPathGenerationStatusDto] declares `state` and `detail` non-null with no defaults, so
 * the two shapes are not interchangeable: against the old backend every Generate tap fails in the
 * converter, before the ViewModel's `when` can see anything, and the student is shown a generic
 * error for a server that is working perfectly well.
 *
 * That is a deployment-order constraint rather than a bug in either side, and a comment saying so
 * protects nothing. `the synchronous body this endpoint used to return is not accepted` states it
 * as a fact a test can check, so the day someone gives these fields defaults to "make it
 * tolerant", this file tells them they have changed what the client can be deployed against.
 *
 * ## What is checked
 *
 * Every state the backend can emit, decoded from the literal body, plus the one shape it must
 * refuse -- the failure mode here is silent in both directions. A wrong `@SerialName` on
 * `path_id` would leave the id null and the roadmap screen would sit on "Generating" through a
 * generation that had already finished.
 */
class PlacementPathGenerationWireTest {

    /** The app's own converter configuration -- see [ApiJson]. */
    private val json = Json { ignoreUnknownKeys = true }

    private fun body(state: String, detail: String, pathId: String = "null") = """
        {
          "state": "$state",
          "detail": "$detail",
          "path_id": $pathId
        }
    """.trimIndent()

    @Test
    fun `processing is what POST generate answers with, and it names no path`() {
        val status = json.decodeFromString<PlacementPathGenerationStatusDto>(
            body("processing", "Still working on this -- it usually takes a couple of minutes."),
        )

        assertEquals(GENERATION_PROCESSING, status.state)
        assertEquals("Still working on this -- it usually takes a couple of minutes.", status.detail)
        // The single most misleading field this response could carry is a path id for a path
        // that does not exist yet.
        assertNull(status.pathId)
    }

    @Test
    fun `completed is the only state that carries a path id`() {
        val completed = json.decodeFromString<PlacementPathGenerationStatusDto>(
            body("completed", "Finished.", pathId = "12"),
        )
        assertEquals(GENERATION_COMPLETED, completed.state)
        assertEquals(12, completed.pathId)

        for (state in listOf("processing", "failed", "unconfirmed", "none")) {
            val other = json.decodeFromString<PlacementPathGenerationStatusDto>(
                body(state, "irrelevant here"),
            )
            assertNull("$state must not name a path", other.pathId)
        }
    }

    @Test
    fun `every state the backend can emit decodes`() {
        // The backend's vocabulary in full, from async_operations: four the client matches by
        // name, plus "none" -- which it deliberately does not, because "no generation has ever
        // run" is the Generate prompt rather than an outcome, and the ViewModel's `else` branch
        // is where that belongs.
        val backendStates = mapOf(
            "processing" to "Still working on this -- it usually takes a couple of minutes.",
            "completed" to "Finished.",
            "failed" to "That didn't finish. You can try again.",
            "unconfirmed" to "We lost track of this one and can't confirm whether it finished. " +
                "Check below, and start it again if it isn't there.",
            "none" to "Not started.",
        )

        for ((state, detail) in backendStates) {
            val decoded = json.decodeFromString<PlacementPathGenerationStatusDto>(
                body(state, detail),
            )
            assertEquals(state, decoded.state)
            assertEquals(detail, decoded.detail)
        }

        val matchedByName = setOf(
            GENERATION_PROCESSING,
            GENERATION_COMPLETED,
            GENERATION_FAILED,
            GENERATION_UNCONFIRMED,
        )
        assertEquals(
            "the client matches every backend state but \"none\"",
            backendStates.keys - "none",
            matchedByName,
        )
    }

    @Test
    fun `a field the backend adds later does not break the client`() {
        val status = json.decodeFromString<PlacementPathGenerationStatusDto>(
            """
            {
              "state": "processing",
              "detail": "Still working on this -- it usually takes a couple of minutes.",
              "path_id": null,
              "queue_position": 3
            }
            """.trimIndent(),
        )

        assertEquals(GENERATION_PROCESSING, status.state)
    }

    @Test
    fun `the synchronous body this endpoint used to return is not accepted`() {
        // A trimmed PlacementPathRead: an id, a status that means something else entirely
        // (active/superseded, not a generation state), and no `state` or `detail` at all.
        val oldShape = """
            {
              "id": 12,
              "status": "active",
              "generated_at": "2026-12-28T10:00:00",
              "topics": []
            }
        """.trimIndent()

        assertThrows(SerializationException::class.java) {
            json.decodeFromString<PlacementPathGenerationStatusDto>(oldShape)
        }
    }
}
