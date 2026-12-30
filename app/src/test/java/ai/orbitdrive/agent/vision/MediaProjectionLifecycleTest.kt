package ai.orbitdrive.agent.vision

import android.app.Activity
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class MediaProjectionLifecycleTest {

    @Test
    fun playSafeBuildRefusesMediaProjectionConsent() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { false },
            accessibilityFallbackAvailable = { false }
        )

        assertFalse(controller.tryBeginConsentRequest())
        assertEquals(ScreenCaptureState.ERROR, controller.snapshot.value.state)
        assertFalse(controller.snapshot.value.isMediaProjectionActive)
        assertNull(controller.currentProjection())
    }

    @Test
    fun playSafeBuildReportsAccessibilityFallbackWhenAvailable() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { false },
            accessibilityFallbackAvailable = { true }
        )

        assertFalse(controller.tryBeginConsentRequest())
        assertEquals(ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK, controller.snapshot.value.state)
        assertFalse(controller.snapshot.value.isMediaProjectionActive)
    }

    @Test
    fun duplicateAndConcurrentConsentRequestsAreRejected() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )

        assertTrue(controller.tryBeginConsentRequest())
        assertEquals(ScreenCaptureState.AWAITING_CONSENT, controller.snapshot.value.state)
        // Duplicate prompt while awaiting consent must be rejected.
        assertFalse(controller.tryBeginConsentRequest())

        val reqId = controller.snapshot.value.requestId
        val started = controller.onConsentResult(Activity.RESULT_OK, Intent()) { _, _, _ -> }
        assertTrue(started)
        assertEquals(ScreenCaptureState.STARTING_SERVICE, controller.snapshot.value.state)
        // Concurrent request while starting service must be rejected.
        assertFalse(controller.tryBeginConsentRequest())

        val stops = AtomicInteger(0)
        assertTrue(controller.onProjectionAcquiredForTest(StoppableProjectionHandle { stops.incrementAndGet() }, reqId))
        assertEquals(ScreenCaptureState.ACTIVE_MEDIA_PROJECTION, controller.snapshot.value.state)
        // Concurrent request while active must be rejected.
        assertFalse(controller.tryBeginConsentRequest())
        assertEquals(0, stops.get())
    }

    @Test
    fun deniedAndCanceledConsentClearStateAndDoNotStartService() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )
        val serviceStarts = AtomicInteger(0)

        assertTrue(controller.tryBeginConsentRequest())
        assertFalse(
            controller.onConsentResult(Activity.RESULT_CANCELED, null) { _, _, _ ->
                serviceStarts.incrementAndGet()
            }
        )
        assertEquals(0, serviceStarts.get())
        assertEquals(ScreenCaptureState.DENIED, controller.snapshot.value.state)

        // Stale duplicate callback after denial must be ignored.
        assertFalse(
            controller.onConsentResult(Activity.RESULT_OK, Intent()) { _, _, _ ->
                serviceStarts.incrementAndGet()
            }
        )
        assertEquals(0, serviceStarts.get())
        assertEquals(ScreenCaptureState.DENIED, controller.snapshot.value.state)

        // User can explicitly request consent again later (fresh single-use prompt).
        assertTrue(controller.tryBeginConsentRequest())
        assertEquals(ScreenCaptureState.AWAITING_CONSENT, controller.snapshot.value.state)
    }

    @Test
    fun consentResultWithNullIntentIsTreatedAsDenied() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )
        val serviceStarts = AtomicInteger(0)

        assertTrue(controller.tryBeginConsentRequest())
        assertFalse(
            controller.onConsentResult(Activity.RESULT_OK, null) { _, _, _ ->
                serviceStarts.incrementAndGet()
            }
        )
        assertEquals(0, serviceStarts.get())
        assertEquals(ScreenCaptureState.DENIED, controller.snapshot.value.state)
    }

    @Test
    fun revocationReleasesProjectionOnceDetachesAndStopsService() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { true }
        )
        val handleStops = AtomicInteger(0)
        val detaches = AtomicInteger(0)
        val serviceStops = AtomicInteger(0)
        controller.bindHooks(
            attachProjection = {},
            detachProjection = { detaches.incrementAndGet() },
            stopService = { serviceStops.incrementAndGet() }
        )

        assertTrue(controller.tryBeginConsentRequest())
        val reqId = controller.snapshot.value.requestId
        assertTrue(controller.onConsentResult(Activity.RESULT_OK, Intent()) { _, _, _ -> })
        assertTrue(controller.onProjectionAcquiredForTest(StoppableProjectionHandle { handleStops.incrementAndGet() }, reqId))

        controller.onProjectionRevoked("OS revoked projection", fallbackEngaged = true)
        assertEquals(ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK, controller.snapshot.value.state)
        assertFalse(controller.isMediaProjectionActive())
        assertEquals(1, handleStops.get())
        assertEquals(1, detaches.get())
        assertEquals(1, serviceStops.get())

        // Duplicate stop/revocation must be idempotent (zero double-stop).
        controller.stopAndRelease("duplicate")
        assertEquals(1, handleStops.get())
        assertEquals(1, detaches.get())
        assertEquals(1, serviceStops.get())
    }

    @Test
    fun staleProjectionAcquisitionIsImmediatelyStoppedAndRejected() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )
        assertTrue(controller.tryBeginConsentRequest())
        val staleReqId = controller.snapshot.value.requestId
        controller.stopAndRelease("Canceled before service returned projection")

        val handleStops = AtomicInteger(0)
        assertFalse(
            controller.onProjectionAcquiredForTest(
                StoppableProjectionHandle { handleStops.incrementAndGet() },
                staleReqId
            )
        )
        assertEquals(1, handleStops.get())
        assertFalse(controller.isMediaProjectionActive())
        assertEquals(ScreenCaptureState.STOPPED, controller.snapshot.value.state)
    }

    @Test
    fun serviceStartFailureTransitionsCleanlyAndStopsService() {
        val controller = MediaProjectionSessionController(
            enabledProvider = { true },
            accessibilityFallbackAvailable = { false }
        )
        val serviceStops = AtomicInteger(0)
        controller.bindHooks(
            attachProjection = {},
            detachProjection = {},
            stopService = { serviceStops.incrementAndGet() }
        )

        assertTrue(controller.tryBeginConsentRequest())
        val started = controller.onConsentResult(Activity.RESULT_OK, Intent()) { _, _, _ ->
            throw SecurityException("FGS denied")
        }
        assertFalse(started)
        assertEquals(ScreenCaptureState.ERROR, controller.snapshot.value.state)
        assertEquals(1, serviceStops.get())
        assertFalse(controller.isMediaProjectionActive())
    }
}
