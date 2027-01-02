package ai.orbitdrive.agent.overlay

import android.graphics.Rect
import kotlinx.serialization.Serializable
import kotlin.math.floor

/**
 * All 17 primary cursor roles matching the exact registry order of
 * `[PREMIUM] [PR] (Installer).inf` in DIM v3.2 - Prismatic.
 */
enum class PrismaticCursorRole(
    val wireId: String,
    val infKey: String,
    val displayLabel: String,
    val defaultHotspotX: Int,
    val defaultHotspotY: Int,
    val defaultFrameWidth: Int = 32,
    val defaultFrameHeight: Int = 32,
    val defaultCycleMs: Long = 1600L,
    val purposeSummary: String
) {
    NORMAL_SELECT(
        wireId = "NORMAL_SELECT",
        infKey = "pointer",
        displayLabel = "Normal Select",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Standard arrow pointer & temporary selection"
    ),
    HELP_SELECT(
        wireId = "HELP_SELECT",
        infKey = "help",
        displayLabel = "Help Select",
        defaultHotspotX = 1,
        defaultHotspotY = 8,
        purposeSummary = "Confirmation prompt, guidance & explanations"
    ),
    WORKING_IN_BACKGROUND(
        wireId = "WORKING_IN_BACKGROUND",
        infKey = "work",
        displayLabel = "Working In Background",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Default AI pointer, observing screen & background reasoning"
    ),
    BUSY(
        wireId = "BUSY",
        infKey = "busy",
        displayLabel = "Busy",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        defaultCycleMs = 1200L,
        purposeSummary = "Executing or verifying an active Android action"
    ),
    PRECISION_SELECT(
        wireId = "PRECISION_SELECT",
        infKey = "cross",
        displayLabel = "Precision Select",
        defaultHotspotX = 15,
        defaultHotspotY = 15,
        purposeSummary = "Exact coordinate targeting, bounding-box & zoom focus"
    ),
    TEXT_SELECT(
        wireId = "TEXT_SELECT",
        infKey = "text",
        displayLabel = "Text Select",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Text field focus, typing, editing & OCR selection"
    ),
    HANDWRITING(
        wireId = "HANDWRITING",
        infKey = "hand",
        displayLabel = "Handwriting",
        defaultHotspotX = 10,
        defaultHotspotY = 3,
        purposeSummary = "Freehand drawing pad & on-screen annotation strokes"
    ),
    UNAVAILABLE(
        wireId = "UNAVAILABLE",
        infKey = "unavailiable", // matches exact spelling inside DIM v3.2 INF
        displayLabel = "Unavailable",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Protected screen, user takeover, paused or blocked action"
    ),
    VERTICAL_RESIZE(
        wireId = "VERTICAL_RESIZE",
        infKey = "vert",
        displayLabel = "Vertical Resize",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Vertical scrolling & up/down swipe gestures"
    ),
    HORIZONTAL_RESIZE(
        wireId = "HORIZONTAL_RESIZE",
        infKey = "horz",
        displayLabel = "Horizontal Resize",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Horizontal swiping, sliders & carousel paging"
    ),
    DIAGONAL_RESIZE_1(
        wireId = "DIAGONAL_RESIZE_1",
        infKey = "dgn1",
        displayLabel = "Diagonal Resize 1",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Pinch/zoom & NW-SE diagonal drag/resize"
    ),
    DIAGONAL_RESIZE_2(
        wireId = "DIAGONAL_RESIZE_2",
        infKey = "dgn2",
        displayLabel = "Diagonal Resize 2",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Pinch/zoom & NE-SW diagonal drag/resize"
    ),
    MOVE(
        wireId = "MOVE",
        infKey = "move",
        displayLabel = "Move",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Drag-and-drop & repositioning overlay elements"
    ),
    ALTERNATE_SELECT(
        wireId = "ALTERNATE_SELECT",
        infKey = "alternate",
        displayLabel = "Alternate Select",
        defaultHotspotX = 10,
        defaultHotspotY = 3,
        purposeSummary = "Long-press, secondary/context menu selection"
    ),
    LINK_SELECT(
        wireId = "LINK_SELECT",
        infKey = "link",
        displayLabel = "Link Select",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Tapping interactive buttons, links & clickable nodes"
    ),
    LOCATION_SELECT(
        wireId = "LOCATION_SELECT",
        infKey = "pin",
        displayLabel = "Location Select",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "App launch, navigation pin & screen landmarks"
    ),
    PERSON_SELECT(
        wireId = "PERSON_SELECT",
        infKey = "person",
        displayLabel = "Person Select",
        defaultHotspotX = 5,
        defaultHotspotY = 3,
        purposeSummary = "Contact selection, calling & messaging targets"
    );

    companion object {
        val DEFAULT: PrismaticCursorRole = WORKING_IN_BACKGROUND

        fun fromWire(raw: String?): PrismaticCursorRole =
            entries.firstOrNull { it.wireId.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

enum class PrismaticCursorTheme(val wireId: String, val displayName: String) {
    PRISMATIC("prismatic", "Prismatic (DIM v3.2)"),
    CLASSIC_CYAN("classic_cyan", "Classic Orbit Cyan");

    companion object {
        fun fromWire(raw: String?): PrismaticCursorTheme =
            entries.firstOrNull { it.wireId.equals(raw?.trim(), ignoreCase = true) } ?: PRISMATIC
    }
}

data class PrismaticVariantOption(
    val variantId: String,
    val label: String,
    val isStatic: Boolean = false
)

/**
 * Known optional Bonus animated/static variants present in DIM v3.2 - Prismatic.
 * When a user imports a converted pack ZIP, these IDs resolve directly to the matching atlas.
 */
object PrismaticBonusCatalog {
    val defaultOption = PrismaticVariantOption("default", "Default")

    val variantsByRole: Map<PrismaticCursorRole, List<PrismaticVariantOption>> = mapOf(
        PrismaticCursorRole.BUSY to listOf(
            defaultOption,
            PrismaticVariantOption("classic", "Classic"),
            PrismaticVariantOption("full_glow", "Full Glow")
        ),
        PrismaticCursorRole.LINK_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("classic", "Classic"),
            PrismaticVariantOption("glow", "Glow"),
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.NORMAL_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("classic", "Classic")
        ),
        PrismaticCursorRole.PRECISION_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("style_1_w_mid_point", "Style 1 (w Mid-Point)"),
            PrismaticVariantOption("style_2_no_mid_point", "Style 2 (No Mid-Point)"),
            PrismaticVariantOption("style_2_w_mid_point", "Style 2 (w Mid-Point)"),
            PrismaticVariantOption("static", "Static", isStatic = true),
            PrismaticVariantOption("static_style_1_w_mid_point", "Static · Style 1 (w Mid-Point)", isStatic = true)
        ),
        PrismaticCursorRole.TEXT_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("classic", "Classic"),
            PrismaticVariantOption("static", "Static", isStatic = true),
            PrismaticVariantOption("static_classic", "Static · Classic", isStatic = true)
        ),
        PrismaticCursorRole.WORKING_IN_BACKGROUND to listOf(
            defaultOption,
            PrismaticVariantOption("classic", "Classic"),
            PrismaticVariantOption("glow_disc", "Glow Disc"),
            PrismaticVariantOption("quarter_disc", "Quarter Disc"),
            PrismaticVariantOption("tron", "Tron"),
            PrismaticVariantOption("static_classic", "Static · Classic", isStatic = true)
        ),
        PrismaticCursorRole.ALTERNATE_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.DIAGONAL_RESIZE_1 to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.DIAGONAL_RESIZE_2 to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.HANDWRITING to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.HORIZONTAL_RESIZE to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.LOCATION_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.MOVE to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.PERSON_SELECT to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.UNAVAILABLE to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        ),
        PrismaticCursorRole.VERTICAL_RESIZE to listOf(
            defaultOption,
            PrismaticVariantOption("static", "Static", isStatic = true)
        )
    )

    fun optionsFor(role: PrismaticCursorRole): List<PrismaticVariantOption> =
        variantsByRole[role] ?: listOf(defaultOption)
}

data class PrismaticCursorSettings(
    val enabled: Boolean = true,
    val theme: PrismaticCursorTheme = PrismaticCursorTheme.PRISMATIC,
    val defaultRole: PrismaticCursorRole = PrismaticCursorRole.DEFAULT,
    val animationEnabled: Boolean = true,
    val animationSpeed: Float = 1.0f,
    val sizeScale: Float = 1.0f,
    val opacity: Float = 1.0f,
    val glowEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val preferStaticVariants: Boolean = false,
    val selectedVariants: Map<PrismaticCursorRole, String> = emptyMap(),
    val importedPackName: String = "",
    val importedPackAssetCount: Int = 0
) {
    fun shouldAnimate(): Boolean = enabled && animationEnabled && !reducedMotion && !preferStaticVariants
    fun variantFor(role: PrismaticCursorRole): String =
        selectedVariants[role]?.takeIf { it.isNotBlank() } ?: "default"
    fun sanitized(): PrismaticCursorSettings = copy(
        animationSpeed = animationSpeed.takeIf { it.isFinite() }?.coerceIn(0.4f, 2.5f) ?: 1.0f,
        sizeScale = sizeScale.takeIf { it.isFinite() }?.coerceIn(0.6f, 2.0f) ?: 1.0f,
        opacity = opacity.takeIf { it.isFinite() }?.coerceIn(0.25f, 1.0f) ?: 1.0f,
        defaultRole = defaultRole
    )
}

@Serializable
data class CursorHotspot(val x: Int, val y: Int)

@Serializable
data class CursorAtlasAsset(
    val id: String,
    val role: String,
    val group: String,
    val variantId: String,
    val variantLabel: String,
    val kind: String,
    val sourceFile: String,
    val sourceFormat: String,
    val sourceSha256: String,
    val atlasPath: String,
    val atlasSha256: String,
    val atlasBytes: Long,
    val frameWidth: Int,
    val frameHeight: Int,
    val atlasColumns: Int,
    val atlasRows: Int,
    val uniqueFrameCount: Int,
    val stepCount: Int,
    val sequence: List<Int>,
    val durationsJiffies: List<Int>,
    val durationsMs: List<Int>,
    val totalDurationMs: Long,
    val hotspotX: Int,
    val hotspotY: Int,
    val hotspotNormX: Float,
    val hotspotNormY: Float,
    val perFrameHotspots: List<CursorHotspot> = emptyList(),
    val rawAnihFlags: Int = 0,
    val infoName: String = "",
    val infoArtist: String = ""
)

@Serializable
data class CursorPackManifest(
    val schemaVersion: Int,
    val themeId: String,
    val themeName: String,
    val credit: String = "",
    val licenseNotice: String = "",
    val redistributionApproved: Boolean = false,
    val infFile: String = "",
    val infSha256: String = "",
    val primaryRoleCount: Int = 0,
    val bonusAnimatedCount: Int = 0,
    val bonusStaticCount: Int = 0,
    val totalAssetCount: Int = 0,
    val totalAtlasBytes: Long = 0L,
    val primaryRoles: List<String> = emptyList(),
    val assets: List<CursorAtlasAsset> = emptyList()
)

enum class CursorActionFeedback {
    NONE,
    DISPATCHING,
    VERIFIED_SUCCESS,
    FAILED
}

/**
 * Pure math helpers for deterministic cursor timing, sprite-atlas slicing, hotspot alignment,
 * and display-rotation projection (fully unit-testable on JVM).
 */
object PrismaticCursorMath {

    /**
     * Resolves the step index inside [asset.sequence] for an elapsed clock value.
     * Respects `animationEnabled`, `reducedMotion`, and `animationSpeed`.
     */
    fun resolveStepIndex(
        asset: CursorAtlasAsset,
        elapsedMs: Long,
        animationSpeed: Float,
        animationEnabled: Boolean,
        reducedMotion: Boolean
    ): Int {
        if (!animationEnabled || reducedMotion || asset.kind != "animated" || asset.sequence.size <= 1) {
            return 0
        }
        val total = asset.totalDurationMs.takeIf { it > 0L }
            ?: asset.durationsMs.sumOf { it.coerceAtLeast(16).toLong() }.coerceAtLeast(16L)
        val scaledElapsed = floor(elapsedMs.coerceAtLeast(0L) * animationSpeed.coerceIn(0.4f, 2.5f)).toLong()
        var pos = scaledElapsed % total
        for (i in asset.sequence.indices) {
            val dur = (asset.durationsMs.getOrNull(i) ?: 33).coerceAtLeast(16).toLong()
            if (pos < dur) return i
            pos -= dur
        }
        return asset.sequence.lastIndex
    }

    fun resolveFrameIndex(
        asset: CursorAtlasAsset,
        elapsedMs: Long,
        animationSpeed: Float,
        animationEnabled: Boolean,
        reducedMotion: Boolean
    ): Int {
        val step = resolveStepIndex(asset, elapsedMs, animationSpeed, animationEnabled, reducedMotion)
        return asset.sequence.getOrElse(step) { 0 }.coerceIn(0, (asset.uniqueFrameCount - 1).coerceAtLeast(0))
    }

    fun computeAtlasSrcRect(asset: CursorAtlasAsset, frameIndex: Int, out: Rect = Rect()): Rect {
        val safeIdx = frameIndex.coerceIn(0, (asset.uniqueFrameCount - 1).coerceAtLeast(0))
        val cols = asset.atlasColumns.coerceAtLeast(1)
        val col = safeIdx % cols
        val row = safeIdx / cols
        val left = col * asset.frameWidth
        val top = row * asset.frameHeight
        out.set(left, top, left + asset.frameWidth, top + asset.frameHeight)
        return out
    }

    fun computeHotspotForFrame(asset: CursorAtlasAsset, frameIndex: Int): Pair<Int, Int> {
        val override = asset.perFrameHotspots.getOrNull(frameIndex)
        return if (override != null) override.x to override.y else asset.hotspotX to asset.hotspotY
    }

    /**
     * Computes exact top-left draw offset relative to the target pixel (tipX, tipY)
     * so the cursor hotspot always lands precisely on (tipX, tipY) even when scaled or edge-flipped.
     */
    fun computeHotspotOffsetPx(
        hotspotX: Int,
        hotspotY: Int,
        frameW: Int,
        frameH: Int,
        drawnW: Float,
        drawnH: Float,
        flipX: Boolean = false,
        flipY: Boolean = false
    ): Pair<Float, Float> {
        val normX = (hotspotX.toFloat() / frameW.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val normY = (hotspotY.toFloat() / frameH.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val offX = if (flipX) -(1f - normX) * drawnW else -normX * drawnW
        val offY = if (flipY) -(1f - normY) * drawnH else -normY * drawnH
        return offX to offY
    }

    /**
     * Computes procedural animated phase [0..1) honoring speed and reduced motion.
     */
    fun resolveNormalizedPhase(
        elapsedMs: Long,
        cycleMs: Long,
        animationSpeed: Float,
        animationEnabled: Boolean,
        reducedMotion: Boolean
    ): Float {
        if (!animationEnabled || reducedMotion || cycleMs <= 0L) return 0f
        val scaled = elapsedMs.coerceAtLeast(0L) * animationSpeed.coerceIn(0.4f, 2.5f)
        return ((scaled % cycleMs.toDouble()) / cycleMs.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}
