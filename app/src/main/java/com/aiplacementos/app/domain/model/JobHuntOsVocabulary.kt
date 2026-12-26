package com.aiplacementos.app.domain.model

/**
 * The Job Hunt OS wire vocabulary (backend docs/JOB_HUNT_OS_API.md) and the words a student
 * sees for each value.
 *
 * The server owns every rule. [ApplicationStatus.TRANSITIONS] mirrors the server's transition
 * table only so a screen offers the moves that can succeed; the server still decides, and an
 * illegal move it refuses comes back as a 409 the screen shows. An unknown value -- one a newer
 * server sends before this client knows it -- is shown by a readable fallback, never dropped.
 */
object ApplicationStatus {
    const val SAVED = "saved"
    const val INTERESTED = "interested"
    const val PREPARING = "preparing"
    const val APPLIED = "applied"
    const val ASSESSMENT = "assessment"
    const val INTERVIEW = "interview"
    const val OFFER = "offer"
    const val REJECTED = "rejected"
    const val WITHDRAWN = "withdrawn"
    const val ON_HOLD = "on_hold"

    /** Pipeline order, which is also the order the server reports the distribution in. */
    val ALL = listOf(SAVED, INTERESTED, PREPARING, APPLIED, ASSESSMENT, INTERVIEW, OFFER, REJECTED, WITHDRAWN, ON_HOLD)

    /** The statuses a student may create an application in. Every status is accepted by the
     * server; these are the ones that make sense as a starting point. */
    val CREATABLE = listOf(SAVED, INTERESTED, PREPARING, APPLIED)

    val TERMINAL = setOf(REJECTED, WITHDRAWN)

    /** Mirror of app/services/job_applications/transitions.py. */
    val TRANSITIONS: Map<String, List<String>> = mapOf(
        SAVED to listOf(INTERESTED, PREPARING, APPLIED, WITHDRAWN, ON_HOLD),
        INTERESTED to listOf(PREPARING, APPLIED, WITHDRAWN, ON_HOLD),
        PREPARING to listOf(APPLIED, WITHDRAWN, ON_HOLD),
        APPLIED to listOf(ASSESSMENT, INTERVIEW, OFFER, REJECTED, WITHDRAWN, ON_HOLD),
        ASSESSMENT to listOf(INTERVIEW, OFFER, REJECTED, WITHDRAWN, ON_HOLD),
        INTERVIEW to listOf(ASSESSMENT, OFFER, REJECTED, WITHDRAWN, ON_HOLD),
        OFFER to listOf(REJECTED, WITHDRAWN, ON_HOLD),
        ON_HOLD to listOf(INTERESTED, PREPARING, APPLIED, ASSESSMENT, INTERVIEW, OFFER, REJECTED, WITHDRAWN),
        REJECTED to emptyList(),
        WITHDRAWN to emptyList(),
    )

    fun nextStatuses(current: String): List<String> = TRANSITIONS[current].orEmpty()

    fun isOpen(status: String): Boolean = status !in TERMINAL

    fun label(status: String): String = when (status) {
        SAVED -> "Saved"
        INTERESTED -> "Interested"
        PREPARING -> "Preparing"
        APPLIED -> "Applied"
        ASSESSMENT -> "Assessment"
        INTERVIEW -> "Interviewing"
        OFFER -> "Offer"
        REJECTED -> "Rejected"
        WITHDRAWN -> "Withdrawn"
        ON_HOLD -> "On hold"
        else -> humanize(status)
    }
}

object ApplicationSource {
    const val MANUAL = "manual"
    const val JOB_LISTING = "job_listing"

    fun label(source: String): String = when (source) {
        MANUAL -> "Added by you"
        JOB_LISTING -> "From Job Hunt search"
        else -> humanize(source)
    }
}

/** Free text on the server (up to 20 characters); these are the values this client offers. */
object WorkMode {
    val OPTIONS = listOf("remote", "hybrid", "onsite")

    fun label(mode: String): String = when (mode) {
        "remote" -> "Remote"
        "hybrid" -> "Hybrid"
        "onsite" -> "On-site"
        else -> humanize(mode)
    }
}

object ReminderKind {
    const val FOLLOW_UP = "follow_up"
    const val DEADLINE = "deadline"
    const val CUSTOM = "custom"

    val ALL = listOf(FOLLOW_UP, DEADLINE, CUSTOM)

    fun label(kind: String): String = when (kind) {
        FOLLOW_UP -> "Follow-up"
        DEADLINE -> "Deadline"
        CUSTOM -> "Reminder"
        else -> humanize(kind)
    }
}

object ReminderStatus {
    const val PENDING = "pending"
    const val SNOOZED = "snoozed"
    const val COMPLETED = "completed"
    const val CANCELLED = "cancelled"

    fun label(status: String): String = when (status) {
        PENDING -> "Scheduled"
        SNOOZED -> "Snoozed"
        COMPLETED -> "Done"
        CANCELLED -> "Cancelled"
        else -> humanize(status)
    }
}

object InterviewType {
    /** Phase 3's six, then the three Phase 2 values the server still accepts. */
    val ALL = listOf(
        "technical", "hr", "managerial", "behavioral", "assessment", "other",
        "phone_screen", "panel", "final",
    )

    /** What the editor offers. A round saved with a Phase 2 type keeps it selectable. */
    val OFFERED = ALL.take(6)

    fun optionsFor(current: String?): List<String> =
        if (current == null || current in OFFERED) OFFERED else OFFERED + current

    fun label(type: String): String = when (type) {
        "technical" -> "Technical"
        "hr" -> "HR"
        "managerial" -> "Managerial"
        "behavioral" -> "Behavioral"
        "assessment" -> "Assessment"
        "other" -> "Other"
        "phone_screen" -> "Phone screen"
        "panel" -> "Panel"
        "final" -> "Final round"
        else -> humanize(type)
    }
}

object InterviewMode {
    val ALL = listOf("video", "phone", "onsite", "online_assessment")

    fun label(mode: String): String = when (mode) {
        "video" -> "Video call"
        "phone" -> "Phone"
        "onsite" -> "On-site"
        "online_assessment" -> "Online assessment"
        else -> humanize(mode)
    }
}

object InterviewOutcome {
    const val PENDING = "pending"
    const val PASSED = "passed"
    const val FAILED = "failed"
    const val CANCELLED = "cancelled"
    const val NO_SHOW = "no_show"

    /** What a student can record after the round. "cancelled" goes through the cancel
     * endpoint instead, so it is not offered here. */
    val RECORDABLE = listOf(PENDING, PASSED, FAILED, NO_SHOW)

    fun label(outcome: String): String = when (outcome) {
        PENDING -> "Scheduled"
        PASSED -> "Passed"
        FAILED -> "Didn't pass"
        CANCELLED -> "Cancelled"
        NO_SHOW -> "No-show"
        else -> humanize(outcome)
    }
}

object NextActionType {
    const val COMPLETE_OVERDUE_REMINDER = "complete_overdue_reminder"
    const val PREPARE_FOR_INTERVIEW = "prepare_for_interview"
    const val REVIEW_OFFER = "review_offer"
    const val FOLLOW_UP_APPLICATION = "follow_up_application"
    const val REVISIT_PIPELINE = "revisit_pipeline"
    const val START_PIPELINE = "start_pipeline"
}

/** "phone_screen" -> "Phone screen": readable, for a value this client does not know yet. */
internal fun humanize(value: String): String =
    value.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }.ifBlank { "Unknown" }
