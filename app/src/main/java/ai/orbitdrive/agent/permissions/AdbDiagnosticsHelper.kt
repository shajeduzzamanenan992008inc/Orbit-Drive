package ai.orbitdrive.agent.permissions

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Snapshot of optional, read-only USB/Wireless Debugging (ADB) readiness for power-user
 * diagnostics. Never executes shell commands, never requires ADB for core Sideload operation,
 * and never mutates system settings.
 */
data class AdbDiagnosticSnapshot(
    val sdkInt: Int,
    val developerOptionsEnabled: Boolean,
    val usbAdbEnabled: Boolean,
    val wirelessAdbEnabled: Boolean,
    val supportsWirelessDebuggingApi: Boolean,
    val setupSteps: List<String>
) {
    val anyAdbChannelActive: Boolean
        get() = usbAdbEnabled || wirelessAdbEnabled

    fun toSummaryLine(): String {
        val status = when {
            wirelessAdbEnabled -> "Wireless Debugging active (optional diagnostics ready)"
            usbAdbEnabled -> "USB Debugging active (optional diagnostics ready)"
            developerOptionsEnabled -> "Developer Options on; Debugging off (optional)"
            else -> "Debugging off — core Sideload works without ADB"
        }
        return "API $sdkInt • $status"
    }
}

/**
 * Pure read-only helper for checking optional ADB / Wireless Debugging status and building
 * safe, device-version-aware guidance for power users.
 */
object AdbDiagnosticsHelper {

    fun buildSnapshot(
        sdkInt: Int = Build.VERSION.SDK_INT,
        developerOptionsEnabled: Boolean,
        usbAdbEnabled: Boolean,
        wirelessAdbEnabled: Boolean
    ): AdbDiagnosticSnapshot {
        val supportsWireless = sdkInt >= Build.VERSION_CODES.R
        val steps = buildList {
            if (!developerOptionsEnabled) {
                add("Optional: Settings -> About phone -> tap Build number 7 times to unlock Developer options.")
            }
            if (!usbAdbEnabled) {
                add("Optional USB diagnostics: enable USB debugging under Developer options and trust your PC RSA prompt.")
            }
            if (supportsWireless && !wirelessAdbEnabled) {
                add("Optional Wi-Fi diagnostics (Android 11+): Developer options -> Wireless debugging -> pair with 6-digit code.")
            }
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                add("Android 13+ Sideload tip: if Accessibility is restricted, open App info -> More (⋮) -> Allow restricted settings.")
            }
            add("Read-only mode: OrbitDrive never runs ADB shell commands automatically and never requires ADB for normal control.")
        }
        return AdbDiagnosticSnapshot(
            sdkInt = sdkInt,
            developerOptionsEnabled = developerOptionsEnabled,
            usbAdbEnabled = usbAdbEnabled,
            wirelessAdbEnabled = supportsWireless && wirelessAdbEnabled,
            supportsWirelessDebuggingApi = supportsWireless,
            setupSteps = steps
        )
    }

    fun inspect(context: Context): AdbDiagnosticSnapshot {
        val cr = context.contentResolver
        val devEnabled = runCatching {
            Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val usbAdb = runCatching {
            Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val wirelessAdb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1
            }.getOrDefault(false)
        } else {
            false
        }
        return buildSnapshot(
            sdkInt = Build.VERSION.SDK_INT,
            developerOptionsEnabled = devEnabled,
            usbAdbEnabled = usbAdb,
            wirelessAdbEnabled = wirelessAdb
        )
    }
}
