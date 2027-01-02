package ai.orbitdrive.agent

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.overlay.CursorActionFeedback
import ai.orbitdrive.agent.overlay.CursorAtlasAsset
import ai.orbitdrive.agent.overlay.CursorPackManifest
import ai.orbitdrive.agent.overlay.OrbitDriveCursorView
import ai.orbitdrive.agent.overlay.PrismaticBonusCatalog
import ai.orbitdrive.agent.overlay.PrismaticCursorMath
import ai.orbitdrive.agent.overlay.PrismaticCursorPackManager
import ai.orbitdrive.agent.overlay.PrismaticCursorPreferences
import ai.orbitdrive.agent.overlay.PrismaticCursorRenderer
import ai.orbitdrive.agent.overlay.PrismaticCursorRole
import ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter
import ai.orbitdrive.agent.overlay.PrismaticCursorSettings
import ai.orbitdrive.agent.overlay.PrismaticCursorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrismaticCursorSystemTest {

    @Before
    fun setUp() {
        PrismaticCursorRoleRouter.resetForTest()
        PrismaticCursorPackManager.clearCache()
    }

    @Test
    fun all_17_primary_roles_match_inf_keys_and_have_valid_hotspots() {
        val roles = PrismaticCursorRole.entries
        assertEquals(17, roles.size)
        val expectedInfKeys = listOf(
            "pointer", "help", "work", "busy", "cross", "text", "hand", "unavailiable",
            "vert", "horz", "dgn1", "dgn2", "move", "alternate", "link", "pin", "person"
        )
        assertEquals(expectedInfKeys, roles.map { it.infKey })
        for (r in roles) {
            assertTrue(r.defaultHotspotX in 0 until r.defaultFrameWidth)
            assertTrue(r.defaultHotspotY in 0 until r.defaultFrameHeight)
        }
    }

    @Test
    fun frame_progression_respects_sequence_timing_speed_and_reduced_motion() {
        val asset = CursorAtlasAsset(
            id = "primary_normal_select_default",
            role = "NORMAL_SELECT",
            group = "primary",
            variantId = "default",
            variantLabel = "Default",
            kind = "animated",
            sourceFile = "test.ani",
            sourceFormat = "BMP32",
            sourceSha256 = "0",
            atlasPath = "atlases/test.png",
            atlasSha256 = "0",
            atlasBytes = 100L,
            frameWidth = 32,
            frameHeight = 32,
            atlasColumns = 2,
            atlasRows = 2,
            uniqueFrameCount = 3,
            stepCount = 4,
            sequence = listOf(0, 2, 1, 2),
            durationsJiffies = listOf(3, 3, 6, 3),
            durationsMs = listOf(50, 50, 100, 50),
            totalDurationMs = 250L,
            hotspotX = 5,
            hotspotY = 3,
            hotspotNormX = 5f / 32f,
            hotspotNormY = 3f / 32f
        )

        assertEquals(0, PrismaticCursorMath.resolveFrameIndex(asset, 0L, 1.0f, true, false))
        assertEquals(2, PrismaticCursorMath.resolveFrameIndex(asset, 60L, 1.0f, true, false))
        assertEquals(1, PrismaticCursorMath.resolveFrameIndex(asset, 120L, 1.0f, true, false))
        assertEquals(2, PrismaticCursorMath.resolveFrameIndex(asset, 210L, 1.0f, true, false))
        // Loops cleanly past 250ms
        assertEquals(0, PrismaticCursorMath.resolveFrameIndex(asset, 260L, 1.0f, true, false))
        // 2x speed advances twice as fast
        assertEquals(2, PrismaticCursorMath.resolveFrameIndex(asset, 30L, 2.0f, true, false))
        // Reduced motion / animation disabled locks to frame 0
        assertEquals(0, PrismaticCursorMath.resolveFrameIndex(asset, 140L, 1.0f, true, true))
        assertEquals(0, PrismaticCursorMath.resolveFrameIndex(asset, 140L, 1.0f, false, false))

        // Atlas slicing rect
        val rect = PrismaticCursorMath.computeAtlasSrcRect(asset, 2, Rect())
        assertEquals(Rect(0, 32, 32, 64), rect)
    }

    @Test
    fun hotspot_offset_keeps_exact_tip_alignment_across_scaling_and_edge_flip() {
        val (ox, oy) = PrismaticCursorMath.computeHotspotOffsetPx(
            hotspotX = 15, hotspotY = 15,
            frameW = 32, frameH = 32,
            drawnW = 64f, drawnH = 64f,
            flipX = false, flipY = false
        )
        assertEquals(-30f, ox, 0.001f)
        assertEquals(-30f, oy, 0.001f)

        val (fx, fy) = PrismaticCursorMath.computeHotspotOffsetPx(
            hotspotX = 5, hotspotY = 3,
            frameW = 32, frameH = 32,
            drawnW = 64f, drawnH = 64f,
            flipX = true, flipY = true
        )
        assertEquals(-54f, fx, 0.001f)
        assertEquals(-58f, fy, 0.001f)
    }

    @Test
    fun context_router_maps_all_engine_states_actions_and_debounces_flicker() {
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRole.DEFAULT
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRole.fromWire(null)
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRole.fromWire("unknown_role")
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRoleRouter.currentRole.value
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE)
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.COMPLETED)
        )
        assertEquals(
            PrismaticCursorRole.HELP_SELECT,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.WAITING_CONFIRMATION)
        )
        assertEquals(
            PrismaticCursorRole.WORKING_IN_BACKGROUND,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.OBSERVING)
        )
        assertEquals(
            PrismaticCursorRole.BUSY,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.EXECUTING)
        )
        assertEquals(
            PrismaticCursorRole.UNAVAILABLE,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.USER_TAKEOVER)
        )
        assertEquals(
            PrismaticCursorRole.UNAVAILABLE,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE, isProtectedScreen = true)
        )
        assertEquals(
            PrismaticCursorRole.HANDWRITING,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.IDLE, isDrawingMode = true)
        )
        assertEquals(
            PrismaticCursorRole.PERSON_SELECT,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.PLANNING, targetHint = "call Mom")
        )
        assertEquals(
            PrismaticCursorRole.PRECISION_SELECT,
            PrismaticCursorRoleRouter.resolveForEngineState(ComputerUseState.PLANNING, targetHint = "exact coordinate")
        )

        // Action mapping covers every role category
        assertEquals(PrismaticCursorRole.LINK_SELECT, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.TAP))
        assertEquals(PrismaticCursorRole.ALTERNATE_SELECT, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.LONG_PRESS))
        assertEquals(PrismaticCursorRole.TEXT_SELECT, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.TYPE_TEXT))
        assertEquals(PrismaticCursorRole.MOVE, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.DRAG_DROP))
        assertEquals(PrismaticCursorRole.VERTICAL_RESIZE, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.SWIPE, "down"))
        assertEquals(PrismaticCursorRole.HORIZONTAL_RESIZE, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.SWIPE, "left"))
        assertEquals(PrismaticCursorRole.DIAGONAL_RESIZE_1, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.SWIPE, "nw"))
        assertEquals(PrismaticCursorRole.DIAGONAL_RESIZE_2, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.SWIPE, "ne"))
        assertEquals(PrismaticCursorRole.LOCATION_SELECT, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.OPEN_APP))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.PRESS_HOME))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.resolveForAction(ComputerActionType.PRESS_BACK))

        // Debounce prevents rapid non-priority flicker; UNAVAILABLE overrides immediately
        assertTrue(PrismaticCursorRoleRouter.updateRole(PrismaticCursorRole.LINK_SELECT, nowMs = 1_000L))
        assertFalse(PrismaticCursorRoleRouter.updateRole(PrismaticCursorRole.TEXT_SELECT, nowMs = 1_050L))
        assertEquals(PrismaticCursorRole.LINK_SELECT, PrismaticCursorRoleRouter.currentRole.value)
        assertTrue(PrismaticCursorRoleRouter.updateRole(PrismaticCursorRole.UNAVAILABLE, nowMs = 1_060L))
        assertEquals(PrismaticCursorRole.UNAVAILABLE, PrismaticCursorRoleRouter.currentRole.value)

        // Ending a temporary override automatically returns to Working In Background
        assertTrue(PrismaticCursorRoleRouter.endTemporaryRole(nowMs = 1_500L))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)

        // Manual preview overrides temporarily and clearing it returns to Working In Background
        PrismaticCursorRoleRouter.setManualPreviewRole(PrismaticCursorRole.BUSY)
        assertEquals(PrismaticCursorRole.BUSY, PrismaticCursorRoleRouter.currentRole.value)
        PrismaticCursorRoleRouter.setManualPreviewRole(null)
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)
    }

    @Test
    fun action_feedback_never_claims_success_when_action_failed() {
        PrismaticCursorRoleRouter.reportActionOutcome(dispatched = false, verified = true)
        assertEquals(CursorActionFeedback.FAILED, PrismaticCursorRoleRouter.actionFeedback.value)

        PrismaticCursorRoleRouter.reportActionOutcome(dispatched = true, verified = false)
        assertEquals(CursorActionFeedback.NONE, PrismaticCursorRoleRouter.actionFeedback.value)

        PrismaticCursorRoleRouter.reportActionOutcome(dispatched = true, verified = true)
        assertEquals(CursorActionFeedback.VERIFIED_SUCCESS, PrismaticCursorRoleRouter.actionFeedback.value)
    }

    @Test
    fun settings_persist_bonus_variants_and_restore_defaults() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        PrismaticCursorPreferences.update(ctx) {
            it.copy(
                enabled = true,
                theme = PrismaticCursorTheme.CLASSIC_CYAN,
                animationSpeed = 1.8f,
                sizeScale = 1.4f,
                opacity = 0.75f,
                glowEnabled = false,
                reducedMotion = true,
                preferStaticVariants = true
            )
        }
        PrismaticCursorPreferences.setVariantForRole(ctx, PrismaticCursorRole.BUSY, "full_glow")
        PrismaticCursorPreferences.setVariantForRole(ctx, PrismaticCursorRole.WORKING_IN_BACKGROUND, "tron")

        val reloaded = PrismaticCursorPreferences.reload(ctx)
        assertEquals(PrismaticCursorTheme.CLASSIC_CYAN, reloaded.theme)
        assertEquals(1.8f, reloaded.animationSpeed, 0.001f)
        assertEquals(1.4f, reloaded.sizeScale, 0.001f)
        assertEquals(0.75f, reloaded.opacity, 0.001f)
        assertFalse(reloaded.glowEnabled)
        assertTrue(reloaded.reducedMotion)
        assertFalse(reloaded.shouldAnimate())
        assertEquals("full_glow", reloaded.variantFor(PrismaticCursorRole.BUSY))
        assertEquals("tron", reloaded.variantFor(PrismaticCursorRole.WORKING_IN_BACKGROUND))

        PrismaticCursorRoleRouter.updateRole(PrismaticCursorRole.BUSY, forceImmediate = true)
        val restored = PrismaticCursorPreferences.restoreDefaults(ctx)
        assertEquals(PrismaticCursorTheme.PRISMATIC, restored.theme)
        assertEquals(1.0f, restored.animationSpeed, 0.001f)
        assertEquals(1.0f, restored.sizeScale, 0.001f)
        assertEquals(1.0f, restored.opacity, 0.001f)
        assertTrue(restored.glowEnabled)
        assertTrue(restored.shouldAnimate())
        assertFalse(restored.reducedMotion)
        assertEquals("default", restored.variantFor(PrismaticCursorRole.BUSY))
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRoleRouter.currentRole.value)
    }

    @Test
    fun pack_manager_validates_manifest_and_resolves_bonus_variants() {
        val goodAsset = CursorAtlasAsset(
            id = "primary_busy_default",
            role = "BUSY",
            group = "primary",
            variantId = "default",
            variantLabel = "Default",
            kind = "animated",
            sourceFile = "busy.ani",
            sourceFormat = "BMP32",
            sourceSha256 = "abc",
            atlasPath = "atlases/primary_busy_default.png",
            atlasSha256 = "def",
            atlasBytes = 100L,
            frameWidth = 32,
            frameHeight = 32,
            atlasColumns = 8,
            atlasRows = 1,
            uniqueFrameCount = 8,
            stepCount = 8,
            sequence = (0..7).toList(),
            durationsJiffies = List(8) { 2 },
            durationsMs = List(8) { 33 },
            totalDurationMs = 264L,
            hotspotX = 5,
            hotspotY = 3,
            hotspotNormX = 5f / 32f,
            hotspotNormY = 3f / 32f
        )
        val bonusAsset = goodAsset.copy(
            id = "bonus_ani_busy_full_glow",
            group = "bonus_ani",
            variantId = "full_glow",
            variantLabel = "Full Glow"
        )
        val manifest = CursorPackManifest(
            schemaVersion = 1,
            themeId = "prismatic",
            themeName = "DIM v3.2",
            assets = listOf(goodAsset, bonusAsset)
        )
        assertNull(PrismaticCursorPackManager.validateManifest(manifest))

        val traversalManifest = manifest.copy(
            assets = listOf(goodAsset.copy(atlasPath = "../escape.png"))
        )
        assertNotNull(PrismaticCursorPackManager.validateManifest(traversalManifest))

        val defaultResolved = PrismaticCursorPackManager.resolveAsset(
            PrismaticCursorRole.BUSY, PrismaticCursorSettings(), manifest
        )
        assertEquals("primary_busy_default", defaultResolved?.id)

        val bonusResolved = PrismaticCursorPackManager.resolveAsset(
            PrismaticCursorRole.BUSY,
            PrismaticCursorSettings(selectedVariants = mapOf(PrismaticCursorRole.BUSY to "full_glow")),
            manifest
        )
        assertEquals("bonus_ani_busy_full_glow", bonusResolved?.id)

        // Verify Bonus catalog lists expected DIM v3.2 options
        assertTrue(PrismaticBonusCatalog.optionsFor(PrismaticCursorRole.WORKING_IN_BACKGROUND).any { it.variantId == "tron" })
        assertTrue(PrismaticBonusCatalog.optionsFor(PrismaticCursorRole.WORKING_IN_BACKGROUND).any { it.variantId == "glow_disc" })
        assertTrue(PrismaticBonusCatalog.optionsFor(PrismaticCursorRole.PRECISION_SELECT).any { it.variantId == "style_2_no_mid_point" })
    }

    @Test
    fun renderer_and_cursor_view_handle_all_17_roles_rapid_updates_and_memory_trim() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val renderer = PrismaticCursorRenderer()
        val settings = PrismaticCursorSettings(enabled = true, glowEnabled = true)

        for (role in PrismaticCursorRole.entries) {
            renderer.drawCursor(
                canvas = canvas,
                role = role,
                tipX = 64f,
                tipY = 64f,
                baseSizePx = 36f,
                settings = settings,
                elapsedMs = 350L,
                feedback = CursorActionFeedback.NONE
            )
        }
        // Stress rapid updates on OrbitDriveCursorView without crashing or leaking pending queues
        val view = OrbitDriveCursorView(ctx)
        view.layout(0, 0, 1080, 2400)
        for (i in 0 until 80) {
            val role = PrismaticCursorRole.entries[i % PrismaticCursorRole.entries.size]
            view.point(
                x = (i * 13f) % 1080f,
                y = (i * 29f) % 2400f,
                press = i % 5 == 0,
                label = "Step $i",
                role = role
            )
        }
        view.setAnimationsPaused(true)
        view.hideNow()
        PrismaticCursorPackManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        PrismaticCursorPackManager.release()
        bitmap.recycle()

        // Confirm Play-safe invariant remains intact
        assertFalse(BuildConfig.ENABLE_SCREEN_CONTROL)
    }
}
