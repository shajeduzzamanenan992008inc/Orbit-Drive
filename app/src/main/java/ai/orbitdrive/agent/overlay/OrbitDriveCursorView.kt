package ai.orbitdrive.agent.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * Single crisp GPU AI cursor rendered on TYPE_ACCESSIBILITY_OVERLAY (primary) or
 * TYPE_APPLICATION_OVERLAY (fallback), powered by the native Prismatic Cursor Engine.
 *
 * - Supports all 17 DIM v3.2 Prismatic cursor roles via imported PNG sprite atlases
 *   (local user import) or the built-in procedural Prismatic vector renderer.
 * - Preserves exact hotspot alignment at display pixel (x, y), including near edges/cutouts
 *   and under density/size scaling.
 * - Respects animation enable/disable, speed, opacity, glow, reduced-motion, pause/resume,
 *   and low-memory cleanup with zero idle frame pumping when hidden.
 */
internal class OrbitDriveCursorView(context: Context) : FrameLayout(context) {

    private data class PendingPoint(
        val x: Float,
        val y: Float,
        val press: Boolean,
        val travelMs: Long,
        val label: String,
        val longPress: Boolean,
        val role: PrismaticCursorRole?,
        val feedback: CursorActionFeedback
    )

    private val d = resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overshoot = OvershootInterpolator(1.8f)
    private val decel = DecelerateInterpolator(1.45f)
    private val idle = CursorIdle()
    private val renderer = PrismaticCursorRenderer()

    private var activeRole: PrismaticCursorRole = PrismaticCursorRoleRouter.currentRole.value
    private var activeFeedback: CursorActionFeedback = CursorActionFeedback.NONE
    private var settings: PrismaticCursorSettings = PrismaticCursorPreferences.current(context)
    private var animOriginMs: Long = SystemClock.uptimeMillis()
    private var animationsPaused: Boolean = false

    private val pendingPoints = ArrayDeque<PendingPoint>(32)
    private var curX = Float.NaN
    private var curY = Float.NaN
    private var startX = Float.NaN
    private var startY = Float.NaN
    private var ctrlX = Float.NaN
    private var ctrlY = Float.NaN
    private var destX = Float.NaN
    private var destY = Float.NaN
    private var glideProgress = 1f
    private var onArrival: (() -> Unit)? = null
    private var glideAnim: ValueAnimator? = null

    private var destination: PointF? = null
    private var tiltDeg: Float = 0f
    private var rippleLongPress: Boolean = false
    private var calloutText: String = ""
    private var calloutAnchorX: Float = Float.NaN
    private var calloutAnchorY: Float = Float.NaN
    private var calloutAlpha: Float = 0f
    private var calloutFadeAnim: ValueAnimator? = null
    private val autoHide = Runnable { hideGracefully() }
    private val returnToDefaultRole = Runnable {
        val changed = PrismaticCursorRoleRouter.endTemporaryRole()
        val target = PrismaticCursorRoleRouter.currentRole.value
        if (changed || activeRole != target) {
            activeRole = target
            pointer.invalidate()
        }
    }

    private val clearTerminalFeedback = Runnable {
        if (activeFeedback == CursorActionFeedback.VERIFIED_SUCCESS || activeFeedback == CursorActionFeedback.FAILED) {
            if (PrismaticCursorRoleRouter.actionFeedback.value == activeFeedback) {
                PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.NONE)
            }
            activeFeedback = CursorActionFeedback.NONE
            pointer.invalidate()
            pulse.invalidate()
            calloutView.invalidate()
        }
    }

    private val pointerCanvasSizePx = (80f * d).toInt().coerceAtLeast(120)
    private val baseCursorSizePx = 34f * d

    private val trailView = object : View(context) {
        private val trailPath = Path()
        private val glowPen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.2f * d
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#5538BDF8")
        }
        private val corePen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * d
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#CC38BDF8")
        }

        override fun onDraw(canvas: Canvas) {
            if (!settings.enabled || glideProgress >= 0.99f || !startX.isFinite() || !destX.isFinite()) return
            if (settings.reducedMotion) return
            val fade = (1f - glideProgress).coerceIn(0f, 1f) * settings.opacity
            val isPrismatic = settings.theme == PrismaticCursorTheme.PRISMATIC
            val primaryHex = when {
                activeFeedback == CursorActionFeedback.FAILED -> "#FB7185"
                activeFeedback == CursorActionFeedback.VERIFIED_SUCCESS -> "#34D399"
                isPrismatic -> "#818CF8"
                else -> "#38BDF8"
            }
            val c = Color.parseColor(primaryHex)
            glowPen.color = Color.argb(if (settings.glowEnabled) (95 * fade).toInt() else 0, Color.red(c), Color.green(c), Color.blue(c))
            corePen.color = Color.argb((220 * fade).toInt(), Color.red(c), Color.green(c), Color.blue(c))
            trailPath.reset()
            val t0 = (glideProgress - 0.42f).coerceAtLeast(0f)
            val steps = 12
            for (i in 0..steps) {
                val t = t0 + (glideProgress - t0) * (i / steps.toFloat())
                val u = 1f - t
                val px = u * u * startX + 2f * u * t * ctrlX + t * t * destX
                val py = u * u * startY + 2f * u * t * ctrlY + t * t * destY
                if (i == 0) trailPath.moveTo(px, py) else trailPath.lineTo(px, py)
            }
            if (settings.glowEnabled) canvas.drawPath(trailPath, glowPen)
            canvas.drawPath(trailPath, corePen)
        }
    }

    private val pulse = object : View(context) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            val r = 22f * d
            val primary = when {
                activeFeedback == CursorActionFeedback.FAILED -> Color.parseColor("#FB7185")
                activeFeedback == CursorActionFeedback.VERIFIED_SUCCESS -> Color.parseColor("#34D399")
                rippleLongPress -> Color.parseColor("#A78BFA")
                settings.theme == PrismaticCursorTheme.PRISMATIC -> Color.parseColor("#67E8F9")
                else -> Color.parseColor("#38BDF8")
            }
            pen.color = Color.parseColor("#99050B14")
            pen.strokeWidth = 4.4f * d
            canvas.drawCircle(width / 2f, height / 2f, r, pen)
            pen.color = primary
            pen.strokeWidth = 2.6f * d
            canvas.drawCircle(width / 2f, height / 2f, r, pen)
        }
    }

    private val pointer = object : View(context) {
        private var flipX = false
        private var flipY = false

        fun updateFlip(fx: Boolean, fy: Boolean) {
            flipX = fx
            flipY = fy
        }

        override fun onDraw(canvas: Canvas) {
            if (!settings.enabled || alpha <= 0.01f) return
            val elapsed = (SystemClock.uptimeMillis() - animOriginMs).coerceAtLeast(0L)
            val atlas = if (settings.theme == PrismaticCursorTheme.PRISMATIC) {
                PrismaticCursorPackManager.resolveAsset(activeRole, settings)
            } else null
            val bmp = atlas?.let { PrismaticCursorPackManager.getAtlasBitmap(context, it) }
            renderer.drawCursor(
                canvas = canvas,
                role = activeRole,
                tipX = width * 0.5f,
                tipY = height * 0.5f,
                baseSizePx = baseCursorSizePx,
                settings = settings,
                elapsedMs = elapsed,
                atlasAsset = atlas,
                atlasBitmap = bmp,
                flipX = flipX,
                flipY = flipY,
                feedback = activeFeedback
            )
            // Only pump animation frames while cursor is actively visible, attached, and unpaused.
            if (!animationsPaused &&
                isAttachedToWindow &&
                this@OrbitDriveCursorView.visibility == View.VISIBLE &&
                alpha > 0.02f &&
                settings.shouldAnimate()
            ) {
                postInvalidateOnAnimation()
            }
        }
    }

    // Fixed MATCH_PARENT canvas eliminates requestLayout() thrash when pill text changes
    private val calloutView = object : View(context) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#DC06162A")
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * d
            color = Color.parseColor("#D938BDF8")
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0F9FF")
            textSize = 11f * d
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val pillRect = RectF()

        override fun onDraw(canvas: Canvas) {
            val txt = calloutText
            val a = (calloutAlpha * settings.opacity).coerceIn(0f, 1f)
            if (!settings.enabled || txt.isEmpty() || a <= 0.02f || !calloutAnchorX.isFinite() || !calloutAnchorY.isFinite()) return

            val pillW = (textPaint.measureText(txt) + 18f * d).coerceIn(48f * d, 220f * d)
            val pillH = 23f * d
            val px = (calloutAnchorX + 20f * d).let { cand ->
                if (cand + pillW + 8f * d > width) (calloutAnchorX - pillW - 12f * d).coerceAtLeast(8f * d) else cand
            }
            val py = (calloutAnchorY + 18f * d).let { cand ->
                if (cand + pillH + 10f * d > height) (calloutAnchorY - pillH - 12f * d).coerceAtLeast(8f * d) else cand
            }

            bgPaint.alpha = (220 * a).toInt()
            borderPaint.color = when {
                activeFeedback == CursorActionFeedback.FAILED -> Color.parseColor("#D9FB7185")
                activeFeedback == CursorActionFeedback.VERIFIED_SUCCESS -> Color.parseColor("#D934D399")
                rippleLongPress -> Color.parseColor("#D9A78BFA")
                settings.theme == PrismaticCursorTheme.PRISMATIC -> Color.parseColor("#D9818CF8")
                else -> Color.parseColor("#D938BDF8")
            }
            borderPaint.alpha = (220 * a).toInt()
            textPaint.alpha = (255 * a).toInt()

            pillRect.set(px, py, px + pillW, py + pillH)
            val rad = pillH / 2f
            canvas.drawRoundRect(pillRect, rad, rad, bgPaint)
            canvas.drawRoundRect(pillRect, rad, rad, borderPaint)
            val textY = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(txt, px + 9f * d, textY, textPaint)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = false
        layoutDirection = LAYOUT_DIRECTION_LTR
        PrismaticCursorPackManager.ensureLoaded(context)
        addView(trailView, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(calloutView, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(pulse, (56f * d).toInt(), (56f * d).toInt())
        addView(pointer, pointerCanvasSizePx, pointerCanvasSizePx)
        pointer.pivotX = pointerCanvasSizePx * 0.5f
        pointer.pivotY = pointerCanvasSizePx * 0.5f
        pointer.alpha = 0f
        pulse.alpha = 0f
    }

    fun applySettings(next: PrismaticCursorSettings) {
        settings = next.sanitized()
        if (!settings.enabled) {
            hideNow()
            return
        }
        pointer.invalidate()
        trailView.invalidate()
        calloutView.invalidate()
    }

    fun setRole(role: PrismaticCursorRole) {
        if (activeRole == role) return
        activeRole = role
        pointer.invalidate()
    }

    fun setFeedback(feedback: CursorActionFeedback) {
        if (activeFeedback == feedback) return
        activeFeedback = feedback
        mainHandler.removeCallbacks(clearTerminalFeedback)
        if (feedback == CursorActionFeedback.VERIFIED_SUCCESS || feedback == CursorActionFeedback.FAILED) {
            mainHandler.postDelayed(clearTerminalFeedback, TERMINAL_FEEDBACK_MS)
        }
        pointer.invalidate()
        pulse.invalidate()
        calloutView.invalidate()
    }

    internal fun activeRoleForTest(): PrismaticCursorRole = activeRole

    internal fun activeFeedbackForTest(): CursorActionFeedback = activeFeedback

    fun setAnimationsPaused(paused: Boolean) {
        if (animationsPaused == paused) return
        animationsPaused = paused
        if (!paused && pointer.alpha > 0.02f && settings.shouldAnimate()) {
            pointer.invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Real display resize/rotation: old pixel coordinates are stale, so hide instead of drawing off-target.
        if (oldw > 0 && oldh > 0 && (w != oldw || h != oldh) && (curX.isFinite() || destination != null)) {
            hideNow()
        }
        if (w > 0 && h > 0 && pendingPoints.isNotEmpty()) {
            post {
                if (isAttachedToWindow && width > 0 && height > 0) {
                    while (pendingPoints.isNotEmpty()) {
                        val queued = pendingPoints.removeFirst()
                        point(
                            queued.x, queued.y, queued.press, queued.travelMs,
                            queued.label, queued.longPress, queued.role, queued.feedback
                        )
                    }
                }
            }
        }
    }

    // Only signal a preview after Android has drawn the tip at its destination.
    private var previewFrame: (() -> Unit)? = null
    fun afterTipDrawn(callback: () -> Unit) {
        previewFrame = callback
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val callback = previewFrame ?: return
        if (pointer.alpha > 0f && glideProgress >= .99f && isShown) {
            previewFrame = null
            callback()
        } else if (isShown && glideAnim?.isRunning == true) {
            postInvalidateOnAnimation()
        }
    }

    private val winLoc = IntArray(2)

    fun point(
        x: Float,
        y: Float,
        press: Boolean = false,
        travelMs: Long = 155L,
        label: String = "",
        longPress: Boolean = false,
        role: PrismaticCursorRole? = null,
        feedback: CursorActionFeedback = CursorActionFeedback.NONE
    ) {
        if (!settings.enabled || !x.isFinite() || !y.isFinite()) return
        val inferredOrExplicit = role
            ?: PrismaticCursorRoleRouter.inferFromCursorEvent(label, longPress, press)
        val defaultRole = PrismaticCursorRoleRouter.currentDefaultRole()
        val resolvedRole = inferredOrExplicit ?: PrismaticCursorRoleRouter.currentRole.value
        val isTemporaryOverride = inferredOrExplicit != null && inferredOrExplicit != defaultRole
        activeRole = resolvedRole
        if (inferredOrExplicit != null) {
            if (isTemporaryOverride) {
                PrismaticCursorRoleRouter.beginTemporaryRole(inferredOrExplicit)
            } else {
                PrismaticCursorRoleRouter.endTemporaryRole()
            }
        }
        mainHandler.removeCallbacks(returnToDefaultRole)
        if (feedback != CursorActionFeedback.NONE) {
            activeFeedback = feedback
        } else if (press) {
            activeFeedback = CursorActionFeedback.NONE
        }
        mainHandler.removeCallbacks(clearTerminalFeedback)
        if (activeFeedback == CursorActionFeedback.VERIFIED_SUCCESS || activeFeedback == CursorActionFeedback.FAILED) {
            mainHandler.postDelayed(clearTerminalFeedback, TERMINAL_FEEDBACK_MS)
        }

        pointer.animate().cancel()
        if (width == 0 || height == 0) {
            if (pendingPoints.size == 32) pendingPoints.removeFirst()
            pendingPoints.addLast(PendingPoint(x, y, press, travelMs, label, longPress, role, feedback))
            return
        }
        mainHandler.removeCallbacks(autoHide)
        mainHandler.postDelayed(autoHide, AUTO_HIDE_MS)
        if (isTemporaryOverride) {
            mainHandler.postDelayed(returnToDefaultRole, if (longPress) TEMP_ROLE_LONG_PRESS_HOLD_MS else TEMP_ROLE_HOLD_MS)
        }
        latest = java.lang.ref.WeakReference(this)
        origin = ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService.instance?.cursorWindow()
        originRotation = display?.rotation ?: -1

        // Subtract overlay window origin so physical display coordinates land on the exact pixel even with cutouts/insets
        getLocationOnScreen(winLoc)
        val localPoint = CursorCoordinateSystem.displayToOverlayLocal(
            displayX = x,
            displayY = y,
            windowOriginX = winLoc[0],
            windowOriginY = winLoc[1],
            overlayWidthPx = width,
            overlayHeightPx = height
        )
        val safeX = localPoint.x
        val safeY = localPoint.y
        val moved = destination?.equals(safeX, safeY) != true
        onArrival = null
        if (moved) {
            previewFrame = null
            pulse.animate().cancel()
            pulse.alpha = 0f
        }
        rippleLongPress = longPress
        destination = PointF(safeX, safeY)

        // Flip cleanly around exact hotspot when near right or bottom edges so cursor body stays on-screen
        val drawnSpan = baseCursorSizePx * settings.sizeScale
        val flipX = safeX + drawnSpan > width
        val flipY = safeY + drawnSpan > height
        pointer.updateFlip(flipX, flipY)

        val isChainedDrag = !press && destX.isFinite() && destY.isFinite() && glideProgress < 0.99f
        if (moved || (pointer.alpha < 0.98f && glideAnim?.isRunning != true)) {
            val fromX = when {
                isChainedDrag -> destX
                curX.isFinite() && pointer.alpha > 0.05f -> curX
                else -> (width * 0.84f)
            }
            val fromY = when {
                isChainedDrag -> destY
                curY.isFinite() && pointer.alpha > 0.05f -> curY
                else -> (height * 0.72f)
            }
            glideAnim?.cancel()
            pointer.animate().cancel()
            pointer.scaleX = 1f
            pointer.scaleY = 1f
            startX = fromX
            startY = fromY
            destX = safeX
            destY = safeY
            val dx = destX - startX
            val dy = destY - startY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
            val dur = when {
                settings.reducedMotion -> 16L
                press -> (32L + (dist / d / 18f).toLong()).coerceAtMost(72L)
                else -> travelMs.coerceIn(32L, 85L)
            }
            val lift = if (isChainedDrag || settings.reducedMotion) 0f else minOf(dist * 0.09f, 26f * d)
            ctrlX = (startX + destX) * 0.5f - (dy / dist) * lift
            ctrlY = (startY + destY) * 0.5f + (dx / dist) * lift
            tiltDeg = if (settings.reducedMotion || activeRole == PrismaticCursorRole.PRECISION_SELECT) 0f
                else (dx * 0.028f).coerceIn(-10f, 10f)
            pointer.alpha = 1f
            idle.move(SystemClock.uptimeMillis(), dur)

            if (settings.reducedMotion) {
                glideProgress = 1f
                curX = safeX
                curY = safeY
                pointer.translationX = safeX - pointer.pivotX
                pointer.translationY = safeY - pointer.pivotY
                pointer.rotation = 0f
                pointer.invalidate()
                trailView.invalidate()
            } else {
                glideAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = dur
                    interpolator = decel
                    addUpdateListener { anim ->
                        val t = anim.animatedValue as Float
                        glideProgress = t
                        val u = 1f - t
                        val px = u * u * startX + 2f * u * t * ctrlX + t * t * destX
                        val py = u * u * startY + 2f * u * t * ctrlY + t * t * destY
                        curX = px
                        curY = py
                        pointer.translationX = px - pointer.pivotX
                        pointer.translationY = py - pointer.pivotY
                        pointer.rotation = tiltDeg * (1f - t)
                        trailView.invalidate()
                        pointer.invalidate()
                        if (anim.animatedFraction >= 1f) {
                            val feedbackCb = onArrival
                            onArrival = null
                            feedbackCb?.invoke()
                        }
                    }
                    start()
                }
            }
        } else {
            pointer.invalidate()
        }

        val trimmedLabel = label.trim().take(26)
        if (trimmedLabel.isNotEmpty()) {
            calloutFadeAnim?.cancel()
            calloutText = trimmedLabel
            calloutAnchorX = safeX
            calloutAnchorY = safeY
            calloutAlpha = 1f
            calloutView.invalidate()
        } else if (!isChainedDrag) {
            calloutFadeAnim?.cancel()
            calloutText = ""
            calloutAlpha = 0f
            calloutView.invalidate()
        }

        if (!press) return
        val feedbackCb = { showPress(safeX, safeY, longPress) }
        if (glideAnim?.isRunning == true) onArrival = feedbackCb else feedbackCb()
    }

    private fun showPress(safeX: Float, safeY: Float, longPress: Boolean) {
        if (settings.reducedMotion) {
            pulse.invalidate()
            pulse.translationX = safeX - 28f * d
            pulse.translationY = safeY - 28f * d
            pulse.alpha = 0.85f
            pulse.scaleX = 0.9f
            pulse.scaleY = 0.9f
            pulse.animate().alpha(0f).setDuration(140L).start()
            return
        }
        pulse.invalidate()
        pulse.animate().cancel()
        pulse.translationX = safeX - 28f * d
        pulse.translationY = safeY - 28f * d
        pulse.alpha = settings.opacity
        pulse.scaleX = 0.28f
        pulse.scaleY = 0.28f
        pulse.animate()
            .scaleX(if (longPress) 1.25f else 1.1f)
            .scaleY(if (longPress) 1.25f else 1.1f)
            .alpha(0f)
            .setDuration(if (longPress) 380L else RIPPLE_MS)
            .start()

        pointer.scaleX = 0.84f
        pointer.scaleY = 0.80f
        pointer.animate().scaleX(1f).scaleY(1f).setDuration(PRESS_MS).setInterpolator(overshoot).start()
    }

    fun hideNow() {
        previewFrame = null
        mainHandler.removeCallbacks(autoHide)
        mainHandler.removeCallbacks(returnToDefaultRole)
        mainHandler.removeCallbacks(clearTerminalFeedback)
        pendingPoints.clear()
        onArrival = null
        glideAnim?.cancel(); glideAnim = null
        calloutFadeAnim?.cancel(); calloutFadeAnim = null
        pointer.animate().cancel()
        pulse.animate().cancel()
        pointer.alpha = 0f
        pulse.alpha = 0f
        calloutAlpha = 0f
        calloutText = ""
        calloutAnchorX = Float.NaN
        calloutAnchorY = Float.NaN
        curX = Float.NaN; curY = Float.NaN
        destX = Float.NaN; destY = Float.NaN
        glideProgress = 1f
        activeFeedback = CursorActionFeedback.NONE
        PrismaticCursorRoleRouter.endTemporaryRole()
        activeRole = PrismaticCursorRoleRouter.currentRole.value
        trailView.invalidate()
        calloutView.invalidate()
        idle.reset()
        destination = null
    }

    private fun hideGracefully() {
        mainHandler.removeCallbacks(returnToDefaultRole)
        pointer.animate().alpha(0f).setDuration(220L).withEndAction {
            PrismaticCursorRoleRouter.endTemporaryRole()
            activeRole = PrismaticCursorRoleRouter.currentRole.value
        }.start()
        calloutFadeAnim?.cancel()
        calloutFadeAnim = ValueAnimator.ofFloat(calloutAlpha, 0f).apply {
            duration = 180L
            addUpdateListener { anim ->
                calloutAlpha = anim.animatedValue as Float
                calloutView.invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        hideNow()
        super.onDetachedFromWindow()
    }

    private var origin: Pair<String, Int>? = null
    private var originRotation = -1

    companion object {
        private var latest = java.lang.ref.WeakReference<OrbitDriveCursorView>(null)

        fun visibleTip(window: Pair<String, Int>): PointF? {
            val v = latest.get() ?: return null
            if (!v.isShown || v.alpha <= 0f || v.pointer.alpha < .5f ||
                v.origin != window || v.display?.rotation != v.originRotation ||
                v.glideAnim?.isRunning == true || !v.curX.isFinite() || !v.curY.isFinite()
            ) return null
            v.getLocationOnScreen(v.winLoc)
            return PointF(v.curX + v.winLoc[0], v.curY + v.winLoc[1])
        }

        const val PRESS_MS = 40L
        const val RIPPLE_MS = 125L
        const val AUTO_HIDE_MS = 6_000L
        const val TEMP_ROLE_HOLD_MS = 900L
        const val TEMP_ROLE_LONG_PRESS_HOLD_MS = 1_100L
        const val TERMINAL_FEEDBACK_MS = 1_600L
    }
}
