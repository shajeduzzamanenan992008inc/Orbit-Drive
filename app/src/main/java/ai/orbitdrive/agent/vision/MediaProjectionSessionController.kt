package ai.orbitdrive.agent.vision

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjection
import android.os.Build
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Explicit lifecycle state for screen capture across MediaProjection and Accessibility fallback.
 */
enum class ScreenCaptureState {
    IDLE,
    AWAITING_CONSENT,
    STARTING_SERVICE,
    ACTIVE_MEDIA_PROJECTION,
    ACTIVE_ACCESSIBILITY_FALLBACK,
    DENIED,
    REVOKED,
    ERROR,
    STOPPED
}

data class ScreenCaptureSnapshot(
    val state: ScreenCaptureState = ScreenCaptureState.IDLE,
    val detail: String = "",
    val requestId: Long = 0L,
    val isMediaProjectionActive: Boolean = false
)

/**
 * Minimal handle abstraction so lifecycle tests can verify single-owner stop/release semantics
 * without instantiating Android framework finals on the JVM.
 */
fun interface StoppableProjectionHandle {
    fun stop()
}

/**
 * Single source of truth for MediaProjection consent, foreground-service handoff, active session
 * ownership, revocation fallback, and idempotent cleanup.
 *
 * Guarantees:
 * - Never auto-grants or bypasses user consent (`MediaProjectionManager.createScreenCaptureIntent()`).
 * - Single-flight consent requests: rejects duplicate/concurrent prompts while one is active.
 * - Single-use consent data: Android 14+ forbids reusing `(resultCode, data)` across sessions;
 *   this controller never caches or persists the consent `Intent`.
 * - Single-owner projection stop: [stopAndRelease] stops the active projection at most once,
 *   clears stale references, notifies the engine to detach, and stops the opt-in foreground service.
 * - Play-safe default gating: when [enabledProvider] returns `false` (default builds without
 *   `-Porbitdrive.enableScreenControl=true`), MediaProjection service launch is refused cleanly.
 */
class MediaProjectionSessionController(
    private val enabledProvider: () -> Boolean = { BuildConfig.ENABLE_SCREEN_CONTROL },
    private val accessibilityFallbackAvailable: () -> Boolean = {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && OrbitDriveAccessibilityService.instance != null
    }
) {
    private val lock = Any()
    private val requestSeq = AtomicLong(0L)

    private val _snapshot = MutableStateFlow(ScreenCaptureSnapshot())
    val snapshot: StateFlow<ScreenCaptureSnapshot> = _snapshot.asStateFlow()

    @Volatile private var activeProjection: MediaProjection? = null
    @Volatile private var activeStopHandle: StoppableProjectionHandle? = null
    @Volatile private var onAttachProjection: ((MediaProjection) -> Unit)? = null
    @Volatile private var onDetachProjection: (() -> Unit)? = null
    @Volatile private var onStopService: (() -> Unit)? = null
    @Volatile private var pendingRequestId: Long = 0L
    @Volatile private var stoppedActiveHandle: Boolean = false
    @Volatile private var latestLiveFrameBytes: ByteArray? = null
    @Volatile private var latestLiveFrameAtMs: Long = 0L
    @Volatile private var latestLiveFrameResolution: String = ""
    @Volatile private var latestLiveFrameRotation: Int = 0

    fun bindHooks(
        attachProjection: (MediaProjection) -> Unit,
        detachProjection: () -> Unit,
        stopService: () -> Unit
    ) {
        synchronized(lock) {
            onAttachProjection = attachProjection
            onDetachProjection = detachProjection
            onStopService = stopService
        }
    }

    fun clearHooks() {
        synchronized(lock) {
            onAttachProjection = null
            onDetachProjection = null
            onStopService = null
        }
    }

    fun isMediaProjectionActive(): Boolean = synchronized(lock) {
        activeStopHandle != null && !stoppedActiveHandle &&
            _snapshot.value.state == ScreenCaptureState.ACTIVE_MEDIA_PROJECTION
    }

    fun currentProjection(): MediaProjection? = synchronized(lock) {
        if (stoppedActiveHandle) null else activeProjection
    }

    /**
     * Publishes a fresh rendered frame from the active MediaProjection VirtualDisplay.
     * Strictly ignored when disabled (Play-safe build) or projection is not active.
     */
    fun publishLiveFrame(
        jpegBytes: ByteArray,
        resolution: String = "",
        rotation: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (jpegBytes.isEmpty()) return false
        synchronized(lock) {
            if (!enabledProvider() || stoppedActiveHandle ||
                _snapshot.value.state != ScreenCaptureState.ACTIVE_MEDIA_PROJECTION
            ) {
                return false
            }
            latestLiveFrameBytes = jpegBytes
            latestLiveFrameAtMs = nowMs
            latestLiveFrameResolution = resolution
            latestLiveFrameRotation = rotation
            return true
        }
    }

    /**
     * Returns the latest rendered MediaProjection JPEG bytes only when explicitly consented,
     * active, enabled in this build, and no older than [maxAgeMs].
     */
    fun getFreshLiveFrame(
        maxAgeMs: Long = 1_500L,
        nowMs: Long = System.currentTimeMillis()
    ): ByteArray? = synchronized(lock) {
        if (!enabledProvider() || stoppedActiveHandle ||
            _snapshot.value.state != ScreenCaptureState.ACTIVE_MEDIA_PROJECTION
        ) {
            return null
        }
        val bytes = latestLiveFrameBytes ?: return null
        val age = nowMs - latestLiveFrameAtMs
        if (age !in 0L..maxAgeMs.coerceAtLeast(0L)) return null
        bytes
    }

    fun clearLiveFrame() = synchronized(lock) {
        latestLiveFrameBytes = null
        latestLiveFrameAtMs = 0L
        latestLiveFrameResolution = ""
        latestLiveFrameRotation = 0
    }

    fun liveFrameMeta(): Pair<String, Int> = synchronized(lock) {
        latestLiveFrameResolution to latestLiveFrameRotation
    }

    /**
     * Attempts to enter [ScreenCaptureState.AWAITING_CONSENT].
     * Returns `true` ONLY when caller should launch `MediaProjectionManager.createScreenCaptureIntent()`.
     * Rejects disabled (Play-safe) builds and duplicate/concurrent requests.
     */
    fun tryBeginConsentRequest(): Boolean = synchronized(lock) {
        if (!enabledProvider()) {
            val nextState = if (accessibilityFallbackAvailable()) {
                ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK
            } else {
                ScreenCaptureState.ERROR
            }
            val detail = if (nextState == ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK) {
                "MediaProjection disabled in Play-safe build; using Accessibility capture."
            } else {
                "Screen sharing is disabled in this Play-safe build."
            }
            _snapshot.value = ScreenCaptureSnapshot(
                state = nextState,
                detail = detail,
                requestId = requestSeq.get(),
                isMediaProjectionActive = false
            )
            return false
        }

        val current = _snapshot.value.state
        if (current == ScreenCaptureState.AWAITING_CONSENT ||
            current == ScreenCaptureState.STARTING_SERVICE ||
            current == ScreenCaptureState.ACTIVE_MEDIA_PROJECTION
        ) {
            return false
        }

        val id = requestSeq.incrementAndGet()
        pendingRequestId = id
        _snapshot.value = ScreenCaptureSnapshot(
            state = ScreenCaptureState.AWAITING_CONSENT,
            detail = "Waiting for user screen-capture consent.",
            requestId = id,
            isMediaProjectionActive = false
        )
        true
    }

    /**
     * Consumes the Activity Result from `createScreenCaptureIntent()` exactly once.
     * Never stores or caches [data] beyond invoking [onStartForegroundService].
     */
    fun onConsentResult(
        resultCode: Int,
        data: Intent?,
        onStartForegroundService: (resultCode: Int, data: Intent, requestId: Long) -> Unit
    ): Boolean {
        val reqId: Long
        val consentData: Intent
        synchronized(lock) {
            val current = _snapshot.value.state
            if (current != ScreenCaptureState.AWAITING_CONSENT || pendingRequestId == 0L) {
                // Ignore stale/duplicate/unexpected callback (e.g. after Activity recreation race).
                return false
            }
            reqId = pendingRequestId
            pendingRequestId = 0L

            if (!enabledProvider()) {
                _snapshot.value = ScreenCaptureSnapshot(
                    state = ScreenCaptureState.ERROR,
                    detail = "Screen sharing is disabled in this build.",
                    requestId = reqId,
                    isMediaProjectionActive = false
                )
                return false
            }

            if (resultCode != Activity.RESULT_OK || data == null) {
                _snapshot.value = ScreenCaptureSnapshot(
                    state = ScreenCaptureState.DENIED,
                    detail = if (resultCode == Activity.RESULT_CANCELED) {
                        "Screen sharing consent canceled by user."
                    } else {
                        "Screen sharing consent denied or unavailable."
                    },
                    requestId = reqId,
                    isMediaProjectionActive = false
                )
                return false
            }

            consentData = data
            _snapshot.value = ScreenCaptureSnapshot(
                state = ScreenCaptureState.STARTING_SERVICE,
                detail = "Starting foreground mediaProjection service.",
                requestId = reqId,
                isMediaProjectionActive = false
            )
        }

        // Invoke outside lock so service startup callbacks cannot deadlock.
        val started = runCatching {
            onStartForegroundService(resultCode, consentData, reqId)
            true
        }.getOrElse { err ->
            onServiceStartFailed(
                reason = err.message?.takeIf { it.isNotBlank() } ?: "Failed to start MediaProjection service.",
                requestId = reqId
            )
            false
        }
        return started
    }

    /**
     * Marks a consent request failed if the Activity failed to launch the OS consent intent.
     */
    fun onConsentLaunchFailed(reason: String) {
        synchronized(lock) {
            if (_snapshot.value.state != ScreenCaptureState.AWAITING_CONSENT) return
            val reqId = pendingRequestId
            pendingRequestId = 0L
            _snapshot.value = ScreenCaptureSnapshot(
                state = ScreenCaptureState.ERROR,
                detail = reason.ifBlank { "Unable to launch screen capture consent dialog." },
                requestId = reqId,
                isMediaProjectionActive = false
            )
        }
    }

    /**
     * Marks foreground-service start failure and clears any stale request state.
     */
    fun onServiceStartFailed(reason: String, requestId: Long = _snapshot.value.requestId) {
        val stopSvc: (() -> Unit)?
        synchronized(lock) {
            if (requestId != 0L && requestId != _snapshot.value.requestId) return
            pendingRequestId = 0L
            val nextState = if (accessibilityFallbackAvailable()) {
                ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK
            } else {
                ScreenCaptureState.ERROR
            }
            _snapshot.value = ScreenCaptureSnapshot(
                state = nextState,
                detail = reason.ifBlank { "MediaProjection foreground service failed to start." },
                requestId = requestId,
                isMediaProjectionActive = false
            )
            stopSvc = onStopService
        }
        stopSvc?.invoke()
    }

    /**
     * Called by `MediaProjectionForegroundService` immediately after `startForeground()` and
     * `getMediaProjection(resultCode, data)`. Rejects stale requests or disabled builds by stopping
     * the newly acquired projection immediately.
     */
    fun onProjectionAcquired(projection: MediaProjection, requestId: Long): Boolean =
        onProjectionAcquiredInternal(
            projection = projection,
            stopHandle = StoppableProjectionHandle { runCatching { projection.stop() } },
            requestId = requestId
        )

    internal fun onProjectionAcquiredForTest(
        stopHandle: StoppableProjectionHandle,
        requestId: Long
    ): Boolean = onProjectionAcquiredInternal(
        projection = null,
        stopHandle = stopHandle,
        requestId = requestId
    )

    private fun onProjectionAcquiredInternal(
        projection: MediaProjection?,
        stopHandle: StoppableProjectionHandle,
        requestId: Long
    ): Boolean {
        val previousHandle: StoppableProjectionHandle?
        val attachCb: ((MediaProjection) -> Unit)?
        synchronized(lock) {
            val current = _snapshot.value
            val validRequest = enabledProvider() &&
                current.state == ScreenCaptureState.STARTING_SERVICE &&
                (requestId == 0L || requestId == current.requestId)
            if (!validRequest) {
                runCatching { stopHandle.stop() }
                return false
            }

            previousHandle = if (!stoppedActiveHandle) activeStopHandle else null
            activeProjection = projection
            activeStopHandle = stopHandle
            stoppedActiveHandle = false
            pendingRequestId = 0L
            _snapshot.value = ScreenCaptureSnapshot(
                state = ScreenCaptureState.ACTIVE_MEDIA_PROJECTION,
                detail = "Live screen sharing active.",
                requestId = current.requestId,
                isMediaProjectionActive = true
            )
            attachCb = onAttachProjection
        }

        previousHandle?.let { runCatching { it.stop() } }
        if (projection != null) {
            attachCb?.invoke(projection)
        }
        return true
    }

    /**
     * Called when Android revokes/stops the projection (`MediaProjection.Callback.onStop()`).
     * Idempotent: clears active refs, detaches from the engine, stops the FGS, and records either
     * [ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK] or [ScreenCaptureState.REVOKED].
     */
    fun onProjectionRevoked(reason: String, fallbackEngaged: Boolean = false) {
        val detachCb: (() -> Unit)?
        val stopSvc: (() -> Unit)?
        val handleToStop: StoppableProjectionHandle?
        synchronized(lock) {
            val current = _snapshot.value
            if (current.state == ScreenCaptureState.REVOKED || current.state == ScreenCaptureState.STOPPED) {
                return
            }
            handleToStop = if (!stoppedActiveHandle) activeStopHandle else null
            stoppedActiveHandle = true
            activeProjection = null
            activeStopHandle = null
            pendingRequestId = 0L
            latestLiveFrameBytes = null
            latestLiveFrameAtMs = 0L
            latestLiveFrameResolution = ""
            latestLiveFrameRotation = 0
            val nextState = if (fallbackEngaged) {
                ScreenCaptureState.ACTIVE_ACCESSIBILITY_FALLBACK
            } else {
                ScreenCaptureState.REVOKED
            }
            _snapshot.value = ScreenCaptureSnapshot(
                state = nextState,
                detail = reason.ifBlank { "Screen sharing stopped by system." },
                requestId = current.requestId,
                isMediaProjectionActive = false
            )
            detachCb = onDetachProjection
            stopSvc = onStopService
        }

        handleToStop?.let { runCatching { it.stop() } }
        detachCb?.invoke()
        stopSvc?.invoke()
    }

    /**
     * Explicit, idempotent shutdown invoked by user Stop button, notification action, live call
     * teardown, or service `onDestroy()`.
     */
    fun stopAndRelease(reason: String = "Screen sharing stopped.") {
        val handleToStop: StoppableProjectionHandle?
        val detachCb: (() -> Unit)?
        val stopSvc: (() -> Unit)?
        val shouldTransition: Boolean
        synchronized(lock) {
            val current = _snapshot.value
            handleToStop = if (!stoppedActiveHandle) activeStopHandle else null
            shouldTransition = handleToStop != null ||
                current.state == ScreenCaptureState.AWAITING_CONSENT ||
                current.state == ScreenCaptureState.STARTING_SERVICE ||
                current.state == ScreenCaptureState.ACTIVE_MEDIA_PROJECTION
            stoppedActiveHandle = true
            activeProjection = null
            activeStopHandle = null
            pendingRequestId = 0L
            latestLiveFrameBytes = null
            latestLiveFrameAtMs = 0L
            latestLiveFrameResolution = ""
            latestLiveFrameRotation = 0
            if (shouldTransition) {
                _snapshot.value = ScreenCaptureSnapshot(
                    state = ScreenCaptureState.STOPPED,
                    detail = reason.ifBlank { "Screen sharing stopped." },
                    requestId = current.requestId,
                    isMediaProjectionActive = false
                )
            }
            detachCb = onDetachProjection
            stopSvc = onStopService
        }

        if (handleToStop != null) {
            runCatching { handleToStop.stop() }
        }
        if (shouldTransition) {
            detachCb?.invoke()
            stopSvc?.invoke()
        }
    }

    companion object {
        val shared = MediaProjectionSessionController()
    }
}
