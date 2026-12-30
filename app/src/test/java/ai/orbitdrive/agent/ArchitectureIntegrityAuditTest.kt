package ai.orbitdrive.agent

import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AnnotationKind
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.OverlayAnnotationBridge
import ai.orbitdrive.agent.computeruse.OverlayVisualSettings
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenChangeKind
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualAnnotationSpec
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import ai.orbitdrive.agent.service.McpState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Regression & adversarial tests for defects uncovered during the Architecture Integrity Audit.
 */
class ArchitectureIntegrityAuditTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        McpState.setHighlight(null)
    }

    @After
    fun tearDown() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        McpState.setHighlight(null)
    }

    private fun obsWith(
        pkg: String = "com.example.audit",
        timestampMs: Long = 10_000L,
        elements: List<ScreenElement>
    ): ScreenObservation = VisualGroundingAndObservation.buildObservation(
        packageName = pkg,
        windowId = 3,
        elements = elements,
        epochId = 1L,
        source = ObservationSource.ACCESSIBILITY_TREE,
        timestampMs = timestampMs,
        screenWidth = 1080,
        screenHeight = 2400
    )

    @Test
    fun wordBoundarySensitiveMatching_gatesEmbeddedActionsWithoutFalsePositives() {
        assertTrue(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "Click to delete item"))
        assertTrue(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "Confirm and pay"))
        assertTrue(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap", "Tap to send message"))
        assertTrue(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "এখন পেমেন্ট করুন"))

        // Safe non-sensitive words containing substrings must remain allowed
        assertFalse(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "Sender details"))
        assertFalse(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "Display settings"))
        assertFalse(SafetyFloorAndTaintGuard.requiresHumanConfirmation("tap_text", "Paycheck history"))
    }

    @Test
    fun handsFreeQuickSend_neverBypassesPaymentsOrDeletes() {
        assertTrue(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("Send"))
        assertTrue(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("send message"))
        assertTrue(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("পাঠান"))
        assertFalse(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("Pay Now"))
        assertFalse(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("Transfer"))
        assertFalse(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("Delete Account"))
        assertFalse(SafetyFloorAndTaintGuard.isHandsFreeQuickSendLabel("Uninstall"))
    }

    @Test
    fun nodeIdOnlyRequests_enforceSensitiveConfirmationAndPasswordProtection() {
        val obs = obsWith(
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P7", text = "Confirm and pay now", contentDescription = "", hint = "",
                    resourceId = "id/pay_btn", className = "android.widget.Button",
                    bounds = IntRect(100, 500, 900, 620), clickable = true, enabled = true, visible = true
                ),
                ScreenElement(
                    index = 1, id = "#P8", text = "", contentDescription = "", hint = "Password",
                    resourceId = "id/pw", className = "android.widget.EditText",
                    bounds = IntRect(100, 300, 900, 420), editable = true, focused = false, password = true, visible = true
                )
            )
        )
        val payAssessment = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.TAP, nodeId = "#P7"),
            obs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION, payAssessment.decision)

        val pwAssessment = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.TYPE_TEXT, nodeId = "#P8", text = "hunter2"),
            obs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.HARD_DENY, pwAssessment.decision)
        assertEquals("credential_field", pwAssessment.riskCategory)
    }

    @Test
    fun boundTokenOnSafeAction_doesNotLeakOrConsumeBoundToken() {
        val obs = obsWith(
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Open Profile", contentDescription = "", hint = "",
                    resourceId = "id/profile", className = "android.widget.Button",
                    bounds = IntRect(50, 200, 400, 320), clickable = true, enabled = true, visible = true
                )
            )
        )
        val boundToken = SafetyFloorAndTaintGuard.mintBoundApprovalToken(
            actionKey = "tap_text:send",
            packageName = obs.packageName,
            fingerprintFnv1a = obs.fingerprintFnv1a
        )
        val safeCheck = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Open Profile"),
            obs,
            humanApprovalToken = boundToken
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.ALLOW, safeCheck.decision)
        // Token for the sensitive action must still be intact and not wasted on the safe tap.
        assertEquals(1, SafetyFloorAndTaintGuard.activeBoundTokenCount())
    }

    @Test
    fun emergencyStop_invalidatesAllBoundApprovalTokens() {
        val obs = obsWith(elements = emptyList())
        SafetyFloorAndTaintGuard.mintBoundApprovalToken("tap_text:pay", obs.packageName, obs.fingerprintFnv1a)
        SafetyFloorAndTaintGuard.mintBoundApprovalToken("tap_text:delete", obs.packageName, obs.fingerprintFnv1a)
        assertEquals(2, SafetyFloorAndTaintGuard.activeBoundTokenCount())
        AndroidComputerUseEngine.emergencyStop("audit_stop")
        assertEquals(0, SafetyFloorAndTaintGuard.activeBoundTokenCount())
    }

    @Test
    fun validateActionRequest_rejectsStaleObservationWhenClockDiffers() {
        val obs = obsWith(
            timestampMs = 1_000L,
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Continue", contentDescription = "", hint = "",
                    resourceId = "id/cont", className = "android.widget.Button",
                    bounds = IntRect(50, 200, 400, 320), clickable = true, enabled = true, visible = true
                )
            )
        )
        val stale = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.SCROLL, direction = "down"),
            obs,
            nowMs = 10_000L,
            maxAgeMs = 3_000L
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.HARD_DENY, stale.decision)
        assertEquals("stale_observation", stale.riskCategory)
    }

    @Test
    fun annotationSafety_rejectsInvalidBoundsAndPausedState_andLiveFeedbackClearsState() {
        val obs = obsWith(
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Next", contentDescription = "", hint = "",
                    resourceId = "id/next", className = "android.widget.Button",
                    bounds = IntRect(100, 200, 400, 300), clickable = true, enabled = true, visible = true
                )
            )
        )
        val invalidSpec = VisualAnnotationSpec(
            kind = AnnotationKind.HIGHLIGHT,
            bounds = IntRect(100, 100, 100, 100), // zero size
            text = "Bad",
            observationFingerprint = obs.fingerprintFnv1a
        )
        assertFalse(OverlayAnnotationBridge.publish(invalidSpec, obs, OverlayVisualSettings()))
        assertFalse(AndroidComputerUseEngine.recordAnnotation(invalidSpec, obs))
        assertTrue(AndroidComputerUseEngine.taskState.value.activeAnnotations.isEmpty())

        val validSpec = invalidSpec.copy(bounds = IntRect(100, 200, 400, 300), text = "Good")
        AndroidComputerUseEngine.startTask("Navigate")
        assertTrue(AndroidComputerUseEngine.recordAnnotation(validSpec, obs))
        assertEquals(1, AndroidComputerUseEngine.taskState.value.activeAnnotations.size)

        // Live redirect clears both overlay bridge and taskState.activeAnnotations
        AndroidComputerUseEngine.applyLiveFeedback("Actually, use Firefox instead")
        assertNull(McpState.highlight.value)
        assertTrue(AndroidComputerUseEngine.taskState.value.activeAnnotations.isEmpty())

        // Session termination clears pending redirect
        AndroidComputerUseEngine.onSessionTerminated("ended")
        assertNull(AndroidComputerUseEngine.peekPendingRedirect())

        // Paused state blocks publishing new annotations
        AndroidComputerUseEngine.pause("paused_test")
        assertFalse(AndroidComputerUseEngine.recordAnnotation(validSpec, obs))
        assertFalse(OverlayAnnotationBridge.publish(validSpec, obs, OverlayVisualSettings()))
    }

    @Test
    fun workflowLock_preventsConcurrentExecution() {
        assertTrue(AndroidComputerUseEngine.tryAcquireWorkflow())
        assertTrue(AndroidComputerUseEngine.isWorkflowActive())
        assertFalse(AndroidComputerUseEngine.tryAcquireWorkflow())
        AndroidComputerUseEngine.releaseWorkflow()
        assertFalse(AndroidComputerUseEngine.isWorkflowActive())
    }

    @Test
    fun distinctCoordinateTaps_doNotCollideInNoOpLoopSignature() = runBlocking {
        val obs = obsWith(elements = emptyList())
        val nextObs = obsWith(pkg = "com.example.after", elements = emptyList())
        var calls = 0
        val res = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Tap two spots",
            plannedActions = listOf(
                ComputerActionRequest(ComputerActionType.TAP, xNorm = 200, yNorm = 300, maxRetries = 0),
                ComputerActionRequest(ComputerActionType.TAP, xNorm = 800, yNorm = 700, maxRetries = 0)
            ),
            observer = object : ScreenObservationProvider {
                override suspend fun observe(): ScreenObservation = obs
            },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    calls++
                    return ActionExecutionOutcome(true, true, "tapped_$calls", "ok", nextObservation = nextObs)
                }
            },
            profile = ExecutionProfile.FAST
        )
        assertEquals(ComputerUseState.COMPLETED, res.state)
        assertEquals(2, calls)
    }

    @Test
    fun runBoundedWorkflow_abortsRetryImmediatelyOnLiveRedirect() = runBlocking {
        val obs = obsWith(
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Refresh", contentDescription = "", hint = "",
                    resourceId = "id/refresh", className = "android.widget.Button",
                    bounds = IntRect(100, 200, 400, 300), clickable = true, enabled = true, visible = true
                )
            )
        )
        var attempts = 0
        val state = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Keep trying refresh",
            plannedActions = listOf(
                ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Refresh", maxRetries = 2)
            ),
            observer = object : ScreenObservationProvider { override suspend fun observe() = obs },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    attempts++
                    AndroidComputerUseEngine.applyLiveFeedback("Actually, use Chrome instead")
                    return ActionExecutionOutcome(dispatched = true, verified = false, detail = "noop", nextObservation = obs)
                }
            },
            profile = ExecutionProfile.BALANCED
        )
        assertEquals(1, attempts)
        assertEquals(ComputerUseState.CANCELLED, state.state)
    }

    @Test
    fun recordObservation_rejectsOutOfOrderOlderObservation() {
        AndroidComputerUseEngine.startTask("test")
        val newer = obsWith(pkg = "com.example.newer", timestampMs = 20_000L, elements = emptyList())
        val older = obsWith(pkg = "com.example.older", timestampMs = 10_000L, elements = emptyList())
        AndroidComputerUseEngine.recordObservation(newer)
        AndroidComputerUseEngine.recordObservation(older)
        assertEquals("com.example.newer", AndroidComputerUseEngine.taskState.value.currentApp)
        assertEquals(newer.fingerprintFnv1a, AndroidComputerUseEngine.getLastObservation()?.fingerprintFnv1a)
    }

    @Test
    fun validateActionRequest_deniesWhenObservationSourceIsNone() {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.audit",
            windowId = 0,
            elements = emptyList(),
            epochId = 0L,
            source = ObservationSource.NONE,
            timestampMs = 10_000L,
            screenWidth = 1080,
            screenHeight = 2400
        )
        val res = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(ComputerActionType.SCROLL, direction = "down"),
            obs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.HARD_DENY, res.decision)
        assertEquals("no_observation", res.riskCategory)
    }

    @Test
    fun openAppLabelLaunch_verifiesNavigationWithoutFalseUnexpectedApp() = runBlocking {
        val before = obsWith(pkg = "com.example.launcher", elements = emptyList())
        val after = obsWith(pkg = "com.android.chrome", timestampMs = 11_000L, elements = emptyList())
        val result = AndroidComputerUseEngine.executeAuthorizedStep(
            stepNumber = 1,
            rawReq = ComputerActionRequest(ComputerActionType.OPEN_APP, appName = "Chrome"),
            observation = before,
            observer = object : ScreenObservationProvider { override suspend fun observe() = after },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome =
                    ActionExecutionOutcome(dispatched = true, verified = false, detail = "launched", nextObservation = after)
            }
        )
        assertTrue(result.outcome.verified)
        assertEquals(ScreenChangeKind.NAVIGATION, result.screenChange)
    }

    @Test
    fun runBoundedWorkflow_pausesOnPermissionDialogWithoutRetry() = runBlocking {
        val obs = obsWith(elements = emptyList())
        val permObs = obsWith(pkg = "com.android.permissioncontroller", timestampMs = 11_000L, elements = emptyList())
        var attempts = 0
        val state = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Continue",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, xNorm = 500, yNorm = 500, maxRetries = 2)),
            observer = object : ScreenObservationProvider { override suspend fun observe() = obs },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    attempts++
                    return ActionExecutionOutcome(dispatched = true, verified = false, detail = "tap", nextObservation = permObs)
                }
            },
            profile = ExecutionProfile.BALANCED
        )
        assertEquals(1, attempts)
        assertEquals(ComputerUseState.WAITING_CONFIRMATION, state.state)
        assertTrue(state.confirmationPrompt.contains("permission", ignoreCase = true))
    }

    @Test
    fun runBoundedWorkflow_stopsWithoutRetryOnUnexpectedApp() = runBlocking {
        val obs = obsWith(pkg = "com.example.audit", elements = emptyList())
        val wrongObs = obsWith(pkg = "com.example.other", timestampMs = 11_000L, elements = emptyList())
        var attempts = 0
        val state = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Open expected app",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.OPEN_APP, appName = "com.example.expected", maxRetries = 2)),
            observer = object : ScreenObservationProvider { override suspend fun observe() = obs },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    attempts++
                    return ActionExecutionOutcome(dispatched = true, verified = false, detail = "launch", nextObservation = wrongObs)
                }
            },
            profile = ExecutionProfile.BALANCED
        )
        assertEquals(1, attempts)
        assertEquals(ComputerUseState.FAILED, state.state)
        assertTrue(state.executionStatus.contains("unexpected", ignoreCase = true))
    }

    @Test
    fun runBoundedWorkflow_stopsWithoutRetryOnUnexpectedDialog() = runBlocking {
        val obs = obsWith(elements = emptyList())
        val dialogObs = obsWith(
            timestampMs = 11_000L,
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#D1", text = "Rate app", contentDescription = "", hint = "",
                    resourceId = "id/dialog", className = "android.widget.Dialog",
                    bounds = IntRect(100, 500, 900, 1000), visible = true
                )
            )
        )
        var attempts = 0
        val state = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Tap once",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, xNorm = 500, yNorm = 500, maxRetries = 2)),
            observer = object : ScreenObservationProvider { override suspend fun observe() = obs },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    attempts++
                    return ActionExecutionOutcome(dispatched = true, verified = false, detail = "tap", nextObservation = dialogObs)
                }
            },
            profile = ExecutionProfile.BALANCED
        )
        assertEquals(1, attempts)
        assertEquals(ComputerUseState.FAILED, state.state)
        assertTrue(state.executionStatus.contains("dialog", ignoreCase = true))
    }
}
