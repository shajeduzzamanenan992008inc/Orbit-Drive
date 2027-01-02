package ai.orbitdrive.agent.computeruse

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.brain.DeviceCornerAtlas
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.core.AgentMode
import ai.orbitdrive.agent.core.AutomationFeature
import ai.orbitdrive.agent.core.AutomationSettings
import ai.orbitdrive.agent.core.OrbitDrivePolicy
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.service.McpState
import ai.orbitdrive.agent.service.OverlayBadge
import ai.orbitdrive.agent.service.OverlayHighlight
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Android [ScreenObservationProvider] backed directly by [OrbitDriveAccessibilityService].
 * Captures screenshots strictly on demand (never unnecessarily), respects lockscreen/protected screens,
 * and reads display rotation exclusively via [DisplayManager].
 */
class AndroidScreenObservationProvider(
    private val context: Context,
    private val serviceProvider: () -> OrbitDriveAccessibilityService? = { OrbitDriveAccessibilityService.instance },
    private val includeScreenshotOnDemand: Boolean = false
) : ScreenObservationProvider {

    override suspend fun observe(): ScreenObservation {
        val nowMs = System.currentTimeMillis()
        val rotation = currentDisplayRotation(context)
        val (screenW, screenH) = OrbitDriveAccessibilityService.screenSize(context)
        val svc = serviceProvider() ?: return unavailableObservation(nowMs, rotation, screenW, screenH, "accessibility_offline")

        if (OrbitDrivePolicy.asleep(context) || ExecutionControlGate.isUserPaused()) {
            return unavailableObservation(nowMs, rotation, screenW, screenH, "paused_or_asleep")
        }
        if (context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true ||
            context.getSystemService(PowerManager::class.java)?.isInteractive == false
        ) {
            return unavailableObservation(nowMs, rotation, screenW, screenH, "device_locked")
        }

        val tree = runCatching { svc.captureUiTree(maxNodes = 90, updateActionCache = true) }.getOrNull()
            ?: return unavailableObservation(nowMs, rotation, screenW, screenH, "tree_unavailable")

        val pkg = tree.foregroundPackage
        val isProtected = OrbitDrivePolicy.protected(context, pkg)
        if (isProtected) {
            return ScreenObservation(
                packageName = pkg,
                screenTitle = "",
                windowId = tree.epochId.hashCode(),
                timestampMs = nowMs,
                epochId = tree.epochId,
                source = ObservationSource.NONE,
                elements = emptyList(),
                visibleTexts = emptyList(),
                interactiveCount = 0,
                loadingDetected = false,
                dialogDetected = false,
                permissionDialogDetected = false,
                fingerprintFnv1a = 0L,
                confidence = 0f,
                isProtected = true,
                hasPasswordFocused = false,
                screenWidth = tree.screenWidth.takeIf { it > 0 } ?: screenW,
                screenHeight = tree.screenHeight.takeIf { it > 0 } ?: screenH,
                displayRotation = rotation
            )
        }

        val elements = tree.nodes.mapIndexed { idx, n -> ScreenElement.fromUiNodeSnapshot(n, idx) }
        val hasPasswordFocused = elements.any { it.password && it.focused }
        val mediaProjectionActive = BuildConfig.ENABLE_SCREEN_CONTROL &&
            ai.orbitdrive.agent.vision.MediaProjectionSessionController.shared.isMediaProjectionActive()
        val liveProjectionFrame = if (mediaProjectionActive &&
            !McpState.appInForeground.value &&
            AutomationSettings.isEnabled(context, AutomationFeature.SCREEN_CONTROL)
        ) {
            ai.orbitdrive.agent.vision.MediaProjectionSessionController.shared.getFreshLiveFrame(maxAgeMs = 1_500L)
        } else null
        val missingNodesFallback = elements.isEmpty() && BuildConfig.ENABLE_SCREEN_CONTROL
        val shotBytes = liveProjectionFrame ?: if ((includeScreenshotOnDemand || missingNodesFallback) &&
            !McpState.appInForeground.value &&
            AutomationSettings.isEnabled(context, AutomationFeature.SCREEN_CONTROL)
        ) {
            runCatching { svc.captureScreenJpeg(reuseIfFreshMs = 150L)?.first?.readBytes() }.getOrNull()
        } else null
        val effectiveSource = when {
            liveProjectionFrame != null && elements.isEmpty() -> ObservationSource.MEDIA_PROJECTION
            elements.isNotEmpty() -> ObservationSource.ACCESSIBILITY_TREE
            shotBytes != null -> ObservationSource.MEDIA_PROJECTION
            else -> ObservationSource.ACCESSIBILITY_TREE
        }

        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = pkg,
            windowId = tree.epochId.hashCode(),
            elements = elements,
            epochId = tree.epochId,
            source = effectiveSource,
            timestampMs = nowMs,
            isProtected = false,
            hasPasswordFocused = hasPasswordFocused,
            screenWidth = tree.screenWidth.takeIf { it > 0 } ?: screenW,
            screenHeight = tree.screenHeight.takeIf { it > 0 } ?: screenH
        )
        return obs.copy(displayRotation = rotation, screenshotBytes = shotBytes)
    }

    private fun unavailableObservation(nowMs: Long, rotation: Int, w: Int, h: Int, reason: String) =
        ScreenObservation(
            packageName = reason,
            screenTitle = "",
            windowId = -1,
            timestampMs = nowMs,
            epochId = OrbitDriveAccessibilityService.currentEpoch(),
            source = ObservationSource.NONE,
            elements = emptyList(),
            visibleTexts = emptyList(),
            interactiveCount = 0,
            loadingDetected = false,
            dialogDetected = false,
            permissionDialogDetected = false,
            fingerprintFnv1a = 0L,
            confidence = 0f,
            screenWidth = w.coerceAtLeast(1),
            screenHeight = h.coerceAtLeast(1),
            displayRotation = rotation
        )

    companion object {
        fun currentDisplayRotation(context: Context): Int =
            runCatching {
                context.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            }.getOrDefault(Surface.ROTATION_0)

        fun inspectCapabilities(context: Context): AndroidCapabilitySnapshot {
            val km = context.getSystemService(KeyguardManager::class.java)
            val pm = context.getSystemService(PowerManager::class.java)
            val am = context.getSystemService(ActivityManager::class.java)
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val overlayGranted = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
            return AndroidCapabilitySnapshot(
                apiLevel = Build.VERSION.SDK_INT,
                screenControlBuildEnabled = BuildConfig.ENABLE_SCREEN_CONTROL,
                accessibilityConnected = OrbitDriveAccessibilityService.instance != null,
                overlayPermissionGranted = overlayGranted,
                micPermissionGranted = micGranted,
                isDeviceLocked = (km?.isDeviceLocked == true) || (pm?.isInteractive == false),
                isBatterySaver = pm?.isPowerSaveMode == true,
                isLowRamDevice = am?.isLowRamDevice == true,
                displayRotation = currentDisplayRotation(context)
            )
        }
    }
}

/**
 * Production Android [ComputerActionExecutor] routing every validated action through
 * [PhoneAgentBackend], [OrbitDriveAccessibilityService], and [DeviceCornerAtlas].
 * Never fabricates success when Android rejects or cancels an action.
 */
class AndroidComputerActionExecutor(
    private val context: Context,
    private val backend: PhoneAgentBackend,
    private val serviceProvider: () -> OrbitDriveAccessibilityService? = { OrbitDriveAccessibilityService.instance }
) : ComputerActionExecutor {

    private val dragGestureSeq = AtomicLong(100L)

    override suspend fun execute(
        request: ComputerActionRequest,
        observation: ScreenObservation
    ): ActionExecutionOutcome {
        if (request.type == ComputerActionType.CANCEL_ACTION) {
            serviceProvider()?.cancelDragHold()
            return ActionExecutionOutcome(dispatched = true, verified = true, detail = "Cancelled", evidence = "cancelled")
        }
        if (ExecutionControlGate.isUserPaused() || OrbitDrivePolicy.asleep(context)) {
            return ActionExecutionOutcome(dispatched = false, verified = false, detail = "Paused or asleep", evidence = "blocked_paused")
        }
        if (McpState.mode.value != AgentMode.ACT && request.type != ComputerActionType.READ_SCREEN) {
            return ActionExecutionOutcome(dispatched = false, verified = false, detail = "Switch to Act mode first", evidence = "paused_mode")
        }
        val svc = serviceProvider()

        return runCatching {
            when (request.type) {
                ComputerActionType.OPEN_SETTING -> {
                    val globalAction = AnyDeskGestureMath.normalizeGlobalAction(request.settingKey.ifBlank { request.appName })
                    if (globalAction != null) {
                        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
                            return@runCatching ActionExecutionOutcome(false, false, "Global navigation disabled in Play-Safe build", "play_safe_disabled")
                        }
                        val r = backend.call("global_action", buildJsonObject {
                            put("action", globalAction)
                            put("epoch_id", observation.epochId)
                        })
                        val ok = !r.isError
                        ActionExecutionOutcome(ok, false, if (ok) "Performed $globalAction" else "Failed to perform $globalAction", if (ok) "global_$globalAction" else "global_failed")
                    } else {
                        val (ok, msg) = DeviceCornerAtlas.openSettingsCorner(context, request.settingKey.ifBlank { request.appName })
                        ActionExecutionOutcome(dispatched = ok, verified = false, detail = msg, evidence = if (ok) "settings_intent" else "settings_failed")
                    }
                }
                ComputerActionType.OPEN_APP -> {
                    if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                        val cx = (observation.screenWidth.coerceAtLeast(100) * 0.5f)
                        val cy = (observation.screenHeight.coerceAtLeast(100) * 0.46f)
                        ai.orbitdrive.agent.service.McpState.notifyCursorPoint(
                            xPx = cx,
                            yPx = cy,
                            press = false,
                            travelMs = 64L,
                            label = "Opening ${request.appName}".take(24),
                            role = ai.orbitdrive.agent.overlay.PrismaticCursorRole.WORKING_IN_BACKGROUND,
                            feedback = ai.orbitdrive.agent.overlay.CursorActionFeedback.DISPATCHING
                        )
                    }
                    val r = backend.call("open_app", buildJsonObject { put("app", request.appName) })
                    val ok = !r.isError
                    val label = r.payload["app"]?.jsonPrimitive?.contentOrNull ?: request.appName
                    if (ok && request.text.isNotBlank()) {
                        svc?.waitForWindowChange(450L)
                    }
                    ActionExecutionOutcome(ok, false, if (ok) "Opened $label" else "Failed to open ${request.appName}", if (ok) "app_launched" else "open_app_failed")
                }
                ComputerActionType.TAP, ComputerActionType.SELECT_ELEMENT, ComputerActionType.FOCUS_FIELD -> {
                    val targetNodeId = request.nodeId.ifBlank { request.target?.elementId.orEmpty() }
                    val tapRepeats = request.tapCount.coerceIn(1, 3)
                    if (tapRepeats == 2 && BuildConfig.ENABLE_SCREEN_CONTROL) {
                        val (tx, ty) = when {
                            request.xNorm != null && request.yNorm != null -> {
                                val rot = if (request.rotationAware) observation.displayRotation else Surface.ROTATION_0
                                VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                    request.xNorm, request.yNorm, observation.screenWidth, observation.screenHeight, rot
                                )
                            }
                            request.target != null -> request.target.bounds.centerX to request.target.bounds.centerY
                            else -> (observation.screenWidth * 0.5f) to (observation.screenHeight * 0.5f)
                        }
                        val r = backend.call("double_tap", buildJsonObject {
                            if (targetNodeId.startsWith("#P")) put("node_id", targetNodeId)
                            put("x", tx)
                            put("y", ty)
                            put("epoch_id", observation.epochId)
                        })
                        val ok = !r.isError
                        return@runCatching ActionExecutionOutcome(
                            dispatched = ok,
                            verified = false,
                            detail = if (ok) "Double-tapped target" else "Double-tap rejected",
                            evidence = if (ok) "double_tap_dispatched" else "double_tap_error"
                        )
                    }
                    if (tapRepeats == 3 && BuildConfig.ENABLE_SCREEN_CONTROL && svc != null) {
                        val (nx, ny) = when {
                            request.xNorm != null && request.yNorm != null -> {
                                if (request.rotationAware && observation.displayRotation != Surface.ROTATION_0) {
                                    val (px, py) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                        request.xNorm, request.yNorm, observation.screenWidth, observation.screenHeight, observation.displayRotation
                                    )
                                    ((px / observation.screenWidth.coerceAtLeast(1)) * 1000f).toInt().coerceIn(0, 1000) to
                                        ((py / observation.screenHeight.coerceAtLeast(1)) * 1000f).toInt().coerceIn(0, 1000)
                                } else {
                                    request.xNorm.coerceIn(0, 1000) to request.yNorm.coerceIn(0, 1000)
                                }
                            }
                            request.target != null -> {
                                val rx = (request.target.bounds.centerX / observation.screenWidth.coerceAtLeast(1)) * 1000f
                                val ry = (request.target.bounds.centerY / observation.screenHeight.coerceAtLeast(1)) * 1000f
                                rx.toInt().coerceIn(0, 1000) to ry.toInt().coerceIn(0, 1000)
                            }
                            else -> 500 to 500
                        }
                        val out = svc.tripleTapNormalized(nx, ny, observation.epochId)
                        return@runCatching ActionExecutionOutcome(
                            dispatched = out.ok,
                            verified = false,
                            detail = out.detail,
                            evidence = if (out.ok) "triple_tap_dispatched" else out.method
                        )
                    }
                    var lastOk = false
                    repeat(tapRepeats) { attempt ->
                        if (attempt > 0) {
                            if (ExecutionControlGate.isUserPaused() ||
                                OrbitDriveAccessibilityService.currentEpoch() != observation.epochId
                            ) {
                                return@runCatching ActionExecutionOutcome(
                                    dispatched = lastOk,
                                    verified = false,
                                    detail = "Multi-tap cancelled after $attempt tap(s)",
                                    evidence = "tap_cancelled"
                                )
                            }
                            kotlinx.coroutines.delay(90L)
                        }
                        val r = when {
                            targetNodeId.isNotBlank() && targetNodeId.startsWith("#P") -> {
                                backend.call("tap", buildJsonObject {
                                    put("node_id", targetNodeId)
                                    put("epoch_id", observation.epochId)
                                    put("label", request.target?.label.orEmpty().ifBlank { request.targetQuery })
                                })
                            }
                            request.xNorm != null && request.yNorm != null -> {
                                val (nx, ny) = if (request.rotationAware && observation.displayRotation != Surface.ROTATION_0) {
                                    val (px, py) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                        request.xNorm, request.yNorm, observation.screenWidth, observation.screenHeight, observation.displayRotation
                                    )
                                    Pair(
                                        ((px / observation.screenWidth.coerceAtLeast(1)) * 1000f).toInt().coerceIn(0, 1000),
                                        ((py / observation.screenHeight.coerceAtLeast(1)) * 1000f).toInt().coerceIn(0, 1000)
                                    )
                                } else {
                                    Pair(request.xNorm.coerceIn(0, 1000), request.yNorm.coerceIn(0, 1000))
                                }
                                backend.call("tap_normalized", buildJsonObject {
                                    put("epoch_id", observation.epochId)
                                    put("x_norm", nx)
                                    put("y_norm", ny)
                                    put("label", request.target?.label.orEmpty().ifBlank { request.targetQuery })
                                })
                            }
                            request.target != null -> {
                                backend.call("tap_normalized", buildJsonObject {
                                    put("epoch_id", observation.epochId)
                                    put("x_norm", request.target.centerXNorm.coerceIn(0, 1000))
                                    put("y_norm", request.target.centerYNorm.coerceIn(0, 1000))
                                    put("label", request.target.label)
                                })
                            }
                            else -> {
                                backend.call("tap_text", buildJsonObject {
                                    put("text", request.targetQuery)
                                    put("epoch_id", observation.epochId)
                                })
                            }
                        }
                        lastOk = !r.isError
                        if (!lastOk) return@runCatching ActionExecutionOutcome(false, false, "Tap rejected", "tap_error")
                    }
                    if (lastOk && request.target != null && observation.packageName.isNotBlank()) {
                        DeviceCornerAtlas.recordVerifiedLandmark(
                            context,
                            observation.packageName,
                            request.target.label,
                            request.target.resourceId,
                            request.target.centerXNorm,
                            request.target.centerYNorm
                        )
                    }
                    ActionExecutionOutcome(
                        dispatched = lastOk,
                        verified = false,
                        detail = if (lastOk) {
                            (if (tapRepeats > 1) "Tapped ${tapRepeats}x " else "Tapped ") +
                                (request.target?.label ?: request.targetQuery.ifBlank { targetNodeId })
                        } else "Tap rejected",
                        evidence = if (lastOk) {
                            if (tapRepeats > 1) "tap_${tapRepeats}x_dispatched" else "tap_dispatched"
                        } else "tap_error"
                    )
                }
                ComputerActionType.LONG_PRESS -> {
                    val hasCoords = request.xNorm != null && request.yNorm != null
                    if (request.target == null && !request.nodeId.startsWith("#P") && !hasCoords) {
                        return@runCatching ActionExecutionOutcome(false, false, "Missing target for LONG_PRESS", "missing_target")
                    }
                    val tx = request.target?.bounds?.centerX ?: ((request.xNorm ?: 500) / 1000f * observation.screenWidth)
                    val ty = request.target?.bounds?.centerY ?: ((request.yNorm ?: 500) / 1000f * observation.screenHeight)
                    val r = backend.call("long_press", buildJsonObject {
                        if (request.nodeId.startsWith("#P")) put("node_id", request.nodeId)
                        put("x", tx)
                        put("y", ty)
                        put("duration_ms", request.durationMs.coerceIn(450L, 2_000L))
                        put("text", request.target?.label.orEmpty().ifBlank { request.targetQuery })
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Long-pressed target" else "Long-press rejected", if (ok) "long_press_dispatched" else "long_press_error")
                }
                ComputerActionType.SWIPE -> {
                    val rot = if (request.rotationAware) observation.displayRotation else Surface.ROTATION_0
                    val (sx, sy) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                        request.xNorm ?: 500, request.yNorm ?: 720, observation.screenWidth, observation.screenHeight, rot
                    )
                    val (ex, ey) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                        request.endXNorm ?: 500, request.endYNorm ?: 260, observation.screenWidth, observation.screenHeight, rot
                    )
                    if (request.multiStepWaypoints.size >= 2) {
                        if (BuildConfig.ENABLE_SCREEN_CONTROL && svc != null) {
                            val outcome = svc.smoothDragAndSwipe(
                                waypointsNorm = request.multiStepWaypoints,
                                durationMs = request.durationMs.coerceIn(120L, 2_500L),
                                expectedEpoch = observation.epochId
                            )
                            return@runCatching ActionExecutionOutcome(
                                dispatched = outcome.ok,
                                verified = false,
                                detail = outcome.detail,
                                evidence = if (outcome.ok) "anydesk_smooth_swipe" else "swipe_error"
                            )
                        }
                        var segOk = true
                        val pts = request.multiStepWaypoints
                        for (i in 0 until pts.lastIndex) {
                            if (ExecutionControlGate.isUserPaused() ||
                                OrbitDriveAccessibilityService.currentEpoch() != observation.epochId
                            ) {
                                return@runCatching ActionExecutionOutcome(false, false, "Multi-step swipe cancelled", "swipe_cancelled")
                            }
                            val (p1x, p1y) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                pts[i].first, pts[i].second, observation.screenWidth, observation.screenHeight, rot
                            )
                            val (p2x, p2y) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                pts[i + 1].first, pts[i + 1].second, observation.screenWidth, observation.screenHeight, rot
                            )
                            val sr = backend.call("swipe", buildJsonObject {
                                put("start_x", p1x); put("start_y", p1y)
                                put("end_x", p2x); put("end_y", p2y)
                                put("duration_ms", (request.durationMs / pts.lastIndex).coerceIn(80L, 1_500L))
                                put("epoch_id", observation.epochId)
                            })
                            if (sr.isError) { segOk = false; break }
                        }
                        ActionExecutionOutcome(segOk, false, if (segOk) "Multi-step swipe dispatched" else "Multi-step swipe rejected", if (segOk) "multi_swipe_dispatched" else "swipe_error")
                    } else {
                        val r = backend.call("swipe", buildJsonObject {
                            put("start_x", sx)
                            put("start_y", sy)
                            put("end_x", ex)
                            put("end_y", ey)
                            put("duration_ms", request.durationMs.coerceIn(100L, 2_000L))
                            put("epoch_id", observation.epochId)
                        })
                        val ok = !r.isError
                        ActionExecutionOutcome(ok, false, if (ok) "Swiped screen" else "Swipe rejected", if (ok) "swipe_dispatched" else "swipe_error")
                    }
                }
                ComputerActionType.SCROLL -> {
                    val dir = request.direction.ifBlank { "down" }
                    if (BuildConfig.ENABLE_SCREEN_CONTROL && svc != null) {
                        val outcome = svc.scrollScreenNormalized(
                            direction = dir,
                            durationMs = request.durationMs.coerceIn(120L, 480L),
                            expectedEpoch = observation.epochId
                        )
                        if (outcome.ok) {
                            return@runCatching ActionExecutionOutcome(true, false, "Scrolled $dir", "scroll_$dir")
                        }
                    }
                    val r = backend.call("scroll", buildJsonObject {
                        put("direction", dir)
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Scrolled $dir" else "Scroll failed", if (ok) "scroll_$dir" else "scroll_error")
                }
                ComputerActionType.DRAG_DROP -> {
                    val gid = dragGestureSeq.incrementAndGet()
                    val rot = if (request.rotationAware) observation.displayRotation else Surface.ROTATION_0
                    val (sx, sy) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                        request.xNorm ?: 500, request.yNorm ?: 500, observation.screenWidth, observation.screenHeight, rot
                    )
                    val (ex, ey) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                        request.endXNorm ?: 500, request.endYNorm ?: 250, observation.screenWidth, observation.screenHeight, rot
                    )
                    try {
                        val d = backend.call("drag_step", buildJsonObject {
                            put("phase", "down"); put("gesture_id", gid); put("x", sx); put("y", sy)
                            put("epoch_id", observation.epochId)
                        })
                        if (d.isError) return@runCatching ActionExecutionOutcome(false, false, "Drag down failed", "drag_down_error")
                        val waypoints = if (request.multiStepWaypoints.isNotEmpty()) request.multiStepWaypoints else listOf(
                            (request.endXNorm ?: 500) to (request.endYNorm ?: 250)
                        )
                        for ((wx, wy) in waypoints) {
                            if (ExecutionControlGate.isUserPaused() ||
                                OrbitDriveAccessibilityService.currentEpoch() != observation.epochId
                            ) {
                                svc?.cancelDragHold(gid)
                                return@runCatching ActionExecutionOutcome(false, false, "Drag cancelled", "drag_cancelled")
                            }
                            val (mx, my) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
                                wx, wy, observation.screenWidth, observation.screenHeight, rot
                            )
                            val m = backend.call("drag_step", buildJsonObject {
                                put("phase", "move"); put("gesture_id", gid); put("x", mx); put("y", my)
                                put("epoch_id", observation.epochId)
                            })
                            if (m.isError) {
                                svc?.cancelDragHold(gid)
                                return@runCatching ActionExecutionOutcome(false, false, "Drag move failed", "drag_move_error")
                            }
                        }
                        if (ExecutionControlGate.isUserPaused() ||
                            OrbitDriveAccessibilityService.currentEpoch() != observation.epochId
                        ) {
                            svc?.cancelDragHold(gid)
                            return@runCatching ActionExecutionOutcome(false, false, "Drag cancelled before release", "drag_cancelled")
                        }
                        val u = backend.call("drag_step", buildJsonObject {
                            put("phase", "up"); put("gesture_id", gid); put("x", ex); put("y", ey)
                            put("epoch_id", observation.epochId)
                        })
                        val ok = !u.isError
                        if (!ok) svc?.cancelDragHold(gid)
                        ActionExecutionOutcome(ok, false, if (ok) "Dragged item" else "Drag release failed", if (ok) "drag_completed" else "drag_up_error")
                    } catch (e: Throwable) {
                        svc?.cancelDragHold(gid)
                        throw e
                    }
                }
                ComputerActionType.TYPE_TEXT -> {
                    if (request.expectedState == "paste_clipboard") {
                        val r = backend.call("paste_text", buildJsonObject {
                            if (request.nodeId.startsWith("#P")) put("node_id", request.nodeId)
                            put("epoch_id", observation.epochId)
                        })
                        val ok = !r.isError
                        return@runCatching ActionExecutionOutcome(ok, false, if (ok) "Pasted clipboard text" else "Clipboard paste failed", if (ok) "clipboard_pasted" else "paste_error")
                    }
                    if (request.replaceExisting) {
                        val clr = backend.call("type_text", buildJsonObject {
                            if (request.nodeId.startsWith("#P")) put("node_id", request.nodeId)
                            put("text", "")
                            put("submit", false)
                            put("epoch_id", observation.epochId)
                        })
                        if (clr.isError) return@runCatching ActionExecutionOutcome(false, false, "Failed to clear existing text before replacing", "replace_clear_error")
                    }
                    val r = backend.call("type_text", buildJsonObject {
                        if (request.nodeId.startsWith("#P")) put("node_id", request.nodeId)
                        put("text", request.text)
                        put("submit", request.submitAfterType)
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Entered text" else "Text entry failed", if (ok) "text_entered" else "type_error")
                }
                ComputerActionType.CLEAR_TEXT -> {
                    val r = backend.call("type_text", buildJsonObject {
                        if (request.nodeId.startsWith("#P")) put("node_id", request.nodeId)
                        put("text", "")
                        put("submit", false)
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Cleared field" else "Clear failed", if (ok) "text_cleared" else "clear_error")
                }
                ComputerActionType.PRESS_ENTER -> {
                    val r = backend.call("type_text", buildJsonObject {
                        put("text", "")
                        put("submit", true)
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Submitted field" else "Enter failed", if (ok) "enter_sent" else "enter_error")
                }
                ComputerActionType.PRESS_BACK -> {
                    val r = backend.call("global_action", buildJsonObject {
                        put("action", "back")
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Navigated back" else "Back rejected", if (ok) "back_dispatched" else "back_error")
                }
                ComputerActionType.PRESS_HOME -> {
                    val r = backend.call("global_action", buildJsonObject {
                        put("action", "home")
                        put("epoch_id", observation.epochId)
                    })
                    val ok = !r.isError
                    ActionExecutionOutcome(ok, false, if (ok) "Navigated home" else "Home rejected", if (ok) "home_dispatched" else "home_error")
                }
                ComputerActionType.WAIT_FOR_STATE -> {
                    val changed = svc?.waitForWindowChange(request.timeoutMs.coerceIn(120L, 2_500L)) ?: false
                    ActionExecutionOutcome(true, changed, if (changed) "Window updated" else "Wait expired", if (changed) "window_changed" else "wait_timeout")
                }
                ComputerActionType.READ_SCREEN -> {
                    val count = observation.visibleTexts.size
                    ActionExecutionOutcome(
                        dispatched = observation.source != ObservationSource.NONE,
                        verified = observation.source != ObservationSource.NONE && !observation.isProtected,
                        detail = "Read $count text items from ${observation.packageName}",
                        evidence = "read_screen:${count}_items",
                        nextObservation = observation
                    )
                }
                ComputerActionType.CAPTURE_SCREEN -> {
                    if (observation.isProtected) {
                        ActionExecutionOutcome(false, false, "Blocked on protected screen", "protected_screen")
                    } else if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
                        ActionExecutionOutcome(false, false, "Screen capture disabled in Play-Safe build", "play_safe_disabled")
                    } else if (!request.captureAuthorized) {
                        ActionExecutionOutcome(false, false, "Screen capture not authorized", "unauthorized")
                    } else {
                        val liveBytes = ai.orbitdrive.agent.vision.MediaProjectionSessionController.shared
                            .getFreshLiveFrame(maxAgeMs = 1_500L)
                        if (liveBytes != null && liveBytes.isNotEmpty()) {
                            ActionExecutionOutcome(
                                dispatched = true,
                                verified = true,
                                detail = "Captured live MediaProjection frame",
                                evidence = "media_projection_frame",
                                nextObservation = observation.copy(
                                    source = ObservationSource.MEDIA_PROJECTION,
                                    screenshotBytes = liveBytes
                                )
                            )
                        } else {
                            val shot = svc?.captureScreenJpeg(reuseIfFreshMs = 100L)
                            ActionExecutionOutcome(
                                dispatched = shot != null,
                                verified = shot != null,
                                detail = if (shot != null) "Captured authorized screenshot" else "Screenshot unavailable",
                                evidence = if (shot != null) "capture_ok" else "capture_unavailable",
                                nextObservation = if (shot != null) observation.copy(screenshotBytes = shot.first.readBytes()) else null
                            )
                        }
                    }
                }
                ComputerActionType.CANCEL_ACTION ->
                    ActionExecutionOutcome(true, true, "Cancelled", "cancelled")
            }
        }.getOrElse { err ->
            ActionExecutionOutcome(false, false, err.message ?: err.javaClass.simpleName, "executor_exception")
        }
    }
}

/**
 * Bridges [VisualAnnotationSpec] from [AndroidComputerUseEngine] directly into
 * [McpState.setHighlight] so [ai.orbitdrive.agent.overlay.OverlayService] renders live visual
 * collaboration overlays with strict freshness & protected-screen rejection.
 */
object OverlayAnnotationBridge {

    fun publish(
        spec: VisualAnnotationSpec,
        observation: ScreenObservation,
        settings: OverlayVisualSettings
    ): Boolean {
        if (!settings.annotationsVisible || ExecutionControlGate.isUserPaused()) {
            clear()
            return false
        }
        if (observation.isProtected || !spec.bounds.isValid || !VisualGroundingAndObservation.isAnnotationFresh(spec, observation)) {
            clear()
            return false
        }
        val kindStr = when (spec.kind) {
            AnnotationKind.ARROW -> "arrow"
            AnnotationKind.CIRCLE -> "circle"
            AnnotationKind.RECT -> "rect"
            AnnotationKind.HIGHLIGHT -> settings.highlightStyle.ifBlank { "spotlight" }
            AnnotationKind.STEP_MARKER -> "step_marker"
            AnnotationKind.LABEL -> "label"
            AnnotationKind.POINTER -> "pointer"
            AnnotationKind.PROGRESS -> "progress"
            AnnotationKind.VERIFIED -> "verified"
        }
        val b: IntRect = spec.bounds
        val badges = if (spec.stepNumber > 0) {
            listOf(OverlayBadge(spec.stepNumber, b.left.toFloat().coerceAtLeast(18f), b.top.toFloat().coerceAtLeast(18f)))
        } else emptyList()

        McpState.setHighlight(
            OverlayHighlight(
                leftPx = b.left.toFloat(),
                topPx = b.top.toFloat(),
                rightPx = b.right.toFloat(),
                bottomPx = b.bottom.toFloat(),
                label = spec.text,
                pointerX = b.centerX,
                pointerY = b.centerY,
                kind = kindStr,
                badges = badges,
                createdAtMs = spec.createdAtMs,
                autoExpireMs = spec.autoExpireMs,
                sourceWindow = observation.packageName to observation.windowId,
                accentColorHex = settings.accentColorHex,
                textColorHex = settings.textColorHex,
                backgroundColorHex = settings.backgroundColorHex,
                alpha = settings.alpha.coerceIn(0.25f, 1.0f),
                strokeColorHex = settings.strokeColorHex,
                strokeWidthDp = settings.strokeWidthDp.coerceIn(1.0f, 16.0f),
                textScale = settings.textScale,
                animate = settings.animationsEnabled,
                stepNumber = spec.stepNumber,
                observationFingerprint = spec.observationFingerprint,
                displayRotation = spec.displayRotation
            )
        )
        return true
    }

    fun clear() {
        McpState.setHighlight(null)
    }
}
