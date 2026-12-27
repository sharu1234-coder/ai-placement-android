package com.aiplacementos.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The contract every metric bar in the app depends on: the filled part must be as long as the
 * number beside it says, and no longer.
 *
 * [MetricBar] used to draw its fill as the *content* of its track, with both drawn as a Material
 * `Surface`. A `Surface` is a `Box(propagateMinConstraints = true)`, so the track -- which is
 * `fillMaxWidth()`, and therefore measured with a tight minimum equal to the whole width -- forced
 * that same minimum onto the fill. `Modifier.fillMaxWidth(fraction)` resolves to
 * `(maxWidth * fraction).roundToInt().coerceIn(minWidth, maxWidth)`, and with `minWidth` already at
 * the full width the `coerceIn` raised every fraction back up to it. The fill therefore spanned the
 * whole track at *every* value, and the bar carried no information at all: a student with no
 * evidence on file saw "Evidence Coverage 0%" under a bar that looked completely full.
 *
 * That is worse than an unhelpful graphic. The home screen's whole claim is that it reports three
 * separate measurements honestly and never averages them into a single flattering number, and the
 * one element a student reads before any of the text contradicted the figure printed next to it.
 *
 * The bars on Placement Path and Roadmap were already built the right way -- a `Box` track with a
 * `Box` fill, which does not propagate its minimum -- so the fix is to make this one match them
 * rather than to invent anything. These tests pin the proportion at the ends and the middle, and
 * keep the documented distinction between "measured at zero" and "not measured at all".
 */
@RunWith(AndroidJUnit4::class)
class MetricBarFillWidthTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun showBarAt(percent: Int?) {
        composeRule.setContent {
            AiPlacementOsTheme {
                // A fixed width makes the expected fill an exact number rather than a ratio of
                // whatever the test device happens to be.
                Box(modifier = Modifier.width(TRACK_WIDTH)) {
                    MetricBar(label = "Evidence Coverage", valueText = "$percent%", percent = percent)
                }
            }
        }
    }

    @Test
    fun aBarAtZeroPerCentDrawsNoFillAtAll() {
        showBarAt(0)

        composeRule.onNodeWithTag(MetricBarTrackTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(TRACK_WIDTH)
        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(0.dp)
    }

    @Test
    fun aBarAtHalfwayFillsHalfOfItsTrack() {
        showBarAt(50)

        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(TRACK_WIDTH / 2)
    }

    @Test
    fun aBarAtOnePerCentIsNearlyEmptyRatherThanNearlyFull() {
        // The value that made the defect obvious on a real screen. One per cent must read as
        // "almost nothing", which is the opposite of what a full-width fill says.
        showBarAt(1)

        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(TRACK_WIDTH / 100)
    }

    @Test
    fun aBarAtOneHundredPerCentFillsItsWholeTrack() {
        showBarAt(100)

        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(TRACK_WIDTH)
    }

    @Test
    fun aValueAboveOneHundredStillStopsAtTheEndOfTheTrack() {
        // `percent` is an Int from the server, so a bar cannot be allowed to overrun its groove.
        showBarAt(140)

        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true)
            .assertWidthIsEqualTo(TRACK_WIDTH)
    }

    @Test
    fun anUnmeasuredBarDrawsNoTrackAndNoFill() {
        // "Not measured" and "measured at zero" are different facts about a student, and an empty
        // track looks exactly like a zero-length one -- so nothing is drawn rather than an empty
        // groove that invites the reader to treat a missing number as a nil one.
        showBarAt(null)

        composeRule.onNodeWithTag(MetricBarTrackTestTag, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag(MetricBarFillTestTag, useUnmergedTree = true).assertDoesNotExist()
    }

    private companion object {
        val TRACK_WIDTH = 200.dp
    }
}
