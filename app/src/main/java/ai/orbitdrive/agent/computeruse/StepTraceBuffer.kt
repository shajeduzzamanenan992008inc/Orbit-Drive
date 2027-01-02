package ai.orbitdrive.agent.computeruse

import java.util.ArrayDeque

/**
 * Privacy-safe concise execution trace entry for diagnostics and reliability monitoring.
 * Strictly NEVER stores raw message bodies, typed text, passwords, or OTP codes.
 */
data class StepTraceEntry(
    val stepNumber: Int,
    val actionType: String,
    val packageName: String,
    val targetLabel: String,
    val outcome: String,
    val latencyMs: Long,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Bounded thread-safe ring buffer recording recent automation step traces with automatic
 * redaction of sensitive text/message payloads.
 */
object StepTraceBuffer {
    const val MAX_ENTRIES = 40
    private val lock = Any()
    private val buffer = ArrayDeque<StepTraceEntry>(MAX_ENTRIES)

    private val REDACTED_PATTERNS = listOf(
        Regex("""(?i)\b(?:otp|pin|passcode|password|cvv|secret|token|bearer)\b\s*[:=-]?\s*\S+"""),
        Regex("""\b\d{4,8}\b""")
    )

    fun record(
        stepNumber: Int,
        actionType: ComputerActionType,
        packageName: String,
        targetLabel: String,
        outcome: String,
        latencyMs: Long,
        typedTextLength: Int = 0,
        timestampMs: Long = System.currentTimeMillis()
    ): StepTraceEntry {
        val safeTarget = when {
            actionType == ComputerActionType.TYPE_TEXT && typedTextLength > 0 ->
                "${redact(targetLabel).ifBlank { "input" }} [redacted ${typedTextLength}c]"
            else -> redact(targetLabel).take(48)
        }
        val entry = StepTraceEntry(
            stepNumber = stepNumber,
            actionType = actionType.name,
            packageName = packageName.take(64),
            targetLabel = safeTarget,
            outcome = redact(outcome).take(48),
            latencyMs = latencyMs.coerceAtLeast(0L),
            timestampMs = timestampMs
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) buffer.removeFirst()
            buffer.addLast(entry)
        }
        return entry
    }

    fun snapshot(): List<StepTraceEntry> = synchronized(lock) { buffer.toList() }

    fun latest(): StepTraceEntry? = synchronized(lock) { buffer.lastOrNull() }

    fun clear() {
        synchronized(lock) { buffer.clear() }
    }

    fun redact(raw: String): String {
        var out = raw.trim()
        if (out.isEmpty()) return ""
        for (pattern in REDACTED_PATTERNS) {
            out = pattern.replace(out, "[redacted]")
        }
        return out
    }
}
