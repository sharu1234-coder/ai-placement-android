package com.aiplacementos.app.fakes

import com.aiplacementos.app.data.remote.PlacementPathDto
import com.aiplacementos.app.data.remote.PlacementPathGenerationStatusDto
import com.aiplacementos.app.data.remote.PlacementPathTopicDto
import com.aiplacementos.app.domain.repository.PlacementPathRepository

class FakePlacementPathRepository : PlacementPathRepository {
    /** Every Idempotency-Key this fake was handed, in order. A test asserting these are
     * equal across retries is what proves the caller holds one key per logical operation,
     * and a test asserting they differ is what proves a deliberate new action gets a new one. */
    val keys = mutableListOf<String?>()

    var currentResult: (suspend () -> PlacementPathDto?)? = null
    var historyResult: (suspend () -> List<PlacementPathDto>)? = null
    var generateResult: (suspend () -> PlacementPathGenerationStatusDto)? = null

    /** Consumed in order, the last entry repeating once the list runs out -- so a test
     * can script "processing, processing, completed" without knowing how many times the
     * ViewModel will poll.
     *
     * Defaults to what the real server says about a student who has never generated anything,
     * so a test about the empty state does not have to configure a generation to get one. */
    var generationStatuses: List<PlacementPathGenerationStatusDto> = listOf(
        PlacementPathGenerationStatusDto(state = "none", detail = "Nothing is running.", pathId = null),
    )

    /** How many times the generation status was read. A test asserting this is zero is
     * what proves a screen did not start polling something it had no reason to. */
    var generationStatusReads: Int = 0

    /** How many times the current path was read. Paired with [generationStatusReads] this is
     * what pins "the screen asked once", as opposed to "the screen eventually settled". */
    var currentReads: Int = 0

    /**
     * A hard cap on how many reads one test may make through this fake.
     *
     * Not tidiness. A view model that reads the current path, is told there is none, asks what
     * became of the generation, is told it finished, and reads the current path again is a
     * closed cycle -- and because each turn of it launches a coroutine instead of recursing on
     * the stack, nothing in the JVM ends it. The first time that shipped it spun a unit test for
     * three and a half hours at full CPU, and the suite reported nothing at all, because a hung
     * test is not a failing test. A fake that refuses the 50th read turns that back into an
     * assertion failure in milliseconds.
     */
    var readBudget: Int = 50
    private var readsMade = 0

    private fun spend(what: String) {
        readsMade += 1
        check(readsMade <= readBudget) {
            "$what was called more than $readBudget times in one test -- the caller is looping"
        }
    }
    var startTopicResult: (suspend (Int) -> PlacementPathTopicDto)? = null
    var practiceResult: (suspend (Int) -> Int)? = null
    var markCompleteResult: (suspend (Int) -> PlacementPathTopicDto)? = null

    var lastStartedTopicId: Int? = null
    var lastPracticedTopicId: Int? = null
    var lastCompletedTopicId: Int? = null

    override suspend fun getCurrent(): PlacementPathDto? {
        spend("getCurrent")
        currentReads += 1
        val fn = requireNotNull(currentResult) { "currentResult not configured" }
        return fn()
    }

    override suspend fun getHistory(): List<PlacementPathDto> {
        val fn = requireNotNull(historyResult) { "historyResult not configured" }
        return fn()
    }

    override suspend fun generate(
        idempotencyKey: String?,
    ): PlacementPathGenerationStatusDto {
        keys += idempotencyKey
        val fn = requireNotNull(generateResult) { "generateResult not configured" }
        return fn()
    }

    override suspend fun getGenerationStatus(): PlacementPathGenerationStatusDto {
        spend("getGenerationStatus")
        require(generationStatuses.isNotEmpty()) { "generationStatuses was set to an empty list" }
        val index = generationStatusReads.coerceAtMost(generationStatuses.lastIndex)
        generationStatusReads += 1
        return generationStatuses[index]
    }

    override suspend fun startTopic(topicId: Int): PlacementPathTopicDto {
        lastStartedTopicId = topicId
        val fn = requireNotNull(startTopicResult) { "startTopicResult not configured" }
        return fn(topicId)
    }

    override suspend fun practice(topicId: Int): Int {
        lastPracticedTopicId = topicId
        val fn = requireNotNull(practiceResult) { "practiceResult not configured" }
        return fn(topicId)
    }

    override suspend fun markComplete(topicId: Int): PlacementPathTopicDto {
        lastCompletedTopicId = topicId
        val fn = requireNotNull(markCompleteResult) { "markCompleteResult not configured" }
        return fn(topicId)
    }
}
