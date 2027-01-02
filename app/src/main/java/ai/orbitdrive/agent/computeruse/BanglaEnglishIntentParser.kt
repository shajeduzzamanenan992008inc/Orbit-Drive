package ai.orbitdrive.agent.computeruse

import java.util.Locale

sealed class ParsedComputerIntent {
    data class Action(val request: ComputerActionRequest) : ParsedComputerIntent()
    data class Redirect(val newAppOrGoal: String, val rawUtterance: String) : ParsedComputerIntent()
    data object StopScrolling : ParsedComputerIntent()
    data object DontClick : ParsedComputerIntent()
    data class SelectOrdinal(val ordinal: Int, val rawUtterance: String) : ParsedComputerIntent()
    data object Resume : ParsedComputerIntent()
    data object Pause : ParsedComputerIntent()
    data class NeedsClarification(val question: String, val rawUtterance: String) : ParsedComputerIntent()
    data object Unknown : ParsedComputerIntent()
}

/**
 * Natural Bangla and English intent parser for Orbit-Drive Android Computer Use.
 * Maps spoken/typed commands into validated [ComputerActionRequest] objects without bypassing safety gates.
 */
object BanglaEnglishIntentParser {

    private val STOP_WORDS = listOf(
        "কাজ বন্ধ করো", "এই কাজটা বন্ধ করো", "বন্ধ করো", "stop করো", "cancel করো", "থামো", "থামুন", "বাতিল",
        "stop task", "cancel task", "stop orbit-drive", "stop orbitdrive", "emergency stop", "stop"
    )
    private val STOP_SCROLL_WORDS = listOf(
        "stop scrolling", "don't scroll", "do not scroll", "স্ক্রল বন্ধ করো", "স্ক্রল থামাও", "scroll বন্ধ করো"
    )
    private val DONT_CLICK_WORDS = listOf(
        "don't click that", "do not click that", "don't tap that", "do not tap that",
        "ওই বাটনে ক্লিক কোরো না", "ক্লিক কোরো না", "ট্যাপ কোরো না", "চাপ দিও না", "click কোরো না", "tap কোরো না"
    )
    private val RESUME_WORDS = listOf(
        "আবার শুরু করো", "চালিয়ে যাও", "চালু করো", "resume করো", "continue করো", "resume", "continue", "resume orbit-drive"
    )
    private val PAUSE_WORDS = listOf(
        "অপেক্ষা করো", "একটু দাঁড়াও", "দাঁড়াও", "পজ করো", "pause করো",
        "pause task", "pause orbit-drive", "pause", "hold on", "wait a second", "wait"
    )
    private val BACK_WORDS = listOf(
        "আগের অ্যাপে ফিরে যাও", "পিছনে যাও", "ফিরে যাও", "go back", "press back", "back"
    )
    private val HOME_WORDS = listOf(
        "হোমে যাও", "হোম স্ক্রিনে যাও", "go home", "press home", "home screen"
    )
    private val READ_WORDS = listOf(
        "স্ক্রিন পড়ো", "কি দেখাচ্ছে", "read screen", "what's on screen", "explain screen"
    )

    private val ORDINAL_EN = Regex("""(?i)^(?:use|tap|click|open|play|watch|select|pick)\s+(?:the\s+)?(first|second|third|fourth|fifth|1st|2nd|3rd|4th|5th)\s+(?:one|result|item|link|option|video)?[.?!]*$""")
    private val ORDINAL_BN = Regex("""^(প্রথম|দ্বিতীয়|তৃতীয়|চতুর্থ|পঞ্চম)\s*(?:টা|টি|ফলাফল|অপশন|ভিডিও)?\s*(?:খোলো|ব্যবহার করো|চাপ দাও|সিলেক্ট করো|চালাও|দেখাও)?[।?!.]*$""")

    private val BANGLA_OPEN_SUFFIX = Regex("""^(.+?)\s*(?:খোলো|ওপেন করো|open করো|open koro|-এ যাও|এ যাও|খুলুন)[।?!.]*$""", RegexOption.IGNORE_CASE)
    private val EN_OPEN_PREFIX = Regex("""(?i)^(?:open|launch|go to|switch to)\s+(.+?)[.?!]*$""")
    private val EN_REDIRECT = Regex("""(?i)^(?:actually,?\s*)?(?:open|use|switch to|try)\s+(.+?)\s+instead[.?!]*$""")
    private val EN_REDIRECT_SHORT = Regex("""(?i)^actually,?\s*(?:open|use|switch to|try)\s+(.+?)[.?!]*$""")
    private val BN_REDIRECT = Regex("""^(?:না,?\s*|এটা বাদ দাও,?\s*)?(.+?)\s*(?:ব্যবহার করো|দিয়ে করো|খোলো তার বদলে|খোলো)[।?!.]*$""")
    private val BN_SEARCH = Regex("""^(.+?)(?:-এ|\s+এ)\s+(?:একটা\s+|একটি\s+)?(.+?)\s+(?:খুঁজে দাও|সার্চ করো|search করো|খোঁজো)[।?!.]*$""", RegexOption.IGNORE_CASE)
    private val EN_TAP = Regex("""(?i)^(?:tap|click|press)\s+(?:the\s+)?(.+?)(?:\s+button)?[.?!]*$""")
    private val BN_TAP = Regex("""^(?:এই\s+)?(.+?)\s*(?:বাটনে|টাতে|এ)?\s*(?:চাপ দাও|tap করো|click করো)[।?!.]*$""", RegexOption.IGNORE_CASE)
    private val COPY_WORDS = listOf("copy করো", "কপি করো", "copy this", "copy text")

    fun isHighConfidenceActionablePartial(raw: String): Boolean {
        val text = raw.trim()
        if (text.length < 4) return false
        return when (val parsed = parse(text)) {
            is ParsedComputerIntent.Action -> parsed.request.type in setOf(
                ComputerActionType.CANCEL_ACTION,
                ComputerActionType.PRESS_BACK,
                ComputerActionType.PRESS_HOME,
                ComputerActionType.READ_SCREEN
            )
            ParsedComputerIntent.StopScrolling,
            ParsedComputerIntent.DontClick,
            ParsedComputerIntent.Pause -> true
            else -> false
        }
    }

    fun parse(raw: String): ParsedComputerIntent {
        val text = raw.trim()
        if (text.isEmpty()) return ParsedComputerIntent.Unknown
        val low = text.lowercase(Locale.US).trimEnd('.', '?', '!', '।').trim()

        if (STOP_SCROLL_WORDS.any { low.contains(it) }) {
            return ParsedComputerIntent.StopScrolling
        }
        if (DONT_CLICK_WORDS.any { low.contains(it) }) {
            return ParsedComputerIntent.DontClick
        }
        if (STOP_WORDS.any { low == it || low.startsWith("$it ") }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.CANCEL_ACTION,
                    humanExplanation = "Cancel the current Android task immediately.",
                    riskCategory = "control"
                )
            )
        }
        if (PAUSE_WORDS.any { low == it || (it.length >= 5 && low.startsWith("$it ")) }) {
            return ParsedComputerIntent.Pause
        }
        if (RESUME_WORDS.any { low == it }) {
            return ParsedComputerIntent.Resume
        }
        if (BACK_WORDS.any { low == it }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.PRESS_BACK,
                    humanExplanation = "Navigate back to the previous screen or app."
                )
            )
        }
        if (HOME_WORDS.any { low == it }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.PRESS_HOME,
                    humanExplanation = "Return to the Android home screen."
                )
            )
        }
        if (READ_WORDS.any { low.contains(it) }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.READ_SCREEN,
                    humanExplanation = "Read and summarize the visible Android screen."
                )
            )
        }
        if (COPY_WORDS.any { low.contains(it) }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.SELECT_ELEMENT,
                    targetQuery = "Copy",
                    humanExplanation = "Select and copy the requested text."
                )
            )
        }

        // Ordinal selection ("Use the second result", "দ্বিতীয়টা খোলো")
        ORDINAL_EN.matchEntire(text)?.let { m ->
            val ord = when (m.groupValues[1].lowercase(Locale.US)) {
                "first", "1st" -> 1
                "second", "2nd" -> 2
                "third", "3rd" -> 3
                "fourth", "4th" -> 4
                "fifth", "5th" -> 5
                else -> 1
            }
            return ParsedComputerIntent.SelectOrdinal(ord, text)
        }
        ORDINAL_BN.matchEntire(text)?.let { m ->
            val ord = when (m.groupValues[1]) {
                "প্রথম" -> 1
                "দ্বিতীয়" -> 2
                "তৃতীয়" -> 3
                "চতুর্থ" -> 4
                "পঞ্চম" -> 5
                else -> 1
            }
            return ParsedComputerIntent.SelectOrdinal(ord, text)
        }

        // Scroll / swipe commands (Bangla + English, all 4 directions)
        val swipeDir = when {
            (low.contains("নিচে") && (low.contains("scroll") || low.contains("নামাও") || low.contains("স্ক্রল") || low.contains("সোয়াইপ"))) ||
                low.contains("scroll down") || low.contains("swipe down") -> "down"
            (low.contains("উপরে") && (low.contains("scroll") || low.contains("তোলো") || low.contains("স্ক্রল") || low.contains("সোয়াইপ"))) ||
                low.contains("scroll up") || low.contains("swipe up") -> "up"
            (low.contains("বামে") && (low.contains("scroll") || low.contains("স্ক্রল") || low.contains("সোয়াইপ") || low.contains("swipe"))) ||
                low.contains("scroll left") || low.contains("swipe left") -> "left"
            (low.contains("ডানে") && (low.contains("scroll") || low.contains("স্ক্রল") || low.contains("সোয়াইপ") || low.contains("swipe"))) ||
                low.contains("scroll right") || low.contains("swipe right") -> "right"
            else -> null
        }
        if (swipeDir != null) {
            val isSwipe = low.contains("swipe") || low.contains("সোয়াইপ")
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = if (isSwipe) ComputerActionType.SWIPE else ComputerActionType.SCROLL,
                    direction = swipeDir,
                    humanExplanation = "${if (isSwipe) "Swipe" else "Scroll"} $swipeDir on the current screen."
                )
            )
        }

        // Screenshot intent
        if (low.contains("take screenshot") || low == "screenshot" || low.contains("স্ক্রিনশট")) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.CAPTURE_SCREEN,
                    humanExplanation = "Capture a screenshot of the current screen."
                )
            )
        }

        // Phone mode / quick settings shortcuts (English + Bangla)
        val modeSettingKey = when {
            low.contains("wifi") || low.contains("wi-fi") || low.contains("ওয়াইফাই") -> "wifi"
            low.contains("bluetooth") || low.contains("ব্লুটুথ") -> "bluetooth"
            low.contains("hotspot") || low.contains("হটস্পট") -> "hotspot"
            low.contains("airplane") || low.contains("flight mode") || low.contains("ফ্লাইট মোড") || low.contains("এয়ারপ্লেন মোড") -> "airplane"
            low.contains("mobile data") || low.contains("মোবাইল ডেটা") -> "internet"
            low.contains("battery saver") || low.contains("ব্যাটারি সেভার") -> "battery saver"
            low.contains("dark mode") || low.contains("ডার্ক মোড") -> "display"
            low.contains("dnd") || low.contains("do not disturb") -> "dnd"
            low.contains("nfc") -> "nfc"
            low.contains("vpn") -> "vpn"
            low.contains("location") || low.contains("gps") -> "location"
            else -> null
        }
        if (modeSettingKey != null && (
                low.contains("open") || low.contains("turn on") || low.contains("turn off") ||
                    low.contains("enable") || low.contains("disable") || low.contains("toggle") ||
                    low.contains("খোলো") || low.contains("চালু") || low.contains("বন্ধ") ||
                    low == modeSettingKey || low == "wi-fi"
                )
        ) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.OPEN_SETTING,
                    settingKey = modeSettingKey,
                    appName = "Settings",
                    humanExplanation = "Open $modeSettingKey controls."
                )
            )
        }

        // Dynamic live redirection ("Actually, open Firefox instead", "এটা বাদ দাও, অন্য অ্যাপ খোলো")
        EN_REDIRECT.matchEntire(text)?.let {
            return ParsedComputerIntent.Redirect(it.groupValues[1].trim(), text)
        }
        EN_REDIRECT_SHORT.matchEntire(text)?.let {
            return ParsedComputerIntent.Redirect(it.groupValues[1].trim(), text)
        }
        if (text.startsWith("এটা বাদ দাও") || text.startsWith("না,") || text.contains("ব্যবহার করো") || text.contains("তার বদলে")) {
            BN_REDIRECT.matchEntire(text)?.let {
                return ParsedComputerIntent.Redirect(it.groupValues[1].trim(), text)
            }
        }

        // Multi-step search intent ("YouTube-এ একটা tutorial খুঁজে দাও")
        BN_SEARCH.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim()
            val query = m.groupValues[2].trim()
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.OPEN_APP,
                    appName = app,
                    text = query,
                    expectedState = "search:$query",
                    humanExplanation = "Open $app and search for \"$query\"."
                )
            )
        }

        // Open app commands ("Chrome খোলো", "Settings-এ যাও", "Open Chrome")
        BANGLA_OPEN_SUFFIX.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotBlank() && !app.contains("বাটন")) {
                return ParsedComputerIntent.Action(
                    ComputerActionRequest(
                        type = ComputerActionType.OPEN_APP,
                        appName = app,
                        humanExplanation = "Open $app."
                    )
                )
            }
        }
        EN_OPEN_PREFIX.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.equals("settings", ignoreCase = true)) {
                return ParsedComputerIntent.Action(
                    ComputerActionRequest(
                        type = ComputerActionType.OPEN_SETTING,
                        settingKey = "settings",
                        appName = "Settings",
                        humanExplanation = "Open Android Settings."
                    )
                )
            }
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.OPEN_APP,
                    appName = app,
                    humanExplanation = "Open $app."
                )
            )
        }

        // Tap / button commands
        EN_TAP.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.TAP,
                    targetQuery = target,
                    humanExplanation = "Tap \"$target\"."
                )
            )
        }
        BN_TAP.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank()) {
                return ParsedComputerIntent.Action(
                    ComputerActionRequest(
                        type = ComputerActionType.TAP,
                        targetQuery = target,
                        humanExplanation = "Tap \"$target\"."
                    )
                )
            }
        }

        return ParsedComputerIntent.Unknown
    }

    private val AMBIGUOUS_HIGH_RISK = listOf(
        "send it", "pay it", "pay now", "delete it", "delete this", "remove it", "transfer money",
        "পাঠিয়ে দাও", "পাঠাও", "পেমেন্ট করো", "মুছে ফেলো", "ডিলিট করো"
    )
    private val CONTEXT_TAP_IT = listOf("tap it", "click it", "click that", "tap that", "press it", "এটা চাপ দাও", "ওইটা চাপ দাও")
    private val CONTEXT_OPEN_IT = listOf("open it", "launch it", "এটা খোলো", "ওইটা খোলো")

    /**
     * Resolves conversational references using prior context and asks for clarification
     * instead of guessing on ambiguous high-risk commands (Bangla & English).
     */
    fun resolveContextual(
        raw: String,
        lastTargetLabel: String = "",
        lastAppName: String = ""
    ): ParsedComputerIntent {
        val text = raw.trim()
        if (text.isEmpty()) return ParsedComputerIntent.Unknown
        val low = text.lowercase(Locale.US).trimEnd('.', '?', '!', '।').trim()
        val hasBangla = text.any { it in '\u0980'..'\u09FF' }

        if (AMBIGUOUS_HIGH_RISK.any { low == it }) {
            val q = if (hasBangla) {
                "আপনি ঠিক কোন আইটেম বা প্রাপকের জন্য \"$text\" করতে চান, অনুগ্রহ করে পরিষ্কার করে বলুন।"
            } else {
                "Before I proceed, please specify exactly which item or recipient you mean for \"$text\"."
            }
            return ParsedComputerIntent.NeedsClarification(q, text)
        }
        if (CONTEXT_TAP_IT.any { low == it }) {
            return if (lastTargetLabel.isNotBlank()) {
                ParsedComputerIntent.Action(
                    ComputerActionRequest(
                        type = ComputerActionType.TAP,
                        targetQuery = lastTargetLabel,
                        humanExplanation = "Tap \"$lastTargetLabel\"."
                    )
                )
            } else {
                ParsedComputerIntent.NeedsClarification(
                    if (hasBangla) "কোন বাটনে চাপ দেব?" else "Which button should I tap?",
                    text
                )
            }
        }
        if (CONTEXT_OPEN_IT.any { low == it }) {
            return if (lastAppName.isNotBlank()) {
                ParsedComputerIntent.Action(
                    ComputerActionRequest(
                        type = ComputerActionType.OPEN_APP,
                        appName = lastAppName,
                        humanExplanation = "Open $lastAppName."
                    )
                )
            } else {
                ParsedComputerIntent.NeedsClarification(
                    if (hasBangla) "কোন অ্যাপ খুলব?" else "Which app should I open?",
                    text
                )
            }
        }
        return parse(text)
    }
}
