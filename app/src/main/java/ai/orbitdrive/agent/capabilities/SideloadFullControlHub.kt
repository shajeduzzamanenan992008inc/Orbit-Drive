package ai.orbitdrive.agent.capabilities

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.computeruse.AnyDeskGestureMath
import ai.orbitdrive.agent.computeruse.CrossDeviceRelayClient
import ai.orbitdrive.agent.overlay.CursorActionFeedback
import ai.orbitdrive.agent.overlay.PrismaticCursorRole
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import ai.orbitdrive.agent.service.McpState

/**
 * Result emitted by [SideloadFullControlHub]. Every privileged entry point returns
 * `gatedOut = true` when invoked in Play-Safe builds (`BuildConfig.ENABLE_SCREEN_CONTROL == false`).
 */
data class SideloadControlResult(
    val ok: Boolean,
    val action: String,
    val detail: String,
    val gatedOut: Boolean = false,
    val requiresHumanConfirmation: Boolean = false,
    val guideSteps: List<String> = emptyList()
)

/**
 * Sideload-ONLY full phone control hub (`BuildConfig.ENABLE_SCREEN_CONTROL == true`).
 *
 * Covers:
 * - Guided Google Account creation (`Settings.ACTION_ADD_ACCOUNT` for `com.google`)
 *   with automatic human takeover on password / OTP / CAPTCHA steps.
 * - Confirmation-gated Phone Erase / Factory Reset Settings launcher (never wipes silently;
 *   requires an on-device one-time human approval token from [SafetyFloorAndTaintGuard]).
 * - Full Accessibility & System Control (Accessibility Settings, Restricted Settings,
 *   Overlay, All-Files, Notification Listener, Battery, Developer Options, all 8 OS global actions).
 * - Remote Control relay readiness & signed HMAC command envelope helper ([CrossDeviceRelayClient]).
 *
 * Completely inactive in Play-Safe builds and introduces ZERO permissions into `src/main`.
 */
object SideloadFullControlHub {

    val GOOGLE_ACCOUNT_GUIDE_STEPS: List<String> = listOf(
        "Tap 'Create account' -> 'For my personal use' (pointer highlights the button).",
        "Enter name, date of birth, and choose your Gmail address.",
        "Human takeover: enter password, phone verification / OTP, and CAPTCHA manually.",
        "Review Google privacy terms and tap 'I agree' manually to finish."
    )

    val FACTORY_RESET_GUIDE_STEPS: List<String> = listOf(
        "Back up photos, contacts, and chats before proceeding.",
        "On the opened Reset / Privacy screen, locate 'Reset options' or 'Erase all data (factory reset)'.",
        "Human takeover: enter your device PIN/password and confirm erase manually.",
        "OrbitDrive never triggers a silent wipe and never bypasses OS lock verification."
    )

    private fun gatedResult(action: String): SideloadControlResult = SideloadControlResult(
        ok = false,
        action = action,
        detail = "$action is available strictly in Sideload builds (ENABLE_SCREEN_CONTROL=true).",
        gatedOut = true
    )

    private fun emitWorkingPointerCue(label: String) {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return
        McpState.notifyCursorPoint(
            xPx = 540f,
            yPx = 920f,
            press = false,
            travelMs = 62L,
            label = label.take(24),
            role = PrismaticCursorRole.WORKING_IN_BACKGROUND,
            feedback = CursorActionFeedback.DISPATCHING
        )
    }

    private fun launchFirstResolvable(context: Context, intents: List<Intent>): Boolean {
        val pm = context.packageManager
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching { intent.resolveActivity(pm) != null }.getOrDefault(false)
            if (resolved) {
                val started = runCatching {
                    OrbitDriveAccessibilityService.markExpectedTransition(null, 3000L)
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return false
    }

    /**
     * Opens Android's real "Add Google Account" flow so the user can create or sign in to a
     * Google account with SkyDive pointer guidance. Automatically yields on password/OTP/CAPTCHA.
     */
    fun openAddGoogleAccount(context: Context): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("open_add_google_account")
        emitWorkingPointerCue("Add Google Account")
        val primary = Intent(Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
        }
        val fallback = Intent(Settings.ACTION_SYNC_SETTINGS)
        val ok = launchFirstResolvable(context, listOf(primary, fallback, Intent(Settings.ACTION_SETTINGS)))
        return SideloadControlResult(
            ok = ok,
            action = "open_add_google_account",
            detail = if (ok) {
                "Opened Google Account setup — AI pointer ready. Password, OTP & CAPTCHA require manual input."
            } else {
                "Could not open Android Account settings on this device."
            },
            requiresHumanConfirmation = true,
            guideSteps = GOOGLE_ACCOUNT_GUIDE_STEPS
        )
    }

    /**
     * Opens Android's official Reset / Privacy settings screen ONLY after consuming a genuine
     * one-time on-device human approval token. Never executes a silent device wipe.
     */
    fun openFactoryResetSettings(
        context: Context,
        humanApprovalToken: String?
    ): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("open_factory_reset_settings")
        if (!SafetyFloorAndTaintGuard.consumeHumanApprovalToken(humanApprovalToken)) {
            return SideloadControlResult(
                ok = false,
                action = "open_factory_reset_settings",
                detail = "Confirmation required before opening Phone Erase / Factory Reset settings.",
                requiresHumanConfirmation = true,
                guideSteps = FACTORY_RESET_GUIDE_STEPS
            )
        }
        emitWorkingPointerCue("Reset Settings")
        val candidates = listOf(
            Intent("android.settings.RESET_OPTIONS"),
            Intent(Settings.ACTION_PRIVACY_SETTINGS),
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        val ok = launchFirstResolvable(context, candidates)
        return SideloadControlResult(
            ok = ok,
            action = "open_factory_reset_settings",
            detail = if (ok) {
                "Opened System Reset / Privacy settings. Confirm erase manually inside Android Settings."
            } else {
                "Could not open System Reset settings on this device."
            },
            requiresHumanConfirmation = true,
            guideSteps = FACTORY_RESET_GUIDE_STEPS
        )
    }

    /**
     * Opens Accessibility settings in Sideload builds so users can toggle OrbitDrive or other
     * accessibility tools directly.
     */
    fun openAccessibilityControl(context: Context): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("open_accessibility_control")
        emitWorkingPointerCue("Accessibility")
        val ok = launchFirstResolvable(
            context,
            listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        )
        return SideloadControlResult(
            ok = ok,
            action = "open_accessibility_control",
            detail = if (ok) "Opened Accessibility Control settings." else "Could not open Accessibility settings."
        )
    }

    /**
     * Executes any of the 8 AnyDesk-style OS global navigation actions via
     * [OrbitDriveAccessibilityService.performGlobal] in Sideload builds.
     */
    fun performSystemAction(rawAction: String): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("system_global_action")
        val normalized = AnyDeskGestureMath.normalizeGlobalAction(rawAction)
            ?: return SideloadControlResult(false, "system_global_action", "Unsupported system action: $rawAction")
        val svc = OrbitDriveAccessibilityService.instance
            ?: return SideloadControlResult(
                false,
                normalized,
                "Accessibility service is not active. Open Accessibility Control first."
            )
        emitWorkingPointerCue(normalized.replace('_', ' '))
        val outcome = svc.performGlobal(normalized)
        return SideloadControlResult(
            ok = outcome.ok,
            action = normalized,
            detail = outcome.detail
        )
    }

    /**
     * Launches power-user Android system control screens strictly in Sideload mode.
     */
    fun openPowerSettings(context: Context, target: String): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("open_power_settings:$target")
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intents = when (target.trim().lowercase()) {
            "accessibility" -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            "developer_options", "adb", "wireless_adb" -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "security" -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS))
            "privacy" -> listOf(Intent(Settings.ACTION_PRIVACY_SETTINGS))
            "display" -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            "apps" -> listOf(Intent(Settings.ACTION_APPLICATION_SETTINGS))
            "app_info" -> listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
            "bluetooth" -> listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "storage" -> listOf(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            "overlay" -> listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri))
            "all_files" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                listOf(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri))
            } else {
                listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
            }
            "notification_listener" -> listOf(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            "battery" -> listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri))
            "internet_panel" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                listOf(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), Intent(Settings.ACTION_WIFI_SETTINGS))
            } else {
                listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            else -> return SideloadControlResult(false, target, "Unknown control screen: $target")
        }
        emitWorkingPointerCue(target.replace('_', ' '))
        val ok = launchFirstResolvable(context, intents + Intent(Settings.ACTION_SETTINGS))
        return SideloadControlResult(
            ok = ok,
            action = "open_power_settings:$target",
            detail = if (ok) "Opened $target settings." else "Could not open $target settings on this device."
        )
    }

    /**
     * Evaluates remote-control relay endpoint policy (HTTPS required for non-loopback hosts,
     * loopback HTTP allowed for local PC agent `127.0.0.1:8787`).
     */
    fun validateRemoteRelayEndpoint(relayBaseUrl: String): SideloadControlResult {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) return gatedResult("validate_remote_relay")
        val policy = CrossDeviceRelayClient.evaluateEndpoint(relayBaseUrl)
        return SideloadControlResult(
            ok = policy.allowed,
            action = "validate_remote_relay",
            detail = if (policy.allowed) {
                "Remote relay ready (${policy.normalizedBaseUrl}) — ${policy.reason}"
            } else {
                "Remote relay rejected: ${policy.reason}"
            }
        )
    }
}
