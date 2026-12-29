package ai.orbitdrive.agent.brain

import java.util.Locale

/**
 * Clean-room Streaming Line-DSL Parser for OrbitDrive 3.5 ("OrbitDrive Edition").
 *
 * Production Hardening Highlights:
 * - Buffers partial `<think>` / `</think>` tags split across SSE token boundaries (`"<thi"` + `"nk>"`).
 * - Suppresses fenced ```` ```skydive-memory ... ``` ```` blocks during live streaming so TTS never
 *   speaks internal memory blocks aloud (while returning raw captured memory blocks for persistence).
 * - Requires UPPERCASE DSL verbs (or `SAY:`) for mutating phone commands so natural conversational
 *   prose starting with `"Open..."`, `"Play..."`, `"Wait..."`, or `"Home..."` is spoken as prose
 *   rather than accidentally executing phone actions!
 * - Handles multi-line `HOLO_HUD { ... }` JSON payloads, `SAY:` colon syntax, `WAIT 1.5s`,
 *   `SCROLL left/right`, and English apostrophes (`Owner's`, `Don't`) inside unquoted tokens.
 */
sealed class OrbitDriveDslCommand {
    data class Say(val text: String) : OrbitDriveDslCommand()
    data class Open(val appOrUrl: String) : OrbitDriveDslCommand()
    data class TapNode(val nodeId: String) : OrbitDriveDslCommand()
    data class TapText(val query: String) : OrbitDriveDslCommand()
    data class TapNorm(val x1000: Int, val y1000: Int, val label: String) : OrbitDriveDslCommand()
    data class Type(val text: String) : OrbitDriveDslCommand()
    data class Scroll(val direction: String) : OrbitDriveDslCommand()
    data class WaitMs(val ms: Long) : OrbitDriveDslCommand()
    data class WaitText(val text: String) : OrbitDriveDslCommand()
    data class DrawInk(val kind: String, val x1000: Int, val y1000: Int, val label: String) : OrbitDriveDslCommand()
    data object ShowNumbers : OrbitDriveDslCommand()
    data object ClearInk : OrbitDriveDslCommand()
    data class HoloHud(val jsonPayload: String) : OrbitDriveDslCommand()
    data class HoloCallout(val kind: String, val x1000: Int, val y1000: Int, val title: String, val detail: String) : OrbitDriveDslCommand()
    data object HoloClear : OrbitDriveDslCommand()
    data object ReadScreen : OrbitDriveDslCommand()
    data class RunAction(val instruction: String) : OrbitDriveDslCommand()
    data class ConfirmSend(val recipient: String, val message: String) : OrbitDriveDslCommand()
    data class Done(val summary: String = "") : OrbitDriveDslCommand()
}

class LineDslStreamParser {

    private val rawStreamBuffer = StringBuilder()
    private val buffer = StringBuilder()
    private val capturedMemoryBlocks = StringBuilder()
    private val pendingHoloJson = StringBuilder()

    private var insideCodeFence = false
    private var insideMemoryFence = false
    private var insideThinkTag = false
    private var collectingHoloJson = false
    private var holoBraceDepth = 0
    private var doneEmitted = false

    fun getCapturedMemoryPayload(): String = capturedMemoryBlocks.toString()

    fun feedChunk(chunk: String): List<OrbitDriveDslCommand> {
        if (chunk.isEmpty() || doneEmitted) return emptyList()
        buffer.append(stripThinkBlocksBoundarySafe(chunk, flushPartial = false))
        return drainAvailableLines(isFinalFlush = false)
    }

    private fun drainAvailableLines(isFinalFlush: Boolean): List<OrbitDriveDslCommand> {
        val emitted = ArrayList<OrbitDriveDslCommand>()
        while (true) {
            val nl = buffer.indexOf("\n")
            if (nl < 0) break
            val line = buffer.substring(0, nl)
            buffer.delete(0, nl + 1)
            processCompleteLine(line, emitted)
            if (doneEmitted) {
                buffer.clear()
                return emitted
            }
        }

        if (isFinalFlush && buffer.isNotEmpty() && !doneEmitted) {
            val rem = buffer.toString()
            buffer.clear()
            processCompleteLine(rem, emitted)
            if (collectingHoloJson && pendingHoloJson.isNotEmpty()) {
                emitted.add(OrbitDriveDslCommand.HoloHud(pendingHoloJson.toString().trim()))
                pendingHoloJson.clear()
                collectingHoloJson = false
                holoBraceDepth = 0
            }
            return emitted
        }

        // Early sentence flush for plain conversational prose so TTS starts speaking sentence 1
        // immediately while the LLM is still streaming sentence 2+!
        if (!insideCodeFence && !insideMemoryFence && !insideThinkTag && !collectingHoloJson && buffer.length >= 9) {
            val preview = buffer.toString().trimStart()
            val rawVerbToken = extractVerbToken(preview)
            val looksLikeDslOrFence = isStrictDslVerb(rawVerbToken) || preview.startsWith("```") || preview.startsWith("<")
            if (!looksLikeDslOrFence) {
                val boundary = findEarlySentenceBoundary(buffer)
                if (boundary > 0) {
                    val sentence = buffer.substring(0, boundary).trim()
                    buffer.delete(0, boundary)
                    if (sentence.isNotEmpty()) {
                        emitted.add(OrbitDriveDslCommand.Say(unquote(sentence)))
                    }
                }
            }
        }
        return emitted
    }

    private fun processCompleteLine(rawLine: String, emitted: MutableList<OrbitDriveDslCommand>) {
        val trimmed = rawLine.trim()
        if (insideMemoryFence) {
            capturedMemoryBlocks.append(rawLine).append('\n')
            if (trimmed.startsWith("```")) {
                insideMemoryFence = false
            }
            return
        }
        if (trimmed.startsWith("```skydive-memory", ignoreCase = true)) {
            insideMemoryFence = true
            capturedMemoryBlocks.append(rawLine).append('\n')
            return
        }
        if (collectingHoloJson) {
            pendingHoloJson.append('\n').append(rawLine)
            holoBraceDepth += countNetBraces(rawLine)
            if (holoBraceDepth <= 0) {
                val fullJson = pendingHoloJson.toString().trim()
                pendingHoloJson.clear()
                collectingHoloJson = false
                holoBraceDepth = 0
                if (fullJson.isNotEmpty()) {
                    emitted.add(OrbitDriveDslCommand.HoloHud(fullJson))
                }
            }
            return
        }

        parseSingleLine(rawLine)?.let { cmd ->
            emitted.add(cmd)
            if (cmd is OrbitDriveDslCommand.Done) {
                doneEmitted = true
            }
        }
    }

    /** Returns live partially streamed plain text for real-time on-screen typing captions. */
    fun peekLiveText(): String {
        if (insideThinkTag || insideCodeFence || insideMemoryFence || collectingHoloJson || buffer.isEmpty()) return ""
        val trimmed = buffer.toString().trimStart()
        val rawVerbToken = extractVerbToken(trimmed)
        if (isStrictDslVerb(rawVerbToken) || trimmed.startsWith("```") || trimmed.startsWith("<")) return ""
        return trimmed.take(180)
    }

    private fun findEarlySentenceBoundary(sb: CharSequence): Int {
        for (i in 6 until sb.length - 1) {
            val ch = sb[i]
            val next = sb[i + 1]
            if (ch == '.' && (sb[i-1].isDigit() || sb.subSequence(0,i).toString().substringAfterLast(' ').length <= 3)) continue
            if ((ch == '.' || ch == '!' || ch == '?' || ch == '।') && next.isWhitespace()) {
                return i + 1
            }
        }
        return -1
    }

    fun flushRemaining(): List<OrbitDriveDslCommand> {
        if (doneEmitted) {
            rawStreamBuffer.clear()
            buffer.clear()
            return emptyList()
        }
        val tail = stripThinkBlocksBoundarySafe("", flushPartial = true)
        if (tail.isNotEmpty()) buffer.append(tail)
        return drainAvailableLines(isFinalFlush = true)
    }

    fun parseFullText(fullText: String): List<OrbitDriveDslCommand> {
        reset()
        val out = ArrayList<OrbitDriveDslCommand>()
        out.addAll(feedChunk(fullText))
        out.addAll(flushRemaining())
        return out
    }

    fun reset() {
        rawStreamBuffer.clear()
        buffer.clear()
        capturedMemoryBlocks.clear()
        pendingHoloJson.clear()
        insideCodeFence = false
        insideMemoryFence = false
        insideThinkTag = false
        collectingHoloJson = false
        holoBraceDepth = 0
        doneEmitted = false
    }

    /**
     * Boundary-safe `<think>...</think>` stripper: holds back any trailing prefix of `<think>` or
     * `</think>` (e.g. `"<thi"`) at SSE chunk edges so split tags never leak into TTS speech!
     */
    private fun stripThinkBlocksBoundarySafe(chunk: String, flushPartial: Boolean): String {
        if (chunk.isNotEmpty()) rawStreamBuffer.append(chunk)
        if (rawStreamBuffer.isEmpty()) return ""

        val work = rawStreamBuffer.toString()
        rawStreamBuffer.clear()
        val out = StringBuilder(work.length)
        var idx = 0

        while (idx < work.length) {
            if (insideThinkTag) {
                val endIdx = work.indexOf("</think>", idx, ignoreCase = true)
                if (endIdx >= 0) {
                    insideThinkTag = false
                    idx = endIdx + "</think>".length
                } else {
                    if (!flushPartial) {
                        val keepTail = trailingPartialPrefixLength(work.substring(idx), "</think>")
                        if (keepTail > 0) {
                            rawStreamBuffer.append(work.substring(work.length - keepTail))
                        }
                    }
                    return out.toString()
                }
            } else {
                val startIdx = work.indexOf("<think>", idx, ignoreCase = true)
                if (startIdx >= 0) {
                    out.append(work, idx, startIdx)
                    insideThinkTag = true
                    idx = startIdx + "<think>".length
                } else {
                    val rest = work.substring(idx)
                    if (!flushPartial) {
                        val keepTail = trailingPartialPrefixLength(rest, "<think>")
                        if (keepTail > 0) {
                            out.append(rest, 0, rest.length - keepTail)
                            rawStreamBuffer.append(rest.substring(rest.length - keepTail))
                            return out.toString()
                        }
                    }
                    out.append(rest)
                    return out.toString()
                }
            }
        }
        return out.toString()
    }

    private fun trailingPartialPrefixLength(text: String, tagLower: String): Int {
        val maxCheck = minOf(text.length, tagLower.length - 1)
        for (len in maxCheck downTo 1) {
            val suffix = text.substring(text.length - len)
            if (tagLower.startsWith(suffix, ignoreCase = true)) {
                return len
            }
        }
        return 0
    }

    companion object {
        private val LEADING_BULLET_REGEX = Regex("^\\s*(?:[-*•]|\\d+[.)])\\s*")
        private val KNOWN_VERBS = setOf(
            "SAY", "OPEN", "TAP", "TAP_TEXT", "TAP_NORM", "CLICK",
            "TYPE", "WRITE", "SCROLL", "WAIT", "SLEEP", "WAIT_TEXT",
            "DRAW", "POINT", "SHOW_NUMBERS", "CLEAR_INK", "READ_SCREEN",
            "HOLO_HUD", "HOLO_CALLOUT", "HOLO_CLEAR",
            "TORCH", "VOLUME", "BRIGHTNESS", "CLOSE", "HOME", "BACK",
            "RECENTS", "SCREENSHOT", "LOCK", "YOUTUBE", "SEARCH",
            "TIMER", "ALARM", "SKIP_AD", "MEDIA", "SWIPE", "PLAY",
            "CONFIRM_SEND", "DONE", "FINISH"
        )
    }

    private fun extractVerbToken(s: String): String {
        val idx = s.indexOfFirst { it.isWhitespace() || it == '(' || it == ':' }
        return if (idx < 0) s else s.substring(0, idx)
    }

    private fun isStrictDslVerb(rawToken: String): Boolean {
        if (rawToken.isEmpty()) return false
        // Require uppercase DSL verb so natural sentences ("Open source...", "Play is...", "Wait a sec...")
        // are spoken naturally instead of misfiring phone actions!
        val isAllUpper = rawToken.all { !it.isLetter() || it.isUpperCase() }
        return isAllUpper && rawToken in KNOWN_VERBS
    }

    private fun countNetBraces(s: String): Int {
        var depth = 0
        var inQuotes = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inQuotes) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == '"') inQuotes = false
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    '{' -> depth++
                    '}' -> depth--
                }
            }
            i++
        }
        return depth
    }

    private fun parseSingleLine(rawLine: String): OrbitDriveDslCommand? {
        var line = rawLine.trim()
        if (line.isEmpty()) return null
        if (line.startsWith("```")) {
            insideCodeFence = !insideCodeFence
            return null
        }

        line = line.replace(LEADING_BULLET_REGEX, "").trim()
        if (line.startsWith("`") && line.endsWith("`") && line.length >= 2) {
            line = line.substring(1, line.length - 1).trim()
        }
        if (line.isEmpty() || line.startsWith("//") || line.startsWith("# ")) return null

        val firstDelim = line.indexOfFirst { it.isWhitespace() || it == '(' || it == ':' }
        val exactVerbToken = if (firstDelim < 0) line else line.substring(0, firstDelim)
        val allowCaseInsensitiveSay = exactVerbToken.equals("SAY", ignoreCase = true) &&
            firstDelim >= 0 && (line[firstDelim] == ':' || line.substring(firstDelim).trimStart().startsWith("\""))

        if (!isStrictDslVerb(exactVerbToken) && !allowCaseInsensitiveSay) {
            val cleanProse = unquote(line)
            return if (cleanProse.isNotBlank()) OrbitDriveDslCommand.Say(cleanProse) else null
        }

        val rawVerb = exactVerbToken.uppercase(Locale.US)
        var rest = if (firstDelim < 0) "" else line.substring(firstDelim).trimStart()
        if (rest.startsWith(":")) {
            rest = rest.substring(1).trimStart()
        }
        if (rest.startsWith("(") && rest.endsWith(")") && rest.length >= 2) {
            rest = rest.substring(1, rest.length - 1).trim()
        }

        return when (rawVerb) {
            "SAY" -> {
                val msg = unquote(rest)
                if (msg.isNotEmpty()) OrbitDriveDslCommand.Say(msg) else null
            }
            "OPEN" -> {
                val target = unquote(rest)
                if (target.isNotEmpty()) OrbitDriveDslCommand.Open(target) else null
            }
            "TAP", "CLICK" -> {
                val arg = unquote(rest)
                when {
                    arg.startsWith("#P", ignoreCase = true) -> OrbitDriveDslCommand.TapNode(arg.uppercase(Locale.US))
                    arg.startsWith("#") && arg.drop(1).all { it.isDigit() } -> OrbitDriveDslCommand.TapNode("#P${arg.drop(1)}")
                    else -> {
                        val tokens = tokenizeRespectingQuotes(rest)
                        if (tokens.size >= 2 && tokens[0].toIntOrNull() != null && tokens[1].toIntOrNull() != null) {
                            OrbitDriveDslCommand.TapNorm(
                                x1000 = tokens[0].toInt().coerceIn(0, 1000),
                                y1000 = tokens[1].toInt().coerceIn(0, 1000),
                                label = tokens.drop(2).joinToString(" ").trim()
                            )
                        } else if (arg.isNotEmpty()) {
                            OrbitDriveDslCommand.TapText(arg)
                        } else null
                    }
                }
            }
            "TAP_TEXT" -> {
                val q = unquote(rest)
                if (q.isNotEmpty()) OrbitDriveDslCommand.TapText(q) else null
            }
            "TAP_NORM" -> {
                val tokens = tokenizeRespectingQuotes(rest)
                val x = tokens.getOrNull(0)?.toIntOrNull() ?: return null
                val y = tokens.getOrNull(1)?.toIntOrNull() ?: return null
                val lbl = tokens.drop(2).joinToString(" ").trim()
                OrbitDriveDslCommand.TapNorm(x.coerceIn(0, 1000), y.coerceIn(0, 1000), lbl)
            }
            "TYPE", "WRITE" -> {
                val txt = unquote(rest)
                if (txt.isNotEmpty()) OrbitDriveDslCommand.Type(txt) else null
            }
            "SCROLL" -> {
                val dir = unquote(rest).lowercase(Locale.US).let {
                    when {
                        it.contains("left") || it.contains("बाएं") -> "left"
                        it.contains("right") || it.contains("दाएं") -> "right"
                        it.contains("up") || it.contains("upar") || it.contains("ऊपर") -> "up"
                        else -> "down"
                    }
                }
                OrbitDriveDslCommand.Scroll(dir)
            }
            "WAIT", "SLEEP" -> {
                val ms = parseWaitDurationMs(unquote(rest))
                OrbitDriveDslCommand.WaitMs(ms.coerceIn(50L, 5000L))
            }
            "WAIT_TEXT" -> {
                val txt = unquote(rest)
                if (txt.isNotEmpty()) OrbitDriveDslCommand.WaitText(txt) else null
            }
            "DRAW", "POINT" -> {
                val tokens = tokenizeRespectingQuotes(rest)
                if (rawVerb == "POINT") {
                    val x = tokens.getOrNull(0)?.toIntOrNull() ?: 500
                    val y = tokens.getOrNull(1)?.toIntOrNull() ?: 500
                    val lbl = tokens.drop(2).joinToString(" ")
                    OrbitDriveDslCommand.DrawInk("spotlight", x.coerceIn(0, 1000), y.coerceIn(0, 1000), lbl)
                } else {
                    val kind = tokens.getOrNull(0)?.lowercase(Locale.US) ?: "spotlight"
                    val x = tokens.getOrNull(1)?.toIntOrNull() ?: 500
                    val y = tokens.getOrNull(2)?.toIntOrNull() ?: 500
                    val lbl = tokens.drop(3).joinToString(" ")
                    OrbitDriveDslCommand.DrawInk(kind, x.coerceIn(0, 1000), y.coerceIn(0, 1000), lbl)
                }
            }
            "SHOW_NUMBERS" -> OrbitDriveDslCommand.ShowNumbers
            "CLEAR_INK" -> OrbitDriveDslCommand.ClearInk
            "HOLO_HUD" -> {
                val trimmedRest = rest.trim()
                if (trimmedRest.isEmpty()) return null
                val depth = countNetBraces(trimmedRest)
                if (trimmedRest.startsWith("{") && depth > 0) {
                    collectingHoloJson = true
                    holoBraceDepth = depth
                    pendingHoloJson.clear()
                    pendingHoloJson.append(trimmedRest)
                    null
                } else {
                    OrbitDriveDslCommand.HoloHud(trimmedRest)
                }
            }
            "HOLO_CALLOUT" -> {
                val tokens = tokenizeRespectingQuotes(rest)
                val kind = tokens.getOrNull(0)?.lowercase(Locale.US) ?: "ring"
                val x = (tokens.getOrNull(1)?.toIntOrNull() ?: 500).coerceIn(0, 1000)
                val y = (tokens.getOrNull(2)?.toIntOrNull() ?: 500).coerceIn(0, 1000)
                val title = tokens.getOrNull(3).orEmpty().take(40)
                val detail = tokens.drop(4).joinToString(" ").trim().take(90)
                OrbitDriveDslCommand.HoloCallout(kind, x, y, title, detail)
            }
            "HOLO_CLEAR" -> OrbitDriveDslCommand.HoloClear
            "READ_SCREEN" -> OrbitDriveDslCommand.ReadScreen
            "TORCH" -> OrbitDriveDslCommand.RunAction("torch ${unquote(rest).ifBlank { "toggle" }}")
            "VOLUME" -> OrbitDriveDslCommand.RunAction("volume ${unquote(rest)}")
            "BRIGHTNESS" -> OrbitDriveDslCommand.RunAction("brightness ${unquote(rest)}")
            "CLOSE" -> OrbitDriveDslCommand.RunAction("close ${unquote(rest)}")
            "HOME" -> OrbitDriveDslCommand.RunAction("go home")
            "BACK" -> OrbitDriveDslCommand.RunAction("go back")
            "RECENTS" -> OrbitDriveDslCommand.RunAction("recent apps")
            "SCREENSHOT" -> OrbitDriveDslCommand.RunAction("take screenshot")
            "LOCK" -> OrbitDriveDslCommand.RunAction("lock screen")
            "YOUTUBE" -> OrbitDriveDslCommand.RunAction("open YouTube and play ${unquote(rest)}")
            "PLAY" -> OrbitDriveDslCommand.RunAction("play ${unquote(rest)}")
            "SEARCH" -> OrbitDriveDslCommand.RunAction("search for ${unquote(rest)}")
            "TIMER" -> OrbitDriveDslCommand.RunAction("set timer for ${unquote(rest)}")
            "ALARM" -> OrbitDriveDslCommand.RunAction("set alarm for ${unquote(rest)}")
            "SKIP_AD" -> OrbitDriveDslCommand.RunAction("skip ad")
            "MEDIA" -> OrbitDriveDslCommand.RunAction("${unquote(rest).lowercase(Locale.US)} music")
            "SWIPE" -> OrbitDriveDslCommand.RunAction("swipe ${unquote(rest).ifBlank { "down" }}")
            "CONFIRM_SEND" -> {
                val tokens = tokenizeRespectingQuotes(rest)
                val recipient = tokens.getOrNull(0).orEmpty().ifBlank { "Contact" }
                val message = tokens.drop(1).joinToString(" ").ifBlank { "Hi" }
                OrbitDriveDslCommand.ConfirmSend(recipient, message)
            }
            "DONE", "FINISH" -> OrbitDriveDslCommand.Done(unquote(rest))
            else -> null
        }
    }

    private fun parseWaitDurationMs(raw: String): Long {
        val t = raw.trim().lowercase(Locale.US)
        if (t.isEmpty()) return 600L
        if (t.endsWith("ms")) {
            return t.removeSuffix("ms").trim().toDoubleOrNull()?.toLong() ?: 600L
        }
        if (t.endsWith("s") || t.endsWith("sec") || t.endsWith("secs")) {
            val num = t.replace(Regex("[a-z]+$"), "").trim().toDoubleOrNull()
            if (num != null) return (num * 1000.0).toLong()
        }
        val num = t.toDoubleOrNull()
        if (num != null) {
            // Values <= 15 without unit are likely seconds ("WAIT 1.5" -> 1500ms); > 15 are ms ("WAIT 600")
            return if (num <= 15.0 && t.contains('.')) (num * 1000.0).toLong() else num.toLong()
        }
        return t.filter { it.isDigit() }.toLongOrNull() ?: 600L
    }

    private fun unquote(s: String): String {
        val t = s.trim()
            .replace('“', '"')
            .replace('”', '"')
            .replace('‘', '\'')
            .replace('’', '\'')
        return if (t.length >= 2 && ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'")))) {
            t.substring(1, t.length - 1).replace("\\\"", "\"").replace("\\'", "'").trim()
        } else {
            t
        }
    }

    private fun tokenizeRespectingQuotes(input: String): List<String> {
        val normalized = input.replace('“', '"').replace('”', '"').replace('‘', '\'').replace('’', '\'')
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuote = false
        var quoteChar = '"'
        var i = 0
        while (i < normalized.length) {
            val c = normalized[i]
            if (inQuote) {
                if (c == '\\' && i + 1 < normalized.length) {
                    cur.append(normalized[i + 1])
                    i += 2
                    continue
                } else if (c == quoteChar) {
                    inQuote = false
                } else {
                    cur.append(c)
                }
            } else {
                when {
                    c == '"' -> {
                        inQuote = true
                        quoteChar = '"'
                    }
                    c == '\'' && cur.isEmpty() -> {
                        // Only treat single quote as delimiter at token start so apostrophes ("Owner's", "Don't") stay intact!
                        inQuote = true
                        quoteChar = '\''
                    }
                    c.isWhitespace() || c == ',' -> {
                        if (cur.isNotEmpty()) {
                            out.add(cur.toString())
                            cur.clear()
                        }
                    }
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
