package ai.orbitdrive.agent.vision

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Dual-Mode Live Screen Vision Streamer:
 *
 * 1) **MediaProjection Mode** (when user grants live projection):
 *    Captures adaptive frames via `VirtualDisplay` + `ImageReader`, cleanly crops row-padding
 *    artifacts so no black right-edge border ever leaks, recycles every bitmap immediately, and
 *    dynamically reconfigures on rotation, size, or density changes.
 * 2) **Zero-Popup Accessibility Mode** (automatic fallback on Android 11+):
 *    Uses [OrbitDriveAccessibilityService.captureScreenJpeg] respecting OS screenshot cooldown —
 *    automatically engages if MediaProjection is revoked or fails to create a VirtualDisplay.
 *
 * Deduplicates static unchanged screens via SHA-1 hash, enforces [canCapture] on both streaming
 * and forced captures (protected-screen safety), and guarantees full cleanup on [stopStreaming]/[release].
 */
class ScreenVisionStreamer(
    private var mediaProjection: MediaProjection? = null,
    screenWidth: Int = 1080,
    screenHeight: Int = 1920,
    densityDpi: Int = 160,
    displayRotation: Int = 0,
    private val jpegQuality: Int = 82,
    private val enableAccessibilityFallback: Boolean = true,
    private val canCapture: () -> Boolean = { true },
    private val adaptiveIntervalProvider: (() -> Long)? = null,
    private val onStateChanged: ((StreamHealthState, String, Long) -> Unit)? = null,
    private val onProjectionStopped: ((reason: String, fallbackEngaged: Boolean) -> Unit)? = null,
    private val onFrameCaptured: (jpegBytes: ByteArray) -> Unit
) {
    enum class StreamHealthState {
        IDLE,
        STREAMING_MEDIA_PROJECTION,
        STREAMING_ACCESSIBILITY_FALLBACK,
        PAUSED_PROTECTED,
        STOPPED_REVOKED,
        STOPPED,
        ERROR_RECOVERING
    }

    companion object {
        fun recommendedIntervalMs(
            isMediaProjection: Boolean,
            isBatterySaver: Boolean,
            isLowRam: Boolean
        ): Long = when {
            isLowRam -> if (isMediaProjection) 650L else 950L
            isBatterySaver -> if (isMediaProjection) 450L else 750L
            else -> if (isMediaProjection) 200L else 350L
        }
    }

    @Volatile private var currentWidth: Int = screenWidth.coerceIn(240, 2560)
    @Volatile private var currentHeight: Int = screenHeight.coerceIn(240, 2560)
    @Volatile private var currentDensityDpi: Int = densityDpi.coerceIn(72, 640)
    @Volatile private var currentRotation: Int = displayRotation

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val released = AtomicBoolean(false)
    private val frameCounter = AtomicLong(0L)
    private val consecutiveBlackFrames = AtomicLong(0L)
    private val configLock = Any()

    @Volatile private var healthState: StreamHealthState = StreamHealthState.IDLE
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var streamJob: Job? = null
    private var projectionCallback: MediaProjection.Callback? = null

    @Volatile private var lastFrameHash: String = ""
    @Volatile private var latestFrameBytes: ByteArray? = null

    fun isRunning(): Boolean = running.get()

    fun isPaused(): Boolean = paused.get()

    fun isReleased(): Boolean = released.get()

    fun pauseCapture(reason: String = "Paused by user") {
        paused.set(true)
        clearRetainedFrame()
        updateState(StreamHealthState.PAUSED_PROTECTED, reason)
    }

    fun resumeCapture() {
        if (released.get()) return
        paused.set(false)
        consecutiveBlackFrames.set(0L)
        if (running.get()) {
            val next = if (mediaProjection != null) StreamHealthState.STREAMING_MEDIA_PROJECTION
            else StreamHealthState.STREAMING_ACCESSIBILITY_FALLBACK
            updateState(next, "Resumed ${resolutionLabel()}")
        }
    }

    fun currentState(): StreamHealthState = healthState

    fun frameCount(): Long = frameCounter.get()

    fun resolutionLabel(): String = "${currentWidth}x${currentHeight}"

    fun displayRotation(): Int = currentRotation

    fun latestFrame(): ByteArray? = latestFrameBytes

    fun hasVisionSource(): Boolean =
        mediaProjection != null ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && OrbitDriveAccessibilityService.instance != null)

    private fun updateState(next: StreamHealthState, detail: String = "") {
        healthState = next
        runCatching { onStateChanged?.invoke(next, detail, frameCounter.get()) }
    }

    private fun clearRetainedFrame() {
        latestFrameBytes = null
        lastFrameHash = ""
        MediaProjectionSessionController.shared.clearLiveFrame()
    }

    /**
     * Dynamically adapts capture dimensions, density, and rotation (e.g., portrait <-> landscape
     * or foldable resize) without leaking the previous ImageReader or VirtualDisplay.
     */
    fun reconfigure(width: Int, height: Int, densityDpi: Int = currentDensityDpi, rotation: Int = currentRotation) {
        if (released.get()) return
        val safeW = width.coerceIn(240, 2560)
        val safeH = height.coerceIn(240, 2560)
        val safeDpi = densityDpi.coerceIn(72, 640)
        val changed = safeW != currentWidth || safeH != currentHeight || safeDpi != currentDensityDpi || rotation != currentRotation
        if (!changed) return

        synchronized(configLock) {
            currentWidth = safeW
            currentHeight = safeH
            currentDensityDpi = safeDpi
            currentRotation = rotation
            lastFrameHash = ""
            if (running.get() && mediaProjection != null) {
                runCatching { virtualDisplay?.release() }
                virtualDisplay = null
                runCatching { imageReader?.close() }
                imageReader = null
                val proj = mediaProjection
                if (proj != null) {
                    val created = attachVirtualDisplay(proj, safeW, safeH, safeDpi)
                    if (!created) {
                        handleProjectionUnavailable("VirtualDisplay resize failed after rotation/config change")
                        return
                    }
                }
            }
        }
        updateState(healthState, "Reconfigured ${safeW}x${safeH} rot=$rotation")
    }

    fun startStreaming(intervalMs: Long? = null) {
        if (released.get()) return
        if (!running.compareAndSet(false, true)) return
        lastFrameHash = ""

        val proj = mediaProjection
        if (proj != null) {
            startMediaProjectionLoop(proj, intervalMs ?: 200L)
        } else {
            startAccessibilityLoop(intervalMs ?: 350L)
        }
    }

    private fun attachVirtualDisplay(proj: MediaProjection, w: Int, h: Int, dpi: Int): Boolean {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null

        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        val display = runCatching {
            proj.createVirtualDisplay(
                "OrbitDriveScreenStream",
                w,
                h,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                null
            )
        }.getOrNull()
        if (display == null) {
            runCatching { reader.close() }
            imageReader = null
            return false
        }
        virtualDisplay = display
        return true
    }

    private fun handleProjectionUnavailable(reason: String) {
        synchronized(configLock) {
            runCatching { virtualDisplay?.release() }
            virtualDisplay = null
            runCatching { imageReader?.close() }
            imageReader = null
            projectionCallback?.let { cb -> runCatching { mediaProjection?.unregisterCallback(cb) } }
            projectionCallback = null
            mediaProjection = null
        }
        streamJob?.cancel()
        streamJob = null
        val fallback = !released.get() && enableAccessibilityFallback &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && OrbitDriveAccessibilityService.instance != null
        onProjectionStopped?.invoke(reason, fallback)
        if (fallback) {
            updateState(StreamHealthState.ERROR_RECOVERING, "$reason — switching to Accessibility fallback.")
            startAccessibilityLoop(350L)
        } else {
            running.set(false)
            updateState(StreamHealthState.STOPPED_REVOKED, reason)
        }
    }

    private fun startMediaProjectionLoop(proj: MediaProjection, intervalMs: Long) {
        // Android 14+ (API 34-36) mandates registerCallback() BEFORE createVirtualDisplay()
        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                handleProjectionUnavailable("MediaProjection permission revoked or stopped by OS")
            }
        }
        val registered = runCatching {
            proj.registerCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
            true
        }.getOrDefault(false)
        if (!registered) {
            handleProjectionUnavailable("Unable to register MediaProjection callback")
            return
        }
        projectionCallback = cb

        val created = synchronized(configLock) {
            attachVirtualDisplay(proj, currentWidth, currentHeight, currentDensityDpi)
        }
        if (!created) {
            handleProjectionUnavailable("Unable to create VirtualDisplay for MediaProjection")
            return
        }

        updateState(StreamHealthState.STREAMING_MEDIA_PROJECTION, "Streaming ${resolutionLabel()} rot=$currentRotation")
        streamJob = scope.launch {
            while (isActive && running.get() && !released.get()) {
                val waitMs = (adaptiveIntervalProvider?.invoke() ?: intervalMs).coerceAtLeast(180L)
                delay(waitMs)
                if (paused.get() || !canCapture()) {
                    clearRetainedFrame()
                    if (healthState != StreamHealthState.PAUSED_PROTECTED) {
                        updateState(StreamHealthState.PAUSED_PROTECTED, if (paused.get()) "Capture paused" else "Protected or paused screen")
                    }
                    continue
                }
                if (healthState == StreamHealthState.PAUSED_PROTECTED) {
                    updateState(StreamHealthState.STREAMING_MEDIA_PROJECTION, "Resumed ${resolutionLabel()}")
                }
                val jpeg = grabMediaProjectionFrame() ?: continue
                emitIfChanged(jpeg, force = false)
            }
        }
    }

    private fun startAccessibilityLoop(intervalMs: Long) {
        updateState(StreamHealthState.STREAMING_ACCESSIBILITY_FALLBACK, "Accessibility capture ${resolutionLabel()}")
        streamJob = scope.launch {
            // Brief settle delay so the WebSocket call greeting starts instantly
            delay(180L)
            while (isActive && running.get() && !released.get()) {
                if (!canCapture()) {
                    clearRetainedFrame()
                    if (healthState != StreamHealthState.PAUSED_PROTECTED) {
                        updateState(StreamHealthState.PAUSED_PROTECTED, "Protected or paused screen")
                    }
                    delay(250L)
                    continue
                }
                if (healthState == StreamHealthState.PAUSED_PROTECTED) {
                    updateState(StreamHealthState.STREAMING_ACCESSIBILITY_FALLBACK, "Resumed Accessibility capture")
                }
                val svc = OrbitDriveAccessibilityService.instance
                if (svc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val shot = runCatching {
                        svc.captureScreenJpeg(
                            maxWidth = currentWidth,
                            quality = jpegQuality,
                            reuseIfFreshMs = 180L,
                            waitForSlot = false
                        )?.first
                    }.getOrNull()
                    if (shot != null && shot.isFile && shot.length() > 256L) {
                        val bytes = runCatching { shot.readBytes() }.getOrNull()
                        if (bytes != null && bytes.isNotEmpty()) {
                            emitIfChanged(bytes, force = false)
                        }
                    }
                }
                val waitMs = (adaptiveIntervalProvider?.invoke() ?: intervalMs).coerceAtLeast(300L)
                delay(waitMs)
            }
        }
    }

    /**
     * Immediately captures and emits a fresh screen JPEG frame while still honoring [canCapture]
     * so protected/paused screens never leak.
     */
    fun captureNow(force: Boolean = true): ByteArray? {
        if (released.get()) return null
        if (!canCapture()) {
            clearRetainedFrame()
            updateState(StreamHealthState.PAUSED_PROTECTED, "Blocked forced capture on protected/paused screen")
            return null
        }
        val bytes = if (mediaProjection != null) {
            grabMediaProjectionFrame() ?: if (enableAccessibilityFallback) {
                captureAccessibilityFrame(force)
            } else null
        } else {
            captureAccessibilityFrame(force)
        }
        if (bytes != null && bytes.isNotEmpty()) {
            emitIfChanged(bytes, force = force)
        }
        return bytes
    }

    private fun captureAccessibilityFrame(force: Boolean): ByteArray? {
        val svc = OrbitDriveAccessibilityService.instance ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val shot = runCatching {
            svc.captureScreenJpeg(
                maxWidth = currentWidth,
                quality = jpegQuality,
                reuseIfFreshMs = if (force) 0L else 450L
            )?.first
        }.getOrNull()
        return if (shot != null && shot.isFile && shot.length() > 256L) {
            runCatching { shot.readBytes() }.getOrNull()
        } else null
    }

    private fun grabMediaProjectionFrame(): ByteArray? = synchronized(configLock) {
        val w = currentWidth
        val h = currentHeight
        val image = runCatching { imageReader?.acquireLatestImage() }.getOrNull() ?: return null
        var rawBitmap: Bitmap? = null
        var croppedBitmap: Bitmap? = null
        try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride <= 0) return null
            val rowPadding = (rowStride - pixelStride * w).coerceAtLeast(0)
            val paddedWidth = w + rowPadding / pixelStride

            rawBitmap = Bitmap.createBitmap(paddedWidth, h, Bitmap.Config.ARGB_8888)
            rawBitmap.copyPixelsFromBuffer(buffer)

            // Crop out row-stride padding so vision consumers never see distorted right-edge bands
            val finalBmp = if (paddedWidth > w) {
                croppedBitmap = Bitmap.createBitmap(rawBitmap, 0, 0, w, h)
                croppedBitmap
            } else {
                rawBitmap
            }
            // Sample luminance across a grid to detect FLAG_SECURE / blacked-out frames cleanly.
            val sampleW = finalBmp.width
            val sampleH = finalBmp.height
            var nonBlackSamples = 0
            var totalSamples = 0
            val stepX = (sampleW / 8).coerceAtLeast(1)
            val stepY = (sampleH / 8).coerceAtLeast(1)
            var y = stepY / 2
            while (y < sampleH) {
                var x = stepX / 2
                while (x < sampleW) {
                    val px = finalBmp.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    if (r > 8 || g > 8 || b > 8) nonBlackSamples++
                    totalSamples++
                    x += stepX
                }
                y += stepY
            }
            if (totalSamples > 0 && nonBlackSamples == 0) {
                val streak = consecutiveBlackFrames.incrementAndGet()
                if (streak >= 2L) {
                    clearRetainedFrame()
                    updateState(StreamHealthState.PAUSED_PROTECTED, "Black frame / FLAG_SECURE window detected — yielded control")
                }
                return null
            }
            consecutiveBlackFrames.set(0L)

            val out = ByteArrayOutputStream(32 * 1024)
            finalBmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(35, 90), out)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { image.close() }
            if (croppedBitmap != null && croppedBitmap !== rawBitmap) {
                runCatching { croppedBitmap.recycle() }
            }
            runCatching { rawBitmap?.recycle() }
        }
    }

    private fun emitIfChanged(jpegBytes: ByteArray, force: Boolean) {
        if (released.get()) return
        val hash = sha256Short(jpegBytes)
        if (!force && hash == lastFrameHash) return
        latestFrameBytes = jpegBytes
        lastFrameHash = hash
        frameCounter.incrementAndGet()
        if (ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL && mediaProjection != null) {
            MediaProjectionSessionController.shared.publishLiveFrame(
                jpegBytes = jpegBytes,
                resolution = resolutionLabel(),
                rotation = currentRotation
            )
        }
        runCatching { onFrameCaptured(jpegBytes) }.onFailure { err ->
            clearRetainedFrame()
            updateState(
                StreamHealthState.ERROR_RECOVERING,
                "Frame delivery failed: ${err.javaClass.simpleName}"
            )
        }
    }

    private fun sha256Short(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }

    fun stopStreaming() {
        running.set(false)
        clearRetainedFrame()
        streamJob?.cancel()
        streamJob = null
        synchronized(configLock) {
            runCatching { virtualDisplay?.release() }
            virtualDisplay = null
            runCatching { imageReader?.close() }
            imageReader = null
            projectionCallback?.let { cb -> runCatching { mediaProjection?.unregisterCallback(cb) } }
            projectionCallback = null
        }
        if (healthState != StreamHealthState.STOPPED_REVOKED) {
            updateState(StreamHealthState.STOPPED, "Stopped")
        }
    }

    fun release() {
        released.set(true)
        stopStreaming()
        latestFrameBytes = null
        lastFrameHash = ""
        runCatching { scope.cancel() }
    }
}
