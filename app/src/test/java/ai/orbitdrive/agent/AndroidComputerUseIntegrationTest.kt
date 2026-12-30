package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.AutonomousScreenAgent
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AnnotationKind
import ai.orbitdrive.agent.computeruse.BanglaEnglishIntentParser
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.MultiAppTaskPlanner
import ai.orbitdrive.agent.computeruse.OverlayAnnotationBridge
import ai.orbitdrive.agent.computeruse.OverlayVisualSettings
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualAnnotationSpec
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.service.McpState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM integration tests for Orbit-Drive's unified Android Computer Use pipeline,
 * real-time collaboration controls (partial speech, live redirect, modality switching),
 * overlay annotation bridge, execution profiles, and multi-app planning.
 * Uses fake adapters where Android system services are unavailable on JVM — NOT device tests.
 */
class AndroidComputerUseIntegrationTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        McpState.setHighlight(null)
    }

    private fun element(
        index: Int,
        text: String,
        bounds: IntRect = IntRect(100, 300 + index * 120, 900, 400 + index * 120),
        clickable: Boolean = true,
        password: Boolean = false
    ) = ScreenElement(
        index = index,
        id = "el_$index",
        text = text,
        contentDescription = "",
        hint = "",
        resourceId = "",
        className = "android.widget.Button",
        bounds = bounds,
        clickable = clickable,
        hasClickAction = clickable,
        enabled = true,
        password = password,
        visible = true
    )

    @Test
    fun partialSpeech_updatesDraftAndHandlesImmediateSafetyControls() {
        val taskId = AndroidComputerUseEngine.startTask("Scroll feed")

        // Ambiguous/non-control partial transcript never cancels or executes consequential action.
        val draft = AndroidComputerUseEngine.handlePartialSpeech("send email to")
        assertEquals(ParsedComputerIntent.Unknown, draft)
        assertEquals("send email to", AndroidComputerUseEngine.taskState.value.partialTranscript)
        assertEquals("VOICE", AndroidComputerUseEngine.taskState.value.inputModality)
        assertTrue(AndroidComputerUseEngine.taskState.value.isRunning)
        assertEquals(taskId, AndroidComputerUseEngine.taskState.value.taskId)

        // Immediate stop-scrolling partial triggers live redirect & cancels obsolete step.
        val stopScroll = AndroidComputerUseEngine.handlePartialSpeech("stop scrolling")
        assertEquals(ParsedComputerIntent.StopScrolling, stopScroll)
        assertNotNull(AndroidComputerUseEngine.peekPendingRedirect())

        // Immediate don't-click in Bangla.
        val dontClick = AndroidComputerUseEngine.handlePartialSpeech("ওই বাটনে ক্লিক কোরো না।")
        assertEquals(ParsedComputerIntent.DontClick, dontClick)

        // Immediate cancel on partial speech engages emergency stop.
        AndroidComputerUseEngine.handlePartialSpeech("emergency stop")
        assertEquals(ComputerUseState.CANCELLED, AndroidComputerUseEngine.taskState.value.state)
        assertTrue(ExecutionControlGate.isUserPaused())
    }

    @Test
    fun modalitySwitching_preservesTaskIdentityHistoryAndState() {
        val taskId = AndroidComputerUseEngine.startTask("Open Chrome and check news", modality = "VOICE")
        AndroidComputerUseEngine.setLiveAudioActive(true)
        assertEquals("VOICE", AndroidComputerUseEngine.taskState.value.inputModality)
        assertTrue(AndroidComputerUseEngine.taskState.value.liveAudioActive)

        AndroidComputerUseEngine.switchModality("TEXT")
        val afterText = AndroidComputerUseEngine.taskState.value
        assertEquals(taskId, afterText.taskId)
        assertEquals("TEXT", afterText.inputModality)
        assertEquals("Open Chrome and check news", afterText.goal)
        assertTrue(afterText.isRunning)

        AndroidComputerUseEngine.switchModality("VOICE")
        assertEquals(taskId, AndroidComputerUseEngine.taskState.value.taskId)
        assertEquals("VOICE", AndroidComputerUseEngine.taskState.value.inputModality)
    }

    @Test
    fun liveRedirects_parseEnglishAndBanglaAndQueueInterruption() {
        AndroidComputerUseEngine.startTask("Open Chrome")
        val startEpoch = AndroidComputerUseEngine.currentEpoch()

        val enRedir = AndroidComputerUseEngine.applyLiveFeedback("Actually, open Firefox instead.")
        assertTrue(enRedir is ParsedComputerIntent.Redirect)
        assertEquals("Firefox", (enRedir as ParsedComputerIntent.Redirect).newAppOrGoal)
        assertTrue(AndroidComputerUseEngine.currentEpoch() > startEpoch)
        val pending = AndroidComputerUseEngine.consumePendingRedirect()
        assertNotNull(pending)
        assertEquals("Firefox", pending?.newAppOrGoal)

        val bnRedir = BanglaEnglishIntentParser.parse("এটা বাদ দাও, অন্য অ্যাপ খোলো।")
        assertTrue(bnRedir is ParsedComputerIntent.Redirect)

        val ordEn = BanglaEnglishIntentParser.parse("Use the second result.")
        assertTrue(ordEn is ParsedComputerIntent.SelectOrdinal)
        assertEquals(2, (ordEn as ParsedComputerIntent.SelectOrdinal).ordinal)

        assertTrue(BanglaEnglishIntentParser.isHighConfidenceActionablePartial("go back"))
        assertFalse(BanglaEnglishIntentParser.isHighConfidenceActionablePartial("send payment"))
    }

    @Test
    fun multiAppPlanner_decomposesEnglishAndBanglaWorkflows() {
        val enPlan = MultiAppTaskPlanner.decompose("Open Chrome, find the official website, read the relevant information, then open Settings")
        assertNotNull(enPlan)
        assertEquals(4, enPlan!!.steps.size)
        assertEquals(ComputerActionType.OPEN_APP, enPlan.steps[0].actionHint.type)
        assertEquals("Chrome", enPlan.steps[0].targetApp)
        assertEquals(0, enPlan.steps[1].dependsOnStepIndex)
        assertEquals(ComputerActionType.OPEN_SETTING, enPlan.steps[3].actionHint.type)
        assertEquals("Settings", enPlan.steps[3].targetApp)

        val bnPlan = MultiAppTaskPlanner.decompose("Chrome খোলো, তারপর Settings-এ যাও")
        assertNotNull(bnPlan)
        assertEquals(2, bnPlan!!.steps.size)
        assertEquals(ComputerActionType.OPEN_APP, bnPlan.steps[0].actionHint.type)
        assertEquals(1, bnPlan.steps[1].index)
    }

    @Test
    fun overlayAnnotationBridge_enforcesRotationFingerprintVisibilityAndProtection() {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.android.chrome",
            windowId = 1,
            elements = listOf(element(0, "Search")),
            epochId = 1L,
            timestampMs = 1_000L
        ).copy(displayRotation = 0)

        val spec = VisualAnnotationSpec(
            kind = AnnotationKind.HIGHLIGHT,
            bounds = IntRect(100, 300, 900, 400),
            text = "Search box",
            stepNumber = 2,
            observationFingerprint = obs.fingerprintFnv1a,
            displayRotation = 0
        )

        val settings = OverlayVisualSettings(accentColorHex = "#34D399", textScale = 1.2f, animationsEnabled = false)
        assertTrue(OverlayAnnotationBridge.publish(spec, obs, settings))
        val published = McpState.highlight.value
        assertNotNull(published)
        assertEquals("#34D399", published?.accentColorHex)
        assertEquals(1.2f, published?.textScale ?: 0f, 0.001f)
        assertFalse(published?.animate ?: true)
        assertEquals(1, published?.badges?.size)
        assertEquals(2, published?.badges?.first()?.number)

        // Rotation change invalidates annotation immediately.
        val rotatedObs = obs.copy(displayRotation = 1)
        assertFalse(VisualGroundingAndObservation.isAnnotationFresh(spec, rotatedObs))
        assertFalse(OverlayAnnotationBridge.publish(spec, rotatedObs, settings))
        assertNull(McpState.highlight.value)

        // Protected screen always suppresses overlay.
        val protectedObs = obs.copy(isProtected = true)
        assertFalse(OverlayAnnotationBridge.publish(spec, protectedObs, settings))
        assertNull(McpState.highlight.value)

        // Hidden toggle suppresses overlay.
        assertFalse(OverlayAnnotationBridge.publish(spec, obs, settings.copy(annotationsVisible = false)))
        assertNull(McpState.highlight.value)
    }

    @Test
    fun executionProfiles_andActionMapping_differentiateRealBehavior() {
        assertTrue(ExecutionProfile.SAFE.minGroundingConfidence > ExecutionProfile.BALANCED.minGroundingConfidence)
        assertTrue(ExecutionProfile.SAFE.postActionSettleMs > ExecutionProfile.FAST.postActionSettleMs)
        assertTrue(ExecutionProfile.SAFE.verificationTimeoutMs > ExecutionProfile.FAST.verificationTimeoutMs)
        assertEquals(0L, ExecutionProfile.SAFE.reuseObservationWindowMs)
        assertTrue(ExecutionProfile.FAST.reuseObservationWindowMs > ExecutionProfile.BALANCED.reuseObservationWindowMs)
        assertEquals(1, ExecutionProfile.FAST.maxRetriesPerStep)

        val openReq = AutonomousScreenAgent.toComputerActionRequest("OPEN_APP", "", null, null, "Chrome", "", "Launch Chrome")
        assertEquals(ComputerActionType.OPEN_APP, openReq?.type)
        assertEquals("Chrome", openReq?.appName)

        val settingReq = AutonomousScreenAgent.toComputerActionRequest("OPEN_SETTING", "", null, null, "wifi", "", "Open Wi-Fi")
        assertEquals(ComputerActionType.OPEN_SETTING, settingReq?.type)
        assertEquals("wifi", settingReq?.settingKey)

        val tapNodeReq = AutonomousScreenAgent.toComputerActionRequest("TAP_NODE", "#P4", null, null, "", "Next", "Tap Next")
        assertEquals("#P4", tapNodeReq?.nodeId)
        assertEquals("Next", tapNodeReq?.targetQuery)

        assertNull(AutonomousScreenAgent.toComputerActionRequest("UNKNOWN_TOOL", "", null, null, "", "", ""))
    }

    @Test
    fun sessionTermination_cleansLiveAudioAnnotationsAndActiveTask() = runBlocking {
        AndroidComputerUseEngine.setLiveAudioActive(true)
        AndroidComputerUseEngine.startTask("Open Notes")
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.notes",
            windowId = 1,
            elements = listOf(element(0, "New Note")),
            epochId = 1L,
            timestampMs = 1_000L
        )
        AndroidComputerUseEngine.recordObservation(obs)
        AndroidComputerUseEngine.recordAnnotation(
            VisualAnnotationSpec(
                kind = AnnotationKind.RECT,
                bounds = IntRect(100, 300, 900, 400),
                text = "New Note",
                observationFingerprint = obs.fingerprintFnv1a
            ),
            obs
        )
        assertNotNull(McpState.highlight.value)

        AndroidComputerUseEngine.onSessionTerminated("permission_revoked")
        assertFalse(AndroidComputerUseEngine.taskState.value.liveAudioActive)
        assertEquals(ComputerUseState.CANCELLED, AndroidComputerUseEngine.taskState.value.state)
        assertTrue(AndroidComputerUseEngine.taskState.value.activeAnnotations.isEmpty())
        assertNull(McpState.highlight.value)
    }

    @Test
    fun executeAuthorizedStep_enforcesSinglePipelineWithSafeProfileConfidence() = runBlocking {
        AndroidComputerUseEngine.setExecutionProfile(ExecutionProfile.SAFE)
        AndroidComputerUseEngine.startTask("Tap partial match")
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.app",
            windowId = 1,
            elements = listOf(element(0, "Explore featured videos", clickable = false)),
            epochId = 1L,
            timestampMs = 1_000L
        )
        val afterObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.app",
            windowId = 2,
            elements = listOf(element(0, "Videos List")),
            epochId = 1L,
            timestampMs = 1_200L
        )
        var calls = 0
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = afterObs
        }
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                calls++
                return ActionExecutionOutcome(true, true, "tapped", "ok", afterObs)
            }
        }

        // Substring match has lower confidence than exact match — SAFE profile blocks it, BALANCED allows it.
        val req = ComputerActionRequest(ComputerActionType.TAP, targetQuery = "featured")
        val safeRes = AndroidComputerUseEngine.executeAuthorizedStep(1, req, obs, observer, executor)
        assertTrue(safeRes.blocked)
        assertEquals(0, calls)

        AndroidComputerUseEngine.setExecutionProfile(ExecutionProfile.BALANCED)
        AndroidComputerUseEngine.startTask("Tap partial match")
        val balancedRes = AndroidComputerUseEngine.executeAuthorizedStep(1, req, obs, observer, executor)
        assertFalse(balancedRes.blocked)
        assertTrue(balancedRes.outcome.verified)
        assertEquals(1, calls)
    }
}
