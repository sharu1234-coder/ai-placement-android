package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The exact-timing notice, rendered: it says what can go wrong, names the system toggle that
 * fixes it, and offers the way there. When it appears is decided by ExactTimingAccess, which
 * has its own unit tests.
 */
@RunWith(AndroidJUnit4::class)
class ExactTimingNoticeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun saysAlertsCanArriveLateAndOffersExactTiming() {
        var asked = 0
        composeRule.setContent { AiPlacementOsTheme { ExactTimingNotice(onAllow = { asked++ }) } }

        composeRule.onNodeWithText("Alerts may arrive up to an hour late").assertIsDisplayed()
        composeRule.onNodeWithText("allowed to set alarms and reminders", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Allow exact timing").assertIsDisplayed().performClick()

        assertEquals(1, asked)
    }
}
