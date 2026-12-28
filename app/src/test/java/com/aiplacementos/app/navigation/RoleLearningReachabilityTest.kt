package com.aiplacementos.app.navigation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Role-level learning resources are actually reachable.
 *
 * Same defect class as `CareerStrategyNavigationTest` and `ConversationHistoryReachabilityTest`,
 * and this is the case that proves the guard was worth writing. Everything about role-level
 * learning already worked: `GET /learning/roles/{id}/resources` served it, `LearningScope.Role`
 * consumed it, `LearningResourcesScreen` rendered it including the honest "Not covered yet" list,
 * `Screen.LearningResourcesForRole` declared the pattern, `learningRoleResourcesRoute` built the
 * route, NavGraph registered the destination, and `LearningNavigationTest` asserted the builder
 * and the pattern agreed. All of it passed. And no file in the entire app ever called
 * `learningRoleResourcesRoute`, so no student could open any of it.
 *
 * "My Learning" meanwhile told the student that resources opened "from a skill, a role or a
 * roadmap task" appear there -- a promise the app could not keep.
 *
 * A route builder nothing calls is the shape of that bug, so that is what these guards check.
 */
class RoleLearningReachabilityTest {

    // ------------------------------------------------------- the route is still well-formed

    @Test
    fun `the role route builder produces a path the graph pattern accepts`() {
        val built = learningRoleResourcesRoute(14)
        val pattern = Screen.LearningResourcesForRole.route

        assertEquals("learning/roles/14/resources", built)
        assertEquals(fill(pattern, "roleId" to "14"), built)
        assertEquals(
            "segment count must match the pattern",
            pattern.split("/").size,
            built.split("/").size,
        )
    }

    @Test
    fun `the role id is the only placeholder in the route`() {
        val placeholders = Regex("""\{(\w+)}""")
            .findAll(Screen.LearningResourcesForRole.route)
            .map { it.groupValues[1] }
            .toList()

        assertEquals(listOf("roleId"), placeholders)
    }

    // ------------------------------------------------------- something actually navigates to it

    @Test
    fun `some screen navigates to the role learning route`() {
        val graph = source("navigation/NavGraph.kt")

        assertTrue(
            "nothing navigates to learningRoleResourcesRoute -- the role learning screen is " +
                "registered but unreachable, which is the defect this file exists to catch",
            graph.contains("learningRoleResourcesRoute("),
        )
        // The failure mode this forbids: a hand-built path that the pattern later outgrows.
        assertFalse(
            "a hand-built role path would drift from the pattern",
            graph.contains("navigate(\"learning/roles/"),
        )
    }

    @Test
    fun `the destination is registered and reads the argument it declares`() {
        val graph = source("navigation/NavGraph.kt")

        assertTrue(graph.contains("Screen.LearningResourcesForRole.route"))
        assertTrue(
            "NavGraph must declare roleId as an Int argument",
            graph.contains("navArgument(\"roleId\") { type = NavType.IntType }"),
        )
        assertTrue(
            "NavGraph must read the argument it declared",
            graph.contains("getInt(\"roleId\")"),
        )
        assertTrue(
            "the destination must open the role scope, not the skill scope",
            graph.contains("LearningScope.Role("),
        )
    }

    // ------------------------------------------------------- Profile is the way in

    @Test
    fun `Profile offers the way in and hands the role id back`() {
        val profile = source("ui/profile/ProfileScreen.kt")

        assertTrue(
            "Profile must offer a control that opens the role's learning resources",
            profile.contains("See learning for this role"),
        )
        assertTrue(
            "the control must report the role id to its caller",
            profile.contains("onOpenRoleLearning(targetRoleId)"),
        )
    }

    @Test
    fun `the graph connects Profile's callback to the route builder`() {
        val graph = source("navigation/NavGraph.kt")

        // Both halves in one place: the callback Profile exposes, and the navigation it causes.
        // Either one alone leaves a button that goes nowhere.
        val wiring = graph.substringAfter("onOpenRoleLearning = {", "")
        assertTrue(
            "NavGraph must pass an onOpenRoleLearning callback to ProfileScreen",
            wiring.isNotEmpty(),
        )
        assertTrue(
            "the callback must navigate using the route builder",
            wiring.substringBefore("}").contains("learningRoleResourcesRoute("),
        )
    }

    @Test
    fun `the way in is offered only for a role that has an id`() {
        val profile = source("ui/profile/ProfileScreen.kt")

        // A custom typed role has no catalogue id, so there is nothing to look requirements up
        // by. Navigating with a placeholder id would ask the server about a different role.
        val guard = profile.substringAfter("val targetRoleId = profile.targetRoleId", "")
        assertTrue(
            "the control must be guarded on a non-null target role id",
            guard.isNotEmpty() && guard.trimStart().startsWith("if (targetRoleId != null)"),
        )
    }

    // ------------------------------------------------------------------------------- helpers

    /** What NavGraph does with a registered pattern, mirrored: substitute the argument. */
    private fun fill(pattern: String, vararg args: Pair<String, String>): String {
        var filled = pattern
        args.forEach { (name, value) -> filled = filled.replace("{$name}", value) }
        return filled
    }

    private fun source(relative: String): String {
        val base = "src/main/java/com/aiplacementos/app/"
        val found = listOf(
            File(base + relative),
            File("app/" + base + relative),
            File("../app/" + base + relative),
        ).firstOrNull { it.isFile }
            ?: error("could not read $relative from " + File(".").absolutePath)
        return found.readText()
    }
}
