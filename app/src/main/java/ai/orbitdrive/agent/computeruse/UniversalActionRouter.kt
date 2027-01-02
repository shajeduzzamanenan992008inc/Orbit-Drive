package ai.orbitdrive.agent.computeruse

import java.util.Locale

/**
 * Target device for unified cross-device orchestration (Android phone vs PC/desktop).
 */
enum class TargetDevice {
    ANDROID,
    DESKTOP,
    AUTO
}

/**
 * Structured, app-agnostic execution step emitted by [UniversalActionRouter].
 * Works across ANY installed app, system screen, browser, WebView, canvas, game, or desktop app.
 */
data class UniversalRoutedStep(
    val index: Int,
    val device: TargetDevice,
    val actionType: ComputerActionType,
    val targetAppOrWindow: String = "",
    val targetQuery: String = "",
    val text: String = "",
    val direction: String = "down",
    val globalAction: String = "",
    val requiresConfirmation: Boolean = false,
    val riskCategory: String = "standard",
    val explanation: String = ""
)

/**
 * App-agnostic natural-language command router supporting Bengali & English single or compound
 * workflows across ANY Android app or PC/desktop target — zero hardcoded app assumptions.
 */
object UniversalActionRouter {

    private val CLAUSE_SPLIT = Regex(
        """(?i)\s*(?:->|→|,\s*then\s+|,\s*and then\s+|\s+and then\s+|,\s*and\s+|,\s*তারপর\s+|\s+তারপর\s+|,\s*এরপর\s+|\s+এরপর\s+|,\s*এবং\s+|,\s*আর\s+|,\s*)\s*"""
    )

    private val DESKTOP_CUE = Regex("""(?i)\b(?:on\s+(?:pc|desktop|laptop|computer|mac|linux|windows)|from\s+(?:pc|desktop|laptop)|pc\s+to\s+phone|desktop\s+to\s+phone)\b|পিসি(?:তে)?|কম্পিউটারে|ল্যাপটপে""")
    private val ANDROID_CUE = Regex("""(?i)\b(?:on\s+(?:phone|android|mobile)|to\s+(?:phone|android|mobile))\b|ফোনে|মোবাইলে""")

    private val OPEN_EN = Regex("""(?i)^(?:please\s+)?(?:open|launch|start|switch\s+to|go\s+to)\s+(?:the\s+)?(.+)$""")
    private val OPEN_BN = Regex("""^(.+?)\s*(?:খোলো|খুলুন|ওপেন\s+করো|চালু\s+করো|যাও)$""")

    private val TAP_EN = Regex("""(?i)^(?:tap|click|press|hit|select|focus)\s+(?:on\s+)?(?:the\s+)?(.+)$""")
    private val TAP_BN = Regex("""^(.+?)\s*(?:ট্যাপ\s+করো|ক্লিক\s+করো|চাপো|নির্বাচন\s+করো)$""")

    private val TYPE_EN = Regex("""(?i)^(?:type|write|enter|draft|input)\s+(?:this\s+|the\s+)?(?:text|message|query|url)?\s*[:,-]?\s*["']?(.+?)["']?$""")
    private val TYPE_BN = Regex("""^(.+?)\s*(?:টাইপ\s+করো|লিখো|লেখো)$""")
    private val TYPE_BN_COLON = Regex("""^(?:টাইপ\s+করো|লিখো|লেখো)\s*[:,-]\s*["']?(.+?)["']?$""")

    private val SCROLL_EN = Regex("""(?i)^(?:scroll|swipe|fling)\s*(up|down|left|right)?$""")
    private val SCROLL_BN = Regex("""^(উপরে|নিচে|বামে|ডানে)\s*(?:স্ক্রল\s+করো|সোয়াইপ\s+করো|সরাও)$""")

    private val SEARCH_EN = Regex("""(?i)^(?:search(?:\s+for)?|find|look\s+up)\s+(.+)$""")
    private val SEARCH_BN = Regex("""^(.+?)\s*(?:খোঁজো|খুঁজে\s+দাও|সার্চ\s+করো)$""")

    private val CLIPBOARD_COPY = Regex("""(?i)\b(?:copy|grab\s+clipboard)\b|কপি\s+করো""")
    private val CLIPBOARD_PASTE = Regex("""(?i)\b(?:paste)\b|পেস্ট\s+করো""")

    private val GLOBAL_PATTERNS = listOf(
        "quick_settings" to Regex("""(?i)^(?:open\s+)?quick\s+settings$|^কুইক\s+সেটিংস"""),
        "notifications" to Regex("""(?i)^(?:open\s+|show\s+)?notifications?$|^নোটিফিকেশন"""),
        "recents" to Regex("""(?i)^(?:open\s+|show\s+)?(?:recents?|recent\s+apps|overview)$|^রিসেন্ট"""),
        "split_screen" to Regex("""(?i)^(?:toggle\s+|open\s+)?split\s+screen$|^স্প্লিট\s+স্ক্রিন"""),
        "lock_screen" to Regex("""(?i)^lock\s+(?:the\s+)?(?:screen|phone|device)$|^স্ক্রিন\s+লক"""),
        "power_dialog" to Regex("""(?i)^(?:open\s+|show\s+)?power\s+(?:dialog|menu)$|^পাওয়ার\s+মেনু"""),
        "home" to Regex("""(?i)^(?:go\s+)?home$|^হোম$"""),
        "back" to Regex("""(?i)^(?:go\s+)?back$|^ব্যাক$|^পিছনে\s+যাও$""")
    )

    private val HIGH_RISK_KEYWORDS = listOf(
        "send", "submit", "pay", "payment", "purchase", "buy", "transfer", "wire",
        "otp", "pin", "password", "passcode", "cvv", "delete", "remove", "erase",
        "wipe", "uninstall", "format", "factory reset", "grant permission", "allow all",
        "sudo", "rm -rf", "drop table", "shutdown", "reboot", "confirm order",
        "পাঠাও", "সেন্ড", "পেমেন্ট", "টাকা", "মুছে", "ডিলিট", "পাসওয়ার্ড", "ওটিপি", "পিন"
    )

    fun isHighRiskAction(text: String): Boolean {
        val low = text.trim().lowercase(Locale.US)
        if (low.isEmpty()) return false
        return HIGH_RISK_KEYWORDS.any { low.contains(it) }
    }

    /**
     * Resolves whether a clause targets Android, Desktop, or falls back to [defaultDevice].
     */
    fun detectTargetDevice(clause: String, defaultDevice: TargetDevice = TargetDevice.ANDROID): TargetDevice = when {
        ANDROID_CUE.containsMatchIn(clause) && !DESKTOP_CUE.containsMatchIn(clause) -> TargetDevice.ANDROID
        DESKTOP_CUE.containsMatchIn(clause) && !ANDROID_CUE.containsMatchIn(clause) -> TargetDevice.DESKTOP
        clause.lowercase(Locale.US).contains("pc to phone") || clause.lowercase(Locale.US).contains("desktop to phone") -> TargetDevice.AUTO
        else -> defaultDevice
    }

    /**
     * Matches an installed Android package dynamically using an injected resolver lambda
     * (launcher intents, aliases, or recents) with zero hardcoded app allowlist.
     */
    fun resolveDynamicPackage(
        appQuery: String,
        installedApps: Map<String, String>
    ): String? {
        val q = appQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) return null
        // 1. Direct package name match.
        if (q.contains('.') && !q.contains(' ')) {
            installedApps.keys.firstOrNull { it.equals(q, ignoreCase = true) }?.let { return it }
        }
        // 2. Exact display label match.
        installedApps.entries.firstOrNull { (_, label) -> label.trim().equals(q, ignoreCase = true) }?.let { return it.key }
        // 3. Starts-with display label match.
        installedApps.entries.firstOrNull { (_, label) -> label.trim().lowercase(Locale.US).startsWith(q) }?.let { return it.key }
        // 4. Contains match on label or package suffix.
        return installedApps.entries.firstOrNull { (pkg, label) ->
            label.lowercase(Locale.US).contains(q) || pkg.substringAfterLast('.').lowercase(Locale.US) == q
        }?.key
    }

    /**
     * Decomposes any Bengali or English command into ordered, app-agnostic [UniversalRoutedStep]s
     * with automatic risk gating (`requiresConfirmation = true`) for irreversible/sensitive steps.
     */
    fun route(
        rawCommand: String,
        defaultDevice: TargetDevice = TargetDevice.ANDROID
    ): List<UniversalRoutedStep> {
        val clean = rawCommand.trim().trimEnd('.', '।')
        if (clean.isEmpty()) return emptyList()

        val clauses = CLAUSE_SPLIT.split(clean)
            .map { it.trim().trimEnd('.', '।') }
            .filter { it.length >= 2 }

        var activeApp = ""
        var activeDevice = defaultDevice
        val steps = ArrayList<UniversalRoutedStep>(clauses.size)

        for ((idx, clause) in clauses.withIndex()) {
            val inferredDevice = detectTargetDevice(clause, activeDevice)
            if (inferredDevice != TargetDevice.AUTO) activeDevice = inferredDevice
            val risk = isHighRiskAction(clause)

            val globalHit = GLOBAL_PATTERNS.firstOrNull { (_, rx) -> rx.containsMatchIn(clause) }?.first
            if (globalHit != null) {
                val actionType = when (globalHit) {
                    "back" -> ComputerActionType.PRESS_BACK
                    "home" -> ComputerActionType.PRESS_HOME
                    else -> ComputerActionType.OPEN_SETTING
                }
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = actionType,
                        targetAppOrWindow = activeApp,
                        globalAction = globalHit,
                        requiresConfirmation = risk || globalHit == "lock_screen" || globalHit == "power_dialog",
                        riskCategory = if (globalHit in setOf("lock_screen", "power_dialog")) "system_confirm" else "standard",
                        explanation = "Perform global action: $globalHit"
                    )
                )
                continue
            }

            if (CLIPBOARD_PASTE.containsMatchIn(clause)) {
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.TYPE_TEXT,
                        targetAppOrWindow = activeApp,
                        targetQuery = "paste_clipboard",
                        requiresConfirmation = risk,
                        riskCategory = if (risk) "confirm_required" else "draft_only",
                        explanation = "Paste clipboard content on ${activeDevice.name.lowercase(Locale.US)}"
                    )
                )
                continue
            }

            if (CLIPBOARD_COPY.containsMatchIn(clause)) {
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.READ_SCREEN,
                        targetAppOrWindow = activeApp,
                        targetQuery = "copy_clipboard",
                        requiresConfirmation = false,
                        riskCategory = "standard",
                        explanation = "Copy selected/visible content to clipboard on ${activeDevice.name.lowercase(Locale.US)}"
                    )
                )
                continue
            }

            val openMatch = OPEN_EN.matchEntire(clause) ?: OPEN_BN.matchEntire(clause)
            if (openMatch != null) {
                val app = openMatch.groupValues[1]
                    .replace(Regex("""(?i)\s+on\s+(?:pc|desktop|laptop|phone|android|mobile)$"""), "")
                    .trim()
                activeApp = app
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.OPEN_APP,
                        targetAppOrWindow = app,
                        requiresConfirmation = false,
                        riskCategory = "standard",
                        explanation = "Open $app on ${activeDevice.name.lowercase(Locale.US)}"
                    )
                )
                continue
            }

            val scrollMatch = SCROLL_EN.matchEntire(clause) ?: SCROLL_BN.matchEntire(clause)
            if (scrollMatch != null) {
                val rawDir = scrollMatch.groupValues.getOrNull(1).orEmpty().trim().lowercase(Locale.US)
                val dir = when (rawDir) {
                    "up", "উপরে" -> "up"
                    "left", "বামে" -> "left"
                    "right", "ডানে" -> "right"
                    else -> "down"
                }
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.SCROLL,
                        targetAppOrWindow = activeApp,
                        direction = dir,
                        requiresConfirmation = false,
                        riskCategory = "standard",
                        explanation = "Scroll $dir"
                    )
                )
                continue
            }

            val searchMatch = SEARCH_EN.matchEntire(clause) ?: SEARCH_BN.matchEntire(clause)
            if (searchMatch != null) {
                val q = searchMatch.groupValues[1].trim()
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.TYPE_TEXT,
                        targetAppOrWindow = activeApp,
                        targetQuery = q,
                        text = q,
                        requiresConfirmation = false,
                        riskCategory = "standard",
                        explanation = "Search for '$q'"
                    )
                )
                continue
            }

            val typeColonMatch = TYPE_BN_COLON.matchEntire(clause)
            val typeMatch = typeColonMatch ?: TYPE_EN.matchEntire(clause) ?: TYPE_BN.matchEntire(clause)
            if (typeMatch != null) {
                val body = typeMatch.groupValues[1].trim().trim('"', '\'')
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.TYPE_TEXT,
                        targetAppOrWindow = activeApp,
                        text = body,
                        requiresConfirmation = risk,
                        riskCategory = if (risk) "confirm_required" else "draft_only",
                        explanation = if (risk) "Pause for confirmation before sensitive input" else "Type draft text (no auto-submit)"
                    )
                )
                continue
            }

            val tapMatch = TAP_EN.matchEntire(clause) ?: TAP_BN.matchEntire(clause)
            if (tapMatch != null) {
                val target = tapMatch.groupValues[1].trim()
                val targetRisk = risk || isHighRiskAction(target)
                steps.add(
                    UniversalRoutedStep(
                        index = idx,
                        device = activeDevice,
                        actionType = ComputerActionType.TAP,
                        targetAppOrWindow = activeApp,
                        targetQuery = target,
                        requiresConfirmation = targetRisk,
                        riskCategory = if (targetRisk) "confirm_required" else "standard",
                        explanation = "Tap '$target'"
                    )
                )
                continue
            }

            // Generic fallback step so no valid user command is silently dropped.
            steps.add(
                UniversalRoutedStep(
                    index = idx,
                    device = activeDevice,
                    actionType = ComputerActionType.READ_SCREEN,
                    targetAppOrWindow = activeApp,
                    targetQuery = clause,
                    requiresConfirmation = risk,
                    riskCategory = if (risk) "confirm_required" else "standard",
                    explanation = clause
                )
            )
        }
        return steps
    }
}
