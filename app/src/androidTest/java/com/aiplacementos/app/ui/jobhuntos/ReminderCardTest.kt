package com.aiplacementos.app.ui.jobhuntos

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.ui.theme.AiPlacementOsTheme
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A reminder card, rendered.
 *
 * Overdue is the server's verdict, computed when the list was read, so a phone with a wrong clock
 * cannot call a reminder late. Finished reminders keep their history but offer nothing to do.
 */
@RunWith(AndroidJUnit4::class)
class ReminderCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun show(reminder: ApplicationReminderDto, busy: Boolean = false, withDelete: Boolean = false) {
        composeRule.setContent {
            AiPlacementOsTheme {
                ReminderCard(
                    reminder = reminder,
                    busy = busy,
                    onComplete = { taps += "complete" },
                    onSnooze = { taps += "snooze" },
                    onEdit = { taps += "edit" },
                    onCancel = { taps += "cancel" },
                    onDelete = if (withDelete) ({ taps += "delete" }) else null,
                )
            }
        }
    }

    private fun button(label: String) = composeRule.onNode(hasText(label) and hasClickAction())

    @Test
    fun theServersOverdueFlagIsWhatMarksAReminderLate() {
        show(JobHuntOsSamples.reminder(dueAt = Instant.now().minus(Duration.ofHours(3)), isOverdue = true))

        composeRule.onNodeWithText("Overdue").assertExists()
    }

    @Test
    fun theDeviceClockAloneNeverCallsAReminderOverdue() {
        // Due time already behind this phone's clock, but the server did not call it overdue.
        show(JobHuntOsSamples.reminder(dueAt = Instant.now().minus(Duration.ofMinutes(5)), isOverdue = false))

        composeRule.onNodeWithText("Overdue").assertDoesNotExist()
        composeRule.onNodeWithText("Scheduled").assertExists()
    }

    @Test
    fun anActiveReminderOffersEveryLifecycleAction() {
        show(JobHuntOsSamples.reminder())

        button("Done").performClick()
        button("Snooze").performClick()
        button("Edit").performClick()
        button("Cancel reminder").performClick()

        assertEquals(listOf("complete", "snooze", "edit", "cancel"), taps)
    }

    @Test
    fun aFinishedReminderKeepsItsRecordButOffersNothingToDo() {
        show(JobHuntOsSamples.reminder(status = "completed"), withDelete = true)

        // "Done" is still on the card, as its status pill, but not as something to tap.
        composeRule.onNodeWithText("Done").assertExists()
        button("Done").assertDoesNotExist()
        button("Snooze").assertDoesNotExist()
        button("Edit").assertDoesNotExist()
        button("Cancel reminder").assertDoesNotExist()
        composeRule.onNodeWithText("Was due", substring = true).assertExists()
        button("Delete").performClick()

        assertEquals(listOf("delete"), taps)
    }

    @Test
    fun whileAnActionIsInFlightTheButtonsCannotBeTappedAgain() {
        show(JobHuntOsSamples.reminder(), busy = true)

        button("Done").assertIsNotEnabled()
        button("Snooze").assertIsNotEnabled()
        button("Cancel reminder").assertIsNotEnabled()
    }
}
