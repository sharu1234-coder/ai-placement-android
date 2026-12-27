package com.aiplacementos.app.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The M5.2 wire contract, pinned against bodies copied from the backend's own response shapes.
 *
 * Worth having because the failure mode is silent in both directions. A @SerialName typo on
 * `verification_status` would leave the field at its default and the screen would render a
 * resource as though nobody had checked it -- or, worse the other way, a client-side default of
 * "link_checked" would claim a check that never happened. And a missing `estimated_minutes`
 * declared non-null would crash a screen for every resource whose publisher states no duration,
 * which is most of the catalogue.
 */
class LearningDtoTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val resourceBody = """
        {
          "id": 7,
          "skill_name": "SQL",
          "title": "PostgreSQL Tutorial",
          "provider": "PostgreSQL Global Development Group",
          "url": "https://www.postgresql.org/docs/current/tutorial.html",
          "resource_type": "official_tutorial",
          "difficulty": "beginner",
          "language": "en",
          "estimated_minutes": 90,
          "pricing": "free",
          "description": "The project's own introduction to SQL.",
          "verification_status": "curated",
          "last_verified_at": null,
          "is_official_source": true
        }
    """.trimIndent()

    @Test
    fun `a resource carries every published field`() {
        val resource = json.decodeFromString<LearningResourceDto>(resourceBody)

        assertEquals(7, resource.id)
        assertEquals("SQL", resource.skillName)
        assertEquals("official_tutorial", resource.resourceType)
        assertEquals("beginner", resource.difficulty)
        assertEquals(90, resource.estimatedMinutes)
        assertEquals("free", resource.pricing)
        assertEquals("curated", resource.verificationStatus)
        assertTrue(resource.isOfficialSource)
    }

    @Test
    fun `a curated resource has no verification date, and that is not an error`() {
        val resource = json.decodeFromString<LearningResourceDto>(resourceBody)

        // The backend's own CHECK constraint says a curated row must have a null date: nobody
        // opened the link, so there is no date to report. A client that filled one in would be
        // manufacturing the evidence the constraint exists to withhold.
        assertNull(resource.lastVerifiedAt)
        assertEquals("curated", resource.verificationStatus)
    }

    @Test
    fun `a link-checked resource carries the date it was reached`() {
        val body = resourceBody
            .replace("\"curated\"", "\"link_checked\"")
            .replace("\"last_verified_at\": null", "\"last_verified_at\": \"2026-12-20T09:15:00+00:00\"")

        val resource = json.decodeFromString<LearningResourceDto>(body)

        assertEquals("link_checked", resource.verificationStatus)
        assertEquals("2026-12-20T09:15:00+00:00", resource.lastVerifiedAt)
    }

    @Test
    fun `an unstated duration stays absent rather than becoming zero`() {
        val body = resourceBody.replace("\"estimated_minutes\": 90,", "\"estimated_minutes\": null,")

        val resource = json.decodeFromString<LearningResourceDto>(body)

        assertNull(resource.estimatedMinutes)
    }

    @Test
    fun `a body that omits the optional fields still parses`() {
        // Every field the backend declares Optional, left out entirely rather than sent as null.
        val body = """
            {
              "id": 1,
              "skill_name": "Docker",
              "title": "Docker Docs",
              "provider": "Docker Inc.",
              "url": "https://docs.docker.com/get-started/",
              "resource_type": "documentation",
              "difficulty": "beginner",
              "language": "en",
              "pricing": "free",
              "verification_status": "curated"
            }
        """.trimIndent()

        val resource = json.decodeFromString<LearningResourceDto>(body)

        assertNull(resource.estimatedMinutes)
        assertNull(resource.description)
        assertNull(resource.lastVerifiedAt)
        // Defaults to the weaker claim, which is the only safe direction for this field.
        assertFalse(resource.isOfficialSource)
    }

    @Test
    fun `a skill response reports its canonical name and whether anything was found`() {
        val body = """
            {
              "skill_name": "sql",
              "canonical_name": "SQL",
              "insufficient_data": false,
              "recommendations": [
                {
                  "resource": $resourceBody,
                  "basis": "role_requirement",
                  "reasons": ["Weighted 0.9 for Data Analyst.", "Published by the project itself."],
                  "role_weight": 0.9,
                  "progress": null
                }
              ]
            }
        """.trimIndent()

        val skill = json.decodeFromString<SkillResourcesDto>(body)

        assertEquals("sql", skill.skillName)
        assertEquals("SQL", skill.canonicalName)
        assertFalse(skill.insufficientData)
        assertEquals(1, skill.recommendations.size)
        assertEquals("role_requirement", skill.recommendations.first().basis)
        assertEquals(0.9, skill.recommendations.first().roleWeight!!, 0.0001)
        assertEquals(2, skill.recommendations.first().reasons.size)
        assertNull(skill.recommendations.first().progress)
    }

    @Test
    fun `a skill with nothing curated says so explicitly`() {
        val body = """
            {
              "skill_name": "Labor Law Basics",
              "canonical_name": "Labor Law Basics",
              "insufficient_data": true,
              "recommendations": []
            }
        """.trimIndent()

        val skill = json.decodeFromString<SkillResourcesDto>(body)

        // Carried as a field rather than inferred from a zero-length list, so the client never
        // has to decide whether "empty" meant "nothing curated" or "the request went wrong".
        assertTrue(skill.insufficientData)
        assertTrue(skill.recommendations.isEmpty())
    }

    @Test
    fun `a role response names the requirements it could not cover`() {
        val body = """
            {
              "role_id": 4,
              "role_name": "HR Recruiter",
              "unresourced_skills": ["Recruitment Lifecycle", "Labor Law Basics"],
              "insufficient_data": false,
              "recommendations": []
            }
        """.trimIndent()

        val role = json.decodeFromString<RoleResourcesDto>(body)

        assertEquals(4, role.roleId)
        assertEquals("HR Recruiter", role.roleName)
        assertEquals(listOf("Recruitment Lifecycle", "Labor Law Basics"), role.unresourcedSkills)
    }

    @Test
    fun `a task response carries the task's own status untouched`() {
        val body = """
            {
              "roadmap_task_id": 31,
              "skill_tag": "HTML/CSS",
              "task_type": "learn",
              "task_status": "pending",
              "insufficient_data": false,
              "recommendations": []
            }
        """.trimIndent()

        val task = json.decodeFromString<TaskResourcesDto>(body)

        assertEquals(31, task.roadmapTaskId)
        // A real canonical skill name with a slash in it, which is why the skill endpoint takes
        // a query parameter -- see LearningApi.resourcesForSkill.
        assertEquals("HTML/CSS", task.skillTag)
        assertEquals("pending", task.taskStatus)
    }

    @Test
    fun `progress is a named state and carries no percentage`() {
        val body = """
            {
              "state": "IN_PROGRESS",
              "last_accessed_at": "2026-12-26T18:02:11+00:00",
              "completed_at": null,
              "roadmap_task_id": 31,
              "updated_at": "2026-12-26T18:02:11+00:00"
            }
        """.trimIndent()

        val progress = json.decodeFromString<LearningProgressDto>(body)

        assertEquals("IN_PROGRESS", progress.state)
        assertNull(progress.completedAt)
        assertEquals(31, progress.roadmapTaskId)

        // The DTO has no percentage field to populate. Asserted on the declared properties
        // rather than on this one instance, so adding one later fails here.
        val fields = LearningProgressDto::class.java.declaredFields.map { it.name }
        assertFalse(fields.any { it.contains("percent", ignoreCase = true) })
        assertFalse(fields.any { it.contains("progressPercent", ignoreCase = true) })
    }

    @Test
    fun `a resource DTO has no boolean verified field`() {
        // The whole milestone turns on this: two different facts, not one tick. If a future
        // change adds `verified`, this fails and the conversation happens before shipping.
        val fields = LearningResourceDto::class.java.declaredFields.map { it.name }
        assertFalse(fields.any { it.equals("verified", ignoreCase = true) })
        assertTrue(fields.contains("verificationStatus"))
    }

    @Test
    fun `a completed progress row carries the completion time`() {
        val body = """
            {
              "state": "COMPLETED",
              "last_accessed_at": "2026-12-26T18:02:11+00:00",
              "completed_at": "2026-12-26T19:30:00+00:00",
              "roadmap_task_id": null,
              "updated_at": "2026-12-26T19:30:00+00:00"
            }
        """.trimIndent()

        val progress = json.decodeFromString<LearningProgressDto>(body)

        assertEquals("COMPLETED", progress.state)
        assertEquals("2026-12-26T19:30:00+00:00", progress.completedAt)
        assertNull(progress.roadmapTaskId)
    }

    @Test
    fun `an activity page reports a total alongside its entries`() {
        val body = """
            {
              "total": 3,
              "entries": [
                {
                  "resource": $resourceBody,
                  "progress": {
                    "state": "PAUSED",
                    "last_accessed_at": "2026-12-01T10:00:00+00:00",
                    "completed_at": null,
                    "roadmap_task_id": null,
                    "updated_at": "2026-12-01T10:00:00+00:00"
                  }
                }
              ]
            }
        """.trimIndent()

        val activity = json.decodeFromString<LearningActivityDto>(body)

        // The total can exceed the page, which is why it is reported rather than counted here.
        assertEquals(3, activity.total)
        assertEquals(1, activity.entries.size)
        assertEquals("PAUSED", activity.entries.first().progress.state)
    }

    @Test
    fun `a request body uses the backend's own field names`() {
        val encoded = Json.encodeToString(
            UpdateLearningProgressRequestDto(state = "COMPLETED", roadmapTaskId = 31),
        )

        assertTrue(encoded.contains("\"state\":\"COMPLETED\""))
        assertTrue(encoded.contains("\"roadmap_task_id\":31"))
    }

    @Test
    fun `an unknown field on a resource does not break the client`() {
        val body = resourceBody.replace(
            "\"is_official_source\": true",
            "\"is_official_source\": true,\n  \"some_future_field\": \"ignored\"",
        )

        val resource = json.decodeFromString<LearningResourceDto>(body)

        assertEquals(7, resource.id)
    }
}
