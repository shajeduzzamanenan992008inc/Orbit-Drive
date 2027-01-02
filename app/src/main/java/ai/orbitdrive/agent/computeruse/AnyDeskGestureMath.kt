package ai.orbitdrive.agent.computeruse

import java.util.Locale

/**
 * Pure-JVM resolution-aware coordinate & path math for AnyDesk-style remote gestures.
 * Converts normalized `0..1000` coordinates into clamped screen pixels, derives scroll paths
 * from the active screen resolution, and validates global navigation actions.
 */
object AnyDeskGestureMath {

    val SUPPORTED_GLOBAL_ACTIONS: Set<String> = setOf(
        "back",
        "home",
        "recents",
        "notifications",
        "quick_settings",
        "split_screen",
        "lock_screen",
        "power_dialog"
    )

    data class MonitorBounds(
        val originX: Int,
        val originY: Int,
        val width: Int,
        val height: Int
    )

    fun mapNormalizedToMonitor(
        xNorm: Int,
        yNorm: Int,
        monitor: MonitorBounds
    ): Pair<Int, Int> {
        val safeW = maxOf(1, monitor.width)
        val safeH = maxOf(1, monitor.height)
        val x = monitor.originX + (xNorm.coerceIn(0, 1000) / 1000f * safeW).toInt().coerceIn(0, safeW - 1)
        val y = monitor.originY + (yNorm.coerceIn(0, 1000) / 1000f * safeH).toInt().coerceIn(0, safeH - 1)
        return x to y
    }

    fun computeFlingDurationMs(requestedMs: Long = 110L): Long =
        requestedMs.coerceIn(75L, 160L)

    data class ScreenSegment(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float
    )

    fun normalizedToPixel(
        xNorm: Int,
        yNorm: Int,
        screenWidth: Int,
        screenHeight: Int
    ): Pair<Float, Float> {
        val safeW = maxOf(1, screenWidth)
        val safeH = maxOf(1, screenHeight)
        val px = (xNorm.coerceIn(0, 1000) / 1000f * safeW).coerceIn(1f, maxOf(1f, (safeW - 1).toFloat()))
        val py = (yNorm.coerceIn(0, 1000) / 1000f * safeH).coerceIn(1f, maxOf(1f, (safeH - 1).toFloat()))
        return px to py
    }

    fun clampPixel(
        x: Float,
        y: Float,
        screenWidth: Int,
        screenHeight: Int
    ): Pair<Float, Float> {
        val safeW = maxOf(1, screenWidth)
        val safeH = maxOf(1, screenHeight)
        val cx = x.takeIf { it.isFinite() } ?: (safeW * 0.5f)
        val cy = y.takeIf { it.isFinite() } ?: (safeH * 0.5f)
        return cx.coerceIn(1f, maxOf(1f, (safeW - 1).toFloat())) to
            cy.coerceIn(1f, maxOf(1f, (safeH - 1).toFloat()))
    }

    fun resolveScrollSegment(
        direction: String,
        screenWidth: Int,
        screenHeight: Int,
        fraction: Float = 0.52f
    ): ScreenSegment? {
        val safeW = maxOf(2, screenWidth).toFloat()
        val safeH = maxOf(2, screenHeight).toFloat()
        val frac = fraction.coerceIn(0.18f, 0.80f)
        val halfSpanY = safeH * frac * 0.5f
        val halfSpanX = safeW * frac * 0.5f
        val midX = safeW * 0.5f
        val midY = safeH * 0.5f
        return when (direction.trim().lowercase(Locale.US)) {
            "down" -> ScreenSegment(midX, midY + halfSpanY, midX, midY - halfSpanY)
            "up" -> ScreenSegment(midX, midY - halfSpanY, midX, midY + halfSpanY)
            "left" -> ScreenSegment(midX + halfSpanX, midY, midX - halfSpanX, midY)
            "right" -> ScreenSegment(midX - halfSpanX, midY, midX + halfSpanX, midY)
            else -> null
        }
    }

    fun resolveWaypointsToPixels(
        waypointsNorm: List<Pair<Int, Int>>,
        screenWidth: Int,
        screenHeight: Int
    ): List<Pair<Float, Float>> =
        waypointsNorm.map { (nx, ny) -> normalizedToPixel(nx, ny, screenWidth, screenHeight) }

    fun normalizeGlobalAction(raw: String): String? {
        val clean = raw.trim().lowercase(Locale.US)
        return clean.takeIf { it in SUPPORTED_GLOBAL_ACTIONS }
    }
}
