package ai.orbitdrive.agent.security

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@Serializable
enum class AuditCategory {
    ACCESSIBILITY,
    APP_CONTROL,
    SETTINGS,
    HARDWARE,
    VOICE,
    SAFETY,
    PERMISSION,
    MEDIA,
    FILE,
    NOTIFICATION,
    REMOTE,
    EMERGENCY_STOP
}

@Serializable
enum class AuditOutcome {
    ALLOWED,
    CONFIRMED,
    BLOCKED,
    FAILED,
    CANCELLED,
    STOPPED
}

@Serializable
data class AuditLogEntry(
    val id: Long,
    val timestampMs: Long,
    val category: AuditCategory,
    val action: String,
    val outcome: AuditOutcome,
    val detail: String
)

/**
 * Redacted, bounded, auditable activity log for Mode A automation actions.
 * - Never records passwords, OTPs, 6-digit auth codes, Bearer tokens, or API keys.
 * - Never stores raw audio, screenshots, contact dumps, or private notification bodies.
 * - Supports user-initiated inspection and instant full deletion.
 */
object ModeAAuditLog {
    private const val PREFS_NAME = "orbitdrive_mode_a_audit"
    private const val KEY_ENTRIES = "entries_json"
    private const val MAX_ENTRIES = 100

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = ReentrantLock()
    private val buffer = ArrayDeque<AuditLogEntry>(MAX_ENTRIES)
    private var nextId = 1L

    private val secretPatterns = listOf(
        Regex("""(?i)\b(AIza[0-9A-Za-z\-_]{16,})"""),
        Regex("""(?i)\b(sk-[0-9A-Za-z\-_]{16,})"""),
        Regex("""(?i)\b(bearer\s+)[0-9A-Za-z.\-_]{10,}"""),
        Regex("""(?i)((?:password|passcode|otp|pin|token|secret|api_key|cvv)\s*[:=]\s*)[^\s,"']+"""),
        Regex("""\b\d{6}\b""")
    )

    fun redact(raw: String, maxLen: Int = 180): String {
        var out = raw.replace('\n', ' ').replace('\r', ' ').trim()
        for (pattern in secretPatterns) {
            out = when {
                pattern.pattern.contains("bearer", ignoreCase = true) ->
                    pattern.replace(out) { "${it.groupValues[1]}[REDACTED]" }
                pattern.pattern.contains("password", ignoreCase = true) ->
                    pattern.replace(out) { "${it.groupValues[1]}[REDACTED]" }
                else -> pattern.replace(out, "[REDACTED]")
            }
        }
        return if (out.length > maxLen) out.take(maxLen - 3) + "..." else out
    }

    fun record(
        category: AuditCategory,
        action: String,
        outcome: AuditOutcome,
        detail: String,
        context: Context? = null,
        nowMs: Long = System.currentTimeMillis()
    ): AuditLogEntry {
        val entry = lock.withLock {
            if (context != null && buffer.isEmpty()) {
                loadLocked(context)
            }
            val created = AuditLogEntry(
                id = nextId++,
                timestampMs = nowMs,
                category = category,
                action = redact(action, 64),
                outcome = outcome,
                detail = redact(detail, 180)
            )
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(created)
            if (context != null) {
                persistLocked(context)
            }
            created
        }
        return entry
    }

    fun entries(context: Context? = null): List<AuditLogEntry> = lock.withLock {
        if (context != null && buffer.isEmpty()) {
            loadLocked(context)
        }
        buffer.toList().asReversed()
    }

    fun clear(context: Context? = null) = lock.withLock {
        buffer.clear()
        if (context != null) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_ENTRIES)
                    .apply()
            }
        }
    }

    private fun loadLocked(context: Context) {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ENTRIES, null)
        }.getOrNull() ?: return
        val decoded = runCatching {
            json.decodeFromString<List<AuditLogEntry>>(raw)
        }.getOrNull() ?: return
        buffer.clear()
        decoded.takeLast(MAX_ENTRIES).forEach { buffer.addLast(it) }
        nextId = (buffer.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    private fun persistLocked(context: Context) {
        runCatching {
            val encoded = json.encodeToString(buffer.toList())
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES, encoded)
                .apply()
        }
    }
}
