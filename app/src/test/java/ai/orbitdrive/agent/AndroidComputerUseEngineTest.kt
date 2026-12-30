package ai.orbitdrive.agent

import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AnnotationKind
import ai.orbitdrive.agent.computeruse.BanglaEnglishIntentParser
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.GroundingResult
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
import ai.orbitdrive.agent.computeruse.ScreenChangeKind
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualAnnotationSpec
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure JVM unit tests for the unified Android Computer Use orchestration layer.
 * Uses fake [ScreenObservationProvider] and [ComputerActionExecutor] adapters —
 * these tests do NOT verify real Android device AccessibilityService or emulator execution.
 */
class AndroidComputerUseEngineTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    private fun element(
        index: Int,
        id: String = "el_$index",
        text: String = "",
        desc: String = "",
        hint: String = "",
        resId: String = "",
        className: String = "android.widget.Button",
        bounds: IntRect = IntRect(100, 300 + index * 120, 900, 400 + index * 120),
        clickable: Boolean = true,
        password: Boolean = false,
        editable: Boolean = false,
        parentClickableIndex: Int = -1
    ): ScreenElement = ScreenElement(
        index = index,
        id = id,
        text = text,
        contentDescription = desc,
        hint = hint,
        resourceId = resId,
        className = className,
        bounds = bounds,
        parentClickableIndex = parentClickableIndex,
        clickable = clickable,
        hasClickAction = clickable,
        editable = editable,
        enabled = true,
        password = password,
        visible = true
    )

    @Test
    fun stateTransitions_enforceLifecycleRules() {
        assertTrue(ComputerUseState.IDLE.canTransitionTo(ComputerUseState.OBSERVING))
        assertTrue(ComputerUseState.OBSERVING.canTransitionTo(ComputerUseState.EXECUTING))
        assertTrue(ComputerUseState.EXECUTING.canTransitionTo(ComputerUseState.VERIFYING))
        assertTrue(ComputerUseState.VERIFYING.canTransitionTo(ComputerUseState.COMPLETED))
        assertTrue(ComputerUseState.EXECUTING.canTransitionTo(ComputerUseState.CANCELLED))
        assertTrue(ComputerUseState.PAUSED.canTransitionTo(ComputerUseState.OBSERVING))
        assertTrue(ComputerUseState.WAITING_CONFIRMATION.canTransitionTo(ComputerUseState.EXECUTING))

        assertFalse(ComputerUseState.IDLE.canTransitionTo(ComputerUseState.VERIFYING))
        assertFalse(ComputerUseState.IDLE.canTransitionTo(ComputerUseState.COMPLETED))
        assertFalse(ComputerUseState.COMPLETED.canTransitionTo(ComputerUseState.EXECUTING))
        assertFalse(ComputerUseState.WAITING_CONFIRMATION.canTransitionTo(ComputerUseState.COMPLETED))
    }

    @Test
    fun buildObservation_detectsTitleLoadingDialogPermissionAndProtection() {
        val normalElements = listOf(
            element(0, text = "Chrome", bounds = IntRect(40, 80, 400, 160), clickable = false),
            element(1, text = "Search", resId = "com.android.chrome:id/search_box", bounds = IntRect(60, 400, 960, 500)),
            element(2, text = "লোড হচ্ছে", className = "android.widget.ProgressBar", bounds = IntRect(400, 900, 600, 1000), clickable = false)
        )
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = normalElements,
            epochId = 1L,
            timestampMs = 1_000L
        )
        assertEquals("Chrome", obs.screenTitle)
        assertTrue(obs.loadingDetected)
        assertEquals(1, obs.interactiveCount)
        assertTrue(obs.confidence > 0.8f)

        val permObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.permissioncontroller",
            windowId = 2,
            elements = listOf(element(0, text = "Allow"), element(1, text = "Don't allow")),
            epochId = 1L,
            timestampMs = 2_000L
        )
        assertTrue(permObs.permissionDialogDetected)
        assertTrue(permObs.dialogDetected)

        val protectedObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.bank",
            windowId = 3,
            elements = listOf(element(0, text = "Balance")),
            epochId = 1L,
            isProtected = true,
            timestampMs = 3_000L
        )
        assertEquals(0f, protectedObs.confidence, 0.0001f)
    }

    @Test
    fun detectScreenChange_classifiesAllMajorTransitions() {
        val base = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Home")),
            epochId = 1L,
            timestampMs = 1_000L
        )
        assertEquals(ScreenChangeKind.NO_OP, VisualGroundingAndObservation.detectScreenChange(base, base))

        val changed = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Results")),
            epochId = 1L,
            timestampMs = 1_500L
        )
        assertEquals(ScreenChangeKind.CONTENT_CHANGED, VisualGroundingAndObservation.detectScreenChange(base, changed))

        val nav = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.notes",
            windowId = 2,
            elements = listOf(element(0, text = "New Note")),
            epochId = 1L,
            timestampMs = 2_000L
        )
        assertEquals(ScreenChangeKind.NAVIGATION, VisualGroundingAndObservation.detectScreenChange(base, nav))
        assertEquals(
            ScreenChangeKind.UNEXPECTED_APP,
            VisualGroundingAndObservation.detectScreenChange(base, nav, expectedApp = "com.android.chrome")
        )

        val loading = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Loading...", className = "android.widget.ProgressBar")),
            epochId = 1L,
            timestampMs = 2_500L
        )
        assertEquals(ScreenChangeKind.LOADING, VisualGroundingAndObservation.detectScreenChange(base, loading))

        val perm = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.permissioncontroller",
            windowId = 5,
            elements = listOf(element(0, text = "Allow")),
            epochId = 1L,
            timestampMs = 3_000L
        )
        assertEquals(ScreenChangeKind.PERMISSION_PROMPT, VisualGroundingAndObservation.detectScreenChange(base, perm))
    }

    @Test
    fun groundTarget_handlesPromotionAmbiguityPasswordAndFreshness() {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.shop",
            windowId = 10,
            elements = listOf(
                element(0, id = "card_row", text = "", clickable = true, bounds = IntRect(50, 200, 950, 340)),
                element(1, id = "card_label", text = "Open Cart", clickable = false, parentClickableIndex = 0),
                element(2, id = "res_btn", text = "Go", resId = "com.example.shop:id/checkout_button"),
                element(3, id = "dup_1", text = "Save draft"),
                element(4, id = "dup_2", text = "Save copy"),
                element(5, id = "pw_field", text = "SecretPass", password = true, editable = true)
            ),
            epochId = 1L,
            timestampMs = 10_000L
        )

        // Clickable-parent promotion
        val promoted = VisualGroundingAndObservation.groundTarget(obs, "Open Cart")
        assertTrue(promoted is GroundingResult.Grounded)
        val target = (promoted as GroundingResult.Grounded).target
        assertEquals("card_row", target.elementId)
        assertTrue(target.viaClickableParent)

        // Resource ID grounding
        val byRes = VisualGroundingAndObservation.groundTarget(obs, "checkout_button")
        assertTrue(byRes is GroundingResult.Grounded)
        assertEquals("res_btn", (byRes as GroundingResult.Grounded).target.elementId)

        // Ambiguity rejection
        val ambiguous = VisualGroundingAndObservation.groundTarget(obs, "Save")
        assertTrue(ambiguous is GroundingResult.Ambiguous)

        // Password exclusion
        val pw = VisualGroundingAndObservation.groundTarget(obs, "SecretPass")
        assertTrue(pw is GroundingResult.NotFound)

        // Coordinate & annotation freshness checks
        assertTrue(VisualGroundingAndObservation.isCoordinateFresh(target, obs, nowMs = 11_000L, maxAgeMs = 4_000L))
        assertFalse(VisualGroundingAndObservation.isCoordinateFresh(target, obs, nowMs = 15_000L, maxAgeMs = 4_000L))

        val spec = VisualAnnotationSpec(
            kind = AnnotationKind.RECT,
            bounds = target.bounds,
            text = "Tap",
            observationFingerprint = obs.fingerprintFnv1a
        )
        assertTrue(VisualGroundingAndObservation.isAnnotationFresh(spec, obs))

        val nextObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.shop",
            windowId = 10,
            elements = listOf(element(0, text = "Completely different")),
            epochId = 1L,
            timestampMs = 11_000L
        )
        assertFalse(VisualGroundingAndObservation.isCoordinateFresh(target, nextObs, nowMs = 11_000L))
        assertFalse(VisualGroundingAndObservation.isAnnotationFresh(spec, nextObs))
    }

    @Test
    fun validateActionRequest_enforcesPreconditionsPauseProtectionAndApprovalTokens() {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Send Email"), element(1, text = "Search", editable = true)),
            epochId = 1L,
            timestampMs = 1_000L
        )

        // Missing preconditions
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(ComputerActionRequest(ComputerActionType.TAP), obs).decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(ComputerActionRequest(ComputerActionType.TYPE_TEXT), obs).decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(ComputerActionRequest(ComputerActionType.OPEN_APP), obs).decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(
                ComputerActionRequest(ComputerActionType.CAPTURE_SCREEN, captureAuthorized = false), obs
            ).decision
        )

        // Protected screen & focused password field
        val protectedObs = obs.copy(isProtected = true)
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(
                ComputerActionRequest(ComputerActionType.SCROLL, direction = "down"), protectedObs
            ).decision
        )
        val pwFocused = obs.copy(hasPasswordFocused = true)
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(
                ComputerActionRequest(ComputerActionType.TYPE_TEXT, text = "secret"), pwFocused
            ).decision
        )

        // Sensitive action requires confirmation, single-use token allows once then denies replay
        val sensitiveReq = ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Send Email")
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
            AndroidComputerUseEngine.validateActionRequest(sensitiveReq, obs).decision
        )
        val token = SafetyFloorAndTaintGuard.mintHumanApprovalToken()
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.ALLOW,
            AndroidComputerUseEngine.validateActionRequest(sensitiveReq, obs, humanApprovalToken = token).decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
            AndroidComputerUseEngine.validateActionRequest(sensitiveReq, obs, humanApprovalToken = token).decision
        )

        // User paused blocks all non-cancel actions; CANCEL_ACTION remains permitted
        ExecutionControlGate.pauseByUserTakeover(reason = "test_pause")
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            AndroidComputerUseEngine.validateActionRequest(
                ComputerActionRequest(ComputerActionType.SCROLL), obs
            ).decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.ALLOW,
            AndroidComputerUseEngine.validateActionRequest(
                ComputerActionRequest(ComputerActionType.CANCEL_ACTION), obs
            ).decision
        )
    }

    @Test
    fun banglaEnglishIntentParser_parsesCoreCommandsAndRedirects() {
        val openChrome = BanglaEnglishIntentParser.parse("Chrome খোলো")
        assertTrue(openChrome is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.OPEN_APP, (openChrome as ParsedComputerIntent.Action).request.type)
        assertEquals("Chrome", openChrome.request.appName)

        val settings = BanglaEnglishIntentParser.parse("Settings-এ যাও")
        assertTrue(settings is ParsedComputerIntent.Action)
        assertEquals("Settings", (settings as ParsedComputerIntent.Action).request.appName)

        val scrollDown = BanglaEnglishIntentParser.parse("এই পেজটা নিচে scroll করো")
        assertTrue(scrollDown is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.SCROLL, (scrollDown as ParsedComputerIntent.Action).request.type)
        assertEquals("down", scrollDown.request.direction)

        val copy = BanglaEnglishIntentParser.parse("এই লেখাটা copy করো")
        assertTrue(copy is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.SELECT_ELEMENT, (copy as ParsedComputerIntent.Action).request.type)

        val ytSearch = BanglaEnglishIntentParser.parse("YouTube-এ একটা tutorial খুঁজে দাও")
        assertTrue(ytSearch is ParsedComputerIntent.Action)
        assertEquals("YouTube", (ytSearch as ParsedComputerIntent.Action).request.appName)
        assertEquals("tutorial", ytSearch.request.text)

        val back = BanglaEnglishIntentParser.parse("আগের অ্যাপে ফিরে যাও")
        assertTrue(back is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.PRESS_BACK, (back as ParsedComputerIntent.Action).request.type)

        val stop = BanglaEnglishIntentParser.parse("কাজ বন্ধ করো")
        assertTrue(stop is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.CANCEL_ACTION, (stop as ParsedComputerIntent.Action).request.type)

        assertEquals(ParsedComputerIntent.Resume, BanglaEnglishIntentParser.parse("আবার শুরু করো"))

        val redirectEn = BanglaEnglishIntentParser.parse("Actually, use Firefox instead")
        assertTrue(redirectEn is ParsedComputerIntent.Redirect)
        assertEquals("Firefox", (redirectEn as ParsedComputerIntent.Redirect).newAppOrGoal)

        val redirectBn = BanglaEnglishIntentParser.parse("না, Firefox ব্যবহার করো")
        assertTrue(redirectBn is ParsedComputerIntent.Redirect)
        assertEquals("Firefox", (redirectBn as ParsedComputerIntent.Redirect).newAppOrGoal)
    }

    @Test
    fun runBoundedWorkflow_tracksMultiAppFlowMetricsAndRecovery() = runBlocking {
        val chromeObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Search Articles"), element(1, text = "Share to Notes")),
            epochId = 1L,
            timestampMs = 1_000L
        )
        val notesObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.notes",
            windowId = 2,
            elements = listOf(element(0, text = "Saved Note")),
            epochId = 1L,
            timestampMs = 1_400L
        )

        var obsIndex = 0
        val observations = listOf(chromeObs, chromeObs, notesObs)
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation =
                observations[obsIndex.coerceAtMost(observations.lastIndex)].also { obsIndex++ }
        }

        var tapAttempts = 0
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                tapAttempts++
                return if (tapAttempts == 1) {
                    // First attempt causes NO_OP to trigger bounded recovery retry.
                    ActionExecutionOutcome(dispatched = true, verified = false, detail = "first_noop", nextObservation = chromeObs)
                } else {
                    ActionExecutionOutcome(dispatched = true, verified = true, detail = "opened_notes", nextObservation = notesObs)
                }
            }
        }

        val state = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Find article in Chrome and open in Notes",
            plannedActions = listOf(
                ComputerActionRequest(
                    type = ComputerActionType.TAP,
                    targetQuery = "Share to Notes",
                    maxRetries = 2,
                    humanExplanation = "Share article into Notes."
                )
            ),
            observer = observer,
            executor = executor,
            profile = ExecutionProfile.BALANCED
        )

        assertEquals(ComputerUseState.COMPLETED, state.state)
        assertEquals(2, tapAttempts)
        assertEquals(listOf("com.android.chrome", "com.example.notes"), state.appTrail)
        assertEquals(1, state.steps.size)
        assertTrue(state.steps.first().verified)
        assertTrue(state.metrics.endToEndMs >= 0L)
        assertTrue(state.metrics.observationToGroundingMs >= 0L)
    }

    @Test
    fun runBoundedWorkflow_pausesOnConfirmationAndStopsOnEmergencyStop() = runBlocking {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.mail",
            windowId = 1,
            elements = listOf(element(0, text = "Send Now"), element(1, text = "Archive")),
            epochId = 1L,
            timestampMs = 5_000L
        )
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs
        }
        var executed = 0
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                executed++
                return ActionExecutionOutcome(dispatched = true, verified = true, detail = "ok")
            }
        }

        // Sensitive target pauses in WAITING_CONFIRMATION without executing.
        val confirmState = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Send email",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Send Now")),
            observer = observer,
            executor = executor
        )
        assertEquals(ComputerUseState.WAITING_CONFIRMATION, confirmState.state)
        assertEquals(0, executed)
        assertTrue(confirmState.confirmationPrompt.isNotBlank())

        // Emergency stop immediately cancels queued steps.
        AndroidComputerUseEngine.emergencyStop("test_stop")
        val afterStopState = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Archive message",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Archive")),
            observer = observer,
            executor = executor
        )
        assertEquals(ComputerUseState.CANCELLED, afterStopState.state)
        assertEquals(0, executed)
    }

    @Test
    fun runBoundedWorkflow_preventsNoOpLoopAndHandlesLiveRedirect() = runBlocking {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, text = "Refresh")),
            epochId = 1L,
            timestampMs = 2_000L
        )
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs
        }
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome =
                ActionExecutionOutcome(dispatched = true, verified = false, detail = "noop", nextObservation = obs)
        }

        val failedState = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Refresh twice",
            plannedActions = listOf(
                ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Refresh", maxRetries = 0),
                ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Refresh", maxRetries = 0)
            ),
            observer = observer,
            executor = executor
        )
        assertEquals(ComputerUseState.FAILED, failedState.state)

        // Live redirect cancels obsolete plan and updates goal.
        AndroidComputerUseEngine.startTask("Open Chrome and check news")
        val redirect = AndroidComputerUseEngine.applyLiveFeedback("Actually, use Firefox instead")
        assertTrue(redirect is ParsedComputerIntent.Redirect)
        assertTrue(AndroidComputerUseEngine.taskState.value.goal.contains("Firefox"))
        assertTrue(AndroidComputerUseEngine.taskState.value.recoveryNote.contains("cancelled"))
    }
}
