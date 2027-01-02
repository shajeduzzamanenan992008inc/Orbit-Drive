package ai.orbitdrive.agent.capabilities

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.permissions.PermissionChecker
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard

enum class CapabilityStatus(val labelEn: String, val labelBn: String) {
    AVAILABLE("Available", "চালু আছে"),
    NEEDS_PERMISSION("Needs Permission", "পারমিশন দরকার"),
    NEEDS_USER_SETUP("Needs User Setup", "সেটআপ দরকার"),
    RESTRICTED_BY_ANDROID("Restricted by Android", "Android সীমাবদ্ধ"),
    UNSUPPORTED_HARDWARE("Unsupported Hardware", "হার্ডওয়্যার নেই"),
    TEMPORARILY_UNAVAILABLE("Temporarily Unavailable", "সাময়িক বন্ধ")
}

data class ModeACapabilityItem(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val status: CapabilityStatus,
    val reasonEn: String,
    val reasonBn: String,
    val settingsActionKey: String? = null,
    val requiresSideloadBuild: Boolean = false
)

data class ModeACapabilityReport(
    val isSideloadBuild: Boolean,
    val sdkInt: Int,
    val manufacturer: String,
    val items: List<ModeACapabilityItem>
) {
    val availableCount: Int get() = items.count { it.status == CapabilityStatus.AVAILABLE }
    val restrictedCount: Int get() = items.count { it.status == CapabilityStatus.RESTRICTED_BY_ANDROID }
    val needsActionCount: Int
        get() = items.count {
            it.status == CapabilityStatus.NEEDS_PERMISSION || it.status == CapabilityStatus.NEEDS_USER_SETUP
        }
}

/**
 * Truthful runtime Capability Registry & Android/OEM limitation matrix for Mode A (rootless).
 * Explicitly distinguishes user-grantable special access from OS-restricted capabilities so
 * the app never claims or implies unsupported control.
 */
object ModeACapabilityRegistry {

    fun isUsageAccessGranted(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun openUsageAccessSettings(context: Context): Boolean = runCatching {
        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun inspect(context: Context): ModeACapabilityReport {
        val perms = PermissionChecker.checkAll(context)
        val hw = DeviceHardwareHub.inspectAll(context)
        val usageGranted = isUsageAccessGranted(context)
        val sideload = BuildConfig.ENABLE_SCREEN_CONTROL

        val items = buildList {
            // ── Special Access / Sideload Automation ─────────────────────────────────
            add(
                ModeACapabilityItem(
                    id = "accessibility",
                    titleEn = "Accessibility UI Automation",
                    titleBn = "Accessibility UI অটোমেশন",
                    status = when {
                        !sideload -> CapabilityStatus.RESTRICTED_BY_ANDROID
                        perms.screenControl -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_USER_SETUP
                    },
                    reasonEn = if (!sideload) "Disabled in Play-Safe build; available only in Sideload APK."
                    else if (perms.screenControl) "Enabled for explicit user-commanded UI actions."
                    else "Enable OrbitDrive in Accessibility Settings (Android 13+: Allow restricted settings).",
                    reasonBn = if (!sideload) "Play-Safe বিল্ডে বন্ধ; শুধু Sideload APK-তে চালু।"
                    else if (perms.screenControl) "ইউজার কমান্ডে UI অ্যাকশনের জন্য চালু আছে।"
                    else "Accessibility Settings-এ OrbitDrive চালু করুন।",
                    settingsActionKey = if (sideload) "accessibility" else null,
                    requiresSideloadBuild = true
                )
            )
            add(
                ModeACapabilityItem(
                    id = "media_projection",
                    titleEn = "Screen Understanding (MediaProjection)",
                    titleBn = "স্ক্রিন দেখা (MediaProjection)",
                    status = if (!sideload) CapabilityStatus.RESTRICTED_BY_ANDROID else CapabilityStatus.NEEDS_USER_SETUP,
                    reasonEn = if (!sideload) "Disabled in Play-Safe build."
                    else "Requires explicit Android consent prompt per session; yields on FLAG_SECURE.",
                    reasonBn = if (!sideload) "Play-Safe বিল্ডে বন্ধ।"
                    else "প্রতি সেশনে Android কনসেন্ট প্রম্পট লাগে; FLAG_SECURE-এ থামে।",
                    requiresSideloadBuild = true
                )
            )
            add(
                ModeACapabilityItem(
                    id = "overlay",
                    titleEn = "Floating AI Pointer & HUD Overlay",
                    titleBn = "ফ্লোটিং AI পয়েন্টার ও HUD",
                    status = when {
                        !sideload -> CapabilityStatus.RESTRICTED_BY_ANDROID
                        perms.floatingHelper -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_USER_SETUP
                    },
                    reasonEn = if (!sideload) "Disabled in Play-Safe build."
                    else if (perms.floatingHelper) "Overlay permission granted — Working pointer active."
                    else "Grant 'Display over other apps' to show the live pointer and Stop pill.",
                    reasonBn = if (!sideload) "Play-Safe বিল্ডে বন্ধ।"
                    else if (perms.floatingHelper) "ওভারলে চালু — Working পয়েন্টার প্রস্তুত।"
                    else "'Display over other apps' অনুমতি দিন।",
                    settingsActionKey = if (sideload) "overlay" else null,
                    requiresSideloadBuild = true
                )
            )
            add(
                ModeACapabilityItem(
                    id = "notifications",
                    titleEn = "Notification Access",
                    titleBn = "নোটিফিকেশন রিডার",
                    status = when {
                        !sideload -> CapabilityStatus.RESTRICTED_BY_ANDROID
                        perms.notificationReader -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_USER_SETUP
                    },
                    reasonEn = if (!sideload) "Disabled in Play-Safe build."
                    else if (perms.notificationReader) "Enabled — OTP/auth secrets redacted automatically."
                    else "Grant Notification Access in system settings to summarize/reply to notifications.",
                    reasonBn = if (!sideload) "Play-Safe বিল্ডে বন্ধ।"
                    else if (perms.notificationReader) "চালু আছে — OTP/পাসওয়ার্ড স্বয়ংক্রিয়ভাবে গোপন থাকে।"
                    else "সিস্টেম সেটিংস থেকে Notification Access দিন।",
                    settingsActionKey = if (sideload) "notification_listener" else null,
                    requiresSideloadBuild = true
                )
            )
            add(
                ModeACapabilityItem(
                    id = "usage_access",
                    titleEn = "Foreground App & Usage Stats",
                    titleBn = "অ্যাপ ব্যবহারের তথ্য (Usage Access)",
                    status = if (usageGranted) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_USER_SETUP,
                    reasonEn = if (usageGranted) "Usage Access granted via AppOps."
                    else "Grant Usage Access in Android Settings to inspect foreground app and usage stats.",
                    reasonBn = if (usageGranted) "Usage Access চালু আছে।"
                    else "অ্যাপ ব্যবহার ও ফোরগ্রাউন্ড জানতে Usage Access দিন।",
                    settingsActionKey = "usage_access"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "battery_opt",
                    titleEn = "Battery Optimization Exemption",
                    titleBn = "ব্যাটারি অপটিমাইজেশন ছাড়",
                    status = if (perms.batteryUnrestricted) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_USER_SETUP,
                    reasonEn = if (perms.batteryUnrestricted) "Unrestricted background mode enabled (OEM limits may still apply)."
                    else "Optional: exempt from Doze/standby if background tasks get killed.",
                    reasonBn = if (perms.batteryUnrestricted) "আনরেস্ট্রিক্টেড মোড চালু আছে।"
                    else "ঐচ্ছিক: ব্যাকগ্রাউন্ড টাস্ক স্থিতিশীল রাখতে ছাড় দিন।",
                    settingsActionKey = "battery"
                )
            )

            // ── Core Runtime Permissions ──────────────────────────────────────────────
            add(
                ModeACapabilityItem(
                    id = "microphone",
                    titleEn = "Microphone & Voice Assistant",
                    titleBn = "মাইক্রোফোন ও ভয়েস অ্যাসিস্ট্যান্ট",
                    status = when {
                        !hw.hasMicrophone -> CapabilityStatus.UNSUPPORTED_HARDWARE
                        perms.microphone -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_PERMISSION
                    },
                    reasonEn = if (perms.microphone) "Available during disclosed foreground voice sessions."
                    else "Grant RECORD_AUDIO to enable Bangla/English voice commands.",
                    reasonBn = if (perms.microphone) "ভয়েস সেশনে ব্যবহারের জন্য প্রস্তুত।"
                    else "ভয়েস কমান্ডের জন্য মাইক্রোফোন অনুমতি দিন।"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "camera",
                    titleEn = "Camera Capture",
                    titleBn = "ক্যামেরা ক্যাপচার",
                    status = when {
                        !hw.hasCamera -> CapabilityStatus.UNSUPPORTED_HARDWARE
                        perms.camera -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_PERMISSION
                    },
                    reasonEn = if (perms.camera) "Camera ready for user-initiated capture."
                    else "Grant CAMERA only when capturing photos/video.",
                    reasonBn = if (perms.camera) "ছবি/ভিডিওর জন্য প্রস্তুত।"
                    else "ছবি তোলার সময় CAMERA অনুমতি দিন।"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "location",
                    titleEn = "Location (Foreground)",
                    titleBn = "লোকেশন (ফোরগ্রাউন্ড)",
                    status = if (perms.coarseLocation) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_PERMISSION,
                    reasonEn = if (perms.coarseLocation) "Location access granted."
                    else "Grant approximate/precise location only for maps/location tasks.",
                    reasonBn = if (perms.coarseLocation) "লোকেশন অনুমতি চালু আছে।"
                    else "ম্যাপ বা লোকেশন কাজের জন্য অনুমতি দিন।"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "contacts_calls_sms",
                    titleEn = "Contacts, Dialer & SMS",
                    titleBn = "কন্টাক্টস, কল ও SMS",
                    status = when {
                        !sideload -> CapabilityStatus.AVAILABLE
                        perms.contacts && perms.callPhone && perms.sendSms -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_PERMISSION
                    },
                    reasonEn = if (!sideload) "Play-Safe mode uses ACTION_DIAL & ACTION_SENDTO (user reviews & sends)."
                    else "Direct calls/SMS require permission + confirmation; ACTION_DIAL/SENDTO fallback always available.",
                    reasonBn = if (!sideload) "Play-Safe মোডে ACTION_DIAL ও ACTION_SENDTO ব্যবহৃত হয়।"
                    else "সরাসরি কল/SMS-এ অনুমতি ও কনফার্মেশন লাগে; না থাকলে ডায়ালার/SMS অ্যাপ খোলে।"
                )
            )

            // ── Hardware ─────────────────────────────────────────────────────────────
            add(
                ModeACapabilityItem(
                    id = "flashlight",
                    titleEn = "Hardware Flashlight",
                    titleBn = "ফ্ল্যাশলাইট",
                    status = if (hw.hasFlashlight) CapabilityStatus.AVAILABLE else CapabilityStatus.UNSUPPORTED_HARDWARE,
                    reasonEn = if (hw.hasFlashlight) "Direct CameraManager torch toggle supported." else "No camera flash hardware.",
                    reasonBn = if (hw.hasFlashlight) "সরাসরি ফ্ল্যাশলাইট চালু/বন্ধ করা যায়।" else "ফ্ল্যাশলাইট হার্ডওয়্যার নেই।"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "vibrator",
                    titleEn = "Haptic / Vibration",
                    titleBn = "ভাইব্রেশন ফিডব্যাক",
                    status = if (hw.hasVibrator) CapabilityStatus.AVAILABLE else CapabilityStatus.UNSUPPORTED_HARDWARE,
                    reasonEn = if (hw.hasVibrator) "Public Vibrator API ready." else "No vibration motor detected.",
                    reasonBn = if (hw.hasVibrator) "ভাইব্রেশন চালু আছে।" else "ভাইব্রেটর নেই।"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "nfc",
                    titleEn = "NFC Reader",
                    titleBn = "NFC রিডার",
                    status = when {
                        !hw.nfc.hardwareSupported -> CapabilityStatus.UNSUPPORTED_HARDWARE
                        hw.nfc.enabled -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_USER_SETUP
                    },
                    reasonEn = when {
                        !hw.nfc.hardwareSupported -> "Device has no NFC chip."
                        hw.nfc.enabled -> "NFC enabled for foreground reader/tag flows."
                        else -> "Turn on NFC in system settings."
                    },
                    reasonBn = when {
                        !hw.nfc.hardwareSupported -> "ডিভাইসে NFC নেই।"
                        hw.nfc.enabled -> "NFC চালু আছে।"
                        else -> "সেটিংস থেকে NFC চালু করুন।"
                    }
                )
            )
            add(
                ModeACapabilityItem(
                    id = "bluetooth",
                    titleEn = "Bluetooth Connectivity",
                    titleBn = "ব্লুটুথ কানেক্টিভিটি",
                    status = when {
                        !hw.hasBluetooth -> CapabilityStatus.UNSUPPORTED_HARDWARE
                        perms.bluetoothConnect -> CapabilityStatus.AVAILABLE
                        else -> CapabilityStatus.NEEDS_PERMISSION
                    },
                    reasonEn = if (perms.bluetoothConnect) "BLUETOOTH_CONNECT granted for user-authorized pairing."
                    else "Grant BLUETOOTH_CONNECT to interact with paired devices.",
                    reasonBn = if (perms.bluetoothConnect) "ব্লুটুথ অনুমতি চালু আছে।"
                    else "পেয়ার্ড ডিভাইসের জন্য ব্লুটুথ অনুমতি দিন।",
                    settingsActionKey = "bluetooth"
                )
            )
            add(
                ModeACapabilityItem(
                    id = "storage_saf",
                    titleEn = "Files & Storage (SAF / MediaStore)",
                    titleBn = "ফাইল ও স্টোরেজ (SAF)",
                    status = CapabilityStatus.AVAILABLE,
                    reasonEn = "User-picked URIs via Storage Access Framework & MediaStore (scoped storage compliant).",
                    reasonBn = "SAF পিকারের মাধ্যমে নিরাপদ ফাইল অ্যাক্সেস।"
                )
            )

            // ── Explicitly Restricted by Android (Rootless Mode A Reality) ───────────
            addAll(restrictedByAndroidItems())
        }

        return ModeACapabilityReport(
            isSideloadBuild = sideload,
            sdkInt = hw.sdkInt,
            manufacturer = hw.manufacturer,
            items = items
        )
    }

    fun restrictedByAndroidItems(): List<ModeACapabilityItem> = listOf(
        ModeACapabilityItem(
            id = "restrict_toggles",
            titleEn = "Silent Wi-Fi / GPS / Airplane Toggle",
            titleBn = "নীরব Wi-Fi / GPS / Airplane টগল",
            status = CapabilityStatus.RESTRICTED_BY_ANDROID,
            reasonEn = "Blocked for ordinary rootless APKs on modern Android. OrbitDrive opens official Settings panels instead.",
            reasonBn = "নতুন Android-এ সাধারণ অ্যাপ নীরবে টগল করতে পারে না; OrbitDrive অফিশিয়াল সেটিংস প্যানেল খোলে।",
            settingsActionKey = "internet_panel"
        ),
        ModeACapabilityItem(
            id = "restrict_credentials",
            titleEn = "Lock-Screen, Biometrics & Secrets Bypass",
            titleBn = "লক-স্ক্রিন ও পাসওয়ার্ড বাইপাস",
            status = CapabilityStatus.RESTRICTED_BY_ANDROID,
            reasonEn = "Strictly prohibited by Android security & SafetyFloorAndTaintGuard (never reads OTPs, PINs, or FLAG_SECURE).",
            reasonBn = "Android নিরাপত্তা ও SafetyFloor অনুযায়ী সম্পূর্ণ নিষিদ্ধ (OTP/PIN/FLAG_SECURE পড়া হয় না)।"
        ),
        ModeACapabilityItem(
            id = "restrict_system_root",
            titleEn = "Kernel / Firmware / Play Protect / Silent Grants",
            titleBn = "কার্নেল / ফার্মওয়্যার / সাইলেন্ট পারমিশন",
            status = CapabilityStatus.RESTRICTED_BY_ANDROID,
            reasonEn = "Unavailable without root/system privileges. Silent app install/uninstall & arbitrary settings writes are blocked.",
            reasonBn = "রুট ছাড়া সম্ভব নয়। সাইলেন্ট ইনস্টল/আনইনস্টল বা সিস্টেম সেটিংস বদলানো যায় না।"
        ),
        ModeACapabilityItem(
            id = "restrict_private_data",
            titleEn = "Other Apps' Private Databases & Traffic",
            titleBn = "অন্য অ্যাপের প্রাইভেট ডেটা ও ট্রাফিক",
            status = CapabilityStatus.RESTRICTED_BY_ANDROID,
            reasonEn = "Sandboxed by Android SELinux. Only user-visible Accessibility nodes & explicit consent flows are used.",
            reasonBn = "Android স্যান্ডবক্সে সুরক্ষিত। শুধু দৃশ্যমান UI ও ইউজার কনসেন্ট ব্যবহার হয়।"
        )
    )
}
