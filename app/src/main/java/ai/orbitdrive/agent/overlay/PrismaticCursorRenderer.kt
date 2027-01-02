package ai.orbitdrive.agent.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance Canvas renderer for all 17 Prismatic cursor roles.
 *
 * - Uses imported sprite atlas [Bitmap] frames when a user-imported pack is available.
 * - Falls back seamlessly to crisp, original procedural Prismatic vector/shader artwork
 *   for every single one of the 17 roles (zero bundled proprietary bitmaps, zero broken states).
 * - Pre-allocates Paint/Path/Rect instances to minimize GC pressure during 60-120fps motion.
 */
internal class PrismaticCursorRenderer {

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val path = Path()
    private val auxRect = RectF()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#EE070C18")
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokeAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val coreWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F5FBFF")
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    // Rebuilt only when shader size/hue bucket changes significantly
    private var lastShaderSize = -1f
    private var lastShaderClassic = false
    private var bodyGradient: Shader? = null
    private var ringGradient: Shader? = null

    private fun ensureShaders(sizePx: Float, classic: Boolean) {
        if (lastShaderSize == sizePx && lastShaderClassic == classic && bodyGradient != null) return
        lastShaderSize = sizePx
        lastShaderClassic = classic
        bodyGradient = if (classic) {
            LinearGradient(
                0f, 0f, sizePx, sizePx,
                intArrayOf(Color.parseColor("#F0F9FF"), Color.parseColor("#38BDF8")),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, sizePx, sizePx,
                intArrayOf(
                    Color.parseColor("#67E8F9"), // Prismatic cyan
                    Color.parseColor("#818CF8"), // Indigo
                    Color.parseColor("#E879F9"), // Magenta
                    Color.parseColor("#34D399")  // Emerald tip
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        ringGradient = if (classic) {
            SweepGradient(
                sizePx * 0.5f, sizePx * 0.5f,
                intArrayOf(
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#BAE6FD"),
                    Color.parseColor("#38BDF8")
                ),
                null
            )
        } else {
            SweepGradient(
                sizePx * 0.5f, sizePx * 0.5f,
                intArrayOf(
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#818CF8"),
                    Color.parseColor("#F472B6"),
                    Color.parseColor("#FBBF24"),
                    Color.parseColor("#34D399"),
                    Color.parseColor("#22D3EE")
                ),
                null
            )
        }
    }

    /**
     * Draws [role] with its exact hotspot aligned to ([tipX], [tipY]) in canvas coordinates.
     */
    fun drawCursor(
        canvas: Canvas,
        role: PrismaticCursorRole,
        tipX: Float,
        tipY: Float,
        baseSizePx: Float,
        settings: PrismaticCursorSettings,
        elapsedMs: Long,
        atlasAsset: CursorAtlasAsset? = null,
        atlasBitmap: Bitmap? = null,
        flipX: Boolean = false,
        flipY: Boolean = false,
        feedback: CursorActionFeedback = CursorActionFeedback.NONE
    ) {
        if (!settings.enabled || baseSizePx <= 2f) return
        val drawnSize = baseSizePx * settings.sizeScale.coerceIn(0.6f, 2.0f)
        val alphaInt = (255f * settings.opacity.coerceIn(0.25f, 1.0f)).toInt()
        val animate = settings.shouldAnimate()
        val classic = settings.theme == PrismaticCursorTheme.CLASSIC_CYAN
        val phase = PrismaticCursorMath.resolveNormalizedPhase(
            elapsedMs = elapsedMs,
            cycleMs = role.defaultCycleMs,
            animationSpeed = settings.animationSpeed,
            animationEnabled = settings.animationEnabled,
            reducedMotion = settings.reducedMotion
        )

        // Optional imported sprite-atlas frame path with safe fallback to procedural art.
        if (!classic && atlasAsset != null && atlasBitmap != null && !atlasBitmap.isRecycled) {
            val drawn = runCatching {
                drawAtlasFrame(
                    canvas = canvas,
                    atlasAsset = atlasAsset,
                    atlasBitmap = atlasBitmap,
                    tipX = tipX,
                    tipY = tipY,
                    drawnSize = drawnSize,
                    alphaInt = alphaInt,
                    settings = settings,
                    elapsedMs = elapsedMs,
                    flipX = flipX,
                    flipY = flipY,
                    feedback = feedback,
                    classic = classic,
                    phase = phase
                )
            }.getOrDefault(false)
            if (drawn) return
        }

        // Original procedural Prismatic fallback rendering for all 17 roles
        ensureShaders(drawnSize, classic)
        val (offX, offY) = PrismaticCursorMath.computeHotspotOffsetPx(
            role.defaultHotspotX, role.defaultHotspotY,
            role.defaultFrameWidth, role.defaultFrameHeight,
            drawnSize, drawnSize, false, false
        )

        canvas.save()
        canvas.translate(tipX, tipY)
        if (flipX || flipY) {
            canvas.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f)
        }
        canvas.translate(offX, offY)

        val accent = feedbackGlowColor(feedback, classic, phase)
        val strokeBase = (drawnSize * 0.068f).coerceAtLeast(1.4f)
        rimPaint.strokeWidth = strokeBase * 1.45f
        rimPaint.alpha = (alphaInt * 0.90f).toInt()
        glowPaint.strokeWidth = strokeBase * 2.1f
        glowPaint.color = accent
        glowPaint.alpha = if (settings.glowEnabled) (alphaInt * (0.36f + if (animate) 0.14f * sin(phase * 6.28318f) else 0f)).toInt() else 0
        fillPaint.shader = bodyGradient
        fillPaint.alpha = alphaInt
        strokeAccentPaint.shader = ringGradient
        strokeAccentPaint.strokeWidth = strokeBase
        strokeAccentPaint.alpha = alphaInt

        when (role) {
            PrismaticCursorRole.NORMAL_SELECT -> drawArrow(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.HELP_SELECT -> {
                drawArrow(canvas, drawnSize * 0.86f, settings.glowEnabled)
                drawHelpBadge(canvas, drawnSize, alphaInt)
            }
            PrismaticCursorRole.WORKING_IN_BACKGROUND -> {
                drawArrow(canvas, drawnSize * 0.82f, settings.glowEnabled)
                drawSpinnerRing(canvas, drawnSize * 0.72f, drawnSize * 0.72f, drawnSize * 0.20f, phase, animate)
            }
            PrismaticCursorRole.BUSY -> {
                drawSpinnerRing(canvas, drawnSize * 0.50f, drawnSize * 0.50f, drawnSize * 0.34f, phase, animate)
                fillPaint.shader = null
                fillPaint.color = accent
                fillPaint.alpha = (alphaInt * 0.85f).toInt()
                canvas.drawCircle(drawnSize * 0.50f, drawnSize * 0.50f, drawnSize * 0.11f, fillPaint)
            }
            PrismaticCursorRole.PRECISION_SELECT -> drawCrosshair(canvas, drawnSize, settings.glowEnabled, phase, animate)
            PrismaticCursorRole.TEXT_SELECT -> drawIBeam(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.HANDWRITING -> drawStylus(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.UNAVAILABLE -> drawUnavailable(canvas, drawnSize, alphaInt)
            PrismaticCursorRole.VERTICAL_RESIZE -> drawBidirectionalArrow(canvas, drawnSize, 90f, settings.glowEnabled)
            PrismaticCursorRole.HORIZONTAL_RESIZE -> drawBidirectionalArrow(canvas, drawnSize, 0f, settings.glowEnabled)
            PrismaticCursorRole.DIAGONAL_RESIZE_1 -> drawBidirectionalArrow(canvas, drawnSize, 45f, settings.glowEnabled)
            PrismaticCursorRole.DIAGONAL_RESIZE_2 -> drawBidirectionalArrow(canvas, drawnSize, -45f, settings.glowEnabled)
            PrismaticCursorRole.MOVE -> drawFourWayMove(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.ALTERNATE_SELECT -> drawAlternateArrow(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.LINK_SELECT -> drawLinkHand(canvas, drawnSize, settings.glowEnabled)
            PrismaticCursorRole.LOCATION_SELECT -> drawLocationPin(canvas, drawnSize, settings.glowEnabled, phase, animate)
            PrismaticCursorRole.PERSON_SELECT -> drawPersonBadge(canvas, drawnSize, settings.glowEnabled)
        }
        canvas.restore()
    }

    private fun drawAtlasFrame(
        canvas: Canvas,
        atlasAsset: CursorAtlasAsset,
        atlasBitmap: Bitmap,
        tipX: Float,
        tipY: Float,
        drawnSize: Float,
        alphaInt: Int,
        settings: PrismaticCursorSettings,
        elapsedMs: Long,
        flipX: Boolean,
        flipY: Boolean,
        feedback: CursorActionFeedback,
        classic: Boolean,
        phase: Float
    ): Boolean {
        if (atlasBitmap.isRecycled) return false
        val frameIdx = PrismaticCursorMath.resolveFrameIndex(
            asset = atlasAsset,
            elapsedMs = elapsedMs,
            animationSpeed = settings.animationSpeed,
            animationEnabled = settings.animationEnabled,
            reducedMotion = settings.reducedMotion
        )
        PrismaticCursorMath.computeAtlasSrcRect(atlasAsset, frameIdx, srcRect)
        if (srcRect.width() <= 0 || srcRect.height() <= 0 ||
            srcRect.left < 0 || srcRect.top < 0 ||
            srcRect.right > atlasBitmap.width || srcRect.bottom > atlasBitmap.height
        ) {
            return false
        }
        val (hx, hy) = PrismaticCursorMath.computeHotspotForFrame(atlasAsset, frameIdx)
        val aspect = atlasAsset.frameWidth.toFloat() / atlasAsset.frameHeight.coerceAtLeast(1).toFloat()
        val drawW = if (aspect >= 1f) drawnSize else drawnSize * aspect
        val drawH = if (aspect >= 1f) drawnSize / aspect else drawnSize
        val (offX, offY) = PrismaticCursorMath.computeHotspotOffsetPx(
            hx, hy, atlasAsset.frameWidth, atlasAsset.frameHeight, drawW, drawH, flipX, flipY
        )
        if (settings.glowEnabled) {
            glowPaint.alpha = (alphaInt * 0.34f).toInt()
            glowPaint.strokeWidth = drawnSize * 0.14f
            glowPaint.color = feedbackGlowColor(feedback, classic, phase)
            canvas.drawCircle(tipX, tipY, drawnSize * 0.18f, glowPaint)
        }
        dstRect.set(tipX + offX, tipY + offY, tipX + offX + drawW, tipY + offY + drawH)
        bitmapPaint.alpha = alphaInt
        canvas.save()
        try {
            if (flipX || flipY) {
                canvas.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f, tipX, tipY)
                val (uOffX, uOffY) = PrismaticCursorMath.computeHotspotOffsetPx(
                    hx, hy, atlasAsset.frameWidth, atlasAsset.frameHeight, drawW, drawH, false, false
                )
                dstRect.set(tipX + uOffX, tipY + uOffY, tipX + uOffX + drawW, tipY + uOffY + drawH)
            }
            canvas.drawBitmap(atlasBitmap, srcRect, dstRect, bitmapPaint)
        } finally {
            canvas.restore()
        }
        return true
    }

    private fun feedbackGlowColor(feedback: CursorActionFeedback, classic: Boolean, phase: Float): Int =
        when (feedback) {
            CursorActionFeedback.VERIFIED_SUCCESS -> Color.parseColor("#34D399")
            CursorActionFeedback.FAILED -> Color.parseColor("#FB7185")
            CursorActionFeedback.DISPATCHING -> Color.parseColor("#FBBF24")
            CursorActionFeedback.NONE -> if (classic) {
                Color.parseColor("#38BDF8")
            } else {
                val hue = ((phase * 360f) + 195f) % 360f
                Color.HSVToColor(255, floatArrayOf(hue, 0.72f, 1.0f))
            }
        }

    private fun drawArrow(c: Canvas, s: Float, glow: Boolean) {
        path.reset()
        path.moveTo(s * 0.16f, s * 0.09f)
        path.lineTo(s * 0.16f, s * 0.80f)
        path.lineTo(s * 0.36f, s * 0.62f)
        path.lineTo(s * 0.50f, s * 0.88f)
        path.lineTo(s * 0.62f, s * 0.82f)
        path.lineTo(s * 0.48f, s * 0.56f)
        path.lineTo(s * 0.74f, s * 0.56f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
    }

    private fun drawAlternateArrow(c: Canvas, s: Float, glow: Boolean) {
        path.reset()
        path.moveTo(s * 0.31f, s * 0.09f)
        path.lineTo(s * 0.12f, s * 0.46f)
        path.lineTo(s * 0.25f, s * 0.46f)
        path.lineTo(s * 0.25f, s * 0.84f)
        path.lineTo(s * 0.37f, s * 0.84f)
        path.lineTo(s * 0.37f, s * 0.46f)
        path.lineTo(s * 0.50f, s * 0.46f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
    }

    private fun drawHelpBadge(c: Canvas, s: Float, alpha: Int) {
        val cx = s * 0.74f
        val cy = s * 0.72f
        val r = s * 0.21f
        fillPaint.shader = null
        fillPaint.color = Color.parseColor("#E60F172A")
        fillPaint.alpha = alpha
        c.drawCircle(cx, cy, r, fillPaint)
        c.drawCircle(cx, cy, r, strokeAccentPaint)
        badgeTextPaint.alpha = alpha
        badgeTextPaint.textSize = r * 1.45f
        val ty = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
        c.drawText("?", cx, ty, badgeTextPaint)
    }

    private fun drawSpinnerRing(c: Canvas, cx: Float, cy: Float, r: Float, phase: Float, animate: Boolean) {
        auxRect.set(cx - r, cy - r, cx + r, cy + r)
        val angle = if (animate) phase * 360f else 45f
        c.save()
        c.rotate(angle, cx, cy)
        c.drawCircle(cx, cy, r, rimPaint)
        c.drawArc(auxRect, 0f, 270f, false, strokeAccentPaint)
        c.restore()
    }

    private fun drawCrosshair(c: Canvas, s: Float, glow: Boolean, phase: Float, animate: Boolean) {
        val cx = s * 0.47f
        val cy = s * 0.47f
        val inner = s * 0.14f
        val outer = s * (0.38f + if (animate) 0.04f * sin(phase * 6.28318f) else 0f)
        path.reset()
        path.moveTo(cx, cy - outer); path.lineTo(cx, cy - inner)
        path.moveTo(cx, cy + inner); path.lineTo(cx, cy + outer)
        path.moveTo(cx - outer, cy); path.lineTo(cx - inner, cy)
        path.moveTo(cx + inner, cy); path.lineTo(cx + outer, cy)
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, strokeAccentPaint)
        c.drawCircle(cx, cy, s * 0.055f, coreWhitePaint)
    }

    private fun drawIBeam(c: Canvas, s: Float, glow: Boolean) {
        val cx = s * 0.48f
        path.reset()
        path.moveTo(cx - s * 0.18f, s * 0.14f); path.lineTo(cx + s * 0.18f, s * 0.14f)
        path.moveTo(cx, s * 0.14f); path.lineTo(cx, s * 0.86f)
        path.moveTo(cx - s * 0.18f, s * 0.86f); path.lineTo(cx + s * 0.18f, s * 0.86f)
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, strokeAccentPaint)
    }

    private fun drawStylus(c: Canvas, s: Float, glow: Boolean) {
        path.reset()
        path.moveTo(s * 0.28f, s * 0.12f)
        path.lineTo(s * 0.42f, s * 0.24f)
        path.lineTo(s * 0.80f, s * 0.72f)
        path.lineTo(s * 0.68f, s * 0.84f)
        path.lineTo(s * 0.24f, s * 0.36f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
    }

    private fun drawUnavailable(c: Canvas, s: Float, alpha: Int) {
        val cx = s * 0.50f
        val cy = s * 0.50f
        val r = s * 0.32f
        val d = r * 0.707f
        strokeAccentPaint.shader = null
        strokeAccentPaint.color = Color.parseColor("#FB7185")
        strokeAccentPaint.alpha = alpha
        c.drawCircle(cx, cy, r, rimPaint)
        c.drawCircle(cx, cy, r, strokeAccentPaint)
        c.drawLine(cx - d, cy + d, cx + d, cy - d, rimPaint)
        c.drawLine(cx - d, cy + d, cx + d, cy - d, strokeAccentPaint)
    }

    private fun drawBidirectionalArrow(c: Canvas, s: Float, deg: Float, glow: Boolean) {
        val cx = s * 0.50f
        val cy = s * 0.50f
        val span = s * 0.36f
        val head = s * 0.13f
        c.save()
        c.rotate(deg, cx, cy)
        path.reset()
        path.moveTo(cx - span, cy); path.lineTo(cx + span, cy)
        path.moveTo(cx - span + head, cy - head); path.lineTo(cx - span, cy); path.lineTo(cx - span + head, cy + head)
        path.moveTo(cx + span - head, cy - head); path.lineTo(cx + span, cy); path.lineTo(cx + span - head, cy + head)
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, strokeAccentPaint)
        c.restore()
    }

    private fun drawFourWayMove(c: Canvas, s: Float, glow: Boolean) {
        drawBidirectionalArrow(c, s, 0f, glow)
        drawBidirectionalArrow(c, s, 90f, glow)
    }

    private fun drawLinkHand(c: Canvas, s: Float, glow: Boolean) {
        path.reset()
        path.moveTo(s * 0.22f, s * 0.12f)
        path.lineTo(s * 0.34f, s * 0.12f)
        path.lineTo(s * 0.36f, s * 0.42f)
        path.lineTo(s * 0.66f, s * 0.44f)
        path.lineTo(s * 0.72f, s * 0.72f)
        path.lineTo(s * 0.56f, s * 0.88f)
        path.lineTo(s * 0.28f, s * 0.86f)
        path.lineTo(s * 0.16f, s * 0.62f)
        path.lineTo(s * 0.22f, s * 0.50f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
    }

    private fun drawLocationPin(c: Canvas, s: Float, glow: Boolean, phase: Float, animate: Boolean) {
        val bob = if (animate) s * 0.04f * sin(phase * 6.28318f) else 0f
        val cx = s * 0.48f
        val cy = s * 0.36f + bob
        val r = s * 0.22f
        path.reset()
        path.addCircle(cx, cy, r, Path.Direction.CW)
        path.moveTo(cx - r * 0.65f, cy + r * 0.55f)
        path.lineTo(cx, s * 0.88f + bob * 0.25f)
        path.lineTo(cx + r * 0.65f, cy + r * 0.55f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
        c.drawCircle(cx, cy, r * 0.38f, coreWhitePaint)
    }

    private fun drawPersonBadge(c: Canvas, s: Float, glow: Boolean) {
        val cx = s * 0.50f
        path.reset()
        path.addCircle(cx, s * 0.30f, s * 0.16f, Path.Direction.CW)
        auxRect.set(s * 0.20f, s * 0.52f, s * 0.80f, s * 0.90f)
        path.addArc(auxRect, 180f, 180f)
        path.close()
        if (glow) c.drawPath(path, glowPaint)
        c.drawPath(path, rimPaint)
        c.drawPath(path, fillPaint)
    }
}
