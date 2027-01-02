package ai.orbitdrive.agent.overlay

import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation

/**
 * Single documented coordinate convention for the Prismatic Cursor:
 *
 *  - **Display space**: raw physical display pixels in the *current* display rotation,
 *    origin at the top-left of the full display (including any cutout/inset areas).
 *    This is the same space used by `AccessibilityNodeInfo.getBoundsInScreen()`,
 *    `CoordinateMapper`, and the full-screen touch-passthrough cursor overlay window
 *    (`MATCH_PARENT` + `FLAG_LAYOUT_IN_SCREEN` + `FLAG_LAYOUT_NO_LIMITS` + `fitInsetsTypes = 0`).
 *  - **Overlay-local space**: display pixels minus the overlay window origin returned by
 *    `View.getLocationOnScreen()`. Always clamped inside the visible overlay bounds.
 *  - **Normalized space**: 0..1000 portrait-oriented coordinates from the AI layer, mapped
 *    to display pixels with the active Surface rotation.
 *
 * All functions are pure JVM math so they can be unit-tested without a device.
 */
object CursorCoordinateSystem {

    const val NORM_MAX = 1000f

    data class PointPx(val x: Float, val y: Float)

    fun normalizeRotation(rotation: Int): Int = ((rotation % 4) + 4) % 4

    /** Maps a normalized (0..1000) portrait coordinate into rotated display pixels. */
    fun normalizedToDisplay(
        xNorm: Int,
        yNorm: Int,
        displayWidthPx: Int,
        displayHeightPx: Int,
        rotation: Int
    ): PointPx {
        val (x, y) = VisualGroundingAndObservation.mapNormalizedToDisplayPixels(
            xNorm = xNorm,
            yNorm = yNorm,
            screenWidth = displayWidthPx.coerceAtLeast(1),
            screenHeight = displayHeightPx.coerceAtLeast(1),
            displayRotation = normalizeRotation(rotation)
        )
        return clampToDisplay(x, y, displayWidthPx, displayHeightPx)
    }

    /** Clamps a display-space point into the usable 1..(size-1) pixel interior. */
    fun clampToDisplay(x: Float, y: Float, displayWidthPx: Int, displayHeightPx: Int): PointPx {
        val maxX = maxOf(1f, (displayWidthPx - 1).toFloat())
        val maxY = maxOf(1f, (displayHeightPx - 1).toFloat())
        val safeX = if (x.isFinite()) x.coerceIn(1f, maxX) else 1f
        val safeY = if (y.isFinite()) y.coerceIn(1f, maxY) else 1f
        return PointPx(safeX, safeY)
    }

    /**
     * Converts display-space pixels to overlay-window-local pixels by subtracting the window
     * origin (handles cutouts, insets, and freeform window offsets), then clamps to bounds.
     */
    fun displayToOverlayLocal(
        displayX: Float,
        displayY: Float,
        windowOriginX: Int,
        windowOriginY: Int,
        overlayWidthPx: Int,
        overlayHeightPx: Int
    ): PointPx {
        val localX = if (displayX.isFinite()) displayX - windowOriginX else 1f
        val localY = if (displayY.isFinite()) displayY - windowOriginY else 1f
        return clampToDisplay(localX, localY, overlayWidthPx.coerceAtLeast(1), overlayHeightPx.coerceAtLeast(1))
    }

    /** Converts overlay-local pixels back to display pixels (inverse of displayToOverlayLocal). */
    fun overlayLocalToDisplay(
        localX: Float,
        localY: Float,
        windowOriginX: Int,
        windowOriginY: Int
    ): PointPx = PointPx(
        if (localX.isFinite()) localX + windowOriginX else 0f,
        if (localY.isFinite()) localY + windowOriginY else 0f
    )

    fun dpToPx(dp: Float, density: Float): Float = dp * density.coerceAtLeast(0.1f)

    fun pxToDp(px: Float, density: Float): Float = px / density.coerceAtLeast(0.1f)

    /**
     * Display size for a rotation, given natural portrait dimensions.
     * Rotation 1 (90°) and 3 (270°) swap width and height.
     */
    fun displaySizeForRotation(
        naturalWidthPx: Int,
        naturalHeightPx: Int,
        rotation: Int
    ): Pair<Int, Int> {
        val w = naturalWidthPx.coerceAtLeast(1)
        val h = naturalHeightPx.coerceAtLeast(1)
        return if (normalizeRotation(rotation) % 2 == 1) h to w else w to h
    }

    /**
     * Top-left draw position of a cursor frame so its hotspot lands exactly on (tipX, tipY).
     * Mirrors [PrismaticCursorMath.computeHotspotOffsetPx] in display space.
     */
    fun frameTopLeftForHotspot(
        hotspotX: Int,
        hotspotY: Int,
        frameWidth: Int,
        frameHeight: Int,
        drawnWidth: Float,
        drawnHeight: Float,
        tipX: Float,
        tipY: Float,
        flipX: Boolean = false,
        flipY: Boolean = false
    ): PointPx {
        val (offX, offY) = PrismaticCursorMath.computeHotspotOffsetPx(
            hotspotX = hotspotX,
            hotspotY = hotspotY,
            frameW = frameWidth,
            frameH = frameHeight,
            drawnW = drawnWidth,
            drawnH = drawnHeight,
            flipX = flipX,
            flipY = flipY
        )
        return PointPx(tipX + offX, tipY + offY)
    }
}
