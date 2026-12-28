package com.aiplacementos.app.ui.learning

import com.aiplacementos.app.data.remote.JobHuntTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * M5.2 -- every word this feature puts on screen, in one place.
 *
 * Pure functions over the wire values, deliberately free of Compose, so the claims the UI makes
 * can be tested directly. Three of them are the point of the file:
 *
 * 1. **Nothing here ever returns the word "Verified" on its own.** The backend stores two
 *    different facts -- `curated` (the publisher was reviewed and the URL validated offline)
 *    and `link_checked` (someone actually fetched it) -- and a single tick over both would be
 *    the claim M5.2 exists to avoid. An unrecognised status reads as not confirmed rather than
 *    falling through to something reassuring.
 * 2. **No percentage exists.** Progress is one of four named states. The platform cannot see
 *    how much of somebody else's web page a student read, so it does not pretend to.
 * 3. **An unknown value is never dressed up.** A duration the publisher did not state renders
 *    as nothing at all, not as an estimate of this app's own.
 */

// -- resource vocabulary ----------------------------------------------------------------------

const val TYPE_DOCUMENTATION = "documentation"
const val TYPE_OFFICIAL_TUTORIAL = "official_tutorial"
const val TYPE_COURSE = "course"
const val TYPE_VIDEO = "video"
const val TYPE_PRACTICE = "practice"
const val TYPE_EXERCISES = "exercises"
const val TYPE_PROJECT = "project"
const val TYPE_INTERVIEW_PREP = "interview_prep"

const val VERIFICATION_CURATED = "curated"
const val VERIFICATION_LINK_CHECKED = "link_checked"
const val VERIFICATION_INACTIVE = "inactive"

const val PROGRESS_NOT_STARTED = "NOT_STARTED"
const val PROGRESS_IN_PROGRESS = "IN_PROGRESS"
const val PROGRESS_COMPLETED = "COMPLETED"
const val PROGRESS_PAUSED = "PAUSED"

const val BASIS_SKILL_ONLY = "skill_only"
const val BASIS_ROLE_REQUIREMENT = "role_requirement"
const val BASIS_ROADMAP_TASK = "roadmap_task"
const val BASIS_SKILL_GAP = "skill_gap"

/** The four states, in the order a student moves through them. */
val PROGRESS_STATES: List<String> = listOf(
    PROGRESS_NOT_STARTED,
    PROGRESS_IN_PROGRESS,
    PROGRESS_COMPLETED,
    PROGRESS_PAUSED,
)

// -- labels -----------------------------------------------------------------------------------

/** Turns an unrecognised snake_case wire value into something readable rather than raw. */
private fun humanise(raw: String): String = raw
    .replace('_', ' ')
    .trim()
    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

fun resourceTypeLabel(type: String): String = when (type) {
    TYPE_DOCUMENTATION -> "Documentation"
    TYPE_OFFICIAL_TUTORIAL -> "Official tutorial"
    TYPE_COURSE -> "Course"
    TYPE_VIDEO -> "Video"
    TYPE_PRACTICE -> "Practice"
    TYPE_EXERCISES -> "Exercises"
    TYPE_PROJECT -> "Project"
    TYPE_INTERVIEW_PREP -> "Interview prep"
    else -> humanise(type)
}

fun difficultyLabel(difficulty: String): String = when (difficulty) {
    "beginner" -> "Beginner"
    "intermediate" -> "Intermediate"
    "advanced" -> "Advanced"
    else -> humanise(difficulty)
}

/**
 * Effort, as the publisher stated it.
 *
 * Null for an unstated or nonsensical duration, and the UI renders nothing in that case. An
 * invented "about an hour" would be this app's guess wearing the publisher's authority.
 */
fun durationLabel(estimatedMinutes: Int?): String? {
    val minutes = estimatedMinutes ?: return null
    if (minutes <= 0) return null
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val remainder = minutes % 60
    return if (remainder == 0) "$hours h" else "$hours h $remainder min"
}

/** Null for `unknown`: silence is accurate, and "Free" guessed wrongly costs the student money. */
fun pricingLabel(pricing: String): String? = when (pricing) {
    "free" -> "Free"
    "freemium" -> "Free to start"
    "paid" -> "Paid"
    "unknown" -> null
    else -> null
}

/**
 * What a student is told about how this resource was checked.
 *
 * [word] is the short form for a pill; [detail] is the full sentence. Both are needed -- the app
 * has a standing rule that nothing is communicated by colour alone, so the pill carries a word
 * and the word is never stronger than the stored status.
 */
data class VerificationLabel(val word: String, val detail: String)

fun verificationLabel(status: String, lastVerifiedAt: String?): VerificationLabel = when (status) {
    VERIFICATION_CURATED -> VerificationLabel(
        word = "Publisher reviewed",
        detail = "The publisher was reviewed and the link checked for safety. " +
            "TALVIORA AI has not opened this page to confirm it is still up.",
    )

    VERIFICATION_LINK_CHECKED -> {
        val on = formatVerificationDate(lastVerifiedAt)
        VerificationLabel(
            word = "Link checked",
            detail = if (on != null) "This link was opened and reached its publisher on $on." else
                "This link was opened and reached its publisher.",
        )
    }

    VERIFICATION_INACTIVE -> VerificationLabel(
        word = "Unavailable",
        detail = "This resource could not be reached when it was last checked, " +
            "so it is no longer recommended.",
    )

    // An unrecognised status is not an excuse to reassure. Whatever a future backend adds, it
    // reads as unconfirmed here until this app is taught what it means.
    else -> VerificationLabel(
        word = "Not confirmed",
        detail = "This app does not recognise how this resource was checked.",
    )
}

/** True only for a row whose link was actually fetched. Used to order, never to claim. */
fun isLinkChecked(status: String): Boolean = status == VERIFICATION_LINK_CHECKED

/** A verification timestamp as a date, or null when it is missing or unreadable. */
fun formatVerificationDate(value: String?, zone: ZoneId = ZoneId.systemDefault()): String? =
    JobHuntTime.parse(value)
        ?.atZone(zone)
        ?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))

fun progressStateLabel(state: String): String = when (state) {
    PROGRESS_NOT_STARTED -> "Not started"
    PROGRESS_IN_PROGRESS -> "In progress"
    PROGRESS_COMPLETED -> "Completed"
    PROGRESS_PAUSED -> "Paused"
    else -> humanise(state)
}

/**
 * Why this resource was offered.
 *
 * `skill_only` returns null on purpose: the selection knew nothing but the skill, and a label
 * there would present an untailored suggestion as though it had been chosen for this student.
 */
fun basisLabel(basis: String): String? = when (basis) {
    BASIS_ROLE_REQUIREMENT -> "Required for your target role"
    BASIS_ROADMAP_TASK -> "Supports this roadmap task"
    BASIS_SKILL_GAP -> "Addresses a gap in your skills"
    BASIS_SKILL_ONLY -> null
    else -> null
}

/**
 * The progress states a student can move to from [current].
 *
 * Completing is always offered, including from completed -- re-stating a state is how the
 * student corrects a mis-tap, and the endpoint is idempotent so it costs nothing. The current
 * state itself is excluded, because a control that changes nothing is noise.
 */
fun progressActionsFrom(current: String?): List<String> {
    val state = current ?: PROGRESS_NOT_STARTED
    return when (state) {
        PROGRESS_NOT_STARTED -> listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED)
        PROGRESS_IN_PROGRESS -> listOf(PROGRESS_COMPLETED, PROGRESS_PAUSED)
        PROGRESS_PAUSED -> listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED)
        PROGRESS_COMPLETED -> listOf(PROGRESS_IN_PROGRESS)
        else -> listOf(PROGRESS_IN_PROGRESS, PROGRESS_COMPLETED)
    }
}

/** The verb on the button that moves a student to [state]. */
fun progressActionLabel(state: String): String = when (state) {
    PROGRESS_IN_PROGRESS -> "Mark as in progress"
    PROGRESS_COMPLETED -> "Mark as completed"
    PROGRESS_PAUSED -> "Pause this"
    PROGRESS_NOT_STARTED -> "Reset to not started"
    else -> progressStateLabel(state)
}

/**
 * The metadata line under a resource title: type, difficulty, effort, price.
 *
 * Built by dropping what is unknown rather than filling it in, so the line is short when little
 * is known and never carries a placeholder.
 */
fun resourceMetaLine(
    resourceType: String,
    difficulty: String,
    estimatedMinutes: Int?,
    pricing: String,
): String = listOfNotNull(
    resourceTypeLabel(resourceType),
    difficultyLabel(difficulty),
    durationLabel(estimatedMinutes),
    pricingLabel(pricing),
).joinToString(" • ")


// -- M5.3-C plan vocabulary -------------------------------------------------------------------

const val PRIORITY_FOCUS_NOW = "focus_now"
const val PRIORITY_BUILD_NEXT = "build_next"
const val PRIORITY_MAINTAIN = "maintain"
const val PRIORITY_SATISFIED = "satisfied"

/** The bands in the order a student works through them -- the server's order, mirrored here. */
val PRIORITY_BANDS: List<String> = listOf(
    PRIORITY_FOCUS_NOW,
    PRIORITY_BUILD_NEXT,
    PRIORITY_MAINTAIN,
    PRIORITY_SATISFIED,
)

const val NEXT_ACTION_LEARN = "learn"
const val NEXT_ACTION_PROVE = "prove"
const val NEXT_ACTION_NONE = "none"

/**
 * The band as a short heading.
 *
 * Deliberately a verb phrase about what to do, not a grade. "Focus now" tells a student where to
 * start; a letter or a number would invite them to read it as a mark out of something.
 */
fun priorityLabel(priority: String): String = when (priority) {
    PRIORITY_FOCUS_NOW -> "Focus now"
    PRIORITY_BUILD_NEXT -> "Build next"
    PRIORITY_MAINTAIN -> "Keep sharp"
    PRIORITY_SATISFIED -> "Proven"
    else -> humanise(priority)
}

/**
 * Why the band says what it says, in one sentence.
 *
 * Needed because the app has a standing rule that nothing is communicated by colour alone: a
 * band pill carries its word, and this sentence carries the reasoning behind the word.
 */
fun priorityDetail(priority: String): String = when (priority) {
    PRIORITY_FOCUS_NOW -> "This role weights it heavily and you have not demonstrated it yet."
    PRIORITY_BUILD_NEXT -> "This role asks for it and your evidence is still thin."
    PRIORITY_MAINTAIN -> "Your evidence is close to proven \u2014 keep it current."
    PRIORITY_SATISFIED -> "Your evidence for this already meets the bar."
    else -> "This app does not recognise this priority."
}

/**
 * The heading above the one recommended next step.
 *
 * `prove` is a separate kind rather than a variant of `learn` because the two ask for different
 * work. Once every curated resource for a skill is finished, more reading is not the answer --
 * and telling a student to keep reading at that point would waste the one slot this card has.
 */
fun nextActionLabel(kind: String): String = when (kind) {
    NEXT_ACTION_LEARN -> "Start here"
    NEXT_ACTION_PROVE -> "Prove this next"
    NEXT_ACTION_NONE -> "Nothing outstanding"
    else -> humanise(kind)
}
