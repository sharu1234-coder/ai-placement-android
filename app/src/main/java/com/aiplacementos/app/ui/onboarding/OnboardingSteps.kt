package com.aiplacementos.app.ui.onboarding

/**
 * Where each onboarding step sits in the sequence, in one place.
 *
 * ## Why this exists
 *
 * The step numbers were literals spread across six screens -- `step = 4, total = 7` written out
 * by hand -- with only the first screen using a named constant for the total. Two faults came
 * out of that. The smaller one is drift: nothing stopped a seventh step being inserted without
 * renumbering the five after it. The larger one is that step 3 had no number at all, because
 * the resume step reuses the shared [com.aiplacementos.app.ui.resume.ResumeUploadScreen] rather
 * than an onboarding screen, so it rendered no [OnboardingHeader] and the student watched the
 * "Step N of 7" indicator vanish at exactly the point the app asks for their CV.
 *
 * Naming the positions here makes the gap impossible to reintroduce silently: a step with no
 * entry is a step someone forgot, and the numbers can only be wrong together.
 *
 * [TOTAL] counts the steps that collect something from the student. Confirmation, Success and
 * the Professional Presence invitation follow the same flow but are review and hand-off rather
 * than questions, so counting them would overstate how much is being asked.
 */
object OnboardingSteps {
    const val TOTAL = 7

    const val NAME = 1
    const val EDUCATION = 2
    const val RESUME = 3
    const val SKILLS = 4
    const val ROLE = 5
    const val GOALS = 6
    const val EXPERIENCE_LEVEL = 7
}
