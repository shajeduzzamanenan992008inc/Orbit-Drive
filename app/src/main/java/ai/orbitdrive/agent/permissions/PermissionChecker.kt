package ai.orbitdrive.agent.permissions

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.service.OrbitDriveNotificationService

data class OrbitDrivePermissionsState(
    val allFilesAndMedia: Boolean = false,
    val screenControl: Boolean = false,
    val floatingHelper: Boolean = false,
    val microphone: Boolean = false,
    val backgroundAlert: Boolean = false,
    val contacts: Boolean = false,
    val callPhone: Boolean = false,
    val phoneState: Boolean = false,
    val writeSettings: Boolean = false,
    val dndPolicy: Boolean = false,
    val sendSms: Boolean = false,
    val notificationReader: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val camera: Boolean = false,
    val coarseLocation: Boolean = false,
    val bluetoothConnect: Boolean = false,
    val calendar: Boolean = false,
    val exactAlarm: Boolean = false
) {
    val canContinue: Boolean
        get() = if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            microphone
        } else {
            screenControl && floatingHelper && microphone
        }

    val coreReadyCount: Int
        get() = if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            if (microphone) 1 else 0
        } else {
            listOf(screenControl, floatingHelper, microphone).count { it }
        }

    val missingCoreLabels: List<String>
        get() = buildList {
            if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                if (!screenControl) add("Screen Control")
                if (!floatingHelper) add("Floating Helper")
            }
            if (!microphone) add("Microphone")
        }

    val grantedCount: Int
        get() {
            var count = listOf(
                microphone,
                backgroundAlert,
                batteryUnrestricted,
                writeSettings,
                dndPolicy,
                camera,
                coarseLocation,
                bluetoothConnect,
                calendar,
                exactAlarm
            ).count { it }
            if (BuildConfig.ENABLE_SCREEN_CONTROL) {
                count += listOf(
                    allFilesAndMedia,
                    screenControl,
                    floatingHelper,
                    notificationReader,
                    contacts,
                    callPhone,
                    phoneState,
                    sendSms
                ).count { it }
            }
            return count
        }

    val totalAvailableCount: Int
        get() = if (BuildConfig.ENABLE_SCREEN_CONTROL) 18 else 10
}

object PermissionChecker {

    fun checkAll(context: Context): OrbitDrivePermissionsState = OrbitDrivePermissionsState(
        allFilesAndMedia = BuildConfig.ENABLE_SCREEN_CONTROL && hasAllFilesOrMedia(context),
        screenControl = BuildConfig.ENABLE_SCREEN_CONTROL && isAccessibilityEnabled(context),
        floatingHelper = BuildConfig.ENABLE_SCREEN_CONTROL && Settings.canDrawOverlays(context),
        microphone = hasPermission(context, Manifest.permission.RECORD_AUDIO),
        backgroundAlert = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        },
        contacts = BuildConfig.ENABLE_SCREEN_CONTROL && hasPermission(context, Manifest.permission.READ_CONTACTS),
        callPhone = BuildConfig.ENABLE_SCREEN_CONTROL && hasPermission(context, Manifest.permission.CALL_PHONE),
        phoneState = BuildConfig.ENABLE_SCREEN_CONTROL && hasPermission(context, Manifest.permission.READ_PHONE_STATE),
        writeSettings = Settings.System.canWrite(context),
        dndPolicy = isDndPolicyGranted(context),
        sendSms = BuildConfig.ENABLE_SCREEN_CONTROL && hasPermission(context, Manifest.permission.SEND_SMS),
        notificationReader = BuildConfig.ENABLE_SCREEN_CONTROL && OrbitDriveNotificationService.isEnabled(context),
        batteryUnrestricted = isIgnoringBatteryOptimizations(context),
        camera = hasPermission(context, Manifest.permission.CAMERA),
        coarseLocation = hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION),
        bluetoothConnect = isBluetoothConnectGranted(context),
        calendar = hasPermission(context, Manifest.permission.READ_CALENDAR) &&
            hasPermission(context, Manifest.permission.WRITE_CALENDAR),
        exactAlarm = canScheduleExactAlarms(context)
    )

    fun hasAllFilesOrMedia(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ||
                hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ||
                hasPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    hasPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
        } else {
            hasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun isBluetoothConnectGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }

    fun canScheduleExactAlarms(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                am?.canScheduleExactAlarms() == true
            }.getOrDefault(false)
        } else {
            true
        }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (OrbitDriveAccessibilityService.instance != null) return true
        val cn = ComponentName(context, OrbitDriveAccessibilityService::class.java)
        val expectedFull = cn.flattenToString()
        val expectedShort = cn.flattenToShortString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.split(':').any { raw ->
            val entry = raw.trim()
            entry.equals(expectedFull, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true) ||
                (entry.startsWith("${context.packageName}/", ignoreCase = true) &&
                    entry.endsWith("OrbitDriveAccessibilityService", ignoreCase = true))
        }
    }

    fun isDndPolicyGranted(context: Context): Boolean = runCatching {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.isNotificationPolicyAccessGranted == true
    }.getOrDefault(false)

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun prepareLaunchIntent(context: Context, intent: Intent): Intent =
        if (context is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun tryStart(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(prepareLaunchIntent(context, intent))
        true
    }.getOrDefault(false)

    fun openAllFilesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (!tryStart(context, intent)) {
                tryStart(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        tryStart(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openOverlaySettings(context: Context) {
        tryStart(
            context,
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        )
    }

    fun openWriteSettings(context: Context) {
        val pkgIntent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        if (!tryStart(context, pkgIntent)) {
            openAppInfoSettings(context)
        }
    }

    fun openDndSettings(context: Context) {
        if (!tryStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))) {
            openAppInfoSettings(context)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
            if (tryStart(context, intent)) return
        }
        openAppInfoSettings(context)
    }

    fun openBluetoothSettings(context: Context) {
        if (!tryStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) {
            openAppInfoSettings(context)
        }
    }

    fun openNotificationReaderSettings(context: Context) {
        OrbitDriveNotificationService.openSettings(context)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    fun openBatteryOptimizationSettings(context: Context) {
        if (isIgnoringBatteryOptimizations(context)) {
            runCatching {
                Toast.makeText(
                    context,
                    "Unrestricted battery is already ON.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            if (!tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
                openAppInfoSettings(context)
            }
            return
        }

        // Direct 1-tap system dialog (works now that REQUEST_IGNORE_BATTERY_OPTIMIZATIONS is in main manifest).
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        if (tryStart(context, directIntent)) {
            return
        }

        // Fallback for OEM ROMs (MIUI / ColorOS / OneUI / emulators) that block the direct popup.
        runCatching {
            Toast.makeText(
                context,
                "Choose OrbitDrive → Unrestricted / Don't optimize",
                Toast.LENGTH_LONG
            ).show()
        }
        if (tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            return
        }
        openAppInfoSettings(context)
    }

    fun openAppInfoSettings(context: Context) {
        tryStart(
            context,
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        )
    }

    /**
     * Opens App Info with a clear Android 13+ hint so sideload users can tap
     * `⋮ -> Allow restricted settings` before enabling Accessibility or Notification access.
     */
    fun openRestrictedSettingsShortcut(context: Context) {
        runCatching {
            Toast.makeText(
                context,
                "Android 13+: Tap ⋮ (top right) → Allow restricted settings",
                Toast.LENGTH_LONG
            ).show()
        }
        openAppInfoSettings(context)
    }

    fun buildSideloadReadinessReport(context: Context): SideloadReadinessReport {
        val perms = checkAll(context)
        val (enabledModules, availableModules) = ai.orbitdrive.agent.core.AutomationSettings.countEnabled(context)
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            return SideloadReadinessReport(
                isSideloadBuild = false,
                enabledModules = enabledModules,
                availableModules = availableModules,
                grantedPermissions = perms.grantedCount,
                totalPermissions = perms.totalAvailableCount,
                items = emptyList()
            )
        }
        val items = listOf(
            SideloadReadinessItem(
                key = "accessibility",
                label = "Accessibility Screen Control",
                ready = perms.screenControl,
                detail = if (perms.screenControl) "Connected — UI nodes & gestures active" else "Tap to enable OrbitDrive Screen Control"
            ),
            SideloadReadinessItem(
                key = "overlay",
                label = "Floating Overlay HUD",
                ready = perms.floatingHelper,
                detail = if (perms.floatingHelper) "Ready — Prismatic Cursor & Stop pill active" else "Tap to allow Display Over Other Apps"
            ),
            SideloadReadinessItem(
                key = "notification_listener",
                label = "Notification Listener",
                ready = perms.notificationReader,
                detail = if (perms.notificationReader) "Ready — reply & alert awareness active" else "Tap to enable Notification Access"
            ),
            SideloadReadinessItem(
                key = "battery",
                label = "Unrestricted Battery",
                ready = perms.batteryUnrestricted,
                detail = if (perms.batteryUnrestricted) "Unrestricted — background keep-alive active" else "Tap to prevent Android from pausing agent"
            ),
            SideloadReadinessItem(
                key = "restricted_settings",
                label = "Android 13+ Restricted Settings",
                ready = perms.screenControl || perms.notificationReader || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
                detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "App Info → ⋮ → Allow restricted settings"
                } else {
                    "Not required below Android 13"
                }
            )
        )
        return SideloadReadinessReport(
            isSideloadBuild = true,
            enabledModules = enabledModules,
            availableModules = availableModules,
            grantedPermissions = perms.grantedCount,
            totalPermissions = perms.totalAvailableCount,
            items = items
        )
    }
}

data class SideloadReadinessItem(
    val key: String,
    val label: String,
    val ready: Boolean,
    val detail: String
)

data class SideloadReadinessReport(
    val isSideloadBuild: Boolean,
    val enabledModules: Int,
    val availableModules: Int,
    val grantedPermissions: Int,
    val totalPermissions: Int,
    val items: List<SideloadReadinessItem>
) {
    val allReady: Boolean get() = isSideloadBuild && items.all { it.ready }
    val readyCount: Int get() = items.count { it.ready }
}

