package ai.orbitdrive.agent.computeruse

import java.util.Locale

sealed class ParsedComputerIntent {
    data class Action(val request: ComputerActionRequest) : ParsedComputerIntent()
    data class Redirect(val newAppOrGoal: String, val rawUtterance: String) : ParsedComputerIntent()
    data object Resume : ParsedComputerIntent()
    data object Unknown : ParsedComputerIntent()
}

/**
 * Natural Bangla and English intent parser for Orbit-Drive Android Computer Use.
 * Maps spoken/typed commands into validated [ComputerActionRequest] objects without bypassing safety gates.
 */
object BanglaEnglishIntentParser {

    private val STOP_WORDS = listOf(
        "কাজ বন্ধ করো", "এই কাজটা বন্ধ করো", "বন্ধ করো", "থামো", "থামুন", "বাতিল",
        "stop task", "cancel task", "stop orbit-drive", "stop orbitdrive", "emergency stop", "stop"
    )
    private val RESUME_WORDS = listOf(
        "আবার শুরু করো", "চালিয়ে যাও", "চালু করো", "resume", "continue", "resume orbit-drive"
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

    private val BANGLA_OPEN_SUFFIX = Regex("""^(.+?)\s*(?:খোলো|ওপেন করো|-এ যাও|এ যাও|খুলুন)[।?!.]*$""")
    private val EN_OPEN_PREFIX = Regex("""(?i)^(?:open|launch|go to|switch to)\s+(.+?)[.?!]*$""")
    private val EN_REDIRECT = Regex("""(?i)^(?:actually,?\s*)?(?:use|switch to|try)\s+(.+?)(?:\s+instead)?[.?!]*$""")
    private val BN_REDIRECT = Regex("""^(?:না,?\s*)?(.+?)\s*(?:ব্যবহার করো|দিয়ে করো|খোলো তার বদলে)[।?!.]*$""")
    private val BN_SEARCH = Regex("""^(.+?)(?:-এ|\s+এ)\s+(?:একটা\s+|একটি\s+)?(.+?)\s+(?:খুঁজে দাও|সার্চ করো|খোঁজো)[।?!.]*$""")
    private val EN_TAP = Regex("""(?i)^(?:tap|click|press)\s+(?:the\s+)?(.+?)(?:\s+button)?[.?!]*$""")
    private val BN_TAP = Regex("""^(?:এই\s+)?(.+?)\s*(?:বাটনে|টাতে|এ)?\s*চাপ দাও[।?!.]*$""")
    private val COPY_WORDS = listOf("copy করো", "কপি করো", "copy this", "copy text")

    fun parse(raw: String): ParsedComputerIntent {
        val text = raw.trim()
        if (text.isEmpty()) return ParsedComputerIntent.Unknown
        val low = text.lowercase(Locale.US).trimEnd('.', '?', '!', '।').trim()

        if (STOP_WORDS.any { low == it || low.startsWith("$it ") }) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.CANCEL_ACTION,
                    humanExplanation = "Cancel the current Android task immediately.",
                    riskCategory = "control"
                )
            )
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

        // Scroll commands (Bangla + English)
        if (low.contains("নিচে") && (low.contains("scroll") || low.contains("নামাও") || low.contains("স্ক্রল")) ||
            low.contains("scroll down")
        ) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.SCROLL,
                    direction = "down",
                    humanExplanation = "Scroll down on the current screen."
                )
            )
        }
        if (low.contains("উপরে") && (low.contains("scroll") || low.contains("তোলো") || low.contains("স্ক্রল")) ||
            low.contains("scroll up")
        ) {
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.SCROLL,
                    direction = "up",
                    humanExplanation = "Scroll up on the current screen."
                )
            )
        }

        // Dynamic live redirection ("Actually, use Firefox instead" / "না, Firefox ব্যবহার করো")
        EN_REDIRECT.matchEntire(text)?.let {
            return ParsedComputerIntent.Redirect(it.groupValues[1].trim(), text)
        }
        BN_REDIRECT.matchEntire(text)?.let {
            return ParsedComputerIntent.Redirect(it.groupValues[1].trim(), text)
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
            return ParsedComputerIntent.Action(
                ComputerActionRequest(
                    type = ComputerActionType.OPEN_APP,
                    appName = m.groupValues[1].trim(),
                    humanExplanation = "Open ${m.groupValues[1].trim()}."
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
}
