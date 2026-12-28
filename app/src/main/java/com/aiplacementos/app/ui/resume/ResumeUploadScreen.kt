package com.aiplacementos.app.ui.resume

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aiplacementos.app.ui.common.AppCard
import com.aiplacementos.app.ui.common.ErrorState
import com.aiplacementos.app.ui.common.LoadingState
import com.aiplacementos.app.ui.common.PrimaryButton
import com.aiplacementos.app.ui.common.ScreenHeader
import com.aiplacementos.app.ui.common.SecondaryButton
import com.aiplacementos.app.ui.common.StatusPill
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.networkModule
import com.aiplacementos.app.ui.theme.Spacing
import com.aiplacementos.app.ui.theme.successColor
import com.aiplacementos.app.ui.theme.warningColor

/**
 * @param header replaces the default [ScreenHeader] when this screen is shown as a step inside
 *   another flow. Onboarding passes an [com.aiplacementos.app.ui.onboarding.OnboardingHeader]
 *   so the "Step N of 7" indicator does not disappear at the one step that asks for a CV; the
 *   standalone screen passes nothing and keeps its own header. A slot rather than a boolean
 *   flag, so this screen never has to know which flow is hosting it.
 */
@Composable
fun ResumeUploadScreen(
    onUploaded: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val network = networkModule()
    val viewModel: ResumeUploadViewModel = viewModel(
        factory = viewModelFactory { initializer { ResumeUploadViewModel(network.resumeRepository) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedName = queryDisplayName(context.contentResolver, uri) ?: "resume.pdf"
            // A failed upload must not be a permanent dead end -- picking a different file
            // (or the same one again) needs to bring back the normal Upload button rather
            // than leaving the old Error card showing forever.
            if (state is UiState.Error) viewModel.reset()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // The parsed-result block that appears after a successful upload is taller than
            // a short handset, and without a scroll its Continue button cannot be reached.
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (header != null) {
            header()
        } else {
            ScreenHeader(
                title = "Upload your resume",
                subtitle = "PDF only, max 10MB. We only use what is actually in your resume -- " +
                    "nothing is invented.",
            )
        }

        SecondaryButton(
            text = selectedName ?: "Choose PDF",
            onClick = { pickFile.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth(),
        )

        when (val current = state) {
            is UiState.Loading -> LoadingState()
            is UiState.Error -> ErrorState(
                message = current.message,
                onRetry = selectedUri?.let { uri ->
                    { viewModel.upload(context.contentResolver, uri, selectedName ?: "resume.pdf") }
                },
            )
            is UiState.Success<ResumeUploadResult> -> ResumeResult(
                result = current.data,
                onContinue = onUploaded,
                onRetry = selectedUri?.let { uri ->
                    { viewModel.upload(context.contentResolver, uri, selectedName ?: "resume.pdf") }
                },
            )
            is UiState.Empty -> PrimaryButton(
                text = "Upload",
                onClick = {
                    val uri = selectedUri
                    if (uri != null) {
                        viewModel.upload(context.contentResolver, uri, selectedName ?: "resume.pdf")
                    }
                },
                enabled = selectedUri != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The upload's outcome, in four genuinely different shapes.
 *
 * This used to be two: analysis, or "we couldn't analyze it automatically". Once the parse moved
 * off the request, the second branch became what *every* successful upload rendered -- the
 * analysis is legitimately absent for a minute or two, and the screen was calling that a
 * failure. The states are distinct now because they are distinct situations, and a student who
 * is told the wrong one either re-uploads a resume that was fine or waits for one that is not
 * coming.
 *
 * Continuing is always allowed. The resume is stored the moment the upload is accepted, so
 * nothing here is a gate -- the parse only decides how much the next screen already knows.
 */
@Composable
private fun ResumeResult(
    result: ResumeUploadResult,
    onContinue: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val analysis = result.analysis
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A label as well as a colour: nothing on this screen is communicated by colour
                // alone.
                StatusPill(label = parseStateLabel(result.state), color = parseStateColor(result.state))
            }
            Text(text = result.detail, style = MaterialTheme.typography.bodyMedium)
        }

        if (result.state == PARSE_PROCESSING) {
            // A real indeterminate spinner, not a percentage: the work is one model call and
            // there is no fraction of it to report.
            LoadingState()
        }

        if (analysis != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "ATS score: ${analysis.atsScore.toInt()}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Skills: ${analysis.skills.joinToString().ifEmpty { "none detected" }}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (analysis.weakSections.isNotEmpty()) {
                    Text(
                        text = "To improve: ${analysis.weakSections.joinToString()}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        if (result.canRetry && onRetry != null) {
            SecondaryButton(
                text = "Try uploading again",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        PrimaryButton(text = "Continue", onClick = onContinue, modifier = Modifier.fillMaxWidth())
    }
}

/** Composable because the app's semantic tokens are. Paired with [parseStateLabel] so the pill
 * never carries colour without a word -- a student who cannot distinguish amber from green must
 * still be able to tell "not confirmed" from "analyzed". */
@Composable
private fun parseStateColor(state: String): Color = when (state) {
    PARSE_COMPLETED -> successColor()
    PARSE_FAILED -> MaterialTheme.colorScheme.error
    else -> warningColor()  // processing, unconfirmed
}

/** Shared with the view model's vocabulary; `internal` so the label mapping is testable without
 * a Compose test, which this module has no harness for. */
internal fun parseStateLabel(state: String): String = when (state) {
    PARSE_COMPLETED -> "Analyzed"
    PARSE_FAILED -> "Couldn't read it"
    PARSE_UNCONFIRMED -> "Not confirmed"
    else -> "Reading"
}

private fun queryDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex >= 0 && cursor.moveToFirst()) {
            return cursor.getString(nameIndex)
        }
    }
    return null
}
