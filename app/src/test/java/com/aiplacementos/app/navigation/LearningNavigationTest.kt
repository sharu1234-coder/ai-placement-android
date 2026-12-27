package com.aiplacementos.app.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * That the learning screens are actually reachable, and that a skill name survives the trip.
 *
 * The precedent for this file is CareerStrategyNavigationTest, which exists because a fully
 * tested feature was invisible: the function worked, had passing tests, and nothing navigated to
 * it. What makes a feature reachable is a contract between two files -- Screen.kt builds the
 * route, NavGraph.kt registers a pattern it must match -- and renaming one without the other
 * leaves a button that silently goes nowhere.
 *
 * The skill route carries a second risk on top of that. "HTML/CSS" and "CI/CD" are real curated
 * skill names and "LangChain / LlamaIndex" is a real generated one, and a slash is the one
 * character that can quietly destroy a route: as a path segment it is read as a separator, and
 * through the wrong encoder a space comes back as a plus sign. Both would send the student to a
 * screen that searched for the wrong thing, or for nothing.
 */
class LearningNavigationTest {

    /** What NavGraph does with a registered pattern, mirrored: substitute the argument. */
    private fun fill(pattern: String, vararg args: Pair<String, String>): String {
        var filled = pattern
        args.forEach { (name, value) -> filled = filled.replace("{$name}", value) }
        return filled
    }

    /** What Navigation does to a query value on the way in, mirrored: percent-decode it. */
    private fun decode(value: String): String = java.net.URLDecoder.decode(value, "UTF-8")

    private fun skillFromRoute(route: String): String =
        decode(route.substringAfter("?skill="))

    // -- the route/pattern contract ---------------------------------------------------------

    @Test
    fun `the role route a caller builds matches the pattern NavGraph registers`() {
        assertEquals(
            fill(Screen.LearningResourcesForRole.route, "roleId" to "8"),
            learningRoleResourcesRoute(8),
        )
    }

    @Test
    fun `the task route a caller builds matches the pattern NavGraph registers`() {
        assertEquals(
            fill(Screen.LearningResourcesForTask.route, "taskId" to "31"),
            learningTaskResourcesRoute(31),
        )
    }

    @Test
    fun `the skill route keeps the path the registered pattern declares`() {
        val built = learningSkillResourcesRoute("SQL")

        // The skill is a query parameter, so only the path before "?" has to match the pattern's.
        assertEquals(
            Screen.LearningResourcesForSkill.route.substringBefore("?"),
            built.substringBefore("?"),
        )
        assertTrue(built.startsWith("learning/resources?skill="))
    }

    @Test
    fun `the resource detail route a caller builds matches the pattern NavGraph registers`() {
        assertEquals(
            fill(Screen.LearningResourceDetail.route, "resourceId" to "7"),
            learningResourceDetailRoute(7),
        )
    }

    @Test
    fun `the detail route and the skill route cannot be confused for one another`() {
        // Both begin "learning/resources". The detail route adds a path segment and the skill
        // route adds a query, so Navigation matches each unambiguously -- but a change that
        // made the skill a path segment would collide with this id, which is worth pinning.
        assertFalse(learningResourceDetailRoute(7).contains("?"))
        assertTrue(learningSkillResourcesRoute("SQL").contains("?"))
    }

    @Test
    fun `ids survive into their routes and different ids differ`() {
        assertTrue(learningRoleResourcesRoute(512).contains("512"))
        assertTrue(learningTaskResourcesRoute(77).contains("77"))
        assertNotEquals(learningRoleResourcesRoute(1), learningRoleResourcesRoute(2))
        assertNotEquals(learningTaskResourcesRoute(1), learningTaskResourcesRoute(2))
    }

    // -- skill names ---------------------------------------------------------------------

    @Test
    fun `a skill name with a slash round-trips unchanged`() {
        val route = learningSkillResourcesRoute("HTML/CSS")

        // Encoded, so the slash cannot be read as a path separator...
        assertTrue(route.contains("%2F"))
        assertFalse(route.contains("skill=HTML/CSS"))
        // ...and decoded back to exactly what the caller asked for.
        assertEquals("HTML/CSS", skillFromRoute(route))
    }

    @Test
    fun `CI-CD, the other slashed canonical skill, round-trips too`() {
        assertEquals("CI/CD", skillFromRoute(learningSkillResourcesRoute("CI/CD")))
    }

    @Test
    fun `a generated skill name with spaces around a slash survives intact`() {
        val route = learningSkillResourcesRoute("LangChain / LlamaIndex")

        // The specific trap: a "+" here would reach the server as a literal plus sign, because
        // Navigation's decoder does not read it as a space.
        assertFalse(route.contains("+"))
        assertTrue(route.contains("%20"))
        assertEquals("LangChain / LlamaIndex", skillFromRoute(route))
    }

    @Test
    fun `a skill name with parentheses survives, as Databases (SQL) must`() {
        assertEquals("Databases (SQL)", skillFromRoute(learningSkillResourcesRoute("Databases (SQL)")))
    }

    @Test
    fun `a skill name with characters that are route syntax survives`() {
        // "&", "?" and "=" would otherwise be read as more query parameters.
        val skill = "C++ & Data Structures?"
        assertEquals(skill, skillFromRoute(learningSkillResourcesRoute(skill)))
    }

    @Test
    fun `a non-ASCII skill name is encoded as UTF-8 rather than mangled`() {
        assertEquals("Diseño UX", skillFromRoute(learningSkillResourcesRoute("Diseño UX")))
    }

    @Test
    fun `an unreserved name is left alone, so the common route stays readable`() {
        assertEquals("learning/resources?skill=SQL", learningSkillResourcesRoute("SQL"))
    }

    @Test
    fun `two different skills never build the same route`() {
        assertNotEquals(
            learningSkillResourcesRoute("HTML/CSS"),
            learningSkillResourcesRoute("HTML CSS"),
        )
    }

    // -- the encoder itself ------------------------------------------------------------------

    @Test
    fun `the encoder writes a space as percent-20 and never as a plus`() {
        assertEquals("a%20b", encodeRouteValue("a b"))
        assertFalse(encodeRouteValue("a b").contains("+"))
    }

    @Test
    fun `the encoder leaves the unreserved set untouched`() {
        val unreserved = "ABCXYZabcxyz0189-_.~"
        assertEquals(unreserved, encodeRouteValue(unreserved))
    }

    @Test
    fun `the encoder percent-encodes every reserved character it meets`() {
        assertEquals("%2F", encodeRouteValue("/"))
        assertEquals("%3F", encodeRouteValue("?"))
        assertEquals("%26", encodeRouteValue("&"))
        assertEquals("%3D", encodeRouteValue("="))
        assertEquals("%23", encodeRouteValue("#"))
    }

    @Test
    fun `the encoder handles an empty name without producing a broken route`() {
        assertEquals("", encodeRouteValue(""))
        assertEquals("learning/resources?skill=", learningSkillResourcesRoute(""))
    }

    // -- the destination table ------------------------------------------------------------

    @Test
    fun `a learning destination from the server lands on the learning activity screen`() {
        assertEquals(Screen.LearningActivity.route, careerStrategyDestinationRoute("learning"))
    }

    @Test
    fun `an unknown destination still falls back to Career Strategy, as it always did`() {
        assertEquals(Screen.CareerStrategy.route, careerStrategyDestinationRoute("not_a_destination"))
    }

    @Test
    fun `the existing destinations are unchanged by the learning addition`() {
        assertEquals(Screen.Roadmap.route, careerStrategyDestinationRoute("roadmap"))
        assertEquals(Screen.Practice.route, careerStrategyDestinationRoute("practice"))
        assertEquals(Screen.SkillPassport.route, careerStrategyDestinationRoute("skill_passport"))
        assertEquals(Screen.CareerPathHome.route, careerStrategyDestinationRoute("career_path"))
    }

    // -- route shapes -----------------------------------------------------------------------

    @Test
    fun `the five learning routes are distinct from one another`() {
        val routes = listOf(
            Screen.LearningResourcesForSkill.route,
            Screen.LearningResourcesForRole.route,
            Screen.LearningResourcesForTask.route,
            Screen.LearningResourceDetail.route,
            Screen.LearningActivity.route,
        )
        assertEquals(routes.size, routes.toSet().size)
    }

    @Test
    fun `the skill route does not put the skill in a path segment`() {
        // The whole reason this parameter is in the query string. A "{skill}" path segment would
        // never match a name containing a slash, so the destination could not be reached at all.
        val pattern = Screen.LearningResourcesForSkill.route
        assertFalse(pattern.substringBefore("?").contains("{skill}"))
        assertTrue(pattern.contains("?skill={skill}"))
    }
}
