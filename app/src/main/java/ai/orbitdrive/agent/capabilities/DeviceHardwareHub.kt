package ai.orbitdrive.agent.capabilities

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.os.VibrationEffect

data class BatterySnapshot(
    val levelPercent: Int,
    val isCharging: Boolean,
    val pluggedSource: String,
    val temperatureCelsius: Float,
    val healthLabel: String
)

data class NfcSnapshot(
    val hardwareSupported: Boolean,
    val enabled: Boolean
)

data class SensorSummary(
    val type: Int,
    val name: String,
    val available: Boolean
)

data class DeviceHardwareDiagnostics(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val hasCamera: Boolean,
    val hasMicrophone: Boolean,
    val hasFlashlight: Boolean,
    val hasVibrator: Boolean,
    val hasBluetooth: Boolean,
    val nfc: NfcSnapshot,
    val battery: BatterySnapshot,
    val sensors: List<SensorSummary>,
    val oemGuidanceEn: String,
    val oemGuidanceBn: String
)

/**
 * Real consumer-Android hardware, battery, NFC, vibrator, and sensor diagnostics hub
 * using strictly public Android APIs (zero root / hidden APIs).
 */
object DeviceHardwareHub {

    fun hasVibrator(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.hasVibrator() == true
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.hasVibrator() == true
        }
    }.getOrDefault(false)

    fun vibratePulse(context: Context, durationMs: Long = 60L): Boolean {
        val safeDur = durationMs.coerceIn(15L, 500L)
        return runCatching {
            val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vib == null || !vib.hasVibrator()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(safeDur, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(safeDur)
            }
            true
        }.getOrDefault(false)
    }

    fun inspectNfc(context: Context): NfcSnapshot = runCatching {
        val adapter = NfcAdapter.getDefaultAdapter(context)
        if (adapter == null) NfcSnapshot(false, false)
        else NfcSnapshot(true, adapter.isEnabled)
    }.getOrDefault(NfcSnapshot(false, false))

    fun hasFlashlight(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        cm.cameraIdList.any { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrDefault(false)

    fun inspectBattery(context: Context): BatterySnapshot = runCatching {
        val intent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = when (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        BatterySnapshot(pct, charging, plugged, tempTenths / 10f, health)
    }.getOrDefault(BatterySnapshot(-1, false, "Unknown", 0f, "Unknown"))

    fun inspectSensors(context: Context): List<SensorSummary> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        val probes = listOf(
            Sensor.TYPE_ACCELEROMETER to "Accelerometer",
            Sensor.TYPE_GYROSCOPE to "Gyroscope",
            Sensor.TYPE_MAGNETIC_FIELD to "Magnetometer",
            Sensor.TYPE_LIGHT to "Light",
            Sensor.TYPE_PROXIMITY to "Proximity",
            Sensor.TYPE_PRESSURE to "Barometer",
            Sensor.TYPE_STEP_COUNTER to "Step Counter"
        )
        return probes.map { (type, label) ->
            SensorSummary(type, label, sm.getDefaultSensor(type) != null)
        }
    }

    fun resolveOemGuidance(manufacturer: String, sdkInt: Int): Pair<String, String> {
        val m = manufacturer.trim().lowercase()
        val api13TipEn = if (sdkInt >= 33) " Android 13+: App Info -> More (⋮) -> Allow restricted settings if Accessibility is greyed out." else ""
        val api13TipBn = if (sdkInt >= 33) " Android 13+: Accessibility বন্ধ দেখালে App Info -> More (⋮) -> Allow restricted settings চালু করুন।" else ""
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> (
                "MIUI/HyperOS: enable Autostart and set Battery Saver to 'No restrictions' for reliable Accessibility/Overlay.$api13TipEn" to
                    "MIUI/HyperOS: Autostart চালু করুন এবং Battery Saver 'No restrictions' করুন।$api13TipBn"
                )
            m.contains("samsung") -> (
                "One UI: add OrbitDrive to 'Never sleeping apps' under Device Care -> Battery.$api13TipEn" to
                    "One UI: Device Care -> Battery -> 'Never sleeping apps'-এ OrbitDrive যোগ করুন।$api13TipBn"
                )
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> (
                "ColorOS/OxygenOS: enable Auto-launch & Allow background activity under App Info -> Battery.$api13TipEn" to
                    "ColorOS/OxygenOS: App Info -> Battery থেকে Auto-launch ও Background activity চালু করুন।$api13TipBn"
                )
            m.contains("vivo") || m.contains("iqoo") -> (
                "FuntouchOS: allow High background power consumption and Autostart for Accessibility stability.$api13TipEn" to
                    "FuntouchOS: High background power ও Autostart চালু রাখুন।$api13TipBn"
                )
            else -> (
                "Standard Android: disable battery optimization if background tasks stop during Doze.$api13TipEn" to
                    "স্ট্যান্ডার্ড Android: Doze-এ বন্ধ হলে Battery Optimization বন্ধ করুন।$api13TipBn"
                )
        }
    }

    fun inspectAll(context: Context): DeviceHardwareDiagnostics {
        val pm = context.packageManager
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val (oemEn, oemBn) = resolveOemGuidance(manufacturer, Build.VERSION.SDK_INT)
        return DeviceHardwareDiagnostics(
            manufacturer = manufacturer,
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH.orEmpty() else "",
            hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY),
            hasMicrophone = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE),
            hasFlashlight = hasFlashlight(context),
            hasVibrator = hasVibrator(context),
            hasBluetooth = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH),
            nfc = inspectNfc(context),
            battery = inspectBattery(context),
            sensors = inspectSensors(context),
            oemGuidanceEn = oemEn,
            oemGuidanceBn = oemBn
        )
    }
}
