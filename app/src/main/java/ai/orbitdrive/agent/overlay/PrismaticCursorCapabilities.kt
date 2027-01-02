package ai.orbitdrive.agent.overlay

import android.content.Context
import android.provider.Settings
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.core.AutomationFeature
import ai.orbitdrive.agent.core.AutomationSettings

/**
 * Truthful Android capability report for the Prismatic Cursor and computer-use input.
 *
 * Android has no desktop-style global hardware pointer. The strongest legitimate capabilities are:
 *  1. Full-screen visual cursor overlay on `TYPE_ACCESSIBILITY_OVERLAY` (when the user enabled the
 *     Orbit-Drive Accessibility service).
 *  2. Full-screen visual cursor overlay on `TYPE_APPLICATION_OVERLAY` (when the user granted
 *     "Display over other apps" / SYSTEM_ALERT_WINDOW).
 *  3. App-local rendering only (in-app preview) when neither global overlay is available.
 *  4. Real input injection only through the user-enabled Accessibility service's
 *     `dispatchGesture()` — and only in an opt-in screen-control build with Screen Control enabled.
 *
 * A visual cursor overlay itself never has input-control power.
 */
data class PrismaticCursorCapabilityReport(
    val screenControlBuildEnabled: Boolean,
    val accessibilityServiceConnected: Boolean,
    val accessibilityOverlayAvailable: Boolean,
    val systemAlertWindowGranted: Boolean,
    val screenControlFeatureEnabled: Boolean,
    val activePresentation: String,
    val visualOverlayAvailable: Boolean,
    val gestureInputAvailable: Boolean,
    val summary: String,
    val limitation: String,
    val alternative: String
)

object PrismaticCursorCapabilities {

    const val PRESENTATION_ACCESSIBILITY = "Accessibility overlay (TYPE_ACCESSIBILITY_OVERLAY)"
    const val PRESENTATION_APP_OVERLAY = "App overlay (TYPE_APPLICATION_OVERLAY)"
    const val PRESENTATION_IN_APP_ONLY = "In-app preview only"
    const val PRESENTATION_UNAVAILABLE = "Unavailable"

    fun inspect(
        context: Context,
        screenControlBuildEnabled: Boolean = BuildConfig.ENABLE_SCREEN_CONTROL,
        accessibilityConnected: Boolean = OrbitDriveAccessibilityService.instance != null,
        overlayPermissionGranted: Boolean = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false),
        screenControlFeatureEnabled: Boolean = runCatching {
            AutomationSettings.isEnabled(context, AutomationFeature.SCREEN_CONTROL)
        }.getOrDefault(false)
    ): PrismaticCursorCapabilityReport {
        val accessibilityOverlayAvailable = screenControlBuildEnabled && accessibilityConnected
        val visualOverlayAvailable = accessibilityOverlayAvailable || overlayPermissionGranted
        val activePresentation = when {
            accessibilityOverlayAvailable -> PRESENTATION_ACCESSIBILITY
            overlayPermissionGranted -> PRESENTATION_APP_OVERLAY
            else -> PRESENTATION_IN_APP_ONLY
        }
        val gestureInputAvailable = screenControlBuildEnabled && accessibilityConnected && screenControlFeatureEnabled
        val summary = when {
            activePresentation == PRESENTATION_ACCESSIBILITY ->
                "Global cursor overlay active through the Accessibility service."
            activePresentation == PRESENTATION_APP_OVERLAY ->
                "Global cursor overlay active through \"Display over other apps\" permission."
            else ->
                "Cursor is drawn inside Orbit-Drive only."
        }
        val limitation = when {
            activePresentation == PRESENTATION_ACCESSIBILITY ->
                "Visual overlay only. Real taps/gestures still require the Accessibility service and Screen Control enabled."
            activePresentation == PRESENTATION_APP_OVERLAY ->
                "Visual overlay only. No input control: Accessibility service is not connected" +
                    (if (!screenControlBuildEnabled) " in this Play-safe build." else ".")
            else ->
                if (!screenControlBuildEnabled) {
                    "This Play-safe build does not register overlay or accessibility services. " +
                        "Turn on the opt-in screen-control build and grant overlay permission to show the cursor over other apps."
                } else {
                    "No overlay permission or Accessibility service connection. " +
                        "Grant \"Display over other apps\" or enable the Orbit-Drive Accessibility service to show the cursor over other apps."
                }
        }
        val alternative = if (visualOverlayAvailable) {
            if (gestureInputAvailable) "No alternative needed."
            else "Enable the Accessibility service and Screen Control to let the cursor accompany real taps."
        } else {
            "Use the in-app preview and computer-use status panel. The cursor theme and role previews still work in-app."
        }
        return PrismaticCursorCapabilityReport(
            screenControlBuildEnabled = screenControlBuildEnabled,
            accessibilityServiceConnected = accessibilityConnected,
            accessibilityOverlayAvailable = accessibilityOverlayAvailable,
            systemAlertWindowGranted = overlayPermissionGranted,
            screenControlFeatureEnabled = screenControlFeatureEnabled,
            activePresentation = activePresentation,
            visualOverlayAvailable = visualOverlayAvailable,
            gestureInputAvailable = gestureInputAvailable,
            summary = summary,
            limitation = limitation,
            alternative = alternative
        )
    }
}
