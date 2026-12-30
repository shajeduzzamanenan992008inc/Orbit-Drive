package ai.orbitdrive.agent.control

import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseSessionStore
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.computeruse.InteractionSpeed
import ai.orbitdrive.agent.computeruse.InteractionSpeedConfig
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import android.view.KeyEvent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InteractionSpeedAndShortcutsTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    @After
    fun tearDown() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    @Test
    fun interactionSpeedScalesGestureDurationAndSettleSafely() {
        val slow = InteractionSpeedConfig(mode = InteractionSpeed.SLOW)
        val normal = InteractionSpeedConfig(mode = InteractionSpeed.NORMAL)
        val fast = InteractionSpeedConfig(mode = InteractionSpeed.FAST)
        val custom = InteractionSpeedConfig(mode = InteractionSpeed.CUSTOM, customDurationScale = 5.0f, customSettleMs = 10L)

        assertTrue(slow.effectiveGestureDurationMs(300L) > normal.effectiveGestureDurationMs(300L))
        assertTrue(fast.effectiveGestureDurationMs(300L) < normal.effectiveGestureDurationMs(300L))
        // Custom scale and settle must clamp safely within OS bounds.
        assertEquals(2_500L, custom.effectiveGestureDurationMs(1_500L))
        assertEquals(80L, custom.effectiveSettleMs(ExecutionProfile.BALANCED))
        assertTrue(slow.effectiveSettleMs(ExecutionProfile.BALANCED) >= 650L)
        assertTrue(fast.effectiveSettleMs(ExecutionProfile.BALANCED) < normal.effectiveSettleMs(ExecutionProfile.BALANCED))
    }

    @Test
    fun executeAuthorizedStepAppliesInteractionSpeedToSwipeDuration() = runBlocking {
        AndroidComputerUseEngine.resetForTest()
        AndroidComputerUseEngine.setInteractionSpeed(InteractionSpeedConfig(mode = InteractionSpeed.SLOW))

        val obs = ScreenObservation(
            packageName = "com.example.browser",
            screenTitle = "Feed",
            windowId = 1,
            timestampMs = System.currentTimeMillis(),
            epochId = 1L,
            source = ObservationSource.ACCESSIBILITY_TREE,
            elements = emptyList(),
            visibleTexts = listOf("Feed"),
            interactiveCount = 0,
            loadingDetected = false,
            dialogDetected = false,
            permissionDialogDetected = false,
            fingerprintFnv1a = 101L,
            confidence = 1f
        )
        val capturedDuration = AtomicLong(0L)
        val res = AndroidComputerUseEngine.executeAuthorizedStep(
            rawReq = ComputerActionRequest(
                type = ComputerActionType.SWIPE,
                xNorm = 500,
                yNorm = 800,
                endXNorm = 500,
                endYNorm = 200,
                durationMs = 300L
            ),
            observation = obs,
            observer = object : ScreenObservationProvider {
                override suspend fun observe(): ScreenObservation = obs.copy(fingerprintFnv1a = 202L)
            },
            executor = object : ComputerActionExecutor {
                override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                    capturedDuration.set(request.durationMs)
                    return ActionExecutionOutcome(dispatched = true, verified = true, detail = "ok", nextObservation = obs.copy(fingerprintFnv1a = 202L))
                }
            },
            runEpoch = AndroidComputerUseEngine.currentEpoch(),
            stepNumber = 1
        )

        assertTrue(res.outcome.verified)
        assertEquals(465L, capturedDuration.get())
    }

    @Test
    fun sessionStorePersistsAndRestoresInteractionSpeedConfig() {
        val ctx = RuntimeEnvironment.getApplication()
        AndroidComputerUseEngine.resetForTest()
        AndroidComputerUseEngine.setInteractionSpeed(
            InteractionSpeedConfig(mode = InteractionSpeed.CUSTOM, customDurationScale = 1.8f, customSettleMs = 540L)
        )
        val state = AndroidComputerUseEngine.taskState.value.copy(
            sessionId = "sess_speed_test",
            taskId = "task_speed_test",
            goal = "Test speed persistence",
            state = ComputerUseState.PAUSED
        )
        ComputerUseSessionStore.save(ctx, state)

        AndroidComputerUseEngine.resetForTest()
        assertTrue(AndroidComputerUseEngine.restoreRecoverableSession(ctx, expectedSessionId = "sess_speed_test"))
        val restored = AndroidComputerUseEngine.taskState.value.interactionSpeed
        assertEquals(InteractionSpeed.CUSTOM, restored.mode)
        assertEquals(1.8f, restored.customDurationScale, 0.001f)
        assertEquals(540L, restored.customSettleMs)
    }

    @Test
    fun hardwareShortcutsRequireCtrlShiftAndRespectPlaySafeFlag() {
        // Plain typing and single-modifier combos must NEVER be intercepted.
        assertNull(AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, false, false))
        assertNull(AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, true, false))
        assertNull(AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, false, true))
        assertNull(AndroidControlShortcuts.match(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_X, true, true))
        assertNull(AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, true, true, repeatCount = 1))

        assertEquals(
            AndroidControlShortcut.EMERGENCY_STOP,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, true, true)
        )
        assertEquals(
            AndroidControlShortcut.PAUSE,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_P, true, true)
        )
        assertEquals(
            AndroidControlShortcut.TOGGLE_MUTE,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_M, true, true)
        )
        assertEquals(
            AndroidControlShortcut.TOGGLE_VOICE_TEXT_MODALITY,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, true, true)
        )
        // Screen-control shortcuts must remain disabled in default Play-safe builds.
        assertNull(
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_S, true, true, screenControlEnabled = false)
        )
        assertEquals(
            AndroidControlShortcut.TOGGLE_SCREEN_SHARE,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_S, true, true, screenControlEnabled = true)
        )
        assertNull(
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_O, true, true, screenControlEnabled = false)
        )
        assertEquals(
            AndroidControlShortcut.TOGGLE_OVERLAY_ANNOTATIONS,
            AndroidControlShortcuts.match(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_O, true, true, screenControlEnabled = true)
        )
    }
}
