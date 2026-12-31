package ai.orbitdrive.agent.core

import kotlinx.serialization.Serializable

/**
 * Selection strategy for choosing an eligible Gemini API key from the unlimited pool.
 */
@Serializable
enum class GeminiKeySelectionStrategy(
    val wireValue: String,
    val displayLabel: String,
    val summary: String
) {
    PRIORITY(
        wireValue = "priority",
        displayLabel = "Priority order",
        summary = "Always picks the lowest priority number among healthy, ready keys."
    ),
    ROUND_ROBIN(
        wireValue = "round_robin",
        displayLabel = "Round robin",
        summary = "Distributes requests evenly across eligible keys in rotation."
    ),
    HEALTH_AWARE(
        wireValue = "health_aware",
        displayLabel = "Health-aware",
        summary = "Prefers healthy, low-latency keys and avoids degraded or shared-quota groups."
    );

    companion object {
        fun fromWire(raw: String?): GeminiKeySelectionStrategy =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: HEALTH_AWARE
    }
}

/**
 * Normalized classification of Gemini provider failures.
 * Never conflates authentication/revocation errors with transient rate limits or project quotas.
 */
@Serializable
enum class GeminiKeyErrorCategory(val displayLabel: String) {
    NONE("None"),
    RATE_LIMIT_429("HTTP 429 rate/quota limit"),
    PROJECT_QUOTA_SHARED("Shared project quota exhausted"),
    BILLING_DISABLED("Billing or account disabled"),
    AUTH_401_403("HTTP 401/403 auth/permission error"),
    INVALID_OR_REVOKED("Invalid or revoked API key"),
    SERVER_5XX("HTTP 5xx temporary provider failure"),
    NETWORK_TIMEOUT("Network or timeout failure"),
    UNKNOWN("Provider request error")
}

@Serializable
enum class GeminiKeyHealthState(val displayLabel: String) {
    HEALTHY("Healthy"),
    DEGRADED("Degraded"),
    COOLDOWN("Cooldown"),
    QUOTA_SHARED("Quota shared"),
    AUTH_ERROR("Auth error"),
    INVALID("Invalid"),
    DISABLED("Disabled")
}

/**
 * Metadata-only record persisted in app-private storage.
 * Raw API keys are NEVER stored in this object; secrets live strictly in [GeminiKeyStore]
 * encrypted with Android Keystore AES-256-GCM (`enc1:` prefix).
 */
@Serializable
data class GeminiKeyRecord(
    val id: String,
    val label: String,
    val projectGroup: String = "",
    val observedProjectId: String = "",
    val maskedFingerprint: String,
    val sha256Prefix: String,
    val isPaidSlot: Boolean = false,
    val enabled: Boolean = true,
    val priority: Int = 0,
    val healthState: GeminiKeyHealthState = GeminiKeyHealthState.HEALTHY,
    val lastUsedMs: Long = 0L,
    val lastSuccessMs: Long = 0L,
    val lastFailureMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val lastErrorCategory: GeminiKeyErrorCategory = GeminiKeyErrorCategory.NONE,
    val lastErrorCode: Int? = null,
    val lastErrorSummary: String = "",
    val lastQuotaResetHint: String = "",
    val observedRateLimitInfo: String = "",
    val consecutiveFailures: Int = 0,
    val totalRequests: Long = 0L,
    val totalSuccesses: Long = 0L,
    val totalFailures: Long = 0L,
    val totalFailoversFrom: Long = 0L,
    val avgLatencyMs: Long = 0L,
    val sharedQuotaSuspected: Boolean = false,
    val sharedQuotaNote: String = "",
    val createdAtMs: Long = 0L,
    val legacySlot: String = ""
) {
    fun isInCooldown(nowMs: Long): Boolean = cooldownUntilMs > nowMs

    fun effectiveProjectScope(): String =
        observedProjectId.trim().ifBlank { projectGroup.trim() }

    fun remainingCooldownMs(nowMs: Long): Long =
        (cooldownUntilMs - nowMs).coerceAtLeast(0L)

    fun isEligible(nowMs: Long): Boolean {
        if (!enabled) return false
        if (healthState == GeminiKeyHealthState.INVALID ||
            healthState == GeminiKeyHealthState.AUTH_ERROR ||
            healthState == GeminiKeyHealthState.DISABLED
        ) {
            return false
        }
        return !isInCooldown(nowMs)
    }

    fun successRate(): Float {
        val total = totalSuccesses + totalFailures
        if (total <= 0L) return 1.0f
        return (totalSuccesses.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Redacted audit entry recording a failover or Live WebSocket reconnect key transition.
 */
@Serializable
data class GeminiKeySwitchEvent(
    val timestampMs: Long,
    val fromKeyId: String? = null,
    val fromLabel: String = "",
    val toKeyId: String? = null,
    val toLabel: String = "",
    val errorCategory: GeminiKeyErrorCategory = GeminiKeyErrorCategory.NONE,
    val endpointKind: String = "",
    val reason: String = ""
)

/**
 * Classified result produced by [GeminiErrorClassifier].
 */
data class GeminiErrorClassification(
    val category: GeminiKeyErrorCategory,
    val healthState: GeminiKeyHealthState,
    val cooldownMs: Long,
    val retryAfterMs: Long?,
    val shouldFailoverToAnotherKey: Boolean,
    val isProjectOrBillingLevel: Boolean,
    val safeSummary: String,
    val quotaResetHint: String = "",
    val observedProjectId: String = "",
    val observedRateLimitInfo: String = ""
)

/**
 * In-memory resolved credential returned exclusively to internal Gemini provider transports.
 * Overrides [toString] so accidental logging NEVER exposes [apiKey].
 */
data class ResolvedGeminiKey(
    val id: String,
    val label: String,
    val apiKey: String,
    val isPaidSlot: Boolean,
    val maskedFingerprint: String,
    val projectScope: String
) {
    override fun toString(): String =
        "ResolvedGeminiKey(id=$id, label=$label, fingerprint=$maskedFingerprint, paid=$isPaidSlot)"
}

/**
 * Snapshot pushed to the Admin UI via StateFlow. Contains zero raw secrets.
 */
data class GeminiKeyPoolSnapshot(
    val keys: List<GeminiKeyRecord> = emptyList(),
    val strategy: GeminiKeySelectionStrategy = GeminiKeySelectionStrategy.HEALTH_AWARE,
    val activeKeyId: String? = null,
    val sharedQuotaWarning: String = "",
    val recentSwitches: List<GeminiKeySwitchEvent> = emptyList(),
    val liveReconnectNotice: String = LIVE_RECONNECT_NOTICE,
    val lastUpdatedMs: Long = 0L
) {
    companion object {
        const val LIVE_RECONNECT_NOTICE =
            "Gemini Live WebSocket sessions cannot swap API keys mid-connection. When a Live key hits a quota or auth failure, Orbit-Drive closes the socket and reconnects using the next eligible key."
    }
}

sealed class GeminiKeyMutationResult {
    data class Success(val record: GeminiKeyRecord, val message: String) : GeminiKeyMutationResult()
    data class Error(val message: String) : GeminiKeyMutationResult()
}

sealed class GeminiFailoverResult<out T> {
    data class Success<T>(val value: T, val usedKey: ResolvedGeminiKey, val attempts: Int) : GeminiFailoverResult<T>()
    data class ReconcileRequired(
        val requestId: String,
        val reason: String,
        val lastErrorCategory: GeminiKeyErrorCategory
    ) : GeminiFailoverResult<Nothing>()
    data class Exhausted(
        val reason: String,
        val lastErrorCategory: GeminiKeyErrorCategory,
        val attempts: Int
    ) : GeminiFailoverResult<Nothing>()
    data class DuplicateBlocked(val requestId: String) : GeminiFailoverResult<Nothing>()
}
