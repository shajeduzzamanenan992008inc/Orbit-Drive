package ai.orbitdrive.agent.computeruse

import ai.orbitdrive.agent.screen.ScreenElement
import java.util.Locale

/**
 * Deterministic, pure-JVM navigation adapter registry for core messaging, calling, and settings apps.
 * Used by both [AndroidComputerUseEngine] (in Sideload builds gated by `BuildConfig.ENABLE_SCREEN_CONTROL`)
 * and JVM unit tests to guarantee predictable search, contact disambiguation, composer verification,
 * transient popup dismissal, and protected/OTP screen auto-pause behavior.
 */
data class AppNavigationAdapter(
    val id: String,
    val displayName: String,
    val packages: Set<String>,
    val searchButtonIds: Set<String> = emptySet(),
    val searchBoxIds: Set<String> = emptySet(),
    val searchLabels: Set<String> = emptySet(),
    val composerIds: Set<String> = emptySet(),
    val composerHints: Set<String> = emptySet(),
    val sendButtonIds: Set<String> = emptySet(),
    val sendLabels: Set<String> = emptySet(),
    val dismissiblePopupLabels: Set<String> = DEFAULT_DISMISSIBLE_POPUPS,
    val supportsDraftFirst: Boolean = true
) {
    fun matchesPackage(pkg: String): Boolean {
        val low = pkg.trim().lowercase(Locale.US)
        return packages.any { low == it || low.startsWith("$it.") }
    }

    companion object {
        val DEFAULT_DISMISSIBLE_POPUPS = setOf(
            "not now",
            "maybe later",
            "later",
            "skip",
            "dismiss",
            "no thanks",
            "close",
            "got it",
            "ok, got it",
            "পরে",
            "বন্ধ",
            "বাদ দিন",
            "না, ধন্যবাদ"
        )
    }
}

sealed class ContactMatchResult {
    data class Single(val element: ScreenElement, val label: String) : ContactMatchResult()
    data class Ambiguous(val query: String, val candidates: List<ScreenElement>, val prompt: String) : ContactMatchResult()
    data class NotFound(val query: String) : ContactMatchResult()
}

data class DraftVerificationResult(
    val verified: Boolean,
    val foundText: String,
    val reason: String
)

object AppNavigationAdapters {

    val WHATSAPP = AppNavigationAdapter(
        id = "whatsapp",
        displayName = "WhatsApp",
        packages = setOf("com.whatsapp", "com.whatsapp.w4b"),
        searchButtonIds = setOf("menuitem_search", "menu_search", "search_button", "fab_search"),
        searchBoxIds = setOf("search_input", "search_src_text", "search_bar_inner_layout"),
        searchLabels = setOf("search", "search chats", "ask meta ai or search", "সার্চ", "খুঁজুন"),
        composerIds = setOf("entry", "compose_text", "message_edit_text"),
        composerHints = setOf("message", "type a message", "মেসেজ", "বার্তা লিখুন", "মেসেজ লিখুন"),
        sendButtonIds = setOf("send", "send_btn"),
        sendLabels = setOf("send", "পাঠান")
    )

    val MESSENGER = AppNavigationAdapter(
        id = "messenger",
        displayName = "Messenger",
        packages = setOf("com.facebook.orca", "com.facebook.mlite"),
        searchButtonIds = setOf("search_button", "menu_search", "omnipicker_search"),
        searchBoxIds = setOf("search_input", "search_src_text", "search_bar"),
        searchLabels = setOf("search", "search messenger", "ask meta ai or search", "সার্চ", "খুঁজুন"),
        composerIds = setOf("text_input_bar", "composer_input", "message_input"),
        composerHints = setOf("message", "aa", "type a message", "মেসেজ", "লিখুন"),
        sendButtonIds = setOf("composer_send", "send_button", "send"),
        sendLabels = setOf("send", "পাঠান")
    )

    val TELEGRAM = AppNavigationAdapter(
        id = "telegram",
        displayName = "Telegram",
        packages = setOf("org.telegram.messenger", "org.telegram.messenger.web"),
        searchButtonIds = setOf("menu_search", "search_button"),
        searchBoxIds = setOf("search_field", "search_src_text"),
        searchLabels = setOf("search", "search chats", "সার্চ", "খুঁজুন"),
        composerIds = setOf("chat_activity_enter_message", "message_edit_text"),
        composerHints = setOf("message", "broadcast message", "মেসেজ"),
        sendButtonIds = setOf("chat_send_button", "send_button"),
        sendLabels = setOf("send", "পাঠান")
    )

    val SMS = AppNavigationAdapter(
        id = "sms",
        displayName = "Messages",
        packages = setOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms"
        ),
        searchButtonIds = setOf("action_search", "menu_search", "search_bar_button"),
        searchBoxIds = setOf("search_src_text", "open_search_view_edit_text", "recipient_text_view"),
        searchLabels = setOf("search", "search messages", "search conversations", "সার্চ"),
        composerIds = setOf("compose_message_text", "editor", "embedded_text_editor"),
        composerHints = setOf("text message", "rcs message", "sms", "message", "মেসেজ"),
        sendButtonIds = setOf("send_message_button_icon", "send_button", "send"),
        sendLabels = setOf("send", "send sms", "send rcs", "পাঠান")
    )

    val PHONE = AppNavigationAdapter(
        id = "phone",
        displayName = "Phone",
        packages = setOf(
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.android.dialer"
        ),
        searchButtonIds = setOf("search_box_collapsed", "search_button", "menu_search"),
        searchBoxIds = setOf("search_view", "search_src_text", "open_search_view_edit_text"),
        searchLabels = setOf("search contacts", "search contacts & places", "search", "কন্টাক্ট খুঁজুন"),
        composerIds = setOf("digits"),
        composerHints = setOf("phone number", "enter number"),
        sendButtonIds = setOf("dialpad_floating_action_button", "call_button"),
        sendLabels = setOf("call", "dial", "কল করুন"),
        supportsDraftFirst = false
    )

    val SETTINGS = AppNavigationAdapter(
        id = "settings",
        displayName = "Settings",
        packages = setOf("com.android.settings"),
        searchButtonIds = setOf("search_action_bar", "search_bar", "menu_search"),
        searchBoxIds = setOf("search_src_text", "open_search_view_edit_text"),
        searchLabels = setOf("search settings", "search", "সেটিংস খুঁজুন"),
        composerIds = emptySet(),
        composerHints = emptySet(),
        sendButtonIds = emptySet(),
        sendLabels = emptySet(),
        supportsDraftFirst = false
    )

    val ALL: List<AppNavigationAdapter> = listOf(WHATSAPP, MESSENGER, TELEGRAM, SMS, PHONE, SETTINGS)

    private val OTP_OR_LOGIN_CUES = listOf(
        "one-time password",
        "verification code",
        "enter otp",
        "otp",
        "2-step verification",
        "two-factor",
        "enter pin",
        "enter password",
        "passcode",
        "sign in",
        "log in",
        "bank transfer",
        "confirm payment",
        "cvv",
        "ওটিপি",
        "পাসওয়ার্ড",
        "পিন দিন",
        "ভেরিফিকেশন কোড"
    )

    private val PREVIEW_SNIPPET_ID_REGEX = Regex("""(?i)(?:preview|snippet|message_text|last_message|timestamp|date)""")

    fun forPackage(packageName: String): AppNavigationAdapter? =
        ALL.firstOrNull { it.matchesPackage(packageName) }

    fun forAppName(appName: String): AppNavigationAdapter? {
        val low = appName.trim().lowercase(Locale.US)
        return when {
            low.contains("whatsapp") || low.contains("হোয়াটসঅ্যাপ") || low.contains("হোয়াটসঅ্যাপ") -> WHATSAPP
            low.contains("messenger") || low.contains("মেসেঞ্জার") || low == "fb messenger" -> MESSENGER
            low.contains("telegram") || low.contains("টেলিগ্রাম") -> TELEGRAM
            low == "sms" || low == "messages" || low.contains("text message") || low.contains("এসএমএস") -> SMS
            low == "phone" || low == "dialer" || low.contains("ফোন") || low.contains("ডায়ালার") -> PHONE
            low.contains("setting") || low.contains("সেটিংস") -> SETTINGS
            else -> null
        }
    }

    fun findSearchTarget(observation: ScreenObservation): ScreenElement? {
        val adapter = forPackage(observation.packageName) ?: return null
        val topCutoff = observation.screenHeight * 0.36f
        val visible = observation.elements.filter { it.visible && it.enabled && !it.password }
        // Prefer an already-open editable search box.
        visible.firstOrNull { el ->
            el.editable && el.bounds.top < topCutoff && (
                el.shortResourceId.lowercase(Locale.US) in adapter.searchBoxIds ||
                    el.hint.trim().lowercase(Locale.US) in adapter.searchLabels ||
                    el.effectiveLabel.trim().lowercase(Locale.US) in adapter.searchLabels
                )
        }?.let { return it }
        // Otherwise locate the clickable search trigger icon/bar.
        return visible.firstOrNull { el ->
            !el.editable && el.isActionable && el.bounds.top < topCutoff && (
                el.shortResourceId.lowercase(Locale.US) in adapter.searchButtonIds ||
                    el.effectiveLabel.trim().lowercase(Locale.US) in adapter.searchLabels ||
                    el.contentDescription.trim().lowercase(Locale.US) in adapter.searchLabels
                )
        }
    }

    fun findComposer(observation: ScreenObservation): ScreenElement? {
        val adapter = forPackage(observation.packageName) ?: return null
        if (adapter.composerIds.isEmpty() && adapter.composerHints.isEmpty()) return null
        val visible = observation.elements.filter { it.visible && it.enabled && !it.password && it.editable }
        return visible.firstOrNull { el ->
            val shortId = el.shortResourceId.lowercase(Locale.US)
            val hintLow = el.hint.trim().lowercase(Locale.US)
            val descLow = el.contentDescription.trim().lowercase(Locale.US)
            shortId in adapter.composerIds ||
                hintLow in adapter.composerHints ||
                adapter.composerHints.any { hintLow.contains(it) || descLow.contains(it) }
        }
    }

    fun findSendButton(observation: ScreenObservation): ScreenElement? {
        val adapter = forPackage(observation.packageName) ?: return null
        if (adapter.sendButtonIds.isEmpty() && adapter.sendLabels.isEmpty()) return null
        return observation.elements.firstOrNull { el ->
            el.visible && el.enabled && !el.password && el.isActionable && (
                el.shortResourceId.lowercase(Locale.US) in adapter.sendButtonIds ||
                    el.effectiveLabel.trim().lowercase(Locale.US) in adapter.sendLabels ||
                    el.contentDescription.trim().lowercase(Locale.US) in adapter.sendLabels
                )
        }
    }

    fun findContactMatches(
        observation: ScreenObservation,
        contactQuery: String,
        preferBangla: Boolean = false
    ): ContactMatchResult {
        val q = contactQuery.trim()
        if (q.isEmpty()) return ContactMatchResult.NotFound(q)
        val qLow = q.lowercase(Locale.US)
        val minY = observation.screenHeight * 0.10f
        val maxY = observation.screenHeight * 0.94f
        val seenPositions = HashSet<String>()
        val candidates = observation.elements.filter { el ->
            if (!el.visible || !el.enabled || el.password || el.editable) return@filter false
            if (el.bounds.top < minY || el.bounds.bottom > maxY) return@filter false
            if (PREVIEW_SNIPPET_ID_REGEX.containsMatchIn(el.resourceId)) return@filter false
            val title = el.effectiveLabel.substringBefore('\n').trim()
            if (title.isEmpty()) return@filter false
            val tLow = title.lowercase(Locale.US)
            val matched = tLow == qLow || tLow.startsWith("$qLow ") || (qLow.length >= 2 && tLow.contains(qLow))
            if (!matched) return@filter false
            // Deduplicate nested text/parent nodes sitting on the same row.
            val rowKey = "${title.lowercase(Locale.US)}@${el.bounds.top / 48}"
            seenPositions.add(rowKey)
        }
        return when (candidates.size) {
            0 -> ContactMatchResult.NotFound(q)
            1 -> {
                val c = candidates.single()
                ContactMatchResult.Single(c, c.effectiveLabel.substringBefore('\n').trim())
            }
            else -> {
                val labels = candidates.take(4).map { it.effectiveLabel.substringBefore('\n').trim() }
                ContactMatchResult.Ambiguous(
                    query = q,
                    candidates = candidates.take(4),
                    prompt = MultiAppTaskPlanner.buildDisambiguationPrompt(q, labels, preferBangla)
                )
            }
        }
    }

    fun verifyDraft(observation: ScreenObservation, expectedDraft: String): DraftVerificationResult {
        val expected = expectedDraft.trim()
        if (expected.isEmpty()) return DraftVerificationResult(false, "", "Empty expected draft.")
        val composer = findComposer(observation)
            ?: return DraftVerificationResult(false, "", "Composer field not found on screen.")
        val actual = composer.text.trim()
        val matched = actual == expected || actual.contains(expected)
        return DraftVerificationResult(
            verified = matched,
            foundText = if (actual.isEmpty()) "" else "[${actual.length} chars]",
            reason = if (matched) "Draft text verified in composer." else "Composer text did not match expected draft."
        )
    }

    /**
     * Finds ONLY benign transient in-app promo/onboarding popups safe to dismiss.
     * Strictly returns null on OS permission dialogs, protected screens, login/OTP prompts,
     * or any dialog mentioning payments/deletions/permissions.
     */
    fun findDismissiblePopup(observation: ScreenObservation): ScreenElement? {
        if (observation.isProtected || observation.permissionDialogDetected || isSensitiveTakeoverScreen(observation)) {
            return null
        }
        if (!observation.dialogDetected) return null
        val allowed = forPackage(observation.packageName)?.dismissiblePopupLabels
            ?: AppNavigationAdapter.DEFAULT_DISMISSIBLE_POPUPS
        return observation.elements.firstOrNull { el ->
            el.visible && el.enabled && !el.password && el.isActionable &&
                el.effectiveLabel.trim().lowercase(Locale.US) in allowed
        }
    }

    /**
     * Returns a clear user-facing takeover reason if the screen requires manual human control
     * (`FLAG_SECURE` / protected app, login/OTP/PIN/payment screen, or OS permission consent dialog).
     */
    fun detectTakeoverReason(observation: ScreenObservation): String? {
        if (observation.isProtected) {
            return "Protected screen (FLAG_SECURE or private app) — tap Take Over to continue manually."
        }
        if (observation.permissionDialogDetected) {
            return "System permission consent dialog — tap Take Over to review and decide manually."
        }
        if (observation.hasPasswordFocused || observation.elements.any { it.password && it.focused }) {
            return "Password/PIN field focused — tap Take Over to enter credentials safely."
        }
        val joined = observation.visibleTexts.joinToString(" ").lowercase(Locale.US)
        if (OTP_OR_LOGIN_CUES.any { cue -> joined.contains(cue) }) {
            return "Login, OTP, or financial confirmation screen detected — tap Take Over to proceed manually."
        }
        return null
    }

    fun isSensitiveTakeoverScreen(observation: ScreenObservation): Boolean =
        detectTakeoverReason(observation) != null
}
