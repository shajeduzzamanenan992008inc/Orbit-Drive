package ai.orbitdrive.agent.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.capabilities.AppControlHub
import ai.orbitdrive.agent.capabilities.AppFilterMode
import ai.orbitdrive.agent.capabilities.CapabilityStatus
import ai.orbitdrive.agent.capabilities.DeviceHardwareHub
import ai.orbitdrive.agent.capabilities.ModeACapabilityRegistry
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.core.AgentMode
import ai.orbitdrive.agent.permissions.PermissionChecker
import ai.orbitdrive.agent.security.AuditCategory
import ai.orbitdrive.agent.security.AuditOutcome
import ai.orbitdrive.agent.security.ModeAAuditLog
import ai.orbitdrive.agent.service.McpState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CapabilityFilter(val label: String, val tag: String) {
    ALL("All", "modea_filter_all"),
    AVAILABLE("Available", "modea_filter_available"),
    SETUP("Setup", "modea_filter_setup"),
    RESTRICTED("Restricted", "modea_filter_restricted")
}

private fun openModeASettingsShortcut(context: Context, key: String): Boolean = when (key) {
    "accessibility" -> {
        PermissionChecker.openAccessibilitySettings(context)
        true
    }
    "overlay" -> {
        PermissionChecker.openOverlaySettings(context)
        true
    }
    "notification_listener" -> {
        PermissionChecker.openNotificationReaderSettings(context)
        true
    }
    "usage_access" -> ModeACapabilityRegistry.openUsageAccessSettings(context)
    "battery" -> {
        PermissionChecker.openBatteryOptimizationSettings(context)
        true
    }
    "bluetooth" -> {
        PermissionChecker.openBluetoothSettings(context)
        true
    }
    "internet_panel" -> runCatching {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        } else {
            Settings.ACTION_WIFI_SETTINGS
        }
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
    else -> false
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val hrs = mins / 60L
    return if (hrs > 0) "${hrs}h ${mins % 60L}m" else "${mins}m"
}

@Composable
fun ModeADashboardSection(
    context: Context,
    modifier: Modifier = Modifier
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    var capFilter by remember { mutableStateOf(CapabilityFilter.ALL) }
    var statusBanner by remember { mutableStateOf("") }
    var showApps by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf(AppFilterMode.ALL) }
    var showAudit by remember { mutableStateOf(false) }

    val hw = remember(refreshTick) { DeviceHardwareHub.inspectAll(context) }
    val report = remember(refreshTick) { ModeACapabilityRegistry.inspect(context) }
    val usageGranted = remember(refreshTick) { ModeACapabilityRegistry.isUsageAccessGranted(context) }
    val usageSummary = remember(refreshTick, usageGranted) {
        if (usageGranted) AppControlHub.getTodayUsageStats(context, limit = 5) else emptyList()
    }
    val allApps = remember(refreshTick, showApps) {
        if (showApps) AppControlHub.listLauncherApps(context) else emptyList()
    }
    var favorites by remember(refreshTick) { mutableStateOf(AppControlHub.getFavorites(context)) }
    val filteredApps = remember(allApps, appQuery, appFilter, favorites) {
        AppControlHub.filterApps(allApps, appQuery, appFilter, favorites).take(15)
    }
    val auditEntries = remember(refreshTick, showAudit) {
        ModeAAuditLog.entries(context).take(20)
    }
    val filteredCaps = remember(report, capFilter) {
        when (capFilter) {
            CapabilityFilter.ALL -> report.items
            CapabilityFilter.AVAILABLE -> report.items.filter { it.status == CapabilityStatus.AVAILABLE }
            CapabilityFilter.SETUP -> report.items.filter {
                it.status == CapabilityStatus.NEEDS_PERMISSION || it.status == CapabilityStatus.NEEDS_USER_SETUP
            }
            CapabilityFilter.RESTRICTED -> report.items.filter {
                it.status == CapabilityStatus.RESTRICTED_BY_ANDROID || it.status == CapabilityStatus.UNSUPPORTED_HARDWARE
            }
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("modea_dashboard_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Mode A Capability & Control Center",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${report.availableCount} available · ${report.needsActionCount} setup · ${report.restrictedCount} Android-restricted",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { refreshTick++ },
                    modifier = Modifier.testTag("modea_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh capabilities"
                    )
                }
            }

            // Global Emergency Stop
            Button(
                onClick = {
                    AndroidComputerUseEngine.triggerUserTakeover("Emergency Stop pressed by user.")
                    McpState.clearCursor()
                    McpState.setMode(AgentMode.PAUSE)
                    ModeAAuditLog.record(
                        category = AuditCategory.EMERGENCY_STOP,
                        action = "emergency_stop",
                        outcome = AuditOutcome.STOPPED,
                        detail = "All automation paused and floating pointer cleared by user.",
                        context = context
                    )
                    statusBanner = "Emergency Stop activated — automation paused and pointer cleared."
                    refreshTick++
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("modea_emergency_stop_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Emergency Stop — Pause All Control")
            }

            if (statusBanner.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Device / Android / OEM Guidance Banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("modea_device_oem_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${hw.manufacturer.replaceFirstChar { it.uppercase() }} ${hw.model} · Android ${hw.androidRelease} (API ${hw.sdkInt})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = hw.oemGuidanceEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = hw.oemGuidanceBn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Capability Status Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CapabilityFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = capFilter == filter,
                        onClick = { capFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag(filter.tag)
                    )
                }
            }

            // Capability Items List
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredCaps.forEach { item ->
                    val statusTint = when (item.status) {
                        CapabilityStatus.AVAILABLE -> MaterialTheme.colorScheme.primary
                        CapabilityStatus.NEEDS_PERMISSION, CapabilityStatus.NEEDS_USER_SETUP -> MaterialTheme.colorScheme.tertiary
                        CapabilityStatus.RESTRICTED_BY_ANDROID, CapabilityStatus.UNSUPPORTED_HARDWARE -> MaterialTheme.colorScheme.error
                        CapabilityStatus.TEMPORARILY_UNAVAILABLE -> MaterialTheme.colorScheme.outline
                    }
                    val statusIcon = when (item.status) {
                        CapabilityStatus.AVAILABLE -> Icons.Rounded.CheckCircle
                        CapabilityStatus.NEEDS_PERMISSION, CapabilityStatus.NEEDS_USER_SETUP -> Icons.Rounded.Warning
                        else -> Icons.Rounded.Block
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("modea_cap_${item.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = statusIcon,
                                        contentDescription = item.status.labelEn,
                                        tint = statusTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = item.titleEn,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = item.status.labelEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusTint
                                )
                            }
                            Text(
                                text = item.reasonEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = item.reasonBn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            item.settingsActionKey?.let { key ->
                                if (item.status != CapabilityStatus.AVAILABLE || key == "internet_panel") {
                                    TextButton(
                                        onClick = {
                                            val ok = openModeASettingsShortcut(context, key)
                                            ModeAAuditLog.record(
                                                category = AuditCategory.SETTINGS,
                                                action = "open_settings_$key",
                                                outcome = if (ok) AuditOutcome.ALLOWED else AuditOutcome.FAILED,
                                                detail = "Opened Settings shortcut for ${item.titleEn}",
                                                context = context
                                            )
                                            refreshTick++
                                        },
                                        modifier = Modifier.testTag("modea_cap_action_${item.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open Settings")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Hardware Quick Check
            Text(
                text = "Hardware Diagnostics",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            val sensorCount = hw.sensors.count { it.available }
            Text(
                text = "Battery: ${if (hw.battery.levelPercent >= 0) "${hw.battery.levelPercent}%" else "—"} (${hw.battery.pluggedSource}, ${hw.battery.temperatureCelsius}°C, ${hw.battery.healthLabel}) · NFC: ${if (!hw.nfc.hardwareSupported) "None" else if (hw.nfc.enabled) "ON" else "OFF"} · Flash: ${if (hw.hasFlashlight) "Yes" else "No"} · Sensors: $sensorCount/${hw.sensors.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    val ok = DeviceHardwareHub.vibratePulse(context, 70L)
                    ModeAAuditLog.record(
                        category = AuditCategory.HARDWARE,
                        action = "test_vibrate",
                        outcome = if (ok) AuditOutcome.ALLOWED else AuditOutcome.FAILED,
                        detail = if (ok) "Triggered 70ms haptic pulse." else "Vibrator unavailable.",
                        context = context
                    )
                    statusBanner = if (ok) "Vibration pulse triggered." else "Vibrator unavailable on this device."
                    refreshTick++
                },
                modifier = Modifier.testTag("modea_test_vibrate_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Test Vibrate")
            }

            HorizontalDivider()

            // App Control & Usage Launcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "App Control & Usage",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = { showApps = !showApps },
                    modifier = Modifier.testTag("modea_toggle_apps_btn")
                ) {
                    Text(if (showApps) "Hide" else "Browse Apps")
                }
            }

            if (usageGranted && usageSummary.isNotEmpty()) {
                Text(
                    text = "Today's Top Usage: " + usageSummary.joinToString(" · ") {
                        "${it.packageName.substringAfterLast('.')} (${formatDurationMs(it.totalTimeForegroundMs)})"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!usageGranted) {
                OutlinedButton(
                    onClick = {
                        ModeACapabilityRegistry.openUsageAccessSettings(context)
                        ModeAAuditLog.record(
                            category = AuditCategory.PERMISSION,
                            action = "open_usage_access",
                            outcome = AuditOutcome.ALLOWED,
                            detail = "Opened Usage Access settings",
                            context = context
                        )
                    },
                    modifier = Modifier.testTag("modea_usage_access_btn")
                ) {
                    Text("Enable Usage Access for Foreground Stats")
                }
            }

            if (showApps) {
                OutlinedTextField(
                    value = appQuery,
                    onValueChange = { appQuery = it },
                    label = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("modea_app_search_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppFilterMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appFilter == mode,
                            onClick = { appFilter = mode },
                            label = { Text(mode.labelEn) },
                            modifier = Modifier.testTag("modea_app_filter_${mode.name.lowercase(Locale.US)}")
                        )
                    }
                }
                filteredApps.forEach { app ->
                    val isFav = app.packageName in favorites
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${app.packageName} · v${app.versionName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { favorites = AppControlHub.toggleFavorite(context, app.packageName) },
                                modifier = Modifier.testTag("modea_app_fav_${app.packageName}")
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = if (isFav) "Remove favorite" else "Add favorite"
                                )
                            }
                            IconButton(
                                onClick = { AppControlHub.openAppInfo(context, app.packageName) },
                                modifier = Modifier.testTag("modea_app_info_${app.packageName}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "Open App Info for ${app.label}"
                                )
                            }
                            IconButton(
                                onClick = { AppControlHub.launchApp(context, app.packageName) },
                                modifier = Modifier.testTag("modea_app_launch_${app.packageName}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Launch ${app.label}"
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Auditable Activity Log
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Redacted Activity Log (${auditEntries.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row {
                    if (showAudit && auditEntries.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                ModeAAuditLog.clear(context)
                                statusBanner = "Activity log cleared."
                                refreshTick++
                            },
                            modifier = Modifier.testTag("modea_clear_audit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Clear activity log"
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            showAudit = !showAudit
                            refreshTick++
                        },
                        modifier = Modifier.testTag("modea_toggle_audit_btn")
                    ) {
                        Text(if (showAudit) "Hide" else "View")
                    }
                }
            }

            if (showAudit) {
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                if (auditEntries.isEmpty()) {
                    Text(
                        text = "No actions recorded yet. Secrets, OTPs, and raw screens are never logged.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        auditEntries.forEach { entry ->
                            Text(
                                text = "[${fmt.format(Date(entry.timestampMs))}] ${entry.category}/${entry.outcome} · ${entry.action}: ${entry.detail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
