package com.aiplacementos.app.ui.jobhunt

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The job-board tracker is called "Job Tracker", so it cannot be confused with the Job Hunt OS
 * applications.
 *
 * Before: the Job Hunt home tab and its screen said "My Applications", while the pipeline's
 * own tracker (manually logged applications with reminders and interview rounds) says
 * "Applications". Two trackers, one word. The tracker is not the saved list either -- it shows
 * listings moved to Applied or later and leaves the Saved stage to the "Saved Jobs" screen --
 * so "Saved Jobs" would have mislabelled it and collided with that screen. Source guards, as
 * in `AuthSurfaceContractTest`: the rule is about which words appear where.
 */
class JobTrackerLabelGuardTest {

    @Test
    fun `no screen calls the job-board tracker My Applications any more`() {
        val offenders = uiSources().filter { it.readText().contains("My Applications") }.map { it.name }
        assertEquals("'My Applications' is now 'Job Tracker'", emptyList<String>(), offenders)
    }

    @Test
    fun `the tab, the tracker's title and the job detail hint all say Job Tracker`() {
        assertTrue("tab", source("ui/jobhunt/JobHuntHomeScreen.kt").contains("Text(\"Job Tracker\")"))
        assertTrue(
            "tracker title",
            source("ui/jobhunt/SavedJobsScreen.kt").contains("if (trackerMode) \"Job Tracker\" else \"Saved Jobs\""),
        )
        assertTrue("job detail hint", source("ui/jobhunt/JobDetailScreen.kt").contains("in Job Tracker as it progresses"))
    }

    @Test
    fun `the names the rename must not collide with are unchanged`() {
        assertTrue("Saved Jobs screen", source("ui/jobhunt/SavedJobsScreen.kt").contains("\"Saved Jobs\""))
        assertTrue("Job Hunt OS list", source("ui/jobhuntos/ApplicationsListScreen.kt").contains("\"Applications\""))
        assertTrue("pipeline link", source("ui/jobhuntos/PipelineDashboardScreen.kt").contains("\"Applications\""))
    }

    private fun uiSources(): List<File> =
        sourceRoot().resolve("ui").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
            .also { require(it.isNotEmpty()) { "no UI sources found under " + sourceRoot().absolutePath } }

    private fun source(relative: String): String {
        val file = sourceRoot().resolve(relative)
        require(file.isFile) { "could not read " + file.absolutePath }
        return file.readText()
    }

    private fun sourceRoot(): File {
        val base = "src/main/java/com/aiplacementos/app"
        return listOf(File(base), File("app/" + base), File("../app/" + base))
            .firstOrNull { it.isDirectory }
            ?: error("could not locate the source root from " + File(".").absolutePath)
    }
}
