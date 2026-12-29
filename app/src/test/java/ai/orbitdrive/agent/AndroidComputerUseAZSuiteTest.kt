package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.AutonomousScreenAgent
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AndroidScreenObservationProvider
import ai.orbitdrive.agent.computeruse.BanglaEnglishIntentParser
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseSessionStore
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.MultiAppTaskPlanner
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.vision.ScreenVisionStreamer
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
class AndroidComputerUseAZSuiteTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        ComputerUseSessionStore.clear(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        ComputerUseSessionStore.clear(RuntimeEnvironment.getApplication())
    }

    @Test
    fun rotationAwareCoordinateMapping_transformsAllFourOrientations() {
        val (x0, y0) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(250, 500, 1000, 2000, 0)
        assertEquals(250f, x0, 1f); assertEquals(1000f, y0, 1f)

        val (x90, y90) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(250, 500, 1000, 2000, 1)
        assertEquals(500f, x90, 1f); assertEquals(500f, y90, 1f)

        val (x180, y180) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(250, 500, 1000, 2000, 2)
        assertEquals(750f, x180, 1f); assertEquals(1000f, y180, 1f)

        val (x270, y270) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(250, 500, 1000, 2000, 3)
        assertEquals(500f, x270, 1f); assertEquals(1500f, y270, 1f)
    }

    @Test
    fun ocrFallbackMerge_populatesEmptyTree_andNeverLeaksProtectedScreen() {
        val empty = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.canvas",
            windowId = 1,
            elements = emptyList(),
            epochId = 1L,
            source = ObservationSource.ACCESSIBILITY_TREE
        )
        val ocrEl = ScreenElement(
            index = 0, id = "#O1", text = "Sign In", contentDescription = "", hint = "",
            resourceId = "", className = "android.widget.TextView",
            bounds = IntRect(100, 200, 400, 280), clickable = true, visible = true
        )
        val merged = VisualGroundingAndObservation.mergeOcrFallback(empty, listOf(ocrEl))
        assertEquals(ObservationSource.OCR, merged.source)
        assertTrue(merged.visibleTexts.contains("Sign In"))

        val protectedObs = empty.copy(isProtected = true)
        val untouched = VisualGroundingAndObservation.mergeOcrFallback(protectedObs, listOf(ocrEl))
        assertTrue(untouched.elements.isEmpty())
    }

    @Test
    fun contextualReferenceAndAmbiguousHighRisk_workInBanglaAndEnglish() {
        val tapIt = BanglaEnglishIntentParser.resolveContextual("tap it", lastTargetLabel = "Search")
        assertTrue(tapIt is ParsedComputerIntent.Action)
        assertEquals("Search", (tapIt as ParsedComputerIntent.Action).request.targetQuery)

        val openItBn = BanglaEnglishIntentParser.resolveContextual("ওইটা খোলো", lastAppName = "YouTube")
        assertTrue(openItBn is ParsedComputerIntent.Action)
        assertEquals("YouTube", (openItBn as ParsedComputerIntent.Action).request.appName)

        val sendAmbig = BanglaEnglishIntentParser.resolveContextual("send it")
        assertTrue(sendAmbig is ParsedComputerIntent.NeedsClarification)

        val deleteBnAmbig = BanglaEnglishIntentParser.resolveContextual("মুছে ফেলো")
        assertTrue(deleteBnAmbig is ParsedComputerIntent.NeedsClarification)
    }

    @Test
    fun multiAppTaskPlanner_deduplicatesConsecutiveClauses_andTracksNextPendingStep() {
        val plan = MultiAppTaskPlanner.decompose("Open Chrome, open Chrome, then read headline")
        assertNotNull(plan)
        assertEquals(2, plan!!.steps.size)
        val first = MultiAppTaskPlanner.nextPendingStep(plan, emptySet())
        assertEquals(0, first?.index)
        val second = MultiAppTaskPlanner.nextPendingStep(plan, setOf(0))
        assertEquals(1, second?.index)
        assertNull(MultiAppTaskPlanner.nextPendingStep(plan, setOf(0, 1)))
    }

    @Test
    fun adaptiveStreamingCadence_slowsOnBatterySaverAndLowRam() {
        val normalMp = ScreenVisionStreamer.recommendedIntervalMs(true, false, false)
        val saverMp = ScreenVisionStreamer.recommendedIntervalMs(true, true, false)
        val lowRamMp = ScreenVisionStreamer.recommendedIntervalMs(true, false, true)
        assertTrue(saverMp > normalMp)
        assertTrue(lowRamMp > saverMp)

        val normalA11y = ScreenVisionStreamer.recommendedIntervalMs(false, false, false)
        val lowRamA11y = ScreenVisionStreamer.recommendedIntervalMs(false, false, true)
        assertTrue(lowRamA11y > normalA11y)
    }

    @Test
    fun sessionPersistenceAndRecovery_restoresPausedAndRejectsStaleOrCancelled() {
        val ctx = RuntimeEnvironment.getApplication()
        AndroidComputerUseEngine.startTask("Open Chrome then search weather", profile = ExecutionProfile.SAFE)
        val sid = AndroidComputerUseEngine.currentSessionId()
        assertTrue(AndroidComputerUseEngine.isSessionCurrent(sid))
        AndroidComputerUseEngine.persistSession(ctx)

        // Reset memory state to simulate process death
        AndroidComputerUseEngine.resetForTest()
        assertFalse(AndroidComputerUseEngine.isSessionCurrent(sid))
        assertFalse(AndroidComputerUseEngine.restoreRecoverableSession(ctx, expectedSessionId = "wrong_session"))
        assertTrue(AndroidComputerUseEngine.restoreRecoverableSession(ctx, expectedSessionId = sid))
        val restored = AndroidComputerUseEngine.taskState.value
        assertEquals(ComputerUseState.PAUSED, restored.state)
        assertEquals(ExecutionProfile.SAFE, restored.executionProfile)
        assertTrue(ExecutionControlGate.isUserPaused())

        // Cancelled task must NOT auto-restore
        AndroidComputerUseEngine.emergencyStop("User cancelled")
        AndroidComputerUseEngine.persistSession(ctx)
        AndroidComputerUseEngine.resetForTest()
        assertFalse(AndroidComputerUseEngine.restoreRecoverableSession(ctx))
    }

    @Test
    fun capabilitySnapshot_andPasswordMaskingInFormatObservationTree() {
        val ctx = RuntimeEnvironment.getApplication()
        val caps = AndroidScreenObservationProvider.inspectCapabilities(ctx)
        assertTrue(caps.apiLevel >= 26)
        assertTrue(caps.summary.contains("API "))

        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.login",
            windowId = 3,
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "TopSecret123!", contentDescription = "", hint = "Password",
                    resourceId = "id/pwd", className = "android.widget.EditText",
                    bounds = IntRect(100, 300, 900, 400), editable = true, password = true, visible = true
                ),
                ScreenElement(
                    index = 1, id = "#P2", text = "Sign in", contentDescription = "", hint = "",
                    resourceId = "id/btn_signin", className = "android.widget.Button",
                    bounds = IntRect(100, 500, 900, 620), clickable = true, visible = true
                )
            ),
            epochId = 1L
        )
        val formatted = AutonomousScreenAgent.formatObservationTree(obs)
        assertFalse(formatted.contains("TopSecret123!"))
        assertTrue(formatted.contains("Sign in"))
    }

    @Test
    fun executionProfiles_andMeasuredStepLatency() = runBlocking {
        assertTrue(ExecutionProfile.SAFE.postActionSettleMs > ExecutionProfile.BALANCED.postActionSettleMs)
        assertTrue(ExecutionProfile.BALANCED.postActionSettleMs > ExecutionProfile.FAST.postActionSettleMs)
        assertTrue(ExecutionProfile.SAFE.minGroundingConfidence > ExecutionProfile.FAST.minGroundingConfidence)

        val before = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.a",
            windowId = 1,
            elements = listOf(
                ScreenElement(
                    index = 0, id = "#P1", text = "Open", contentDescription = "", hint = "",
                    resourceId = "id/open", className = "android.widget.Button",
                    bounds = IntRect(50, 200, 300, 300), clickable = true, visible = true
                )
            ),
            epochId = 1L
        )
        val after = before.copy(packageName = "com.example.b", fingerprintFnv1a = 999L)
        val t0 = System.nanoTime()
        val res = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Tap Open",
            plannedActions = listOf(ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Open")),
            observer = object : ScreenObservationProvider { override suspend fun observe() = before },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                    ActionExecutionOutcome(true, true, "Opened", "ok", nextObservation = after)
            },
            profile = ExecutionProfile.FAST
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertEquals(ComputerUseState.COMPLETED, res.state)
        assertTrue(res.metrics.endToEndMs >= 0L)
        println("PERF_SAMPLE: groundMs=${res.metrics.observationToGroundingMs}, actMs=${res.metrics.groundingToActionMs}, verifyMs=${res.metrics.actionToVerificationMs}, wallMs=$elapsedMs")
    }
}
