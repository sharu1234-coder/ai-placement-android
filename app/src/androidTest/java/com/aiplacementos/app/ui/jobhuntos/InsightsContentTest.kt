package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.data.remote.ApplicationAnalyticsDto
import com.aiplacementos.app.data.remote.SourcePerformanceDto
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The insights page, rendered.
 *
 * The numbers are the server's; these tests check the framing around them. A handful of
 * applications must read as an early signal rather than a verdict, an empty denominator must say
 * so rather than show 0%, and today's pipeline must stay visibly apart from the period's figures.
 */
@RunWith(AndroidJUnit4::class)
class InsightsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(analytics: ApplicationAnalyticsDto) {
        composeRule.setContent {
            AiPlacementOsTheme {
                InsightsContent(analytics)
            }
        }
    }

    @Test
    fun aSmallSampleIsPresentedAsAnEarlySignalInTheServersWords() {
        val note = "Based on 4 applications. Treat these rates as an early signal, not a conclusion."
        show(JobHuntOsSamples.analytics(submitted = 4, eligible = 4, responded = 1, isSmallSample = true, sampleNote = note))

        composeRule.onNodeWithText("Early signal").assertExists()
        composeRule.onNodeWithText(note).assertExists()
    }

    @Test
    fun aLargeEnoughSampleCarriesNoEarlySignalWarning() {
        show(JobHuntOsSamples.analytics(isSmallSample = false))

        composeRule.onNodeWithText("Early signal").assertDoesNotExist()
    }

    @Test
    fun aRateWithNothingToMeasureSaysSoInsteadOfShowingZeroPercent() {
        show(
            JobHuntOsSamples.analytics(
                submitted = 0, eligible = 0, responded = 0, interviewed = 0, offers = 0,
                isSmallSample = true,
            ),
        )

        val empty = composeRule.onAllNodesWithText("Nothing to measure yet").fetchSemanticsNodes()
        assertTrue("every rate should say there is nothing to measure", empty.size >= 3)
        composeRule.onNodeWithText("No replies yet in this period").assertExists()
    }

    @Test
    fun applicationsWithdrawnBeforeAReplyAreExplainedNotHidden() {
        show(JobHuntOsSamples.analytics(submitted = 12, eligible = 11))

        composeRule.onNodeWithText("1 application withdrawn before a reply isn't counted.").assertExists()
    }

    @Test
    fun sourceFiguresInASmallSampleAreLabelledAsAnEarlySignal() {
        val source = SourcePerformanceDto(
            source = "manual",
            applicationsSubmitted = 3,
            eligibleApplications = 3,
            responseRate = JobHuntOsSamples.rate(1, 3),
            interviewConversion = JobHuntOsSamples.rate(0, 3),
            offerRate = JobHuntOsSamples.rate(0, 3),
        )
        show(JobHuntOsSamples.analytics(submitted = 3, eligible = 3, responded = 1, isSmallSample = true, bySource = listOf(source)))

        composeRule.onNodeWithText("3 applications sent · early signal").performScrollTo()
    }

    @Test
    fun todaysPipelineIsShownApartFromThePeriod() {
        show(JobHuntOsSamples.analytics())

        composeRule.onNodeWithText("Where things stand now").performScrollTo()
        composeRule.onNodeWithText("Every application you're tracking, whatever the period above.").assertExists()
    }

    @Test
    fun theServersDefinitionsAreOneTapAwayAndShownWordForWord() {
        val definition = "Applications with any employer reply, divided by applications not withdrawn before a reply."
        show(JobHuntOsSamples.analytics(definitions = mapOf("response_rate" to definition)))

        composeRule.onNodeWithText(definition).assertDoesNotExist()
        composeRule.onNodeWithText("How these are counted").performScrollTo().performClick()
        composeRule.onNodeWithText(definition).performScrollTo()
    }
}
