package ai.orbitdrive.agent

import android.app.Activity
import android.content.Intent
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AnyDeskGestureMath
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.vision.MediaProjectionSessionController
import ai.orbitdrive.agent.vision.StoppableProjectionHandle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnyDeskControlUpgradeTest {

    @Test
    fun mediaProjectionLiveFrameRequiresEnabledAndActiveConsentAndClearsOnStop() {
        val disabled = MediaProjectionSessionController(
            enabledProvider = { false },
            accessibilityFallbackAvailable = { false }
        )
        assertFalse(disabled.publishLiveFrame(byteArrayOf(1, 2, 3)))
        assertNull(disabled.getFreshLiveFrame())

        val ctrl = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )
        assertTrue(ctrl.tryBeginConsentRequest())
        val reqId = ctrl.snapshot.value.requestId
        assertTrue(ctrl.onConsentResult(Activity.RESULT_OK, Intent()) { _, _, _ -> })
        var stopped = false
        assertTrue(ctrl.onProjectionAcquiredForTest(StoppableProjectionHandle { stopped = true }, reqId))

        val frame = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 10, 20, 30)
        assertTrue(ctrl.publishLiveFrame(frame, resolution = "1080x2400", rotation = 0, nowMs = 1_000L))
        assertArrayEquals(frame, ctrl.getFreshLiveFrame(maxAgeMs = 1_500L, nowMs = 2_000L))
        assertNull(ctrl.getFreshLiveFrame(maxAgeMs = 500L, nowMs = 2_000L))
        assertEquals("1080x2400" to 0, ctrl.liveFrameMeta())

        ctrl.stopAndRelease("done")
        assertTrue(stopped)
        assertNull(ctrl.getFreshLiveFrame(maxAgeMs = 5_000L, nowMs = 1_100L))
    }

    @Test
    fun anyDeskGestureMathDerivesResolutionAwareCoordinatesAndScrollSegments() {
        val (cx, cy) = AnyDeskGestureMath.normalizedToPixel(500, 500, 1080, 2400)
        assertEquals(540f, cx, 0.5f)
        assertEquals(1200f, cy, 0.5f)

        val (clampedX, clampedY) = AnyDeskGestureMath.normalizedToPixel(-100, 2000, 1080, 2400)
        assertEquals(1f, clampedX, 0.01f)
        assertEquals(2399f, clampedY, 0.01f)

        val (nanX, nanY) = AnyDeskGestureMath.clampPixel(Float.NaN, Float.POSITIVE_INFINITY, 1080, 2400)
        assertEquals(540f, nanX, 0.5f)
        assertEquals(1200f, nanY, 0.5f)

        val down = AnyDeskGestureMath.resolveScrollSegment("down", 1080, 2400, 0.5f)
        assertNotNull(down)
        assertTrue(down!!.startY > down.endY)

        val up = AnyDeskGestureMath.resolveScrollSegment("up", 1080, 2400, 0.5f)
        assertNotNull(up)
        assertTrue(up!!.startY < up.endY)

        val left = AnyDeskGestureMath.resolveScrollSegment("left", 1080, 2400, 0.5f)
        assertNotNull(left)
        assertTrue(left!!.startX > left.endX)

        val right = AnyDeskGestureMath.resolveScrollSegment("right", 1080, 2400, 0.5f)
        assertNotNull(right)
        assertTrue(right!!.startX < right.endX)

        assertNull(AnyDeskGestureMath.resolveScrollSegment("diagonal", 1080, 2400))

        val waypoints = AnyDeskGestureMath.resolveWaypointsToPixels(
            listOf(100 to 200, 500 to 500, 900 to 800),
            1000,
            2000
        )
        assertEquals(3, waypoints.size)
        assertEquals(100f to 400f, waypoints[0])
        assertEquals(500f to 1000f, waypoints[1])
        assertEquals(900f to 1600f, waypoints[2])
    }

    @Test
    fun globalNavigationValidatesAllFiveAnyDeskActionsAndRespectsPlaySafeGate() = runBlocking {
        listOf("back", "home", "recents", "notifications", "quick_settings").forEach { action ->
            assertEquals(action, AnyDeskGestureMath.normalizeGlobalAction(action.uppercase()))
        }
        assertNull(AnyDeskGestureMath.normalizeGlobalAction("factory_reset"))

        val obs = ScreenObservation(
            packageName = "com.example.app",
            screenTitle = "Home",
            windowId = 1,
            timestampMs = System.currentTimeMillis(),
            epochId = 1L,
            source = ObservationSource.ACCESSIBILITY_TREE,
            elements = emptyList(),
            visibleTexts = emptyList(),
            interactiveCount = 0,
            loadingDetected = false,
            dialogDetected = false,
            permissionDialogDetected = false,
            fingerprintFnv1a = 1234L,
            confidence = 0.9f
        )
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs
        }
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(
                request: ComputerActionRequest,
                observation: ScreenObservation
            ): ActionExecutionOutcome = ActionExecutionOutcome(true, true, "ok")
        }

        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            assertFalse(AndroidComputerUseEngine.isLiveMediaProjectionActive())
            val res = AndroidComputerUseEngine.performGlobalNavigation("recents", obs, observer, executor)
            assertTrue(res.blocked)
            assertEquals("play_safe_disabled", res.outcome.evidence)
        }
    }

    @Test
    fun playSafeManifestRemainsCleanOfMediaProjectionAndAccessibility() {
        val manifest = File("src/main/AndroidManifest.xml").let {
            if (it.exists()) it else File("app/src/main/AndroidManifest.xml")
        }
        assertTrue(manifest.exists())
        val xml = manifest.readText()
        assertFalse(xml.contains("FOREGROUND_SERVICE_MEDIA_PROJECTION"))
        assertFalse(xml.contains("MediaProjectionForegroundService"))
        assertFalse(xml.contains("OrbitDriveAccessibilityService"))
        assertFalse(xml.contains("BIND_ACCESSIBILITY_SERVICE"))
    }
}
