package ai.orbitdrive.agent.ui

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.capabilities.SystemSettingsHub

/**
 * Compact 1-tap hardware, camera, navigation, and phone-mode controls panel.
 * All actions respect Android OS policies and Play-safe boundaries: system toggles open
 * official Android Settings Panels, while gesture/lock/screenshot actions report clearly
 * if Screen Control is not enabled on this build.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickDeviceControlsSection(
    context: Context,
    screenControlBuildEnabled: Boolean
) {
    val colors = MaterialTheme.colorScheme
    var statusNote by remember { mutableStateOf("") }

    fun runGlobal(action: String, okHint: String) {
        val svc = OrbitDriveAccessibilityService.instance
        if (!screenControlBuildEnabled || svc == null) {
            statusNote = "Enable Screen Control in a sideload build to run '$action' directly."
            return
        }
        val res = svc.performGlobal(action, null)
        statusNote = if (res.ok) okHint else res.detail
    }

    fun openCamera(facing: String?) {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            if (facing == "front") {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                putExtra("com.google.assistant.extra.USE_FRONT_CAMERA", true)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        statusNote = if (ok) {
            if (facing == "front") "Opened front camera." else "Opened camera."
        } else {
            "Could not open Camera on this device."
        }
    }

    fun runZoom(scale: Float, label: String) {
        val svc = OrbitDriveAccessibilityService.instance
        if (!screenControlBuildEnabled || svc == null) {
            statusNote = "Enable Screen Control in a sideload build to pinch-zoom any app."
            return
        }
        val (w, h) = OrbitDriveAccessibilityService.screenSize(context)
        val outcome = svc.pinchZoom(
            scale = scale,
            centerX = w / 2f,
            centerY = h / 2f,
            durationMs = 280L,
            expectedEpoch = null
        )
        statusNote = if (outcome.ok) label else outcome.detail
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_device_controls_panel"),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Quick device & mode controls",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )

            QuickControlGroupLabel("Audio & camera")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                QuickActionChip("Vol +", Icons.AutoMirrored.Rounded.VolumeUp, "qc_vol_up") {
                    statusNote = SystemSettingsHub.setVolume(context, "media", "up").detail
                }
                QuickActionChip("Vol -", Icons.AutoMirrored.Rounded.VolumeDown, "qc_vol_down") {
                    statusNote = SystemSettingsHub.setVolume(context, "media", "down").detail
                }
                QuickActionChip("Mute", Icons.AutoMirrored.Rounded.VolumeOff, "qc_vol_mute") {
                    statusNote = SystemSettingsHub.setVolume(context, "media", "mute").detail
                }
                QuickActionChip("Photo", Icons.Rounded.CameraAlt, "qc_photo") {
                    openCamera(null)
                }
                QuickActionChip("Selfie", Icons.Rounded.FlipCameraAndroid, "qc_flip_camera") {
                    openCamera("front")
                }
                QuickActionChip("Zoom +", Icons.Rounded.ZoomIn, "qc_zoom_in") {
                    runZoom(1.8f, "Zoomed in.")
                }
                QuickActionChip("Zoom -", Icons.Rounded.ZoomOut, "qc_zoom_out") {
                    runZoom(0.55f, "Zoomed out.")
                }
            }

            QuickControlGroupLabel("Screen & navigation")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                QuickActionChip("Home", Icons.Rounded.Home, "qc_home") {
                    runGlobal("home", "Returned to Home screen.")
                }
                QuickActionChip("Screenshot", Icons.Rounded.Screenshot, "qc_screenshot") {
                    runGlobal("take_screenshot", "Screenshot captured.")
                }
                QuickActionChip("Record", Icons.Rounded.Videocam, "qc_screen_record") {
                    val svc = OrbitDriveAccessibilityService.instance
                    if (!screenControlBuildEnabled || svc == null) {
                        statusNote = "Pull down Quick Settings and tap Screen record."
                    } else {
                        val res = svc.performGlobal("quick_settings", null)
                        statusNote = if (res.ok) "Opened Quick Settings — tap Screen record to confirm." else res.detail
                    }
                }
                QuickActionChip("Lock", Icons.Rounded.Lock, "qc_lock") {
                    runGlobal("lock_screen", "Screen locked.")
                }
                QuickActionChip("Torch", Icons.Rounded.FlashlightOn, "qc_torch") {
                    statusNote = SystemSettingsHub.setFlashlight(context, null).detail
                }
            }

            QuickControlGroupLabel("Phone modes")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                QuickActionChip("Wi-Fi", Icons.Rounded.Wifi, "qc_wifi") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "wifi").detail
                }
                QuickActionChip("Bluetooth", Icons.Rounded.Bluetooth, "qc_bluetooth") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "bluetooth").detail
                }
                QuickActionChip("Data", Icons.Rounded.SignalCellularAlt, "qc_data") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "internet").detail
                }
                QuickActionChip("Hotspot", Icons.Rounded.WifiTethering, "qc_hotspot") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "hotspot").detail
                }
                QuickActionChip("Airplane", Icons.Rounded.AirplanemodeActive, "qc_airplane") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "airplane").detail
                }
                QuickActionChip("DND", Icons.Rounded.DoNotDisturbOn, "qc_dnd") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "dnd").detail
                }
                QuickActionChip("Battery", Icons.Rounded.PowerSettingsNew, "qc_battery_saver") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "battery saver").detail
                }
                QuickActionChip("Display", Icons.Rounded.Brightness6, "qc_display") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "display").detail
                }
                QuickActionChip("Location", Icons.Rounded.LocationOn, "qc_location") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "location").detail
                }
                QuickActionChip("NFC", Icons.Rounded.Nfc, "qc_nfc") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "nfc").detail
                }
                QuickActionChip("VPN", Icons.Rounded.VpnKey, "qc_vpn") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "vpn").detail
                }
                QuickActionChip("Cast", Icons.Rounded.Cast, "qc_cast") {
                    statusNote = SystemSettingsHub.openSystemPanel(context, "cast").detail
                }
            }

            if (statusNote.isNotBlank()) {
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                    modifier = Modifier.testTag("quick_device_controls_status")
                )
            } else {
                Text(
                    text = if (screenControlBuildEnabled) {
                        "Voice & tap controls active. Phone calls always ask for confirmation before dialing."
                    } else {
                        "Play-safe mode: Volume, Torch, Camera & Settings panels work directly. Screen gestures/lock/screenshot require a Screen Control build."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuickControlGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = false,
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label
            )
        },
        label = { Text(label) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag)
    )
}
