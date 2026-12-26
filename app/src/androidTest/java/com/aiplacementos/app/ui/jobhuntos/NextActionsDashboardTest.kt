package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.data.remote.CurrentPipelineDto
import com.aiplacementos.app.data.remote.NextActionDto
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Job Hunt OS home, rendered.
 *
 * Next Actions are the server's deterministic rules. The screen must show them in the order they
 * came with the server's own grounded explanation, send a dismissal with the action it was shown
 * (fingerprint included), and never let one action be dismissed twice.
 */
@RunWith(AndroidJUnit4::class)
class NextActionsDashboardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<NextActionTarget>()
    private val dismissed = mutableListOf<NextActionDto>()

    private fun show(
        actions: List<NextActionDto>,
        dismissedCount: Int = 0,
        dismissing: Set<String> = emptySet(),
    ) {
        val dashboard = PipelineDashboard(
            actions = actions,
            totalActions = actions.size + dismissedCount,
            dismissedCount = dismissedCount,
            upcomingInterviews = emptyList(),
            activeReminders = emptyList(),
            pipeline = CurrentPipelineDto(totalApplications = 5, activeApplications = 3),
        )
        composeRule.setContent {
            AiPlacementOsTheme {
                DashboardContent(
                    state = PipelineDashboardUiState.Ready(dashboard = dashboard, dismissing = dismissing),
                    contentPadding = PaddingValues(),
                    onOpenTarget = { opened += it },
                    onDismiss = { dismissed += it },
                    onOpenInterview = {},
                    onOpenApplication = {},
                    onOpenApplications = {},
                    onOpenReminders = {},
                    onOpenInterviews = {},
                    onOpenInsights = {},
                )
            }
        }
    }

    /** Brings [text] into the list's viewport (a lazy list only composes what is near it). */
    private fun reveal(text: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        return composeRule.onNodeWithText(text)
    }

    @Test
    fun eachActionShowsTheServersTitleAndGroundedExplanation() {
        show(listOf(JobHuntOsSamples.nextAction()))

        reveal("Follow up with Acme").assertExists()
        reveal("You applied 9 days ago and haven't heard back.").assertExists()
    }

    @Test
    fun openingAnActionGoesWhereItsReferencePoints() {
        show(listOf(JobHuntOsSamples.nextAction(applicationId = 42)))

        reveal("Follow up with Acme")
        composeRule.onNode(hasText("Open") and hasClickAction()).performClick()

        assertEquals(listOf<NextActionTarget>(NextActionTarget.Application(42)), opened)
    }

    @Test
    fun dismissingSendsTheActionAsShownFingerprintIncluded() {
        val action = JobHuntOsSamples.nextAction(fingerprint = "a1b2c3")
        show(listOf(action))

        reveal("Follow up with Acme")
        composeRule.onNode(hasText("Dismiss") and hasClickAction()).performClick()

        assertEquals(listOf(action), dismissed)
        assertEquals("a1b2c3", dismissed.single().fingerprint)
    }

    @Test
    fun anActionAlreadyBeingDismissedCannotBeDismissedAgain() {
        val action = JobHuntOsSamples.nextAction()
        show(listOf(action), dismissing = setOf(action.actionId))

        reveal("Follow up with Acme")
        composeRule.onNode(hasText("Dismissing…") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun withNothingToDoTheHomeSaysSoAndThatDismissedSuggestionsCanReturn() {
        show(actions = emptyList(), dismissedCount = 2)

        reveal("You're all caught up. 2 dismissed suggestions will come back if anything changes.").assertExists()
    }
}
