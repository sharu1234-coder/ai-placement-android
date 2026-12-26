package com.aiplacementos.app.ui.jobhuntos

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aiplacementos.app.data.remote.ApplicationInterviewDto
import com.aiplacementos.app.data.remote.ApplicationReminderDto
import com.aiplacementos.app.data.remote.JobHuntTime
import com.aiplacementos.app.domain.model.ApplicationStatus
import com.aiplacementos.app.domain.model.InterviewMode
import com.aiplacementos.app.domain.model.InterviewOutcome
import com.aiplacementos.app.domain.model.InterviewType
import com.aiplacementos.app.domain.model.ReminderKind
import com.aiplacementos.app.domain.model.ReminderStatus
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.IconChip
import com.aiplacementos.app.ui.common.StatusPill
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.accentCyanColor
import com.aiplacementos.app.ui.theme.successColor
import com.aiplacementos.app.ui.theme.warningColor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The colour a status is drawn in: progress is the brand colour, interviews cyan, an offer
 * green, a closed application muted -- so a list of pills reads as a pipeline at a glance. */
@Composable
fun applicationStatusColor(status: String): Color = when (status) {
    ApplicationStatus.OFFER -> successColor()
    ApplicationStatus.INTERVIEW, ApplicationStatus.ASSESSMENT -> accentCyanColor()
    ApplicationStatus.APPLIED -> MaterialTheme.colorScheme.primary
    ApplicationStatus.REJECTED -> MaterialTheme.colorScheme.error
    ApplicationStatus.WITHDRAWN -> MaterialTheme.colorScheme.outline
    ApplicationStatus.ON_HOLD -> warningColor()
    else -> MaterialTheme.colorScheme.secondary
}

@Composable
fun ApplicationStatusPill(status: String, modifier: Modifier = Modifier) {
    StatusPill(label = ApplicationStatus.label(status), color = applicationStatusColor(status), modifier = modifier)
}

@Composable
fun PriorityPill(priority: String, modifier: Modifier = Modifier) {
    val (label, color) = when (priority) {
        "high" -> "High priority" to MaterialTheme.colorScheme.error
        "medium" -> "Medium" to warningColor()
        else -> "Low" to MaterialTheme.colorScheme.secondary
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

/**
 * One reminder, with what can be done to it. The overdue state comes from the server
 * ([ApplicationReminderDto.isOverdue], computed at read time) rather than from this device's
 * clock, so a phone with a wrong clock cannot call a reminder late that is not.
 */
@Composable
fun ReminderCard(
    reminder: ApplicationReminderDto,
    modifier: Modifier = Modifier,
    now: Instant = Instant.now(),
    busy: Boolean = false,
    showApplication: Boolean = true,
    onOpen: (() -> Unit)? = null,
    onComplete: (() -> Unit)? = null,
    onSnooze: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val due = JobHuntTime.parse(reminder.effectiveDueAt ?: reminder.dueAt)
    val tint = when {
        !reminder.isActive -> MaterialTheme.colorScheme.outline
        reminder.isOverdue -> MaterialTheme.colorScheme.error
        reminder.status == ReminderStatus.SNOOZED -> warningColor()
        else -> MaterialTheme.colorScheme.primary
    }
    AppCard(modifier = modifier.fillMaxWidth().cardClickable(onOpen, CardDefaults.shape)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(
                    icon = if (reminder.status == ReminderStatus.SNOOZED) Icons.Filled.Snooze else Icons.Filled.AlarmOn,
                    tint = tint,
                    size = 36.dp,
                )
                Spacer(Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showApplication) {
                        Text(
                            text = "${reminder.application.roleTitle} · ${reminder.application.companyName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                StatusPill(
                    label = when {
                        reminder.isActive && reminder.isOverdue -> "Overdue"
                        else -> ReminderStatus.label(reminder.status)
                    },
                    color = tint,
                )
            }
            if (due != null) {
                val whenText = if (reminder.isActive) {
                    "${JobHuntOsFormat.dateTime(due, now = now)} · ${JobHuntOsFormat.relative(due, now)}"
                } else {
                    "Was due ${JobHuntOsFormat.dateTime(due, now = now)}"
                }
                Text(
                    text = "${ReminderKind.label(reminder.kind)} · $whenText",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (reminder.isActive && reminder.isOverdue) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            reminder.notes?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            val actions = listOfNotNull(
                onComplete?.takeIf { reminder.isActive }?.let { "Done" to it },
                onSnooze?.takeIf { reminder.isActive }?.let { "Snooze" to it },
                onEdit?.takeIf { reminder.isActive }?.let { "Edit" to it },
                onCancel?.takeIf { reminder.isActive }?.let { "Cancel reminder" to it },
                onDelete?.let { "Delete" to it },
            )
            if (actions.isNotEmpty()) {
                ActionRow(actions = actions, enabled = !busy)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionRow(actions: List<Pair<String, () -> Unit>>, enabled: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        actions.forEach { (label, action) ->
            TextButton(onClick = action, enabled = enabled) { Text(label) }
        }
    }
}

/** One interview round, as a card that opens it. */
@Composable
fun InterviewCard(
    interview: ApplicationInterviewDto,
    modifier: Modifier = Modifier,
    now: Instant = Instant.now(),
    showApplication: Boolean = true,
    onClick: () -> Unit,
) {
    val start = JobHuntTime.parse(interview.scheduledAt)
    val outcomeColor = when (interview.outcome) {
        InterviewOutcome.PASSED -> successColor()
        InterviewOutcome.FAILED, InterviewOutcome.NO_SHOW -> MaterialTheme.colorScheme.error
        InterviewOutcome.CANCELLED -> MaterialTheme.colorScheme.outline
        else -> accentCyanColor()
    }
    AppCard(modifier = modifier.fillMaxWidth().cardClickable(onClick, CardDefaults.shape)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconChip(icon = Icons.Filled.Event, tint = outcomeColor, size = 36.dp)
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Round ${interview.round} · ${InterviewType.label(interview.interviewType)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (showApplication) {
                    Text(
                        text = "${interview.application.roleTitle} · ${interview.application.companyName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = buildString {
                        append(start?.let { JobHuntOsFormat.dateTime(it, now = now) } ?: "Not scheduled yet")
                        append(" · ")
                        append(InterviewMode.label(interview.mode))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(label = InterviewOutcome.label(interview.outcome), color = outcomeColor)
        }
    }
}

/** Makes a whole card the tap target, clipped to the card's shape so the ripple follows its
 * corners. A null [onClick] leaves the card inert. */
fun Modifier.cardClickable(onClick: (() -> Unit)?, shape: Shape): Modifier =
    if (onClick == null) this else this.clip(shape).clickable(role = Role.Button, onClick = onClick)

/** A snooze the student picked: a span from now, or a wall-clock moment. */
sealed interface SnoozeChoice {
    data class Minutes(val minutes: Int) : SnoozeChoice
    data class Until(val instant: Instant) : SnoozeChoice
}

/** The snooze options, resolved against [now] in [zone]. "Tomorrow morning" is 9:00 in the
 * student's own zone, whatever the offset is tomorrow. */
fun snoozeOptions(now: Instant, zone: ZoneId): List<Pair<String, SnoozeChoice>> {
    val tomorrowMorning = JobHuntTime.fromLocal(now.atZone(zone).toLocalDate().plusDays(1), LocalTime.of(9, 0), zone)
    return listOf(
        "1 hour" to SnoozeChoice.Minutes(60),
        "3 hours" to SnoozeChoice.Minutes(180),
        "Tomorrow, ${JobHuntOsFormat.time(tomorrowMorning, zone)}" to SnoozeChoice.Until(tomorrowMorning),
        "1 week" to SnoozeChoice.Minutes(7 * 24 * 60),
    )
}

@Composable
fun SnoozeDialog(onSnooze: (SnoozeChoice) -> Unit, onDismiss: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    val options = remember { snoozeOptions(Instant.now(), zone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Snooze, contentDescription = null) },
        title = { Text("Snooze until…") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                options.forEach { (label, choice) ->
                    OutlinedButton(onClick = { onSnooze(choice) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * A date-and-time field in the student's own zone: a date picker, then a time picker.
 *
 * The material date picker works in UTC-midnight millis for the *date* it shows, so the picked
 * date is read back in UTC on purpose -- reading it in the device zone would move it a day for
 * anyone west of Greenwich. The wall-clock time is then attached in the device zone by
 * [JobHuntTime.fromLocal], which is where DST is resolved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimeField(
    label: String,
    value: Instant?,
    onChange: (Instant) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Pick a date and time",
) {
    val zone = remember { ZoneId.systemDefault() }
    val context = LocalContext.current
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickedDate by rememberSaveable { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(
            onClick = { pickingDate = true },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$label: ${value?.let { JobHuntOsFormat.dateTime(it, zone) } ?: "not set"}" },
        ) {
            Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = value?.let { JobHuntOsFormat.dateTime(it, zone) } ?: placeholder,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (pickingDate) {
        val initial = (value ?: Instant.now()).atZone(zone).toLocalDate()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let { millis ->
                            pickedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        pickingDate = false
                    },
                    enabled = dateState.selectedDateMillis != null,
                ) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = dateState)
        }
    }

    pickedDate?.let { isoDate ->
        val date = LocalDate.parse(isoDate)
        val initialTime = value?.atZone(zone)?.toLocalTime() ?: LocalTime.of(9, 0)
        val timeState = rememberTimePickerState(
            initialHour = initialTime.hour,
            initialMinute = initialTime.minute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        AlertDialog(
            onDismissRequest = { pickedDate = null },
            icon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
            title = { Text(JobHuntOsFormat.day(date, LocalDate.now(zone))) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    onChange(JobHuntTime.fromLocal(date, LocalTime.of(timeState.hour, timeState.minute), zone))
                    pickedDate = null
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { pickedDate = null }) { Text("Cancel") } },
        )
    }
}

/** A labelled single choice drawn as chips -- for the short, fixed vocabularies (status,
 * kind, interview type, mode). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceChips(
    label: String,
    options: List<String>,
    selected: String?,
    labelFor: (String) -> String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(labelFor(option)) },
                    enabled = enabled,
                )
            }
        }
    }
}

/** A refusal shown in place, under the thing that was refused. */
@Composable
fun InlineError(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.semantics { contentDescription = "Error: $message" },
    )
}
