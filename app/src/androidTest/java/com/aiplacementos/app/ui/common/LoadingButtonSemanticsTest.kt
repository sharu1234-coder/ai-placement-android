package com.aiplacementos.app.ui.common

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The contract every busy button in the app depends on.
 *
 * [PrimaryButton] and [SecondaryButton] take a `loading` flag that swaps the label for a spinner
 * and stops the button responding. That is the right visual behaviour -- a changed word on a dead
 * button tells the student nothing -- but drawing a spinner *in place of* the label left the
 * button with no accessible name at all: TalkBack announced "disabled button" and nothing else,
 * so a screen-reader user could not tell which of the buttons on the screen had gone busy. This
 * is the regression test for that defect, and it is deliberately at the button rather than per
 * screen, because all three screens whose instrumented tests caught it share this one component.
 *
 * A busy button must therefore: keep its name, stop responding, say it is working, and -- when it
 * is not busy -- carry its name exactly once, so the label is not announced twice over.
 */
@RunWith(AndroidJUnit4::class)
class LoadingButtonSemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val indeterminate = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo,
        ProgressBarRangeInfo.Indeterminate,
    )

    private val unnamed = SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription)

    /**
     * Asserted on the unmerged tree deliberately. Whether an indeterminate progress range merges
     * up into the button's own node is Compose's merge policy to decide, and this test is about
     * the spinner being on screen, not about where the policy files it.
     */
    private fun assertSpinnerIsShown() {
        composeRule.onNode(indeterminate, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aBusyPrimaryButtonKeepsItsNameStopsRespondingAndSaysItIsWorking() {
        var taps = 0
        composeRule.setContent {
            AiPlacementOsTheme {
                PrimaryButton(text = LABEL, onClick = { taps++ }, loading = true)
            }
        }

        val button = composeRule.onNodeWithContentDescription(LABEL)
        button.assertIsDisplayed().assertIsNotEnabled()
        assertSpinnerIsShown()
        // The spinner has replaced the label, so there is no text node to find it by.
        composeRule.onNodeWithText(LABEL).assertDoesNotExist()

        button.performClick()

        assertEquals("a button that is already working must not fire again", 0, taps)
    }

    @Test
    fun aBusySecondaryButtonKeepsItsNameAndStopsResponding() {
        var taps = 0
        composeRule.setContent {
            AiPlacementOsTheme {
                SecondaryButton(text = LABEL, onClick = { taps++ }, loading = true)
            }
        }

        val button = composeRule.onNodeWithContentDescription(LABEL)
        button.assertIsDisplayed().assertIsNotEnabled()
        assertSpinnerIsShown()
        composeRule.onNodeWithText(LABEL).assertDoesNotExist()

        button.performClick()

        assertEquals(0, taps)
    }

    @Test
    fun anIdleButtonIsNamedByItsLabelAloneAndNotTwice() {
        // Without this, the obvious fix -- always setting a content description -- would make
        // TalkBack read every button in the app twice.
        composeRule.setContent {
            AiPlacementOsTheme {
                PrimaryButton(text = LABEL, onClick = {})
            }
        }

        composeRule.onNodeWithText(LABEL).assertIsDisplayed().assertIsEnabled().assert(unnamed)
    }

    @Test
    fun aButtonDisabledForAnyOtherReasonKeepsItsLabelOnScreen() {
        // `loading` is the only state that hides the label. An ordinary disabled button -- a
        // submit with nothing filled in yet -- still has to show what it would do.
        composeRule.setContent {
            AiPlacementOsTheme {
                PrimaryButton(text = LABEL, onClick = {}, enabled = false)
            }
        }

        composeRule.onNodeWithText(LABEL).assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(LABEL).assertDoesNotExist()
    }

    private companion object {
        const val LABEL = "Add to my applications"
    }
}
