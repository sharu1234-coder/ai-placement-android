package com.aiplacementos.app.ui.learning

import com.aiplacementos.app.data.remote.LearningProgressDto
import com.aiplacementos.app.data.remote.LearningResourceDto
import com.aiplacementos.app.data.remote.LearningNextActionDto
import com.aiplacementos.app.data.remote.PlanRequirementDto
import com.aiplacementos.app.data.remote.ResourceRecommendationDto
import com.aiplacementos.app.data.remote.RoleLearningPlanDto
import com.aiplacementos.app.data.remote.SkillResourcesDto
import com.aiplacementos.app.data.remote.TaskResourcesDto
import com.aiplacementos.app.fakes.FakeLearningRepository
import com.aiplacementos.app.ui.common.UiState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The rules this screen must not break, stated as tests.
 *
 * Three of them carry the milestone:
 *
 *  - **Opening a resource never completes anything.** It records an access, and that is all.
 *    The ViewModel holds no roadmap repository at all, which is the structural half of the
 *    guarantee; these tests are the behavioural half.
 *  - **A skill name survives intact**, slashes included, from the caller to the repository.
 *    "HTML/CSS" and "CI/CD" are real curated skills and "LangChain / LlamaIndex" is a real
 *    generated one, so a client that sanitised the name would silently search for nothing.
 *  - **A failed action does not blank the screen.** Losing a readable list because one button
 *    failed is a worse outcome than the failed button.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LearningResourcesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeLearningRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun resource(
        id: Int = 1,
        skillName: String = "SQL",
        verificationStatus: String = VERIFICATION_CURATED,
    ) = LearningResourceDto(
        id = id,
        skillName = skillName,
        title = "Resource $id",
        provider = "Provider",
        url = "https://docs.example.org/$id",
        resourceType = TYPE_DOCUMENTATION,
        difficulty = "beginner",
        language = "en",
        estimatedMinutes = null,
        pricing = "free",
        description = null,
        verificationStatus = verificationStatus,
        lastVerifiedAt = null,
        isOfficialSource = true,
    )

    private fun recommendation(
        id: Int = 1,
        basis: String = BASIS_SKILL_ONLY,
        progress: LearningProgressDto? = null,
    ) = ResourceRecommendationDto(
        resource = resource(id = id),
        basis = basis,
        reasons = listOf("Covers SQL."),
        roleWeight = null,
        progress = progress,
    )

    private fun requirement(
        skillName: String = "SQL",
        weight: Double = 0.9,
        priority: String = PRIORITY_FOCUS_NOW,
        evidenceState: String = "claimed",
        resources: List<ResourceRecommendationDto> = emptyList(),
    ) = PlanRequirementDto(
        skillName = skillName,
        weight = weight,
        assessmentType = "sql",
        evidenceState = evidenceState,
        confidenceBand = "none",
        priority = priority,
        objective = "Write and tune $skillName queries against a real schema.",
        reasons = listOf("Role weights $skillName at $weight."),
        hasResources = resources.isNotEmpty(),
        resources = resources,
    )

    private fun plan(
        roleId: Int = 4,
        roleName: String = "Backend Developer",
        requirements: List<PlanRequirementDto> = emptyList(),
        unresourcedSkills: List<String> = emptyList(),
        insufficientData: Boolean = false,
        insufficientDataReason: String? = null,
        counts: Map<String, Int> = emptyMap(),
        nextAction: LearningNextActionDto = LearningNextActionDto(
            kind = NEXT_ACTION_NONE,
            reason = "Nothing outstanding.",
        ),
    ) = RoleLearningPlanDto(
        roleId = roleId,
        roleName = roleName,
        requirements = requirements,
        unresourcedSkills = unresourcedSkills,
        insufficientData = insufficientData,
        insufficientDataReason = insufficientDataReason,
        counts = counts,
        nextAction = nextAction,
    )

    private fun progress(
        state: String,
        completedAt: String? = null,
        roadmapTaskId: Int? = null,
    ) = LearningProgressDto(
        state = state,
        lastAccessedAt = "2026-12-26T10:00:00+00:00",
        completedAt = completedAt,
        roadmapTaskId = roadmapTaskId,
        updatedAt = "2026-12-26T10:00:00+00:00",
    )

    private fun skillBody(
        skill: String = "SQL",
        canonical: String = "SQL",
        recommendations: List<ResourceRecommendationDto> = listOf(recommendation()),
    ) = SkillResourcesDto(
        skillName = skill,
        canonicalName = canonical,
        insufficientData = recommendations.isEmpty(),
        recommendations = recommendations,
    )

    private fun viewModel(scope: LearningScope) = LearningResourcesViewModel(scope, repository)

    // -- loading, empty and error ---------------------------------------------------------

    @Test
    fun `the screen starts in loading before anything has arrived`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }

        val vm = viewModel(LearningScope.Skill("SQL"))

        assertTrue(vm.uiState.value is UiState.Loading)
        advanceUntilIdle()
        assertTrue(vm.uiState.value is UiState.Success)
    }

    @Test
    fun `a skill with nothing curated is empty, not an error`() = runTest(dispatcher) {
        repository.skillResult = { skillBody(recommendations = emptyList()) }

        val vm = viewModel(LearningScope.Skill("Labor Law Basics"))
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Empty)
    }

    @Test
    fun `a failure is an error with a retry that works`() = runTest(dispatcher) {
        var attempts = 0
        repository.skillResult = {
            attempts++
            if (attempts == 1) throw IOException("offline") else skillBody()
        }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value is UiState.Error)

        vm.load()
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Success)
        assertEquals(2, attempts)
    }

    @Test
    fun `retrying goes back through loading, so the student sees the attempt`() = runTest(dispatcher) {
        repository.skillResult = { throw IOException("offline") }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()

        vm.load()
        assertTrue(vm.uiState.value is UiState.Loading)
    }

    // -- the skill name ---------------------------------------------------------------------

    @Test
    fun `a skill name containing a slash reaches the repository unchanged`() = runTest(dispatcher) {
        repository.skillResult = { requested -> skillBody(skill = requested, canonical = requested) }

        viewModel(LearningScope.Skill("HTML/CSS"))
        advanceUntilIdle()

        assertEquals(listOf("HTML/CSS"), repository.requestedSkills)
    }

    @Test
    fun `a model-generated skill name with spaces and a slash is not sanitised`() = runTest(dispatcher) {
        repository.skillResult = { requested -> skillBody(skill = requested, canonical = requested) }

        viewModel(LearningScope.Skill("LangChain / LlamaIndex"))
        advanceUntilIdle()

        assertEquals(listOf("LangChain / LlamaIndex"), repository.requestedSkills)
    }

    @Test
    fun `an alias resolving to a different skill says which skill answered`() =
        runTest(dispatcher) {
            // M5.1's vocabulary resolves aliases, so the name a student arrived with and the
            // name that answered can genuinely differ. Saying so is what stops the screen
            // looking like it ignored the request.
            repository.skillResult = { skillBody(skill = "postgres", canonical = "PostgreSQL") }

            val vm = viewModel(LearningScope.Skill("postgres"))
            advanceUntilIdle()

            val data = (vm.uiState.value as UiState.Success).data
            assertEquals("PostgreSQL", data.title)
            assertNotNull(data.subtitle)
            assertTrue(data.subtitle!!.contains("postgres"))
        }

    @Test
    fun `a difference of capitalisation alone is not worth a line of explanation`() =
        runTest(dispatcher) {
            // "sql" and "SQL" are the same skill. A subtitle here would be noise on most of
            // the catalogue, since the vocabulary stores canonical capitalisation throughout.
            repository.skillResult = { skillBody(skill = "sql", canonical = "SQL") }

            val vm = viewModel(LearningScope.Skill("sql"))
            advanceUntilIdle()

            val data = (vm.uiState.value as UiState.Success).data
            assertEquals("SQL", data.title)
            assertNull(data.subtitle)
        }

    @Test
    fun `a skill the vocabulary knows by the same name gets no redundant subtitle`() =
        runTest(dispatcher) {
            repository.skillResult = { skillBody(skill = "SQL", canonical = "SQL") }

            val vm = viewModel(LearningScope.Skill("SQL"))
            advanceUntilIdle()

            assertNull((vm.uiState.value as UiState.Success).data.subtitle)
        }

    // -- role scope -------------------------------------------------------------------------

    @Test
    fun `a role with no curated resources still reports the requirements it missed`() =
        runTest(dispatcher) {
            repository.rolePlanResult = {
                plan(
                    roleName = "HR Recruiter",
                    requirements = listOf(
                        requirement(skillName = "Recruitment Lifecycle"),
                        requirement(skillName = "Labor Law Basics"),
                    ),
                    unresourcedSkills = listOf("Recruitment Lifecycle", "Labor Law Basics"),
                )
            }

            val vm = viewModel(LearningScope.Role(4))
            advanceUntilIdle()

            // Not Empty: the server said something worth reporting, and hiding it behind a
            // blanket empty state would tell the student less than the server actually said.
            val data = (vm.uiState.value as UiState.Success).data
            assertEquals("HR Recruiter", data.title)
            assertEquals(listOf("Recruitment Lifecycle", "Labor Law Basics"), data.unresourcedSkills)
            assertTrue(data.recommendations.isEmpty())
        }

    @Test
    fun `a role with neither resources nor named gaps is genuinely empty`() = runTest(dispatcher) {
        // Nothing at all to report -- no requirements, no named gaps, and no reason either.
        repository.rolePlanResult = { plan(roleId = 9, roleName = "Role", insufficientData = true) }

        val vm = viewModel(LearningScope.Role(9))
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Empty)
    }

    @Test
    fun `the role scope asks for the plan rather than the flat resource list`() = runTest(dispatcher) {
        repository.rolePlanResult = { plan(roleId = 7) }

        viewModel(LearningScope.Role(7))
        advanceUntilIdle()

        assertEquals(listOf(7), repository.requestedPlanRoleIds)
        assertTrue("the flat resource list must not also be fetched", repository.requestedRoleIds.isEmpty())
    }

    @Test
    fun `requirements become groups that point at resources by id`() = runTest(dispatcher) {
        repository.rolePlanResult = {
            plan(
                requirements = listOf(
                    requirement(skillName = "SQL", resources = listOf(recommendation(id = 11))),
                    requirement(skillName = "APIs", priority = PRIORITY_BUILD_NEXT, resources = listOf(recommendation(id = 12))),
                ),
                counts = mapOf(PRIORITY_FOCUS_NOW to 1, PRIORITY_BUILD_NEXT to 1),
            )
        }

        val vm = viewModel(LearningScope.Role(4))
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertEquals(listOf("SQL", "APIs"), data.requirementGroups.map { it.skillName })
        assertEquals(listOf(11), data.requirementGroups[0].resourceIds)
        // Flattened exactly once: the groups index into this list rather than copying it.
        assertEquals(listOf(11, 12), data.recommendations.map { it.resource.id })
        assertEquals(1, data.priorityCounts[PRIORITY_FOCUS_NOW])
    }

    @Test
    fun `a progress write reaches the row the groups point at`() = runTest(dispatcher) {
        // A group holding copies of the rows would keep showing the old state here.
        repository.rolePlanResult = {
            plan(requirements = listOf(requirement(resources = listOf(recommendation(id = 11)))))
        }
        repository.updateProgressResult = { _, state, _ -> progress(state = state) }

        val vm = viewModel(LearningScope.Role(4))
        advanceUntilIdle()
        vm.setProgress(11, PROGRESS_COMPLETED)
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertEquals(PROGRESS_COMPLETED, data.recommendations.single().progress?.state)
        // Still the same single id, so the group resolves to the row that was just updated.
        assertEquals(listOf(11), data.requirementGroups.single().resourceIds)
    }

    @Test
    fun `a requirement with no resource is kept in the plan and marked as such`() = runTest(dispatcher) {
        repository.rolePlanResult = {
            plan(
                requirements = listOf(requirement(skillName = "Aptitude", resources = emptyList())),
                unresourcedSkills = listOf("Aptitude"),
            )
        }

        val vm = viewModel(LearningScope.Role(4))
        advanceUntilIdle()

        val group = (vm.uiState.value as UiState.Success).data.requirementGroups.single()
        assertEquals("Aptitude", group.skillName)
        assertFalse(group.hasResources)
        assertTrue(group.resourceIds.isEmpty())
    }

    @Test
    fun `an uncurated role shows its reason instead of a blank empty state`() = runTest(dispatcher) {
        repository.rolePlanResult = {
            plan(
                roleName = "Mechanical Design Engineer",
                insufficientData = true,
                insufficientDataReason = "No skill requirements have been curated for this role yet.",
            )
        }

        val vm = viewModel(LearningScope.Role(51))
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertNotNull(data.insufficientDataReason)
        assertEquals("Mechanical Design Engineer", data.title)
    }

    @Test
    fun `the next action is carried through with its reason`() = runTest(dispatcher) {
        repository.rolePlanResult = {
            plan(
                requirements = listOf(requirement(resources = listOf(recommendation(id = 11)))),
                nextAction = LearningNextActionDto(
                    kind = NEXT_ACTION_LEARN,
                    skillName = "SQL",
                    resourceId = 11,
                    resourceTitle = "Resource 11",
                    reason = "SQL is your highest-priority gap for this role.",
                ),
            )
        }

        val vm = viewModel(LearningScope.Role(4))
        advanceUntilIdle()

        val action = (vm.uiState.value as UiState.Success).data.nextAction
        assertEquals(NEXT_ACTION_LEARN, action?.kind)
        assertEquals(11, action?.resourceId)
        assertNotNull(action?.reason)
    }

    // -- roadmap-task scope -------------------------------------------------------------------

    @Test
    fun `a roadmap task carries its own status and id into the screen`() = runTest(dispatcher) {
        repository.taskResult = {
            TaskResourcesDto(
                roadmapTaskId = 31,
                skillTag = "HTML/CSS",
                taskType = "learn",
                taskStatus = "pending",
                insufficientData = false,
                recommendations = listOf(recommendation(basis = BASIS_ROADMAP_TASK)),
            )
        }

        val vm = viewModel(LearningScope.RoadmapTask(31))
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertEquals("HTML/CSS", data.title)
        assertEquals(31, data.roadmapTaskId)
        assertEquals("pending", data.roadmapTaskStatus)
    }

    @Test
    fun `progress written from a task carries the task as context`() = runTest(dispatcher) {
        repository.taskResult = {
            TaskResourcesDto(
                roadmapTaskId = 31,
                skillTag = "SQL",
                taskType = "learn",
                taskStatus = "pending",
                recommendations = listOf(recommendation()),
            )
        }
        repository.updateProgressResult = { _, state, _ -> progress(state, roadmapTaskId = 31) }

        val vm = viewModel(LearningScope.RoadmapTask(31))
        advanceUntilIdle()
        vm.setProgress(1, PROGRESS_IN_PROGRESS)
        advanceUntilIdle()

        assertEquals(listOf(Triple(1, PROGRESS_IN_PROGRESS, 31)), repository.progressWrites)
    }

    @Test
    fun `progress written from a bare skill carries no task context to invent`() =
        runTest(dispatcher) {
            repository.skillResult = { skillBody() }
            repository.updateProgressResult = { _, state, _ -> progress(state) }

            val vm = viewModel(LearningScope.Skill("SQL"))
            advanceUntilIdle()
            vm.setProgress(1, PROGRESS_COMPLETED)
            advanceUntilIdle()

            assertEquals(listOf(Triple(1, PROGRESS_COMPLETED, null)), repository.progressWrites)
        }

    // -- opening a resource ---------------------------------------------------------------

    @Test
    fun `opening a resource records an access and nothing else`() = runTest(dispatcher) {
        repository.taskResult = {
            TaskResourcesDto(
                roadmapTaskId = 31,
                skillTag = "SQL",
                taskType = "learn",
                taskStatus = "pending",
                recommendations = listOf(recommendation()),
            )
        }
        repository.recordOpenResult = { _, taskId -> progress(PROGRESS_IN_PROGRESS, roadmapTaskId = taskId) }

        val vm = viewModel(LearningScope.RoadmapTask(31))
        advanceUntilIdle()
        vm.onResourceOpened(1)
        advanceUntilIdle()

        assertEquals(listOf(1 to 31), repository.opens)
        // The decisive assertion: no progress was *written*, so nothing was marked finished.
        assertTrue(repository.progressWrites.isEmpty())
    }

    @Test
    fun `opening a resource leaves the roadmap task's status exactly as the server reported it`() =
        runTest(dispatcher) {
            repository.taskResult = {
                TaskResourcesDto(
                    roadmapTaskId = 31,
                    skillTag = "SQL",
                    taskType = "learn",
                    taskStatus = "pending",
                    recommendations = listOf(recommendation()),
                )
            }
            repository.recordOpenResult = { _, _ -> progress(PROGRESS_IN_PROGRESS) }

            val vm = viewModel(LearningScope.RoadmapTask(31))
            advanceUntilIdle()
            vm.onResourceOpened(1)
            advanceUntilIdle()

            val data = (vm.uiState.value as UiState.Success).data
            assertEquals("pending", data.roadmapTaskStatus)
        }

    @Test
    fun `an open updates only the resource that was opened`() = runTest(dispatcher) {
        repository.skillResult = {
            skillBody(recommendations = listOf(recommendation(id = 1), recommendation(id = 2)))
        }
        repository.recordOpenResult = { _, _ -> progress(PROGRESS_IN_PROGRESS) }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.onResourceOpened(2)
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertNull(data.recommendations.first { it.resource.id == 1 }.progress)
        assertEquals(
            PROGRESS_IN_PROGRESS,
            data.recommendations.first { it.resource.id == 2 }.progress?.state,
        )
    }

    @Test
    fun `the order of the list is not disturbed by a progress write`() = runTest(dispatcher) {
        repository.skillResult = {
            skillBody(
                recommendations = listOf(recommendation(id = 5), recommendation(id = 3), recommendation(id = 9)),
            )
        }
        repository.updateProgressResult = { _, state, _ -> progress(state) }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.setProgress(3, PROGRESS_COMPLETED)
        advanceUntilIdle()

        val ids = (vm.uiState.value as UiState.Success).data.recommendations.map { it.resource.id }
        assertEquals(listOf(5, 3, 9), ids)
    }

    @Test
    fun `no browser on the device is reported rather than silently swallowed`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.reportNoBrowser()

        assertNotNull(vm.actionMessage.value)
        // And nothing was recorded, because nothing was opened.
        assertTrue(repository.opens.isEmpty())
    }

    // -- progress transitions ----------------------------------------------------------------

    @Test
    fun `the server's answer replaces the local copy rather than a client-side guess`() =
        runTest(dispatcher) {
            repository.skillResult = { skillBody() }
            repository.updateProgressResult = { _, _, _ ->
                // The server is free to disagree with what was asked for; the client follows it.
                progress(PROGRESS_COMPLETED, completedAt = "2026-12-26T12:00:00+00:00")
            }

            val vm = viewModel(LearningScope.Skill("SQL"))
            advanceUntilIdle()
            vm.setProgress(1, PROGRESS_IN_PROGRESS)
            advanceUntilIdle()

            val stored = (vm.uiState.value as UiState.Success).data.recommendations.first().progress
            assertEquals(PROGRESS_COMPLETED, stored?.state)
            assertEquals("2026-12-26T12:00:00+00:00", stored?.completedAt)
        }

    @Test
    fun `each of the four states can be submitted`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }
        repository.updateProgressResult = { _, state, _ -> progress(state) }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()

        PROGRESS_STATES.forEach { state ->
            vm.setProgress(1, state)
            advanceUntilIdle()
            assertEquals(
                state,
                (vm.uiState.value as UiState.Success).data.recommendations.first().progress?.state,
            )
        }
        assertEquals(PROGRESS_STATES, repository.progressWrites.map { it.second })
    }

    @Test
    fun `a failed progress write keeps the list on screen and says what went wrong`() =
        runTest(dispatcher) {
            repository.skillResult = { skillBody() }
            repository.updateProgressResult = { _, _, _ -> throw IOException("offline") }

            val vm = viewModel(LearningScope.Skill("SQL"))
            advanceUntilIdle()
            vm.setProgress(1, PROGRESS_COMPLETED)
            advanceUntilIdle()

            // The content survives the failed action -- that is the whole point of keeping the
            // action's message out of uiState.
            assertTrue(vm.uiState.value is UiState.Success)
            assertNotNull(vm.actionMessage.value)
            // And nothing was recorded locally that the server did not accept.
            assertNull((vm.uiState.value as UiState.Success).data.recommendations.first().progress)
        }

    @Test
    fun `a dismissed action message does not come back`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }
        repository.updateProgressResult = { _, _, _ -> throw IOException("offline") }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.setProgress(1, PROGRESS_COMPLETED)
        advanceUntilIdle()
        vm.clearActionMessage()

        assertNull(vm.actionMessage.value)
    }

    @Test
    fun `a second tap while one is in flight is ignored rather than queued`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }
        repository.updateProgressResult = { _, state, _ -> progress(state) }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()

        vm.setProgress(1, PROGRESS_COMPLETED)
        vm.setProgress(1, PROGRESS_COMPLETED)
        advanceUntilIdle()

        assertEquals(1, repository.progressWrites.size)
    }

    @Test
    fun `the row reports itself busy while its call is in flight, and stops after`() =
        runTest(dispatcher) {
            repository.skillResult = { skillBody() }
            repository.updateProgressResult = { _, state, _ -> progress(state) }

            val vm = viewModel(LearningScope.Skill("SQL"))
            advanceUntilIdle()

            vm.setProgress(1, PROGRESS_COMPLETED)
            assertTrue(vm.busyResourceIds.value.contains(1))

            advanceUntilIdle()
            assertTrue(vm.busyResourceIds.value.isEmpty())
        }

    @Test
    fun `a busy row is cleared even when the call fails`() = runTest(dispatcher) {
        repository.skillResult = { skillBody() }
        repository.updateProgressResult = { _, _, _ -> throw IOException("offline") }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.setProgress(1, PROGRESS_COMPLETED)
        advanceUntilIdle()

        // Otherwise the student is left with permanently disabled buttons and no way back.
        assertTrue(vm.busyResourceIds.value.isEmpty())
    }

    // -- one resource on its own ------------------------------------------------------------

    @Test
    fun `a single resource loads through the detail endpoint`() = runTest(dispatcher) {
        repository.detailResult = { id -> recommendation(id = id, basis = BASIS_SKILL_ONLY) }

        val vm = viewModel(LearningScope.Resource(7))
        advanceUntilIdle()

        val data = (vm.uiState.value as UiState.Success).data
        assertEquals("Resource 7", data.title)
        assertEquals("SQL", data.subtitle)
        assertEquals(1, data.recommendations.size)
        assertEquals(7, data.recommendations.first().resource.id)
    }

    @Test
    fun `progress can be set on a resource opened on its own`() = runTest(dispatcher) {
        repository.detailResult = { id -> recommendation(id = id) }
        repository.updateProgressResult = { _, state, _ -> progress(state) }

        val vm = viewModel(LearningScope.Resource(7))
        advanceUntilIdle()
        vm.setProgress(7, PROGRESS_COMPLETED)
        advanceUntilIdle()

        // No task context, because a resource reached on its own was not reached from a task.
        assertEquals(listOf(Triple(7, PROGRESS_COMPLETED, null)), repository.progressWrites)
        assertEquals(
            PROGRESS_COMPLETED,
            (vm.uiState.value as UiState.Success).data.recommendations.first().progress?.state,
        )
    }

    @Test
    fun `a resource that cannot be read is an error with a retry`() = runTest(dispatcher) {
        // A resource belonging to somebody else is a 404 server-side, which arrives here as an
        // ordinary failure -- the client never learns whether it existed.
        repository.detailResult = { throw IOException("not found") }

        val vm = viewModel(LearningScope.Resource(7))
        advanceUntilIdle()

        assertTrue(vm.uiState.value is UiState.Error)
    }

    @Test
    fun `progress written before the list arrives changes nothing on screen`() = runTest(dispatcher) {
        repository.skillResult = { throw IOException("offline") }
        repository.updateProgressResult = { _, state, _ -> progress(state) }

        val vm = viewModel(LearningScope.Skill("SQL"))
        advanceUntilIdle()
        vm.setProgress(1, PROGRESS_COMPLETED)
        advanceUntilIdle()

        // Still the error, not a Success conjured out of one progress row.
        assertTrue(vm.uiState.value is UiState.Error)
    }
}
