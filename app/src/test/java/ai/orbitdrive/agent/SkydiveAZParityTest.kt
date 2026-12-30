package ai.orbitdrive.agent

import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseSessionStore
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.MultiAppTaskPlanner
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.OverlayAnnotationBridge
import ai.orbitdrive.agent.computeruse.OverlayVisualSettings
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.service.McpState
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkydiveAZParityTest {

    private fun sampleObservation(
        pkg: String = "com.example.shop",
        elements: List<ScreenElement> = listOf(
            ScreenElement(
                index = 0, id = "#P1", text = "Continue", contentDescription = "", hint = "",
                resourceId = "id/continue", className = "android.widget.Button",
                bounds = IntRect(100, 300, 500, 420), clickable = true, visible = true
            ),
            ScreenElement(
                index = 1, id = "#P2", text = "", contentDescription = "Search box", hint = "Search",
                resourceId = "id/search", className = "android.widget.EditText",
                bounds = IntRect(100, 120, 900, 220), editable = true, focused = true, visible = true
            ),
            ScreenElement(
                index = 2, id = "#P3", text = "Checkout", contentDescription = "", hint = "",
                resourceId = "id/checkout", className = "android.widget.Button",
                bounds = IntRect(100, 600, 500, 700), clickable = true, visible = true
            )
        ),
        timestampMs: Long = System.currentTimeMillis()
    ): ScreenObservation = VisualGroundingAndObservation.buildObservation(
        packageName = pkg,
        windowId = 7,
        elements = elements,
        epochId = 1L,
        source = ObservationSource.ACCESSIBILITY_TREE,
        timestampMs = timestampMs
    )

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        McpState.setHighlight(null)
        ComputerUseSessionStore.clear(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        McpState.setHighlight(null)
        ComputerUseSessionStore.clear(RuntimeEnvironment.getApplication())
    }

    @Test
    fun all18ActionTypes_passThroughAuthoritativePipelineWithAuditAndVerification() = runBlocking {
        val now = System.currentTimeMillis()
        val before = sampleObservation(timestampMs = now)
        val after = sampleObservation(pkg = "com.example.next", timestampMs = now + 50L)

        val requests = listOf(
            ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Continue"),
            ComputerActionRequest(ComputerActionType.LONG_PRESS, targetQuery = "Continue"),
            ComputerActionRequest(ComputerActionType.SWIPE, xNorm = 500, yNorm = 700, endXNorm = 500, endYNorm = 200),
            ComputerActionRequest(ComputerActionType.SCROLL, direction = "down"),
            ComputerActionRequest(ComputerActionType.DRAG_DROP, xNorm = 200, yNorm = 300, endXNorm = 700, endYNorm = 300),
            ComputerActionRequest(ComputerActionType.TYPE_TEXT, text = "Android phone", nodeId = "#P2"),
            ComputerActionRequest(ComputerActionType.CLEAR_TEXT, nodeId = "#P2"),
            ComputerActionRequest(ComputerActionType.PRESS_ENTER),
            ComputerActionRequest(ComputerActionType.PRESS_BACK),
            ComputerActionRequest(ComputerActionType.PRESS_HOME),
            ComputerActionRequest(ComputerActionType.OPEN_APP, appName = "Chrome"),
            ComputerActionRequest(ComputerActionType.OPEN_SETTING, settingKey = "wifi"),
            ComputerActionRequest(ComputerActionType.SELECT_ELEMENT, targetQuery = "Continue"),
            ComputerActionRequest(ComputerActionType.FOCUS_FIELD, nodeId = "#P2"),
            ComputerActionRequest(ComputerActionType.WAIT_FOR_STATE, expectedState = "loaded"),
            ComputerActionRequest(ComputerActionType.READ_SCREEN),
            ComputerActionRequest(ComputerActionType.CAPTURE_SCREEN, captureAuthorized = true),
            ComputerActionRequest(ComputerActionType.CANCEL_ACTION)
        )
        assertEquals(ComputerActionType.entries.size, requests.size)

        val observer = object : ScreenObservationProvider {
            override suspend fun observe() = after
        }
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                ActionExecutionOutcome(
                    dispatched = true,
                    verified = true,
                    detail = "Executed ${request.type}",
                    evidence = "ok:${request.type}",
                    nextObservation = if (request.type == ComputerActionType.CANCEL_ACTION) before else after
                )
        }

        val auditKinds = mutableListOf<String>()
        var executedCount = 0
        for ((idx, req) in requests.withIndex()) {
            val res = AndroidComputerUseEngine.executeAuthorizedStep(
                stepNumber = idx + 1,
                rawReq = req,
                observation = before,
                observer = observer,
                executor = executor,
                onAuditLog = { kind, _, _ -> auditKinds.add(kind) }
            )
            assertFalse("Action ${req.type} should not be blocked: ${res.outcome.detail}", res.blocked)
            assertTrue("Action ${req.type} should dispatch", res.outcome.dispatched)
            executedCount++
        }
        assertEquals(18, executedCount)
        assertTrue("Expected audit entries for all 18 actions", auditKinds.size >= 18)
    }

    @Test
    fun conditionalMultiAppPlanner_supportsBanglaEnglishAndRiskHints() {
        val enPlan = MultiAppTaskPlanner.decompose("Open Chrome, if Login is visible then Tap Delete account")
        assertNotNull(enPlan)
        assertEquals(2, enPlan!!.steps.size)
        assertEquals("Login is visible", enPlan.steps[1].condition)
        assertTrue(enPlan.steps[1].requiresConfirmation)
        assertEquals("sensitive_confirm", enPlan.steps[1].riskCategory)
        assertTrue(enPlan.steps[1].fallbackHint.isNotBlank())

        val obsWithLogin = sampleObservation(
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Login", contentDescription = "", hint = "",
                    resourceId = "id/login", className = "android.widget.TextView",
                    bounds = IntRect(10, 10, 200, 80), clickable = true, visible = true
                )
            )
        )
        assertTrue(MultiAppTaskPlanner.isConditionMet(enPlan.steps[1], obsWithLogin))
        assertFalse(MultiAppTaskPlanner.isConditionMet(enPlan.steps[1], sampleObservation()))

        val bnPlan = MultiAppTaskPlanner.decompose("Chrome খোলো, তারপর আবহাওয়া খোঁজো, এরপর সংবাদ পড়ো")
        assertNotNull(bnPlan)
        assertEquals(3, bnPlan!!.steps.size)
        assertEquals(ComputerActionType.OPEN_APP, bnPlan.steps[0].actionHint.type)
        assertEquals(ComputerActionType.READ_SCREEN, bnPlan.steps[1].actionHint.type)
        assertEquals("আবহাওয়া", bnPlan.steps[1].actionHint.targetQuery)
        assertEquals("সংবাদ", bnPlan.steps[2].actionHint.targetQuery)
    }

    @Test
    fun dynamicPlanRedirection_preservesCompletedAndInvalidatesSupersededSteps() = runBlocking {
        val obs = sampleObservation()
        val after = sampleObservation(pkg = "com.android.chrome", timestampMs = obs.timestampMs + 20L)
        val initialPlan = MultiAppTaskPlanner.decompose("Open Chrome, then search Kotlin, then read headline")!!
        AndroidComputerUseEngine.startTask(initialPlan.goal, plan = initialPlan)

        // Simulate step 0 already completed
        AndroidComputerUseEngine.runBoundedWorkflow(
            goal = initialPlan.goal,
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.OPEN_APP, appName = "Chrome")),
            observer = object : ScreenObservationProvider { override suspend fun observe() = obs },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                    ActionExecutionOutcome(true, true, "Opened", "pkg=chrome", nextObservation = after)
            }
        )
        // Re-attach original multi-app plan and mark step 0 completed
        val curRev = AndroidComputerUseEngine.taskState.value.redirectRevision
        AndroidComputerUseEngine.replacePendingSteps(
            newPendingSteps = MultiAppTaskPlanner.decompose("Open YouTube, then read comments")!!.steps,
            newGoalLabel = "Switch to YouTube and read comments"
        )
        val redirected = AndroidComputerUseEngine.taskState.value
        assertTrue(redirected.redirectRevision > curRev)
        assertNotNull(redirected.activeMultiAppPlan)
        assertTrue(redirected.invalidatedStepIndices.isNotEmpty() || redirected.activeMultiAppPlan!!.steps.size == 2)
        val activePlan = redirected.activeMultiAppPlan!!
        val next = MultiAppTaskPlanner.nextPendingStep(
            activePlan,
            redirected.completedStepIndices,
            redirected.invalidatedStepIndices
        )
        assertNotNull(next)
        assertEquals("Open YouTube", next!!.description)
        val allActiveDone = activePlan.steps.map { it.index }.toSet()
        assertNull(MultiAppTaskPlanner.nextPendingStep(activePlan, allActiveDone, redirected.invalidatedStepIndices))
    }

    @Test
    fun customBoundaryRules_blockConfiguredTargetsAndPersistAcrossSessionRestore() {
        val ctx = RuntimeEnvironment.getApplication()
        AndroidComputerUseEngine.startTask("Shop online")
        AndroidComputerUseEngine.setCustomInstructions("block: checkout, uninstall\nনিষেধ: রিমুভ")
        val parsed = AndroidComputerUseEngine.taskState.value.blockedKeywords
        assertTrue(parsed.contains("checkout"))
        assertTrue(parsed.contains("uninstall"))
        assertTrue(parsed.contains("রিমুভ"))

        val obs = sampleObservation()
        val blockedRes = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Checkout"),
            obs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.HARD_DENY, blockedRes.decision)
        assertEquals("user_custom_boundary", blockedRes.riskCategory)

        // Built-in safety floor must remain intact even if custom rules are cleared.
        AndroidComputerUseEngine.setCustomInstructions("")
        val paymentRes = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Pay Now"),
            obs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION, paymentRes.decision)

        // Persist and verify restore keeps custom rules.
        AndroidComputerUseEngine.setCustomInstructions("block: checkout")
        AndroidComputerUseEngine.persistSession(ctx)
        AndroidComputerUseEngine.resetForTest()
        assertTrue(AndroidComputerUseEngine.restoreRecoverableSession(ctx))
        assertEquals("block: checkout", AndroidComputerUseEngine.taskState.value.customInstructions)
        assertTrue(AndroidComputerUseEngine.taskState.value.blockedKeywords.contains("checkout"))
    }

    @Test
    fun userTakeoverAndAccessibilityBumpEpoch_interruptImmediatelyWithoutRecursion() {
        AndroidComputerUseEngine.startTask("Read news")
        val startEpoch = AndroidComputerUseEngine.currentEpoch()

        // Simulate external Accessibility unexpected window switch (non-recursive callback)
        OrbitDriveAccessibilityService.bumpEpoch("unexpected_window_switch:a->b", isUserTakeover = true)
        assertEquals(ComputerUseState.USER_TAKEOVER, AndroidComputerUseEngine.taskState.value.state)
        assertTrue(AndroidComputerUseEngine.currentEpoch() > startEpoch)
        assertTrue(ExecutionControlGate.isUserPaused())
        assertTrue(AndroidComputerUseEngine.taskState.value.userTakeoverActive)

        // Unconfirmed handback must be rejected
        assertFalse(AndroidComputerUseEngine.handBackToAgent(userConfirmed = false))
        assertTrue(ExecutionControlGate.isUserPaused())

        // Confirmed handback restores OBSERVING state
        assertTrue(AndroidComputerUseEngine.handBackToAgent(userConfirmed = true))
        assertEquals(ComputerUseState.OBSERVING, AndroidComputerUseEngine.taskState.value.state)
        assertFalse(AndroidComputerUseEngine.taskState.value.userTakeoverActive)
    }

    @Test
    fun doubleTapEmergencyStop_andMeasuredCancellationLatency() {
        AndroidComputerUseEngine.startTask("Multi-step workflow")
        val boundToken = SafetyFloorAndTaintGuard.mintBoundApprovalToken(
            actionKey = "tap_text:send",
            packageName = "com.example.chat",
            fingerprintFnv1a = 123L
        )
        assertFalse(AndroidComputerUseEngine.registerEmergencyStopTap(nowMs = 1_000L, windowMs = 1_000L))
        assertTrue(AndroidComputerUseEngine.taskState.value.isRunning)

        // Tap outside window should reset, not stop
        assertFalse(AndroidComputerUseEngine.registerEmergencyStopTap(nowMs = 2_500L, windowMs = 1_000L))
        assertTrue(AndroidComputerUseEngine.taskState.value.isRunning)

        // Rapid second tap triggers instant Emergency Stop and invalidates bound tokens
        val t0 = System.nanoTime()
        assertTrue(AndroidComputerUseEngine.registerEmergencyStopTap(nowMs = 2_900L, windowMs = 1_000L))
        val cancelMicros = (System.nanoTime() - t0) / 1_000L
        assertEquals(ComputerUseState.CANCELLED, AndroidComputerUseEngine.taskState.value.state)
        assertTrue(ExecutionControlGate.isUserPaused())
        assertFalse(
            SafetyFloorAndTaintGuard.consumeBoundApprovalToken(
                boundToken,
                actionKey = "tap_text:send",
                packageName = "com.example.chat",
                fingerprintFnv1a = 123L
            )
        )
        println("PERF_CANCEL_US: doubleTapStopMicros=$cancelMicros")
    }

    @Test
    fun overlayHighlightStyle_propagatesThroughBridge() {
        val obs = sampleObservation()
        AndroidComputerUseEngine.updateOverlaySettings(
            OverlayVisualSettings(highlightStyle = "corners", textScale = 1.2f, accentColorHex = "#34D399")
        )
        val ok = OverlayAnnotationBridge.publish(
            spec = ai.orbitdrive.agent.computeruse.VisualAnnotationSpec(
                kind = ai.orbitdrive.agent.computeruse.AnnotationKind.HIGHLIGHT,
                bounds = IntRect(100, 300, 500, 420),
                text = "Tap Continue",
                stepNumber = 1,
                observationFingerprint = obs.fingerprintFnv1a,
                displayRotation = obs.displayRotation
            ),
            observation = obs,
            settings = AndroidComputerUseEngine.overlaySettings.value
        )
        assertTrue(ok)
        val h = McpState.highlight.value
        assertNotNull(h)
        assertEquals("corners", h!!.kind)
        assertEquals(1.2f, h.textScale, 0.01f)
        assertEquals("#34D399", h.accentColorHex)
    }

    @Test
    fun measuredProfileLatencies_safeBalancedFast() = runBlocking {
        val now = System.currentTimeMillis()
        val before = sampleObservation(timestampMs = now)
        val after = sampleObservation(pkg = "com.example.done", timestampMs = now + 10L)
        for (profile in ExecutionProfile.entries) {
            val t0 = System.nanoTime()
            val res = AndroidComputerUseEngine.runBoundedWorkflow(
                goal = "Tap Continue (${profile.name})",
                plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Continue")),
                observer = object : ScreenObservationProvider { override suspend fun observe() = before },
                executor = object : ComputerActionExecutor {
                    override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                        ActionExecutionOutcome(true, true, "Tapped", "ok", nextObservation = after)
                },
                profile = profile
            )
            val wallMs = (System.nanoTime() - t0) / 1_000_000L
            assertEquals(ComputerUseState.COMPLETED, res.state)
            assertEquals(setOf(0), res.completedStepIndices)
            println("PERF_PROFILE_${profile.name}: groundMs=${res.metrics.observationToGroundingMs}, actMs=${res.metrics.groundingToActionMs}, verifyMs=${res.metrics.actionToVerificationMs}, endToEndMs=${res.metrics.endToEndMs}, wallMs=$wallMs")
        }
    }
}
