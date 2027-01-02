package ai.orbitdrive.agent.core

import android.content.Context
import android.content.SharedPreferences
import ai.orbitdrive.agent.BuildConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class AutomationCategory(val label: String) {
    SMART_AI("Smart AI"),
    VOICE_MEDIA("Voice & Media"),
    PRODUCTIVITY("Productivity"),
    DEVICE_TOOLS("Device Tools"),
    SYSTEM_CONTROL("OS Control")
}

/**
 * Single source of truth for per-feature opt-in automation toggles and timing settings.
 *
 * Google Play compliance:
 * - The 8 OS-restricted autonomous modules (`requiresScreenControlBuild = true`) require
 *   `BuildConfig.ENABLE_SCREEN_CONTROL == true` (opt-in Sideload Automation Edition). On default
 *   Play-Safe builds they evaluate to unavailable & disabled so zero restricted permissions leak.
 * - The 20 Play-Safe smart, voice, productivity, and device-tool modules
 *   (`requiresScreenControlBuild = false`) work immediately in ALL builds with zero restricted
 *   permissions and can be toggled individually or via Enable All / Disable All.
 */
enum class AutomationFeature(
    val key: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val playSafeFallback: String,
    val category: AutomationCategory,
    val requiresScreenControlBuild: Boolean = false
) {
    // ── 8 OS-level restricted modules (unlocked in Sideload Automation Edition) ──
    SCREEN_CONTROL(
        key = "screen_control",
        label = "Screen Reading & Tapping",
        shortLabel = "Screen Tap",
        subtitle = "Read UI tree, OCR, tap, long-press, double-tap, pinch zoom, type & paste",
        playSafeFallback = "Use in-app photo/text sharing & OCR on selected images",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    AUTO_SCROLL(
        key = "auto_scroll",
        label = "Automatic Scrolling",
        shortLabel = "Auto-Scroll",
        subtitle = "Hands-free continuous scrolling (up/down/left/right) with instant touch takeover",
        playSafeFallback = "Manual scrolling inside apps",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    REELS_AUTOMATION(
        key = "reels_automation",
        label = "Instagram Reels & Shorts Pilot",
        shortLabel = "Reels Pilot",
        subtitle = "Auto-advance Reels, Shorts, TikTok & Facebook Reels when playback ends",
        playSafeFallback = "Opens Reels / Shorts / TikTok directly for manual viewing",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    MESSENGER_AUTOMATION(
        key = "messenger_automation",
        label = "Messenger & Social Chat Automation",
        shortLabel = "Social Chat",
        subtitle = "Open Messenger, WhatsApp, Instagram DM & Telegram chats, read DMs & draft/send",
        playSafeFallback = "Opens pre-filled WhatsApp/share drafts so you tap Send",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    NOTIFICATION_REPLIES(
        key = "notification_replies",
        label = "Notification Reading & Replies",
        shortLabel = "Notif Replies",
        subtitle = "Read/summarize unread alerts, clear dismissible alerts & reply inline via RemoteInput",
        playSafeFallback = "Shows OrbitDrive's own ongoing call/connection status only",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    FLOATING_OVERLAY_HUD(
        key = "floating_overlay_hud",
        label = "Floating Companion HUD",
        shortLabel = "Floating HUD",
        subtitle = "Floating animated robot icon over other apps with quick-action drawer & Stop pill",
        playSafeFallback = "Uses Picture-in-Picture window during active live calls",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    DIRECT_CALLS_SMS(
        key = "direct_calls_sms",
        label = "Direct Calls & SMS",
        shortLabel = "Calls & SMS",
        subtitle = "Confirmed direct calling, speakerphone option & direct SMS send",
        playSafeFallback = "Pre-fills Dialer (ACTION_DIAL) and Messages (smsto:) with saved aliases",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),
    AUTO_SKIP_ADS(
        key = "auto_skip_ads",
        label = "Automatic Ad Skipping",
        shortLabel = "Skip Ads",
        subtitle = "Auto-tap safe Skip / Skip Ad / promo dismiss buttons in YouTube & media apps",
        playSafeFallback = "Unavailable in Play-Safe mode (no Accessibility permission)",
        category = AutomationCategory.SYSTEM_CONTROL,
        requiresScreenControlBuild = true
    ),

    // ── 20 Play-Safe Smart, Voice, Productivity & Device Modules (enabled in ALL builds!) ──
    EARLY_PARTIAL_ACTIONS(
        key = "early_partial_actions",
        label = "Early Partial Speech Actions",
        shortLabel = "Early Speech",
        subtitle = "Safely launch reversible app intents while you are still speaking",
        playSafeFallback = "Active in-app during live voice commands",
        category = AutomationCategory.SMART_AI
    ),
    LIVE_MID_CORRECTION(
        key = "live_mid_correction",
        label = "Mid-Utterance Correction",
        shortLabel = "Live Redirect",
        subtitle = "Cancel obsolete steps immediately when you change your mind mid-sentence",
        playSafeFallback = "Active in-app during voice & chat planning",
        category = AutomationCategory.SMART_AI
    ),
    CONTEXT_MEMORY_SYNC(
        key = "context_memory_sync",
        label = "Cross-Session Memory Sync",
        shortLabel = "Memory Sync",
        subtitle = "Recall preferences, habits, and pinned vault notes across sessions",
        playSafeFallback = "Stored locally with one-tap full memory reset",
        category = AutomationCategory.SMART_AI
    ),
    SECRET_REDACTION_GUARD(
        key = "secret_redaction_guard",
        label = "Auto Secret & OTP Redaction",
        shortLabel = "Secret Guard",
        subtitle = "Automatically strip API keys, tokens, and secrets from saved logs & tasks",
        playSafeFallback = "Always active inside local persistence stores",
        category = AutomationCategory.SMART_AI
    ),
    SMART_SAFETY_CONFIRM(
        key = "smart_safety_confirm",
        label = "Smart Confirmation Gate",
        shortLabel = "Safety Gate",
        subtitle = "Require explicit confirmation before calls, SMS, or sensitive actions",
        playSafeFallback = "Protects every user-initiated call and message draft",
        category = AutomationCategory.SMART_AI
    ),
    BILINGUAL_BN_EN_PARSER(
        key = "bilingual_bn_en_parser",
        label = "Bangla + English Intent Engine",
        shortLabel = "BN+EN Parser",
        subtitle = "Understand mixed Bangla, Banglish, and English voice/text commands natively",
        playSafeFallback = "Works offline with zero cloud dependency",
        category = AutomationCategory.VOICE_MEDIA
    ),
    VOICE_WAKE_GREETING(
        key = "voice_wake_greeting",
        label = "Smart Voice Greeting",
        shortLabel = "Voice Greet",
        subtitle = "Play animated greeting & briefing when opening Orbit-Drive live voice",
        playSafeFallback = "In-app greeting wave and audio cue",
        category = AutomationCategory.VOICE_MEDIA
    ),
    AI_FAST_RESPONSE_TIER(
        key = "ai_fast_response_tier",
        label = "Fast AI Response Routing",
        shortLabel = "Fast AI Tier",
        subtitle = "Prefer low-latency Gemini Flash / Live models when supported by provider",
        playSafeFallback = "Uses real supported model tiers with safe fallback",
        category = AutomationCategory.VOICE_MEDIA
    ),
    MEDIA_RECALL_MEMORY(
        key = "media_recall_memory",
        label = "Last Played Media Recall",
        shortLabel = "Media Recall",
        subtitle = "Remember your recent songs, playlists, and videos for quick resume",
        playSafeFallback = "Stored locally inside PersonalMemory",
        category = AutomationCategory.VOICE_MEDIA
    ),
    REELS_QUICK_LAUNCH(
        key = "reels_quick_launch",
        label = "Reels & Shorts Quick Launch",
        shortLabel = "Reels Launch",
        subtitle = "One-tap launch directly into Instagram Reels, YouTube Shorts, or TikTok",
        playSafeFallback = "Uses safe Android launch intents (manual viewing)",
        category = AutomationCategory.VOICE_MEDIA
    ),
    FREEHAND_ANNOTATIONS(
        key = "freehand_annotations",
        label = "Freehand Drawing & Notes Pad",
        shortLabel = "Draw Pad",
        subtitle = "Draw multi-stroke sketches, undo/redo, erase & pin text notes in-app",
        playSafeFallback = "Full Compose drawing pad works in all builds",
        category = AutomationCategory.PRODUCTIVITY
    ),
    PRISMATIC_IN_APP_CURSOR(
        key = "prismatic_in_app_cursor",
        label = "Prismatic AI Cursor (In-App)",
        shortLabel = "AI Cursor",
        subtitle = "Animated 17-role Prismatic cursor preview synced to agent actions",
        playSafeFallback = "Renders in-app preview without overlay permissions",
        category = AutomationCategory.PRODUCTIVITY
    ),
    FRIEND_ALIAS_DIALER(
        key = "friend_alias_dialer",
        label = "Friend Alias Smart Dialer",
        shortLabel = "Alias Dialer",
        subtitle = "Save nicknames like 'papa' or 'bestie' for instant call & chat drafts",
        playSafeFallback = "Zero READ_CONTACTS permission required",
        category = AutomationCategory.PRODUCTIVITY
    ),
    MACRO_WORKFLOW_RUNNER(
        key = "macro_workflow_runner",
        label = "Built-In Macro Runner",
        shortLabel = "Macro Runner",
        subtitle = "Run multi-step custom & built-in macros like Morning Brief from Studio",
        playSafeFallback = "Executes safe in-app and intent-based steps",
        category = AutomationCategory.PRODUCTIVITY
    ),
    CLIPBOARD_SMART_ASSIST(
        key = "clipboard_smart_assist",
        label = "Smart Clipboard Snippets",
        shortLabel = "Clipboard AI",
        subtitle = "Paste, summarize, or draft replies from copied text on demand",
        playSafeFallback = "User-triggered clipboard access inside Orbit-Drive",
        category = AutomationCategory.PRODUCTIVITY
    ),
    IN_APP_OCR_SCANNER(
        key = "in_app_ocr_scanner",
        label = "Photo Picker OCR Scanner",
        shortLabel = "OCR Scanner",
        subtitle = "Extract Latin & Bangla/Devanagari text offline from picked photos",
        playSafeFallback = "Zero-permission Android Photo Picker + offline ML Kit",
        category = AutomationCategory.DEVICE_TOOLS
    ),
    TORCH_QUICK_TOGGLE(
        key = "torch_quick_toggle",
        label = "Quick Flashlight Control",
        shortLabel = "Torch Toggle",
        subtitle = "Instant voice or one-tap flashlight toggle directly from Automation Studio",
        playSafeFallback = "Works natively via CameraManager torch API",
        category = AutomationCategory.DEVICE_TOOLS
    ),
    VOLUME_MEDIA_PRESETS(
        key = "volume_media_presets",
        label = "Smart Volume & Audio Presets",
        shortLabel = "Audio Presets",
        subtitle = "Adjust media, ring, and alarm volume smoothly by voice or slider",
        playSafeFallback = "Uses standard AudioManager controls",
        category = AutomationCategory.DEVICE_TOOLS
    ),
    PIP_LIVE_COMPANION(
        key = "pip_live_companion",
        label = "Picture-in-Picture Call Window",
        shortLabel = "PiP Window",
        subtitle = "Keep your animated Orbit-Drive companion floating during live voice calls",
        playSafeFallback = "Standard Android PiP — no overlay permission needed",
        category = AutomationCategory.DEVICE_TOOLS
    ),
    SESSION_CRASH_RECOVERY(
        key = "session_crash_recovery",
        label = "Recoverable Session Auto-Save",
        shortLabel = "Auto-Recover",
        subtitle = "Persist task state safely as PAUSED across restarts without auto-resuming",
        playSafeFallback = "Local encrypted-safe session store active in all builds",
        category = AutomationCategory.DEVICE_TOOLS
    );

    companion object {
        fun fromKey(raw: String?): AutomationFeature? {
            val clean = raw?.trim()?.lowercase()?.replace('-', '_') ?: return null
            return entries.firstOrNull {
                it.key == clean || it.name.lowercase() == clean
            }
        }
    }
}

object AutomationSettings {

    private const val PREF_PREFIX = "auto_feat_"
    private const val KEY_AUTO_SCROLL_INTERVAL_MS = "auto_scroll_interval_ms"
    private const val KEY_AUTO_SCROLL_DIRECTION = "auto_scroll_direction"
    private const val KEY_REELS_AUTO_LOOP = "reels_auto_loop"
    private const val KEY_CALL_SPEAKERPHONE = "call_speakerphone_default"
    private const val KEY_AUTO_SEND_TRUSTED_WORKFLOW = "auto_send_trusted_workflow"

    const val DEFAULT_SCROLL_INTERVAL_MS = 2_600L
    const val MIN_SCROLL_INTERVAL_MS = 700L
    const val MAX_SCROLL_INTERVAL_MS = 12_000L

    val VALID_SCROLL_DIRECTIONS: Set<String> = setOf("down", "up", "left", "right")

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE)

    /** True only on builds compiled with screen-control automation support (`sideload`). */
    fun isBuildSupported(): Boolean = BuildConfig.ENABLE_SCREEN_CONTROL

    fun isAvailableInBuild(feature: AutomationFeature): Boolean =
        if (feature.requiresScreenControlBuild) BuildConfig.ENABLE_SCREEN_CONTROL else true

    fun isEnabled(context: Context, feature: AutomationFeature): Boolean {
        if (!isAvailableInBuild(feature)) return false
        return if (feature == AutomationFeature.AUTO_SKIP_ADS) {
            AgentPrefs.isAutoSkipAdsEnabled(context)
        } else {
            prefs(context).getBoolean(PREF_PREFIX + feature.key, true)
        }
    }

    /**
     * Updates a toggle. Returns false only if the module requires the opt-in Sideload
     * screen-control build and the current build is Play-Safe.
     */
    fun setEnabled(context: Context, feature: AutomationFeature, enabled: Boolean): Boolean {
        if (!isAvailableInBuild(feature)) return false
        if (feature == AutomationFeature.AUTO_SKIP_ADS) {
            AgentPrefs.setAutoSkipAdsEnabled(context, enabled)
        } else {
            prefs(context).edit().putBoolean(PREF_PREFIX + feature.key, enabled).apply()
        }
        return true
    }

    /**
     * Enables or disables every feature available in the current build in one batch.
     * Returns the count of modules updated.
     */
    fun setAllEnabled(context: Context, enabled: Boolean): Int {
        val editor = prefs(context).edit()
        var count = 0
        for (feature in AutomationFeature.entries) {
            if (!isAvailableInBuild(feature)) continue
            if (feature == AutomationFeature.AUTO_SKIP_ADS) {
                AgentPrefs.setAutoSkipAdsEnabled(context, enabled)
            } else {
                editor.putBoolean(PREF_PREFIX + feature.key, enabled)
            }
            count += 1
        }
        editor.apply()
        return count
    }

    /** Returns `(enabledCount, availableCount)` for the current build. */
    fun countEnabled(context: Context): Pair<Int, Int> {
        var enabled = 0
        var available = 0
        for (feature in AutomationFeature.entries) {
            if (isAvailableInBuild(feature)) {
                available += 1
                if (isEnabled(context, feature)) enabled += 1
            }
        }
        return enabled to available
    }

    fun getAutoScrollIntervalMs(context: Context): Long =
        prefs(context).getLong(KEY_AUTO_SCROLL_INTERVAL_MS, DEFAULT_SCROLL_INTERVAL_MS)
            .coerceIn(MIN_SCROLL_INTERVAL_MS, MAX_SCROLL_INTERVAL_MS)

    fun setAutoScrollIntervalMs(context: Context, intervalMs: Long) {
        prefs(context).edit()
            .putLong(KEY_AUTO_SCROLL_INTERVAL_MS, intervalMs.coerceIn(MIN_SCROLL_INTERVAL_MS, MAX_SCROLL_INTERVAL_MS))
            .apply()
    }

    fun getAutoScrollDirection(context: Context): String {
        val raw = prefs(context).getString(KEY_AUTO_SCROLL_DIRECTION, "down")?.trim()?.lowercase().orEmpty()
        return if (raw in VALID_SCROLL_DIRECTIONS) raw else "down"
    }

    fun setAutoScrollDirection(context: Context, direction: String) {
        val clean = direction.trim().lowercase().takeIf { it in VALID_SCROLL_DIRECTIONS } ?: "down"
        prefs(context).edit().putString(KEY_AUTO_SCROLL_DIRECTION, clean).apply()
    }

    fun isReelsAutoLoop(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REELS_AUTO_LOOP, true)

    fun setReelsAutoLoop(context: Context, loop: Boolean) {
        prefs(context).edit().putBoolean(KEY_REELS_AUTO_LOOP, loop).apply()
    }

    fun isCallSpeakerphoneDefault(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CALL_SPEAKERPHONE, false)

    fun setCallSpeakerphoneDefault(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CALL_SPEAKERPHONE, enabled).apply()
    }

    /**
     * Draft-First default (`false`): high-impact message sends stage a draft and wait for
     * explicit confirmation unless the user opts in for trusted workflows on Sideload builds.
     */
    fun isAutoSendTrustedWorkflow(context: Context): Boolean =
        isBuildSupported() && prefs(context).getBoolean(KEY_AUTO_SEND_TRUSTED_WORKFLOW, false)

    fun setAutoSendTrustedWorkflow(context: Context, enabled: Boolean): Boolean {
        if (!isBuildSupported()) return false
        prefs(context).edit().putBoolean(KEY_AUTO_SEND_TRUSTED_WORKFLOW, enabled).apply()
        return true
    }

    fun snapshotMap(context: Context): Map<AutomationFeature, Boolean> =
        AutomationFeature.entries.associateWith { isEnabled(context, it) }

    fun toJsonSummary(context: Context): JsonObject = buildJsonObject {
        put("edition", if (isBuildSupported()) "full_automation_sideload" else "play_safe")
        put("screen_control_build", isBuildSupported())
        val (enabledCount, availableCount) = countEnabled(context)
        put("total_modules", AutomationFeature.entries.size)
        put("available_modules", availableCount)
        put("enabled_modules", enabledCount)
        put("features", buildJsonObject {
            for (feature in AutomationFeature.entries) {
                put(feature.key, isEnabled(context, feature))
            }
        })
        put("auto_scroll_interval_ms", getAutoScrollIntervalMs(context))
        put("auto_scroll_direction", getAutoScrollDirection(context))
        put("reels_advance_mode", "playback_completion")
        put("reels_auto_loop", isReelsAutoLoop(context))
        put("call_speakerphone_default", isCallSpeakerphoneDefault(context))
        put("auto_send_trusted_workflow", isAutoSendTrustedWorkflow(context))
        put("play_safe_actions", "dialer_call, sms_draft, whatsapp_draft, social_share_draft, open_reels, timers, alarms, clipboard, torch, volume, media, ocr, draw_pad, cursor_preview, macros")
    }
}
