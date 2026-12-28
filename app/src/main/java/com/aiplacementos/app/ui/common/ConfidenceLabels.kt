package com.aiplacementos.app.ui.common

/**
 * Turns the backend's coarse confidence band into student-facing text.
 *
 * The Evidence Engine's confidence is not a measurement on a continuous scale: it takes
 * exactly five values (0/30/45/70/90), one per evidence state. Rendering that as
 * "70% confidence" told students we had a precision we simply do not have -- two skills shown
 * at "70%" are not 70% of anything, they are both just "strong". The backend now sends an
 * explicit band alongside the number; these helpers render the band, and the raw percent is
 * kept only for bar lengths and sorting.
 *
 * Unknown values degrade to a neutral phrase rather than crashing or showing a raw key, so a
 * band the backend adds later is still readable.
 */
fun confidenceBandLabel(band: String): String = when (band) {
    "very_high" -> "Very high confidence"
    "high" -> "High confidence"
    "moderate" -> "Moderate confidence"
    "low" -> "Low confidence"
    "none" -> "Not yet evidenced"
    else -> "Confidence unavailable"
}

/** The same bands as a short adjective, for tight spaces like chips and list rows. */
fun confidenceBandShortLabel(band: String): String = when (band) {
    "very_high" -> "Very high"
    "high" -> "High"
    "moderate" -> "Moderate"
    "low" -> "Low"
    "none" -> "None"
    else -> "Unknown"
}


/**
 * Evidence state -> (display label, whether it counts as a gap for a bar's warning/success tint).
 *
 * One definition for the whole app. This existed as three byte-identical private copies -- in
 * Career Twin, Skill Passport and Skill Passport detail -- one of which noted that "the values
 * must stay identical to Evidence Engine's own state definitions" while leaving a comment as the
 * only thing enforcing it. M5.3-C's learning plan would have made a fourth copy, so the three
 * were folded into this one and the invariant is now structural instead of advisory.
 *
 * `claimed` is the `else` branch on purpose: an evidence state this app has not been taught
 * reads as a gap, never as proof. Failing the other way would show a student "Verified" on the
 * strength of a value the backend added and the client does not understand.
 */
fun evidenceStateDisplay(state: String): Pair<String, Boolean> = when (state) {
    "verified" -> "Verified" to false
    "strong" -> "Strong" to false
    "supported" -> "Developing" to true
    "stale" -> "Stale" to true
    else -> "Gap" to true // "claimed"
}
