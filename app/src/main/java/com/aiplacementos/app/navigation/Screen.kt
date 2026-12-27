package com.aiplacementos.app.navigation

sealed class Screen(val route: String) {
    data object Welcome : Screen("auth/welcome")
    data object Login : Screen("auth/login")
    data object Signup : Screen("auth/signup")
    data object ForgotPassword : Screen("auth/forgot-password")

    // Onboarding -- reached after signup/login when the profile isn't onboarded yet
    // (NavGraph's cold-start/login/signup gating). Route-based, no shared ViewModel
    // across steps, same pattern as the Prepare Me flow below -- each step screen
    // saves its own slice of the profile and forwards with a plain no-arg callback.
    data object OnboardingName : Screen("onboarding/name")
    data object OnboardingEducation : Screen("onboarding/education")
    data object OnboardingResume : Screen("onboarding/resume")
    data object OnboardingSkills : Screen("onboarding/skills")
    data object OnboardingRole : Screen("onboarding/role")
    data object OnboardingGoals : Screen("onboarding/goals")
    data object OnboardingExperienceLevel : Screen("onboarding/experience-level")
    data object OnboardingConfirmation : Screen("onboarding/confirmation")
    data object OnboardingSuccess : Screen("onboarding/success")

    // The optional GitHub step, after success rather than before it: registration is already
    // complete by the time this shows, which is what makes declining it costless. Shown once,
    // and only to students coming through onboarding -- existing users never enter this graph.
    data object OnboardingProfessionalPresence : Screen("onboarding/professional-presence")

    data object Home : Screen("home")
    data object Roadmap : Screen("roadmap")
    data object Practice : Screen("practice")
    data object Tests : Screen("tests")
    data object Progress : Screen("progress")
    // Drawer-only (not a bottom tab) -- also a real pushed NavHost destination (see
    // NavGraph.kt), unlike the tab-tag-only routes above which are never composable()-
    // registered and only ever compared as MainScreen's local selectedRoute string.
    data object Profile : Screen("profile")

    data object RoleSelection : Screen("profile/role-selection")
    data object RoleSelectionSecondary : Screen("profile/role-selection-secondary")
    /** The resume the student already has: facts, preview, replace, remove. Distinct from
     * ProfileResumeUpload below, which is the upload form this pushes to. */
    data object Resume : Screen("resume")
    data object ProfileResumeUpload : Screen("profile/resume-upload")

    data object Main : Screen("main")
    data object RoadmapTaskDetail : Screen("roadmap/task-detail/{taskId}/{jdId}")

    // Prepare Me flow (nested graph pushed from Home). jdId is threaded through the whole
    // flow, all the way to the interview screens -- PROJECT_HANDOFF.md section 1: "If the
    // student pastes a JD, tests, interview questions... must be customized to that JD --
    // generic tests are not the default." A jdId of 0 means "no JD" (role-only flow, e.g.
    // entered via role selection rather than pasting a JD) -- see the *Route() helpers.
    data object TestFlow : Screen("prepare-me/test/{blueprintId}/{jdId}")
    data object TestTaking : Screen("prepare-me/test-taking/{assessmentId}/{jdId}")
    data object TestResult : Screen("prepare-me/test-result/{assessmentId}/{jdId}")
    data object TextInterview : Screen("prepare-me/text-interview/{jdId}/{type}")
    data object VoiceInterview : Screen("prepare-me/voice-interview/{jdId}/{type}")

    /**
     * The realtime Voice Agent. `mode` is `coach` or `interview`; the two interview ids are
     * required by interview mode and ignored by coach mode, so they are path segments with a
     * sentinel of 0 rather than two more optional routes.
     */
    data object VoiceAgent : Screen("voice-agent/{mode}/{interviewId}/{questionId}/{listingId}")

    /** The unified transcript history: coaching sessions and mock interviews together. */
    data object ConversationHistory : Screen("conversation-history")

    /** One saved conversation, read back from the server. */
    data object ConversationDetail :
        Screen("conversation-history/{conversationId}")
    data object InterviewEvaluation : Screen("prepare-me/interview-evaluation/{interviewId}/{jdId}")
    data object RoadmapUpdated : Screen("prepare-me/roadmap-updated/{jdId}")

    data object Settings : Screen("settings")
    data object Privacy : Screen("settings/privacy")
    data object Terms : Screen("settings/terms")

    // Placement Accountability Alarm. The notification/lock-screen path bypasses this graph
    // entirely via PlacementAlarmChallengeActivity -- these routes are only the in-app entry
    // points (Home -> list -> create, or list -> "Continue challenge" while the app is open).
    data object AlarmList : Screen("placement-alarm/list")
    data object AlarmCreate : Screen("placement-alarm/create")
    data object AlarmEdit : Screen("placement-alarm/edit/{alarmId}")
    data object AlarmChallenge : Screen("placement-alarm/challenge/{clientAlarmId}/{alarmConfigId}")

    // Personalized Placement Roadmap ("Placement Path" internally -- distinct route prefix
    // from the existing day-plan Roadmap tab/routes above, which this feature deliberately
    // coexists with rather than replaces). The screen itself is hosted directly by
    // MainScreen's bottom-tab local state (Screen.Roadmap.route); only its topic-detail
    // drill-in is a real pushed NavGraph destination. A standalone PlacementPath route used to
    // be registered here too, but nothing in the app ever navigated to it -- removed as dead code.
    data object PlacementPathTopicDetail : Screen("placement-path/topic-detail/{topicId}")
    data object SavedRoadmaps : Screen("placement-path/saved")

    // Phase 5 drawer-only screens.
    data object NotificationCenter : Screen("notifications")
    data object Subscriptions : Screen("subscriptions")
    data object HelpSupport : Screen("help-support")
    data object AboutUs : Screen("about-us")

    // Job Match & Prep -- the single entry point for everything that starts with a job
    // description. Replaced two separate destinations ("Job Description Analyzer", which
    // analysed and stopped, and "Job Preparation", which matched a resume and jumped straight
    // to practice) that ran over the same endpoints and each answered half the question.
    data object JobMatchPrep : Screen("job-match-prep")
    data object JobMatchPrepResult : Screen("job-match-prep/result/{jdId}")

    // Drawer's "Mock Interviews" entry point -- picks the interview type before handing off
    // to the existing text/voice interview flow (previously hardcoded to "technical").
    data object MockInterviewCategory : Screen("mock-interview/category")
    data object InterviewHistoryDetail : Screen("mock-interview/history/{interviewId}")

    // Full Recruiter Simulation's only new screen: a short setup step that picks an optional
    // job description. The interview itself then runs on the existing VoiceInterview or
    // TextInterview route with type "full_simulation" -- see fullSimulationRoute -- because a
    // simulation is an ordinary interview with a longer plan and deliberately has no interview
    // screen of its own.
    data object SimulationSetup : Screen("mock-interview/simulation/setup")

    // Resume ATS Check -- drawer entry point under CAREER. Deliberately separate from the
    // Job Description Analyzer above: no JD is ever involved in this flow.
    data object AtsCheckLanding : Screen("ats-check")
    data object AtsCheckPreCheck : Screen("ats-check/pre-check")
    data object AtsCheckAnalyzing : Screen("ats-check/analyzing/{resumeId}/{targetRole}")
    data object AtsCheckResult : Screen("ats-check/result/{checkId}")
    data object AtsCheckCategoryDetail : Screen("ats-check/result/{checkId}/category/{category}")
    data object AtsCheckSectionAnalysis : Screen("ats-check/result/{checkId}/sections")
    data object AtsCheckIssues : Screen("ats-check/result/{checkId}/issues")
    data object AtsCheckImprovementPlan : Screen("ats-check/result/{checkId}/improve")
    data object AtsCheckHistory : Screen("ats-check/history")
    data object AtsCheckParsedView : Screen("ats-check/result/{checkId}/parsed-view")

    // Career Path -- drawer entry point under CAREER. Deliberately independent of the
    // Roadmap/Placement Path bottom tab and its screens/ViewModels/data: answers "how do I
    // become job-ready for a role I want", not "what should I work on in my current
    // learning plan". Never reads or writes placement_path tables/state.
    data object CareerPathHome : Screen("career-path")
    data object CareerPathRoleSelection : Screen("career-path/role-selection")
    data object CareerPathDetail : Screen("career-path/{pathId}/detail")
    data object CareerPathGapAnalysis : Screen("career-path/{pathId}/gap-analysis")
    data object CareerPathSkillDetail : Screen("career-path/{pathId}/skills/{itemId}")
    data object CareerPathProjects : Screen("career-path/{pathId}/projects")
    data object CareerPathProjectDetail : Screen("career-path/{pathId}/projects/{projectId}")
    data object CareerPathResumeConnection : Screen("career-path/{pathId}/resume-connection")
    data object CareerPathInterviewPrep : Screen("career-path/{pathId}/interview-prep")
    data object CareerPathReadiness : Screen("career-path/{pathId}/readiness")
    data object CareerPathSavedRoles : Screen("career-path/saved")

    // Career Twin -- a continuously-updated readiness view composed server-side from Evidence
    // Engine + Skill Graph + whichever of Career Path/target role is active. Read-only: never
    // writes to Career Path, Placement Path, or the profile's target role. Single screen for
    // now (no path params) -- per-skill drill-down reuses this same screen's data.
    data object CareerTwin : Screen("career-twin")
    data object CareerStrategy : Screen("career-strategy")

    // Verified Learning Resources (M5.2). Reached from wherever the student noticed the
    // gap -- a roadmap task, a career-path skill, the Career Strategy bottleneck -- rather
    // than from a tab of its own. This is not a second learning product competing with the
    // roadmap; it is the answer to "what do I actually read for this?" offered at the point
    // the question already comes up, which is why it owns no engine and no readiness of its
    // own and every screen here links back to the one that sent the student to it.
    //
    // The skill travels as a query parameter rather than a path segment, forced by the same
    // data that forced it on the backend: canonical skill names include "HTML/CSS" and
    // "CI/CD", and an AI-generated path produces "LangChain / LlamaIndex". See
    // [learningSkillResourcesRoute].
    data object LearningResourcesForSkill : Screen("learning/resources?skill={skill}")
    data object LearningResourcesForRole : Screen("learning/roles/{roleId}/resources")
    data object LearningResourcesForTask : Screen("learning/roadmap-tasks/{taskId}/resources")
    data object LearningResourceDetail : Screen("learning/resources/{resourceId}")
    data object LearningActivity : Screen("learning/activity")

    // Phase 2D -- "prepare me for THIS job". A persistent target opening (title, company,
    // location, posting), distinct from CareerStrategyTarget (a *role* to compare against) and
    // from Job Hunt's SavedJob (an advert the student found, with an application pipeline).
    // Sits beside Career Strategy because it answers the same question at a narrower scope.
    data object CareerGoals : Screen("career-goals")
    data object CareerGoalDetail : Screen("career-goals/{careerGoalId}")

    // The same screen, opened against one advert. A separate route rather than an optional
    // argument on the route above, so that "my strategy" and "my strategy for this job" are
    // distinct back-stack entries: a student who opens a job from their strategy and then
    // presses back expects to land on their strategy, not to have it silently change meaning.
    data object CareerStrategyForJob : Screen("career-strategy/job/{listingId}")

    // Premium Job Hunt -- drawer entry point. Deliberately separate from Job Match & Prep (which
    // scores a student against one JD they paste in) and from the Prepare Me flow: this one
    // retrieves real adverts from a job provider and ranks them. Never reads or writes the
    // job_descriptions/job_matches tables those features own.
    data object JobHunt : Screen("job-hunt")
    data object JobHuntSetup : Screen("job-hunt/setup")
    // Optional `filters` argument carries a whole JobFilters as JSON, so re-running a saved
    // search is a plain navigation rather than a shared mutable holder between two screens.
    // Absent means "no filters", which is exactly what a normal visit wants.
    // `savedSearchId` alongside `filters` rather than instead of it. The id is what makes the
    // server record the run; the filters seed the filter sheet and build the request for page
    // two onward, which the run endpoint does not cover. Both absent is an ordinary search.
    data object JobHuntResults :
        Screen("job-hunt/results?filters={filters}&savedSearchId={savedSearchId}")
    data object JobHuntSaved : Screen("job-hunt/saved")
    // Adding a job the student found off-platform. Under job-hunt/ because it produces the
    // same tracked application a search does -- not a separate feature with its own top-level
    // section, which would suggest manual jobs are tracked somewhere different.
    data object JobHuntAddManual : Screen("job-hunt/add")
    data object JobHuntSavedSearches : Screen("job-hunt/saved-searches")
    data object JobHuntAlerts : Screen("job-hunt/alerts")
    data object JobHuntSkillAnalysis : Screen("job-hunt/jobs/{listingId}/skill-analysis")
    data object JobHuntReadiness : Screen("job-hunt/jobs/{listingId}/readiness")
    data object JobHuntTracker : Screen("job-hunt/applications")
    data object JobHuntDetail : Screen("job-hunt/jobs/{listingId}")

    // Job Hunt OS (M4 Phase 3): the formal application pipeline -- JobApplication with its
    // reminders, interview rounds, analytics and Next Actions. Its own prefix, apart from
    // "job-hunt/...", because these are a different record from Job Discovery's saved jobs
    // (the backend's Phase 1 decision 2) and must never be confused with them by a route.
    data object JobHuntPipeline : Screen("job-hunt-os")
    data object JobApplications : Screen("job-hunt-os/applications")
    data object JobApplicationCreate : Screen("job-hunt-os/new-application")
    data object JobApplicationDetail : Screen("job-hunt-os/applications/{applicationId}")
    data object JobApplicationEdit : Screen("job-hunt-os/applications/{applicationId}/edit")

    /** reminderId 0 creates a reminder; any other value edits that one. */
    data object JobApplicationReminderEditor :
        Screen("job-hunt-os/applications/{applicationId}/reminders/{reminderId}")

    /** interviewId 0 schedules a new round; any other value edits that one. */
    data object JobApplicationInterviewEditor :
        Screen("job-hunt-os/applications/{applicationId}/interviews/{interviewId}")
    data object JobInterviewDetail : Screen("job-hunt-os/interviews/{interviewId}")
    data object JobHuntReminders : Screen("job-hunt-os/reminders")
    data object JobHuntInterviewAgenda : Screen("job-hunt-os/interviews")
    data object JobHuntInsights : Screen("job-hunt-os/insights")

    // Skill Passport -- per-skill evidence deep-dive over the same server-side Evidence
    // Engine Career Twin reads. Independent screens/ViewModels; never calls into Career Twin.
    // Professional Presence -- the student's authorised external accounts and what they
    // show. Lives in BUILD PROOF beside Skill Passport because that is what it feeds.
    data object ProfessionalPresence : Screen("professional-presence")
    // The same screen, reached from a "Connect GitHub" button elsewhere (Profile). It starts the
    // one existing connect flow on arrival, so the student is not asked to press an identical
    // "Connect GitHub" a second time. A sibling route rather than an argument, so every existing
    // navigation to ProfessionalPresence keeps meaning exactly what it did.
    data object ProfessionalPresenceConnect : Screen("professional-presence/connect")
    data object SkillPassport : Screen("skill-passport")
    data object SkillPassportDetail : Screen("skill-passport/{skill}")

    // Project Builder -- a guided, staged build of one real project. A completed build
    // automatically feeds Evidence Engine as a new project source and unlocks Project->Proof;
    // never reads/writes Career Path's own project *recommendations* (CareerPathProject).
    data object ProjectBuilderList : Screen("project-builder")
    data object ProjectBuilderCreate : Screen("project-builder/create")
    data object ProjectBuilderDetail : Screen("project-builder/{buildId}/detail")
    data object ProjectBuilderProof : Screen("project-builder/{buildId}/proof")

    // Recruiter Attack -- a skeptical AI recruiter fires a bounded series of follow-up
    // questions at one real, verifiable claim (a completed Project Builder build, or a
    // substring picked from the student's own resume), then grades the defense. Feeds
    // Interview Memory and Evidence Engine on completion, same as Project->Proof; never
    // reads/writes ProjectBuilder's own stage state.
    data object RecruiterAttackList : Screen("recruiter-attack")
    data object RecruiterAttackCreate : Screen("recruiter-attack/create")
    data object RecruiterAttackSession : Screen("recruiter-attack/{sessionId}/session/{claimLabel}")
    data object RecruiterAttackResults : Screen("recruiter-attack/{sessionId}/results")

    // Career Decision Lab -- a stateless "what if" simulation comparing 2-3 candidate roles
    // side by side, reusing Career Twin's own readiness math. Nothing is persisted server-side
    // (see career_decision_service's docstring); this screen owns no other state either.
    data object CareerDecisionLab : Screen("career-decision-lab")

    // Placement Arena -- a timed-mode + personal-best wrapper around the existing Assessment
    // engine. ArenaSession reuses TestTakingScreen unchanged for the actual Q&A (see
    // ArenaSessionScreen), so it needs the real assessmentId alongside the arena attempt id.
    data object ArenaList : Screen("arena")
    data object ArenaSession : Screen("arena/{arenaAttemptId}/{assessmentId}/{timeLimitSeconds}/session")
}

fun testFlowRoute(blueprintId: Int, jdId: Int): String = "prepare-me/test/$blueprintId/$jdId"
fun testTakingRoute(assessmentId: Int, jdId: Int): String = "prepare-me/test-taking/$assessmentId/$jdId"
fun testResultRoute(assessmentId: Int, jdId: Int): String = "prepare-me/test-result/$assessmentId/$jdId"
fun textInterviewRoute(jdId: Int, type: String = "technical"): String = "prepare-me/text-interview/$jdId/$type"

/** The interview type the engine recognises as a full recruiter simulation. */
const val FULL_SIMULATION_TYPE = "full_simulation"

/**
 * Where a full simulation actually runs.
 *
 * One builder rather than an `if` at the call site, so the graph and the test that proves this
 * is reachable cannot drift apart. `spoken` comes from the server's speech capabilities: when
 * it cannot transcribe, the simulation has to run typed or it cannot be completed at all --
 * which it previously could not, because this was unconditionally the spoken route and the
 * full simulation was the one interview in the app with no typed path.
 */
fun fullSimulationRoute(jdId: Int, spoken: Boolean): String =
    if (spoken) voiceInterviewRoute(jdId, FULL_SIMULATION_TYPE) else textInterviewRoute(jdId, FULL_SIMULATION_TYPE)
fun voiceInterviewRoute(jdId: Int, type: String = "technical"): String = "prepare-me/voice-interview/$jdId/$type"
fun interviewEvaluationRoute(interviewId: Int, jdId: Int): String =
    "prepare-me/interview-evaluation/$interviewId/$jdId"
fun roadmapUpdatedRoute(jdId: Int): String = "prepare-me/roadmap-updated/$jdId"
fun roadmapTaskDetailRoute(taskId: Int, jdId: Int): String = "roadmap/task-detail/$taskId/$jdId"
fun careerGoalDetailRoute(careerGoalId: Int): String = "career-goals/$careerGoalId"
fun alarmChallengeRoute(clientAlarmId: String, alarmConfigId: Long): String =
    "placement-alarm/challenge/$clientAlarmId/$alarmConfigId"
fun placementPathTopicDetailRoute(topicId: Int): String = "placement-path/topic-detail/$topicId"
fun jobMatchPrepResultRoute(jdId: Int): String = "job-match-prep/result/$jdId"
fun alarmEditRoute(alarmId: Long): String = "placement-alarm/edit/$alarmId"
fun interviewHistoryDetailRoute(interviewId: Int): String = "mock-interview/history/$interviewId"
fun projectBuilderDetailRoute(buildId: Int): String = "project-builder/$buildId/detail"
fun projectBuilderProofRoute(buildId: Int): String = "project-builder/$buildId/proof"
// Uri.encode -- a claim label is free text pulled straight from a project title or a resume
// line, which can contain spaces/slashes/parentheses that would otherwise break path
// segmentation, same rationale as atsCheckAnalyzingRoute's targetRole.
fun recruiterAttackSessionRoute(sessionId: Int, claimLabel: String): String =
    "recruiter-attack/$sessionId/session/${android.net.Uri.encode(claimLabel)}"
fun recruiterAttackResultsRoute(sessionId: Int): String = "recruiter-attack/$sessionId/results"
fun arenaSessionRoute(arenaAttemptId: Int, assessmentId: Int, timeLimitSeconds: Int): String =
    "arena/$arenaAttemptId/$assessmentId/$timeLimitSeconds/session"

// "" is the "no target role" sentinel (matching this codebase's existing jdId=0 convention
// for optional route args) -- Uri.encode/decode because a free-typed role like "AI/ML
// Engineer" would otherwise break path segmentation.
fun atsCheckAnalyzingRoute(resumeId: Int, targetRole: String?): String =
    "ats-check/analyzing/$resumeId/${android.net.Uri.encode(targetRole.orEmpty())}"
fun atsCheckResultRoute(checkId: Int): String = "ats-check/result/$checkId"
fun atsCheckCategoryDetailRoute(checkId: Int, category: String): String = "ats-check/result/$checkId/category/$category"
fun atsCheckSectionAnalysisRoute(checkId: Int): String = "ats-check/result/$checkId/sections"
fun atsCheckIssuesRoute(checkId: Int): String = "ats-check/result/$checkId/issues"
fun atsCheckImprovementPlanRoute(checkId: Int): String = "ats-check/result/$checkId/improve"
fun atsCheckParsedViewRoute(checkId: Int): String = "ats-check/result/$checkId/parsed-view"

fun careerPathDetailRoute(pathId: Int): String = "career-path/$pathId/detail"
fun careerPathGapAnalysisRoute(pathId: Int): String = "career-path/$pathId/gap-analysis"
fun careerPathSkillDetailRoute(pathId: Int, itemId: Int): String = "career-path/$pathId/skills/$itemId"
fun careerPathProjectsRoute(pathId: Int): String = "career-path/$pathId/projects"
fun careerPathProjectDetailRoute(pathId: Int, projectId: Int): String = "career-path/$pathId/projects/$projectId"
fun careerPathResumeConnectionRoute(pathId: Int): String = "career-path/$pathId/resume-connection"
fun careerPathInterviewPrepRoute(pathId: Int): String = "career-path/$pathId/interview-prep"
fun careerPathReadinessRoute(pathId: Int): String = "career-path/$pathId/readiness"

/**
 * Learning resources for one skill, by name (M5.2).
 *
 * A query parameter, not a path segment, and the reason is the skill names themselves: the
 * curated vocabulary contains "HTML/CSS" and "CI/CD", and a model-generated career path
 * produces names like "LangChain / LlamaIndex". Percent-encoded into a path segment, the
 * slash is decoded again while the route is matched and the destination is simply never
 * found -- the student taps a button that goes nowhere. In the query string it survives, and
 * it is also where the backend moved the same parameter, for the same reason.
 */
fun learningSkillResourcesRoute(skill: String): String =
    "learning/resources?skill=" + encodeRouteValue(skill)

/**
 * Percent-encodes one value for a route's query string.
 *
 * Hand-written rather than delegated to `android.net.Uri.encode` for two reasons. The first
 * is testability: unit tests here run on the JVM with `isReturnDefaultValues`, where every
 * framework call returns null, so a route built through Uri.encode cannot be asserted on at
 * all -- and the encoding is the only part of this route that can go wrong. The second is
 * that the obvious JVM substitute is wrong: `URLEncoder` writes a space as "+", which
 * Navigation's decoder does not turn back into a space, so "LangChain / LlamaIndex" would
 * reach the server with a plus sign in the middle of it.
 *
 * Everything outside RFC 3986's unreserved set becomes %XX over the value's UTF-8 bytes, so
 * a space is %20 and a slash is %2F. Navigation decodes query values before handing them to
 * the destination, which is what makes the original name arrive intact.
 */
internal fun encodeRouteValue(value: String): String {
    val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~"
    val encoded = StringBuilder(value.length)
    value.toByteArray(Charsets.UTF_8).forEach { byte ->
        val asChar = (byte.toInt() and 0xFF).toChar()
        if (asChar in unreserved) {
            encoded.append(asChar)
        } else {
            encoded.append('%').append("%02X".format(byte.toInt() and 0xFF))
        }
    }
    return encoded.toString()
}

fun learningRoleResourcesRoute(roleId: Int): String = "learning/roles/$roleId/resources"

/** One resource on its own. An id, so nothing here needs encoding. */
fun learningResourceDetailRoute(resourceId: Int): String = "learning/resources/$resourceId"

/** Resources supporting one roadmap task. Ownership of the task is proven server-side. */
fun learningTaskResourcesRoute(taskId: Int): String = "learning/roadmap-tasks/$taskId/resources"

// Uri.encode -- a skill name can contain spaces/parentheses (e.g. "Databases (SQL)") which
// would otherwise break path segmentation, same rationale as atsCheckAnalyzingRoute's targetRole.
fun jobHuntDetailRoute(listingId: Int): String = "job-hunt/jobs/$listingId"

fun careerStrategyJobRoute(listingId: Int): String = "career-strategy/job/$listingId"

// Encoded because the JSON contains characters ("{", "\"", "&") that would otherwise be read
// as route syntax. Passing no filters navigates to the bare route rather than to an encoded
// empty object, so the common case keeps a clean, shareable URL.
fun jobHuntSkillAnalysisRoute(listingId: Int): String =
    "job-hunt/jobs/$listingId/skill-analysis"

fun jobHuntReadinessRoute(listingId: Int): String = "job-hunt/jobs/$listingId/readiness"

fun jobHuntResultsRoute(filtersJson: String? = null, savedSearchId: Int? = null): String {
    val query = listOfNotNull(
        filtersJson?.takeIf { it.isNotBlank() }?.let { "filters=" + android.net.Uri.encode(it) },
        savedSearchId?.let { "savedSearchId=" + it },
    )
    // No query at all for a plain visit, so the commonest route stays the simple string it has
    // always been rather than gaining two empty parameters.
    return if (query.isEmpty()) "job-hunt/results" else "job-hunt/results?" + query.joinToString("&")
}

fun skillPassportDetailRoute(skill: String): String = "skill-passport/${android.net.Uri.encode(skill)}"

/** Build a Voice Agent route. Coach mode passes 0 for both ids, which the screen reads as absent. */
/**
 * `listingId` is the job advert the conversation is about, and it is what makes the save-job
 * confirmation reachable: the control is rendered only when a real listing is in scope, so a
 * route built without one offers no action at all. 0 is the sentinel for "absent" in all three
 * positions, which is what the two other entry points pass for the ids they do not have.
 */
fun voiceAgentRoute(
    mode: String,
    interviewId: Int = 0,
    questionId: Int = 0,
    listingId: Int = 0,
): String = "voice-agent/$mode/$interviewId/$questionId/$listingId"

/**
 * The route for one saved conversation.
 *
 * Built here rather than interpolated at call sites, so the id position cannot drift from
 * the pattern the graph declares -- the same reason [voiceAgentRoute] exists.
 */
fun conversationDetailRoute(conversationId: Int): String =
    "conversation-history/" + conversationId

// Job Hunt OS (M4 Phase 3) routes, built here so the id positions cannot drift from the patterns
// the graph declares.
fun jobApplicationDetailRoute(applicationId: Int): String = "job-hunt-os/applications/$applicationId"
fun jobApplicationEditRoute(applicationId: Int): String = "job-hunt-os/applications/$applicationId/edit"
fun jobApplicationReminderEditorRoute(applicationId: Int, reminderId: Int = 0): String =
    "job-hunt-os/applications/$applicationId/reminders/$reminderId"
fun jobApplicationInterviewEditorRoute(applicationId: Int, interviewId: Int = 0): String =
    "job-hunt-os/applications/$applicationId/interviews/$interviewId"
fun jobInterviewDetailRoute(interviewId: Int): String = "job-hunt-os/interviews/$interviewId"
