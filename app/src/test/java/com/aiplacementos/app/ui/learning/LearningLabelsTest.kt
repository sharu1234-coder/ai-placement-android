package com.aiplacementos.app.ui.learning

import com.aiplacementos.app.ui.common.evidenceStateDisplay
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The claims this feature is allowed to make, in the words it makes them with.
 *
 * Most of these assert on what is *absent*. "Verified" never appears; a percentage never
 * appears; a duration the publisher did not state renders as nothing rather than as a guess.
 * Each of those is a sentence someone could add in good faith while making the screen read
 * better, which is exactly why it is pinned here rather than left to review.
 */
class LearningLabelsTest {

    // -- verification --------------------------------------------------------------------

    @Test
    fun `a curated resource is described as publisher-reviewed, never as verified`() {
        val label = verificationLabel(VERIFICATION_CURATED, lastVerifiedAt = null)

        assertEquals("Publisher reviewed", label.word)
        assertFalse(label.word.contains("verified", ignoreCase = true))
        // And the sentence states plainly what was not done, rather than staying silent on it.
        assertTrue(label.detail.contains("has not opened this page"))
    }

    @Test
    fun `a link-checked resource says so, with the date it was reached`() {
        val label = verificationLabel(VERIFICATION_LINK_CHECKED, "2026-12-20T09:15:00+00:00")

        assertEquals("Link checked", label.word)
        assertTrue(label.detail.contains("2026") || label.detail.contains("Dec"))
    }

    @Test
    fun `a link-checked resource with no date still does not invent one`() {
        val label = verificationLabel(VERIFICATION_LINK_CHECKED, lastVerifiedAt = null)

        assertEquals("Link checked", label.word)
        assertFalse(label.detail.contains("null"))
        // No "on <date>" clause at all when there is no date to put in it.
        assertFalse(label.detail.contains(" on "))
    }

    @Test
    fun `the two verification states are never described the same way`() {
        val curated = verificationLabel(VERIFICATION_CURATED, null)
        val checked = verificationLabel(VERIFICATION_LINK_CHECKED, "2026-12-20T09:15:00+00:00")

        // A single tick over both is the exact failure this milestone exists to prevent, and a
        // shared label would be that tick written out in words.
        assertNotEquals(curated.word, checked.word)
        assertNotEquals(curated.detail, checked.detail)
    }

    @Test
    fun `an inactive resource is reported as unavailable`() {
        val label = verificationLabel(VERIFICATION_INACTIVE, "2026-12-20T09:15:00+00:00")

        assertEquals("Unavailable", label.word)
        assertTrue(label.detail.contains("could not be reached"))
    }

    @Test
    fun `an unrecognised verification status reads as unconfirmed, not as reassurance`() {
        val label = verificationLabel("some_future_status", null)

        assertEquals("Not confirmed", label.word)
        assertFalse(label.word.contains("verified", ignoreCase = true))
        assertFalse(label.word.contains("checked", ignoreCase = true))
    }

    @Test
    fun `only a fetched link counts as link-checked`() {
        assertTrue(isLinkChecked(VERIFICATION_LINK_CHECKED))
        assertFalse(isLinkChecked(VERIFICATION_CURATED))
        assertFalse(isLinkChecked(VERIFICATION_INACTIVE))
        assertFalse(isLinkChecked("anything_else"))
    }

    @Test
    fun `a verification date survives both timestamp shapes the backend can send`() {
        // Offset-bearing, as an aware datetime serialises.
        assertNotNull(formatVerificationDate("2026-12-20T09:15:00+00:00", ZoneOffset.UTC))
        // Naive, as a value round-tripped through SQLite can arrive.
        assertNotNull(formatVerificationDate("2026-12-20T09:15:00", ZoneOffset.UTC))
    }

    @Test
    fun `an unreadable or missing verification date yields nothing at all`() {
        assertNull(formatVerificationDate(null))
        assertNull(formatVerificationDate(""))
        assertNull(formatVerificationDate("not a timestamp"))
    }

    // -- effort, price and type ----------------------------------------------------------

    @Test
    fun `an unstated duration renders as nothing rather than an estimate`() {
        assertNull(durationLabel(null))
        assertNull(durationLabel(0))
        assertNull(durationLabel(-5))
    }

    @Test
    fun `a stated duration is reported in the publisher's own terms`() {
        assertEquals("25 min", durationLabel(25))
        assertEquals("1 h", durationLabel(60))
        assertEquals("1 h 30 min", durationLabel(90))
        assertEquals("2 h", durationLabel(120))
    }

    @Test
    fun `an unknown price says nothing, because guessing free can cost the student money`() {
        assertNull(pricingLabel("unknown"))
        assertNull(pricingLabel("something_new"))
        assertEquals("Free", pricingLabel("free"))
        assertEquals("Free to start", pricingLabel("freemium"))
        assertEquals("Paid", pricingLabel("paid"))
    }

    @Test
    fun `every curated resource type has a readable label`() {
        assertEquals("Documentation", resourceTypeLabel(TYPE_DOCUMENTATION))
        assertEquals("Official tutorial", resourceTypeLabel(TYPE_OFFICIAL_TUTORIAL))
        assertEquals("Course", resourceTypeLabel(TYPE_COURSE))
        assertEquals("Video", resourceTypeLabel(TYPE_VIDEO))
        assertEquals("Practice", resourceTypeLabel(TYPE_PRACTICE))
        assertEquals("Exercises", resourceTypeLabel(TYPE_EXERCISES))
        assertEquals("Project", resourceTypeLabel(TYPE_PROJECT))
        assertEquals("Interview prep", resourceTypeLabel(TYPE_INTERVIEW_PREP))
    }

    @Test
    fun `an unknown type is made readable rather than shown raw`() {
        assertEquals("Reading list", resourceTypeLabel("reading_list"))
    }

    @Test
    fun `the meta line drops what is unknown instead of padding it`() {
        val full = resourceMetaLine(TYPE_COURSE, "intermediate", 90, "paid")
        assertEquals("Course • Intermediate • 1 h 30 min • Paid", full)

        val sparse = resourceMetaLine(TYPE_DOCUMENTATION, "beginner", null, "unknown")
        assertEquals("Documentation • Beginner", sparse)
        assertFalse(sparse.contains("null"))
        // No trailing separator left behind by the dropped parts.
        assertFalse(sparse.endsWith("•"))
        assertFalse(sparse.endsWith(" "))
    }

    // -- progress ------------------------------------------------------------------------

    @Test
    fun `the four progress states each have a label and none is a number`() {
        assertEquals(4, PROGRESS_STATES.size)
        PROGRESS_STATES.forEach { state ->
            val label = progressStateLabel(state)
            assertTrue(label.isNotBlank())
            assertFalse(label.contains("%"))
            assertFalse(label.any { it.isDigit() })
        }
        assertEquals("Not started", progressStateLabel(PROGRESS_NOT_STARTED))
        assertEquals("In progress", progressStateLabel(PROGRESS_IN_PROGRESS))
        assertEquals("Completed", progressStateLabel(PROGRESS_COMPLETED))
        assertEquals("Paused", progressStateLabel(PROGRESS_PAUSED))
    }

    @Test
    fun `a student with no progress is offered a start and a finish`() {
        assertEquals(listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED), progressActionsFrom(null))
        assertEquals(
            listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED),
            progressActionsFrom(PROGRESS_NOT_STARTED),
        )
    }

    @Test
    fun `no state offers a move to itself`() {
        PROGRESS_STATES.forEach { state ->
            assertFalse(
                "state $state offers itself as an action",
                progressActionsFrom(state).contains(state),
            )
        }
    }

    @Test
    fun `a completed resource can be reopened, because a mis-tap must be correctable`() {
        assertEquals(listOf(PROGRESS_IN_PROGRESS), progressActionsFrom(PROGRESS_COMPLETED))
    }

    @Test
    fun `a paused resource can be resumed or finished`() {
        assertEquals(
            listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED),
            progressActionsFrom(PROGRESS_PAUSED),
        )
    }

    @Test
    fun `every offered action is a state the backend accepts`() {
        PROGRESS_STATES.forEach { from ->
            progressActionsFrom(from).forEach { to ->
                assertTrue("$to is not a known progress state", PROGRESS_STATES.contains(to))
                assertTrue(progressActionLabel(to).isNotBlank())
            }
        }
    }

    // -- why a resource was offered --------------------------------------------------------

    @Test
    fun `a skill-only recommendation is never presented as tailored`() {
        // The selection knew nothing but the skill. A label here would dress an untargeted
        // suggestion up as one chosen for this student.
        assertNull(basisLabel(BASIS_SKILL_ONLY))
    }

    @Test
    fun `a recommendation with real context says what the context was`() {
        assertEquals("Required for your target role", basisLabel(BASIS_ROLE_REQUIREMENT))
        assertEquals("Supports this roadmap task", basisLabel(BASIS_ROADMAP_TASK))
        assertEquals("Addresses a gap in your skills", basisLabel(BASIS_SKILL_GAP))
    }

    @Test
    fun `an unknown basis claims nothing`() {
        assertNull(basisLabel("invented_basis"))
    }


    // -- M5.3-C plan vocabulary ----------------------------------------------------------

    @Test
    fun `a priority band is a verb phrase about what to do, not a grade`() {
        assertEquals("Focus now", priorityLabel(PRIORITY_FOCUS_NOW))
        assertEquals("Build next", priorityLabel(PRIORITY_BUILD_NEXT))
        assertEquals("Keep sharp", priorityLabel(PRIORITY_MAINTAIN))
        assertEquals("Proven", priorityLabel(PRIORITY_SATISFIED))
    }

    @Test
    fun `no priority band renders as a number or a percentage`() {
        // A sixth score is the one thing M5.3-C was not allowed to introduce.
        PRIORITY_BANDS.forEach { band ->
            val label = priorityLabel(band)
            assertFalse(label, label.any { it.isDigit() })
            assertFalse(label, label.contains("%"))
        }
    }

    @Test
    fun `every band explains itself in words, so colour is never the only signal`() {
        PRIORITY_BANDS.forEach { band ->
            val detail = priorityDetail(band)
            assertTrue(band, detail.isNotBlank())
            assertNotEquals("This app does not recognise this priority.", detail)
        }
    }

    @Test
    fun `an unrecognised band is readable rather than raw or reassuring`() {
        assertEquals("Invented band", priorityLabel("invented_band"))
        assertEquals("This app does not recognise this priority.", priorityDetail("invented_band"))
    }

    @Test
    fun `proving and learning are offered as different kinds of work`() {
        assertEquals("Start here", nextActionLabel(NEXT_ACTION_LEARN))
        assertEquals("Prove this next", nextActionLabel(NEXT_ACTION_PROVE))
        assertEquals("Nothing outstanding", nextActionLabel(NEXT_ACTION_NONE))
        assertNotEquals(nextActionLabel(NEXT_ACTION_LEARN), nextActionLabel(NEXT_ACTION_PROVE))
    }

    // -- the consolidated evidence-state mapping -------------------------------------------

    @Test
    fun `evidence states map to the labels the three screens already showed`() {
        // This was three byte-identical private copies -- Career Twin, Skill Passport and its
        // detail screen -- folded into one shared function. These values are what those screens
        // displayed before the move, so a change here is a change to all of them at once.
        assertEquals("Verified" to false, evidenceStateDisplay("verified"))
        assertEquals("Strong" to false, evidenceStateDisplay("strong"))
        assertEquals("Developing" to true, evidenceStateDisplay("supported"))
        assertEquals("Stale" to true, evidenceStateDisplay("stale"))
        assertEquals("Gap" to true, evidenceStateDisplay("claimed"))
    }

    @Test
    fun `an evidence state this app has not been taught reads as a gap, never as proof`() {
        val (label, isGap) = evidenceStateDisplay("some_future_state")

        assertEquals("Gap", label)
        assertTrue(isGap)
    }

    // -- career path projects in the plan (M5.3-E) ---------------------------------------

    @Test
    fun `a project reports the status the career path holds`() {
        assertEquals("Not started", projectStatusLabel("not_started"))
        assertEquals("In progress", projectStatusLabel("in_progress"))
        assertEquals("Completed", projectStatusLabel("completed"))
        assertEquals("Abandoned", projectStatusLabel("abandoned"))
    }

    @Test
    fun `a project status this app has not been taught is shown, not guessed at`() {
        // The failure mode worth pinning is the opposite one: an unrecognised status quietly
        // defaulting to "Completed" would tell the student they finished something.
        val label = projectStatusLabel("awaiting_review")

        assertEquals("Awaiting review", label)
        assertNotEquals("Completed", label)
    }

    @Test
    fun `finishing a project is never described as proficiency`() {
        // Completing a project is an evidence source the backend already reads; it reaches
        // "supported", never "verified". No status word here may imply otherwise.
        val forbidden = listOf("verified", "proficient", "mastered", "proven")
        for (status in listOf("not_started", "in_progress", "completed", "abandoned")) {
            val label = projectStatusLabel(status)
            for (word in forbidden) {
                assertFalse("$status -> $label", label.contains(word, ignoreCase = true))
            }
        }
    }
}
