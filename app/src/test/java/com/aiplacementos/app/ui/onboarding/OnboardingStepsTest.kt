package com.aiplacementos.app.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The onboarding step sequence.
 *
 * These numbers used to be literals written out by hand in six separate screens, and the one
 * step that reuses a shared screen -- the resume upload -- had no number at all, so the
 * "Step N of 7" indicator disappeared at exactly the point the app asks for a CV. The
 * constants fixed that; these tests are what stop it coming back, because the failure is
 * silent: a wrong step number renders perfectly happily and only a student notices.
 */
class OnboardingStepsTest {

    private val positions = listOf(
        "name" to OnboardingSteps.NAME,
        "education" to OnboardingSteps.EDUCATION,
        "resume" to OnboardingSteps.RESUME,
        "skills" to OnboardingSteps.SKILLS,
        "role" to OnboardingSteps.ROLE,
        "goals" to OnboardingSteps.GOALS,
        "experience level" to OnboardingSteps.EXPERIENCE_LEVEL,
    )

    @Test
    fun `the steps run from one to the declared total with no gaps`() {
        assertEquals(
            "every position between 1 and TOTAL must be claimed by exactly one step",
            (1..OnboardingSteps.TOTAL).toList(),
            positions.map { it.second }.sorted(),
        )
    }

    @Test
    fun `no two steps claim the same position`() {
        val duplicated = positions.groupBy { it.second }.filterValues { it.size > 1 }

        assertTrue("these steps share a position: $duplicated", duplicated.isEmpty())
    }

    @Test
    fun `the declared total matches the number of steps that ask the student something`() {
        assertEquals(OnboardingSteps.TOTAL, positions.size)
    }

    @Test
    fun `the resume step has a position, because it is the one that lost its indicator`() {
        // Regression guard with a name: the resume step renders the shared ResumeUploadScreen
        // rather than an onboarding screen, which is how it came to have no step number.
        assertEquals(3, OnboardingSteps.RESUME)
        assertTrue(OnboardingSteps.RESUME in 1..OnboardingSteps.TOTAL)
    }

    @Test
    fun `the order matches the navigation graph`() {
        // NavGraph wires name to education to resume to skills to role to goals to experience
        // level. A step renumbered without moving its route would show the progress bar going
        // backwards, which is the other half of the same drift.
        assertEquals(positions.sortedBy { it.second }, positions)
    }
}
