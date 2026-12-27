package com.aiplacementos.app.ui.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.LearningResourceDto
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.PrimaryButton
import com.aiplacementos.app.ui.common.SecondaryButton
import com.aiplacementos.app.ui.common.StatusPill
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.successColor
import com.aiplacementos.app.ui.theme.warningColor

/**
 * One resource, as a student reads it.
 *
 * The card states how the resource was checked in words rather than implying it with a tick,
 * and it carries no completion percentage -- the two things the whole milestone turns on. The
 * open action is a plain hand-off to the publisher's own page: this app never mirrors, proxies
 * or reproduces somebody else's content.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningResourceCard(
    resource: LearningResourceDto,
    reasons: List<String>,
    progress: LearningProgressDto?,
    isBusy: Boolean,
    onOpen: () -> Unit,
    onSetProgress: (String) -> Unit,
    modifier: Modifier = Modifier,
    basis: String? = null,
) {
    val verification = verificationLabel(resource.verificationStatus, resource.lastVerifiedAt)
    // A row the maintainers have taken out of service is rendered as read-only rather than
    // hidden: the student may have progress on it, and silently dropping it would lose that.
    val isOffered = resource.verificationStatus != VERIFICATION_INACTIVE

    AppCard(modifier = modifier.fillMaxWidth()) {
        Text(
            text = resource.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = resource.provider,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )

        Text(
            text = resourceMetaLine(
                resourceType = resource.resourceType,
                difficulty = resource.difficulty,
                estimatedMinutes = resource.estimatedMinutes,
                pricing = resource.pricing,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatusPill(
                label = verification.word,
                // Checked means checked; reviewed-but-unopened is deliberately the cautious
                // colour, so the stronger tint is never spent on the weaker claim.
                color = when (resource.verificationStatus) {
                    VERIFICATION_LINK_CHECKED -> successColor()
                    VERIFICATION_INACTIVE -> MaterialTheme.colorScheme.error
                    else -> warningColor()
                },
            )
            if (resource.isOfficialSource) {
                StatusPill(label = "Official docs", color = MaterialTheme.colorScheme.primary)
            }
            progress?.let {
                StatusPill(
                    label = progressStateLabel(it.state),
                    color = if (it.state == PROGRESS_COMPLETED) {
                        successColor()
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                )
            }
        }

        Text(
            text = verification.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )

        resource.description?.takeIf { it.isNotBlank() }?.let { description ->
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }

        basis?.let { basisLabel(it) }?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }

        if (reasons.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                reasons.forEach { reason ->
                    Text(
                        text = "\u2022 $reason",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (isOffered) {
            Spacer(modifier = Modifier.height(Spacing.md))
            // Deliberately never shows a spinner: by the time the open is being recorded the
            // student is already in their browser, and a spinner on a screen they have left
            // only confuses them when they come back.
            PrimaryButton(
                text = "Open resource",
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Opens ${resource.url} in your browser.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }

        // Progress is only ever what the student says it is. Opening the link above records
        // that it was opened; it does not mark anything finished, here or on the roadmap.
        val actions = progressActionsFrom(progress?.state)
        if (actions.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                actions.forEach { next ->
                    SecondaryButton(
                        text = progressActionLabel(next),
                        onClick = { onSetProgress(next) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (isBusy) {
                    Text(
                        text = "Saving\u2026",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
