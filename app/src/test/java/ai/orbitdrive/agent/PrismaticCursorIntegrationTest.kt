package ai.orbitdrive.agent

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.GroundedTarget
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.overlay.CursorActionFeedback
import ai.orbitdrive.agent.overlay.CursorAtlasAsset
import ai.orbitdrive.agent.overlay.CursorCoordinateSystem
import ai.orbitdrive.agent.overlay.OrbitDriveCursorView
import ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge
import ai.orbitdrive.agent.overlay.PrismaticCursorMath
import ai.orbitdrive.agent.overlay.PrismaticCursorPackManager
import ai.orbitdrive.agent.overlay.PrismaticCursorPreferences
import ai.orbitdrive.agent.overlay.PrismaticCursorRenderer
import ai.orbitdrive.agent.overlay.PrismaticCursorRole
import ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter
import ai.orbitdrive.agent.overlay.PrismaticCursorSettings
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.service.McpState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrismaticCursorIntegrationTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PrismaticCursorRoleRouter.resetForTest()
        PrismaticCursorPackManager.clearCache()
        McpState.clearCursor()
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    @After
    fun tearDown() {
        PrismaticCursorRoleRouter.resetForTest()
        McpState.clearCursor()
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    // ---------------------------------------------------------------------------------------------
    // Phase 5: Coordinate system (rotation, density, overlay origin, bounds, hotspots)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun coordinate_system_maps_rotation_density_bounds_and_overlay_origin() {
        val p0 = CursorCoordinateSystem.normalizedToDisplay(250, 500, 1000, 2000, 0)
        assertEquals(250f, p0.x, 0.01f)
        assertEquals(1000f, p0.y, 0.01f)

        val p90 = CursorCoordinateSystem.normalizedToDisplay(250, 500, 1000, 2000, 1)
        assertEquals(500f, p90.x, 0.01f)
        assertEquals(500f, p90.y, 0.01f)

        val p180 = CursorCoordinateSystem.normalizedToDisplay(250, 500, 1000, 2000, 2)
        assertEquals(750f, p180.x, 0.01f)
        assertEquals(1000f, p180.y, 0.01f)

        val p270 = CursorCoordinateSystem.normalizedToDisplay(250, 500, 1000, 2000, 3)
        assertEquals(500f, p270.x, 0.01f)
        assertEquals(1500f, p270.y, 0.01f)

        // Normalization of rotation values
        assertEquals(1, CursorCoordinateSystem.normalizeRotation(5))
        assertEquals(0, CursorCoordinateSystem.normalizeRotation(-4))

        // Bounds clamping and non-finite inputs
        val clamped = CursorCoordinateSystem.clampToDisplay(-50f, 99_999f, 1080, 2400)
        assertEquals(1f, clamped.x, 0.01f)
        assertEquals(2399f, clamped.y, 0.01f)
        val nonFinite = CursorCoordinateSystem.clampToDisplay(Float.NaN, Float.POSITIVE_INFINITY, 1080, 2400)
        assertEquals(1f, nonFinite.x, 0.01f)
        assertEquals(1f, nonFinite.y, 0.01f)

        // Overlay window origin subtraction (cutout / inset / window offset)
        val local = CursorCoordinateSystem.displayToOverlayLocal(1060f, 2390f, 0, 0, 1080, 2400)
        assertEquals(1060f, local.x, 0.01f)
        assertEquals(2390f, local.y, 0.01f)
        val shifted = CursorCoordinateSystem.displayToOverlayLocal(120f, 220f, 100, 50, 1080, 2400)
        assertEquals(20f, shifted.x, 0.01f)
        assertEquals(170f, shifted.y, 0.01f)
        val offscreen = CursorCoordinateSystem.displayToOverlayLocal(-500f, 9999f, 0, 10, 1080, 2400)
        assertEquals(1f, offscreen.x, 0.01f)
        assertEquals(2399f, offscreen.y, 0.01f)
        val back = CursorCoordinateSystem.overlayLocalToDisplay(20f, 170f, 100, 50)
        assertEquals(120f, back.x, 0.01f)
        assertEquals(220f, back.y, 0.01f)

        // Density scaling
        assertEquals(93.5f, CursorCoordinateSystem.dpToPx(34f, 2.75f), 0.001f)
        assertEquals(34f, CursorCoordinateSystem.pxToDp(93.5f, 2.75f), 0.001f)

        // Rotation size swap
        assertEquals(2400 to 1080, CursorCoordinateSystem.displaySizeForRotation(1080, 2400, 1))
        assertEquals(2400 to 1080, CursorCoordinateSystem.displaySizeForRotation(1080, 2400, 3))
        assertEquals(1080 to 2400, CursorCoordinateSystem.displaySizeForRotation(1080, 2400, 0))
        assertEquals(1080 to 2400, CursorCoordinateSystem.displaySizeForRotation(1080, 2400, 2))

        // Hotspot alignment matches the pure cursor math
        val topLeft = CursorCoordinateSystem.frameTopLeftForHotspot(
            hotspotX = 15, hotspotY = 15, frameWidth = 32, frameHeight = 32,
            drawnWidth = 64f, drawnHeight = 64f, tipX = 300f, tipY = 400f
        )
        assertEquals(270f, topLeft.x, 0.001f)
        assertEquals(370f, topLeft.y, 0.001f)
        val (ox, oy) = PrismaticCursorMath.computeHotspotOffsetPx(15, 15, 32, 32, 64f, 64f)
        assertEquals(300f + ox, topLeft.x, 0.001f)
        assertEquals(400f + oy, topLeft.y, 0.001f)
    }

    // ---------------------------------------------------------------------------------------------
    // Phase 4: Role defaults, temporary overrides, return to Working In Background
    // ---------------------------------------------------------------------------------------------

    @Test
    fun default_role_is_working_in_background_and_persists_across_reload() {
        PrismaticCursorPreferences.restoreDefaults(app)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorPreferences.current(app).defaultRole)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentDefaultRole())
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE)
        )
        assertNotEquals(
            PrismaticCursorRole.NORMAL_SELECT,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE)
        )

        PrismaticCursorPreferences.update(app) { it.copy(defaultRole = PrismaticCursorRole.PRECISION_SELECT) }
        val reloaded = PrismaticCursorPreferences.reload(app)
        assertEquals(PrismaticCursorRole.PRECISION_SELECT, reloaded.defaultRole)
        assertEquals(PrismaticCursorRole.PRECISION_SELECT, PrismaticCursorRoleRouter.currentDefaultRole())
        assertEquals(
            PrismaticCursorRole.PRECISION_SELECT,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE)
        )

        val restored = PrismaticCursorPreferences.restoreDefaults(app)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, restored.defaultRole)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentDefaultRole())
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)
    }

    @Test
    fun temporary_role_override_returns_to_default_role() {
        PrismaticCursorRoleRouter.resetForTest()
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        assertTrue(PrismaticCursorRoleRouter.beginTemporaryRole(PrismaticCursorRole.LINK_SELECT, nowMs = 1_000L))
        assertEquals(PrismaticCursorRole.LINK_SELECT, PrismaticCursorRoleRouter.currentRole.value)
        assertTrue(PrismaticCursorRoleRouter.endTemporaryRole(nowMs = 2_000L))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        // Engine action state is the base role; temporary overrides still return to it.
        PrismaticCursorRoleRouter.setEngineStateRole(PrismaticCursorRole.BUSY, forceImmediate = true)
        assertEquals(PrismaticCursorRole.BUSY, PrismaticCursorRoleRouter.currentRole.value)
        assertTrue(PrismaticCursorRoleRouter.beginTemporaryRole(PrismaticCursorRole.TEXT_SELECT, nowMs = 3_000L))
        assertEquals(PrismaticCursorRole.TEXT_SELECT, PrismaticCursorRoleRouter.currentRole.value)
        assertTrue(PrismaticCursorRoleRouter.endTemporaryRole(nowMs = 4_000L))
        assertEquals(PrismaticCursorRole.BUSY, PrismaticCursorRoleRouter.currentRole.value)

        // Completed / idle engine transitions always return to Working In Background.
        PrismaticCursorRoleRouter.setEngineStateRole(PrismaticCursorRole.WORKING_IN_BACKGROUND, forceImmediate = true)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        // Manual preview is independent and clears back to the default role.
        PrismaticCursorRoleRouter.setManualPreviewRole(PrismaticCursorRole.BUSY)
        assertEquals(PrismaticCursorRole.BUSY, PrismaticCursorRoleRouter.currentRole.value)
        PrismaticCursorRoleRouter.setManualPreviewRole(null)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        // Settings validation rejects non-finite numeric values and keeps default role intact.
        val sanitized = PrismaticCursorSettings(
            animationSpeed = Float.NaN,
            sizeScale = -4f,
            opacity = 9f,
            defaultRole = PrismaticCursorRole.LINK_SELECT
        ).sanitized()
        assertEquals(1.0f, sanitized.animationSpeed, 0.001f)
        assertEquals(0.6f, sanitized.sizeScale, 0.001f)
        assertEquals(1.0f, sanitized.opacity, 0.001f)
        assertEquals(PrismaticCursorRole.LINK_SELECT, sanitized.defaultRole)
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRole.fromWire("not_a_real_role")
        )
    }

    @Test
    fun cursor_view_temporary_role_and_terminal_feedback_return_to_default() {
        PrismaticCursorRoleRouter.resetForTest()
        val view = OrbitDriveCursorView(app)
        view.layout(0, 0, 1080, 2400)

        view.point(
            x = 320f,
            y = 640f,
            press = false,
            label = "Open",
            role = PrismaticCursorRole.LINK_SELECT
        )
        assertEquals(PrismaticCursorRole.LINK_SELECT, view.activeRoleForTest())
        assertEquals(PrismaticCursorRole.LINK_SELECT, PrismaticCursorRoleRouter.currentRole.value)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_500L))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, view.activeRoleForTest())
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        view.setFeedback(CursorActionFeedback.VERIFIED_SUCCESS)
        assertEquals(CursorActionFeedback.VERIFIED_SUCCESS, view.activeFeedbackForTest())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_000L))
        assertEquals(CursorActionFeedback.NONE, view.activeFeedbackForTest())

        view.hideNow()
        view.hideNow() // idempotent cleanup
    }

    // ---------------------------------------------------------------------------------------------
    // Phase 4/6: Action-to-cursor synchronization & honest outcomes
    // ---------------------------------------------------------------------------------------------

    @Test
    fun action_bridge_moves_cursor_and_only_claims_success_when_verified() {
        val obs = sampleObservation()
        val target = GroundedTarget(
            elementId = "#P1",
            label = "Continue",
            resourceId = "id/continue",
            bounds = IntRect(200, 400, 400, 600),
            centerXNorm = 300,
            centerYNorm = 500,
            confidence = 0.95f,
            source = ai.orbitdrive.agent.computeruse.ObservationSource.ACCESSIBILITY_TREE,
            observationTimestampMs = obs.timestampMs,
            observationFingerprint = obs.fingerprintFnv1a
        )
        val tap = ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Continue", target = target)

        PrismaticCursorActionBridge.onActionStarted(tap, obs)
        val started = McpState.cursorEvent.value
        assertNotNull(started)
        assertEquals(300f, started!!.xPx, 0.01f)
        assertEquals(500f, started.yPx, 0.01f)
        assertFalse(started.press)
        assertEquals(PrismaticCursorRole.LINK_SELECT, started.role)
        assertEquals(CursorActionFeedback.DISPATCHING, started.feedback)

        PrismaticCursorActionBridge.onActionFinished(
            tap, obs, ActionExecutionOutcome(true, true, "Tapped Continue", "verified"), verified = true
        )
        val success = McpState.cursorEvent.value!!
        assertTrue(success.press)
        assertEquals(CursorActionFeedback.VERIFIED_SUCCESS, success.feedback)
        assertEquals(CursorActionFeedback.VERIFIED_SUCCESS, PrismaticCursorRoleRouter.actionFeedback.value)

        PrismaticCursorActionBridge.onActionFinished(
            tap, obs, ActionExecutionOutcome(false, false, "Tap rejected", "tap_error"), verified = false
        )
        val failed = McpState.cursorEvent.value!!
        assertFalse(failed.press)
        assertEquals(CursorActionFeedback.FAILED, failed.feedback)
        assertEquals(CursorActionFeedback.FAILED, PrismaticCursorRoleRouter.actionFeedback.value)

        PrismaticCursorActionBridge.onActionFinished(
            tap, obs, ActionExecutionOutcome(true, false, "Tapped (unconfirmed)", "no_change"), verified = false
        )
        val unconfirmed = McpState.cursorEvent.value!!
        assertFalse(unconfirmed.press)
        assertEquals(CursorActionFeedback.NONE, unconfirmed.feedback)
        assertEquals(CursorActionFeedback.NONE, PrismaticCursorRoleRouter.actionFeedback.value)

        // Swipe end coordinates are mapped with rotation.
        val rotated = obs.copy(screenWidth = 1000, screenHeight = 2000, displayRotation = 1)
        val swipe = ComputerActionRequest(
            ComputerActionType.SWIPE,
            xNorm = 500, yNorm = 700, endXNorm = 500, endYNorm = 200,
            direction = "left"
        )
        val startedSwipe = PrismaticCursorActionBridge.onActionStarted(swipe, rotated)!!
        val expectedStart = CursorCoordinateSystem.normalizedToDisplay(500, 700, 1000, 2000, 1)
        assertEquals(expectedStart.x, startedSwipe.xPx, 0.01f)
        assertEquals(expectedStart.y, startedSwipe.yPx, 0.01f)
        assertEquals(PrismaticCursorRole.HORIZONTAL_RESIZE, McpState.cursorEvent.value!!.role)
        PrismaticCursorActionBridge.onActionFinished(
            swipe, rotated, ActionExecutionOutcome(true, true, "Swiped", "verified"), verified = true
        )
        val expectedEnd = CursorCoordinateSystem.normalizedToDisplay(500, 200, 1000, 2000, 1)
        assertEquals(expectedEnd.x, McpState.cursorEvent.value!!.xPx, 0.01f)
        assertEquals(expectedEnd.y, McpState.cursorEvent.value!!.yPx, 0.01f)
    }

    @Test
    fun blocked_and_interrupted_actions_show_unavailable_state_without_press_or_success() {
        val obs = sampleObservation()
        val req = ComputerActionRequest(ComputerActionType.TAP, xNorm = 100, yNorm = 200)

        PrismaticCursorActionBridge.onActionBlocked(req, obs, "Blocked by safety floor")
        val blocked = McpState.cursorEvent.value!!
        assertEquals(PrismaticCursorRole.UNAVAILABLE, blocked.role)
        assertEquals(CursorActionFeedback.FAILED, blocked.feedback)
        assertFalse(blocked.press)

        PrismaticCursorActionBridge.onActionInterrupted(req, obs, "Cancelled")
        val interrupted = McpState.cursorEvent.value!!
        assertEquals(PrismaticCursorRole.UNAVAILABLE, interrupted.role)
        assertEquals(CursorActionFeedback.NONE, interrupted.feedback)
        assertFalse(interrupted.press)

        PrismaticCursorActionBridge.onConfirmationRequired(req, obs, "Confirm send")
        val confirm = McpState.cursorEvent.value!!
        assertEquals(PrismaticCursorRole.HELP_SELECT, confirm.role)
        assertEquals(CursorActionFeedback.NONE, confirm.feedback)
        assertFalse(confirm.press)

        PrismaticCursorActionBridge.onUserTakeover("manual touch")
        assertNull(McpState.cursorEvent.value)
        assertEquals(PrismaticCursorRole.UNAVAILABLE, PrismaticCursorRoleRouter.currentRole.value)

        PrismaticCursorActionBridge.onIdle()
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)
    }

    @Test
    fun cursor_animation_and_bridge_never_execute_computer_use_actions() {
        var executorCalls = 0
        val countingExecutor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                executorCalls++
                return ActionExecutionOutcome(true, true, "should never run", "unexpected")
            }
        }
        val obs = sampleObservation()
        val tap = ComputerActionRequest(ComputerActionType.TAP, xNorm = 300, yNorm = 600)

        val view = OrbitDriveCursorView(app)
        view.layout(0, 0, 1080, 2400)
        view.point(300f, 600f, press = true, label = "Visual only", role = PrismaticCursorRole.LINK_SELECT)
        PrismaticCursorActionBridge.onActionStarted(tap, obs)
        PrismaticCursorActionBridge.onActionFinished(tap, obs, ActionExecutionOutcome(true, true, "done", "ok"), verified = true)
        PrismaticCursorActionBridge.onActionBlocked(tap, obs, "blocked")
        PrismaticCursorActionBridge.onActionInterrupted(tap, obs, "cancelled")
        PrismaticCursorActionBridge.onUserTakeover("test")
        PrismaticCursorActionBridge.onIdle()
        view.hideNow()

        assertEquals(0, executorCalls)
        assertEquals(ComputerUseState.IDLE, AndroidComputerUseEngine.taskState.value.state)
    }

    @Test
    fun latest_cursor_event_replay_returns_only_fresh_events() {
        McpState.clearCursor()
        assertNull(McpState.latestCursorEventIfFresh())

        McpState.notifyCursorPoint(120f, 340f, press = true, label = "Fresh")
        val ev = McpState.cursorEvent.value!!
        assertNotNull(McpState.latestCursorEventIfFresh(maxAgeMs = 1_500L, nowMs = ev.atMs + 100L))
        assertNull(McpState.latestCursorEventIfFresh(maxAgeMs = 1_500L, nowMs = ev.atMs + 5_000L))
        assertNull(McpState.latestCursorEventIfFresh(maxAgeMs = 1_500L, nowMs = ev.atMs - 10L))

        McpState.clearCursor()
        assertNull(McpState.latestCursorEventIfFresh())
        assertNull(McpState.cursorEvent.value)
    }

    // ---------------------------------------------------------------------------------------------
    // Phase 2/10: Renderer fallback & resource safety
    // ---------------------------------------------------------------------------------------------

    @Test
    fun renderer_falls_back_safely_when_atlas_bitmap_is_too_small_or_recycled() {
        val renderer = PrismaticCursorRenderer()
        val settings = PrismaticCursorSettings(enabled = true, glowEnabled = true)
        val tiny = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tiny)
        val asset = CursorAtlasAsset(
            id = "corrupt_atlas",
            role = PrismaticCursorRole.WORKING_IN_BACKGROUND.wireId,
            group = "primary",
            variantId = "default",
            variantLabel = "Default",
            kind = "animated",
            sourceFile = "work.ani",
            sourceFormat = "BMP32",
            sourceSha256 = "0",
            atlasPath = "atlases/work.png",
            atlasSha256 = "0",
            atlasBytes = 10L,
            frameWidth = 32,
            frameHeight = 32,
            atlasColumns = 4,
            atlasRows = 1,
            uniqueFrameCount = 4,
            stepCount = 4,
            sequence = listOf(0, 1, 2, 3),
            durationsJiffies = listOf(2, 2, 2, 2),
            durationsMs = listOf(33, 33, 33, 33),
            totalDurationMs = 132L,
            hotspotX = 5,
            hotspotY = 3,
            hotspotNormX = 5f / 32f,
            hotspotNormY = 3f / 32f
        )

        // Atlas frame is outside the bitmap bounds -> must fall back to procedural art, not throw.
        renderer.drawCursor(
            canvas = canvas,
            role = PrismaticCursorRole.WORKING_IN_BACKGROUND,
            tipX = 8f,
            tipY = 8f,
            baseSizePx = 16f,
            settings = settings,
            elapsedMs = 40L,
            atlasAsset = asset,
            atlasBitmap = tiny,
            feedback = CursorActionFeedback.NONE
        )
        tiny.recycle()
        renderer.drawCursor(
            canvas = canvas,
            role = PrismaticCursorRole.WORKING_IN_BACKGROUND,
            tipX = 8f,
            tipY = 8f,
            baseSizePx = 16f,
            settings = settings,
            elapsedMs = 40L,
            atlasAsset = asset,
            atlasBitmap = tiny,
            feedback = CursorActionFeedback.NONE
        )
        for (role in PrismaticCursorRole.entries) {
            renderer.drawCursor(
                canvas = Canvas(Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)),
                role = role,
                tipX = 64f,
                tipY = 64f,
                baseSizePx = 36f,
                settings = settings,
                elapsedMs = 350L,
                feedback = CursorActionFeedback.NONE
            )
        }
        // Disabled / invalid size draws nothing and never throws.
        renderer.drawCursor(
            canvas = canvas,
            role = PrismaticCursorRole.WORKING_IN_BACKGROUND,
            tipX = 8f,
            tipY = 8f,
            baseSizePx = 0f,
            settings = settings.copy(enabled = false),
            elapsedMs = 10L
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Engine integration: real actions drive cursor; blocked/cancelled never execute
    // ---------------------------------------------------------------------------------------------

    @Test
    fun engine_action_updates_cursor_position_and_honest_outcome() = runBlocking {
        val before = sampleObservation()
        val after = sampleObservation(pkg = "com.example.next")
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = after
        }
        val successExecutor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                ActionExecutionOutcome(true, true, "Tapped Continue", "verified", nextObservation = after)
        }
        val req = ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Continue")

        val res = AndroidComputerUseEngine.executeAuthorizedStep(
            stepNumber = 1,
            rawReq = req,
            observation = before,
            observer = observer,
            executor = successExecutor
        )
        assertFalse(res.blocked)
        assertTrue(res.outcome.dispatched)
        val ev = McpState.cursorEvent.value
        assertNotNull(ev)
        assertEquals(300f, ev!!.xPx, 0.01f)
        assertEquals(500f, ev.yPx, 0.01f)
        assertEquals(PrismaticCursorRole.LINK_SELECT, ev.role)
        assertTrue(ev.press)
        assertEquals(CursorActionFeedback.VERIFIED_SUCCESS, ev.feedback)
    }

    @Test
    fun engine_failed_action_shows_failure_and_never_fake_success() = runBlocking {
        val before = sampleObservation()
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = before
        }
        val failExecutor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation) =
                ActionExecutionOutcome(false, false, "Tap rejected", "tap_error", nextObservation = before)
        }
        val req = ComputerActionRequest(ComputerActionType.TAP, targetQuery = "Continue")
        McpState.clearCursor()

        val res = AndroidComputerUseEngine.executeAuthorizedStep(
            stepNumber = 1,
            rawReq = req,
            observation = before,
            observer = observer,
            executor = failExecutor
        )
        assertFalse(res.outcome.verified)
        val ev = McpState.cursorEvent.value
        assertNotNull(ev)
        assertEquals(CursorActionFeedback.FAILED, ev!!.feedback)
        assertFalse(ev.press)
        assertEquals(CursorActionFeedback.FAILED, PrismaticCursorRoleRouter.actionFeedback.value)
    }

    @Test
    fun engine_safety_blocked_action_never_calls_executor_and_shows_unavailable() = runBlocking {
        val before = sampleObservation()
        var executed = 0
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = before
        }
        val countingExecutor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                executed++
                return ActionExecutionOutcome(true, true, "unexpected", "unexpected")
            }
        }
        // out-of-range normalized coordinate must be hard-denied before dispatch
        val badReq = ComputerActionRequest(ComputerActionType.TAP, xNorm = 5_000, yNorm = 500)

        val res = AndroidComputerUseEngine.executeAuthorizedStep(
            stepNumber = 1,
            rawReq = badReq,
            observation = before,
            observer = observer,
            executor = countingExecutor
        )
        assertTrue(res.blocked)
        assertEquals(0, executed)
        val ev = McpState.cursorEvent.value
        assertNotNull(ev)
        assertEquals(PrismaticCursorRole.UNAVAILABLE, ev!!.role)
        assertEquals(CursorActionFeedback.FAILED, ev.feedback)
        assertFalse(ev.press)
    }

    @Test
    fun engine_interrupted_action_shows_unavailable_and_user_takeover_clears_cursor() = runBlocking {
        val before = sampleObservation()
        var executed = 0
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = before
        }
        val countingExecutor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome {
                executed++
                return ActionExecutionOutcome(true, true, "unexpected", "unexpected")
            }
        }
        ExecutionControlGate.pauseByUserTakeover(reason = "test_interrupt")
        McpState.clearCursor()

        val res = AndroidComputerUseEngine.executeAuthorizedStep(
            stepNumber = 1,
            rawReq = ComputerActionRequest(ComputerActionType.TAP, xNorm = 300, yNorm = 500),
            observation = before,
            observer = observer,
            executor = countingExecutor
        )
        assertTrue(res.cancelled)
        assertEquals(0, executed)
        val interrupted = McpState.cursorEvent.value
        assertNotNull(interrupted)
        assertEquals(PrismaticCursorRole.UNAVAILABLE, interrupted!!.role)
        assertEquals(CursorActionFeedback.NONE, interrupted.feedback)
        assertFalse(interrupted.press)

        AndroidComputerUseEngine.triggerUserTakeover("manual touch")
        assertNull(McpState.cursorEvent.value)
        assertEquals(PrismaticCursorRole.UNAVAILABLE, PrismaticCursorRoleRouter.currentRole.value)
        assertEquals(CursorActionFeedback.NONE, PrismaticCursorRoleRouter.actionFeedback.value)
    }

    @Test
    fun cursor_capability_report_is_truthful_about_missing_permissions() {
        val report = ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.inspect(
            context = app,
            screenControlBuildEnabled = false,
            accessibilityConnected = false,
            overlayPermissionGranted = false,
            screenControlFeatureEnabled = false
        )
        assertFalse(report.visualOverlayAvailable)
        assertFalse(report.gestureInputAvailable)
        assertEquals(ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.PRESENTATION_IN_APP_ONLY, report.activePresentation)
        assertTrue(report.limitation.contains("Play-safe"))
        assertTrue(report.alternative.isNotBlank())

        val overlayOnly = ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.inspect(
            context = app,
            screenControlBuildEnabled = true,
            accessibilityConnected = false,
            overlayPermissionGranted = true,
            screenControlFeatureEnabled = false
        )
        assertTrue(overlayOnly.visualOverlayAvailable)
        assertFalse(overlayOnly.gestureInputAvailable)
        assertEquals(ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.PRESENTATION_APP_OVERLAY, overlayOnly.activePresentation)
        assertTrue(overlayOnly.limitation.contains("No input control"))

        val accessibility = ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.inspect(
            context = app,
            screenControlBuildEnabled = true,
            accessibilityConnected = true,
            overlayPermissionGranted = false,
            screenControlFeatureEnabled = true
        )
        assertTrue(accessibility.visualOverlayAvailable)
        assertTrue(accessibility.gestureInputAvailable)
        assertEquals(ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities.PRESENTATION_ACCESSIBILITY, accessibility.activePresentation)
    }

    // ---------------------------------------------------------------------------------------------

    private fun sampleObservation(
        pkg: String = "com.example.app",
        ts: Long = System.currentTimeMillis()
    ): ScreenObservation {
        val elements = listOf(
            ScreenElement(
                index = 0,
                id = "#P1",
                text = "Continue",
                contentDescription = "",
                hint = "",
                resourceId = "id/continue",
                className = "android.widget.Button",
                bounds = IntRect(200, 400, 400, 600),
                clickable = true,
                visible = true
            )
        )
        return VisualGroundingAndObservation.buildObservation(
            packageName = pkg,
            windowId = 1,
            elements = elements,
            epochId = 1L,
            timestampMs = ts,
            screenWidth = 1000,
            screenHeight = 2000
        )
    }
}
