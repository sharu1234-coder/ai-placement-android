package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * One interview round, rendered.
 *
 * The view-model tests prove which calls are made. What only a rendered test shows is what the
 * student is offered: that a meeting link opens only from the server's vetted http(s) form, that
 * a plain address stays text, and that the outcome prompt and the cancel action appear exactly
 * when they apply.
 */
@RunWith(AndroidJUnit4::class)
class InterviewDetailContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<String>()
    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private fun show(
        interview: ApplicationInterviewDto,
        busy: Boolean = false,
        onRecordOutcome: (String) -> Unit = {},
        onCancel: () -> Unit = {},
        onDelete: () -> Unit = {},
    ) {
        composeRule.setContent {
            AiPlacementOsTheme {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    InterviewDetailContent(
                        interview = interview,
                        busy = busy,
                        onOpenApplication = {},
                        onRecordOutcome = onRecordOutcome,
                        onCancel = onCancel,
                        onDelete = onDelete,
                    )
                }
            }
        }
    }

    @Test
    fun theHeaderNamesTheRoundAndTheApplication() {
        show(JobHuntOsSamples.interview(round = 2))

        composeRule.onNodeWithText("Round 2 · Technical").assertExists()
        composeRule.onNodeWithText("Backend Engineer at Acme").assertExists()
    }

    @Test
    fun aVettedMeetingLinkOpensFromJoinMeeting() {
        val link = "https://meet.example.com/abc-defg-hij"
        show(JobHuntOsSamples.interview(locationOrLink = link, meetingUrl = link))

        composeRule.onNodeWithText("Join meeting").performScrollTo().performClick()

        assertEquals(listOf(link), opened)
    }

    @Test
    fun aPlainAddressIsShownAsTextAndNeverAsALink() {
        show(JobHuntOsSamples.interview(mode = "onsite", locationOrLink = "Floor 3, 12 Park Street", meetingUrl = null))

        composeRule.onNodeWithText("Floor 3, 12 Park Street").assertExists()
        composeRule.onNodeWithText("Join meeting").assertDoesNotExist()
    }

    @Test
    fun aMeetingUrlThatIsNotAWebAddressIsNeverOffered() {
        // The server never sends one: it refuses unsafe schemes outright. The screen checks the
        // scheme again before it would hand anything to the system.
        show(JobHuntOsSamples.interview(locationOrLink = "Room 4", meetingUrl = "intent://scan/#Intent;scheme=zxing;end"))

        composeRule.onNodeWithText("Join meeting").assertDoesNotExist()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aRoundThatHasStartedAsksHowItWentAndRecordsTheAnswer() {
        val recorded = mutableListOf<String>()
        show(
            JobHuntOsSamples.interview(scheduledAt = Instant.now().minus(Duration.ofHours(2))),
            onRecordOutcome = { recorded += it },
        )

        composeRule.onNodeWithText("How did it go?").performScrollTo()
        composeRule.onNodeWithText(InterviewOutcome.label(InterviewOutcome.PASSED)).performScrollTo().performClick()

        assertEquals(listOf(InterviewOutcome.PASSED), recorded)
    }

    @Test
    fun anUpcomingRoundDoesNotAskForAnOutcomeYetButCanBeCancelled() {
        var cancelled = 0
        show(JobHuntOsSamples.interview(), onCancel = { cancelled++ })

        composeRule.onNodeWithText("How did it go?").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel round").performScrollTo().performClick()

        assertEquals(1, cancelled)
    }

    @Test
    fun aRoundWithARecordedOutcomeShowsTheFeedbackAndCannotBeCancelled() {
        show(
            JobHuntOsSamples.interview(
                scheduledAt = Instant.now().minus(Duration.ofDays(1)),
                outcome = InterviewOutcome.PASSED,
                feedback = "Strong on system design; asked to follow up on caching.",
            ),
        )

        composeRule.onNodeWithText("How it went").assertExists()
        composeRule.onNodeWithText("Strong on system design; asked to follow up on caching.").assertExists()
        composeRule.onNodeWithText("How did it go?").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel round").assertDoesNotExist()
        composeRule.onNodeWithText("Delete round").assertExists()
    }

    @Test
    fun whileAChangeIsInFlightNothingCanBeTappedAgain() {
        show(JobHuntOsSamples.interview(scheduledAt = Instant.now().minus(Duration.ofHours(2))), busy = true)

        composeRule.onNodeWithText(InterviewOutcome.label(InterviewOutcome.PASSED)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Cancel round").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Delete round").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun anUnscheduledRoundSaysSoInsteadOfInventingATime() {
        show(JobHuntOsSamples.interview(scheduledAt = null))

        composeRule.onNodeWithText("Not scheduled yet").assertExists()
        composeRule.onNodeWithText("Add the time when it's confirmed.").assertExists()
    }
}
