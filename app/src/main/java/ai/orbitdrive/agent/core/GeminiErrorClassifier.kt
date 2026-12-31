package ai.orbitdrive.agent.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

/**
 * Pure JVM-testable classifier, Retry-After parser, shared-project detector, and secret redactor
 * for all Gemini REST, SSE, TTS, Vision, Paid API, and Live WebSocket errors.
 */
object GeminiErrorClassifier {

    private val json = Json { ignoreUnknownKeys = true }

    private const val MIN_COOLDOWN_MS = 1_000L
    private const val MAX_COOLDOWN_MS = 24L * 3_600_000L
    private const val DEFAULT_429_BASE_MS = 15_000L
    private const val DEFAULT_PROJECT_QUOTA_BASE_MS = 60_000L
    private const val DEFAULT_BILLING_COOLDOWN_MS = 15L * 60_000L
    private const val DEFAULT_5XX_BASE_MS = 5_000L
    private const val DEFAULT_NETWORK_COOLDOWN_MS = 3_000L

    private val SECRET_REGEX = Regex(
        "(?i)(AIza[0-9A-Za-z_-]{16,}|AQ\\.[0-9A-Za-z_-]{16,}|sk_car_[0-9A-Za-z_-]{10,}|sk-or-v1-[0-9A-Za-z_-]{12,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{12,}|ghp_[0-9A-Za-z]{12,})"
    )
    private val QUERY_KEY_REGEX = Regex("(?i)([?&]key=)[^&\\s\"']+")
    private val HEADER_KEY_REGEX = Regex("(?i)(x-goog-api-key\\s*[:=]\\s*)[^\\s,\"']+")
    private val PROJECT_PATH_REGEX = Regex("(?i)projects/([a-z0-9][a-z0-9-]{3,})")
    private val PROJECT_NUMBER_REGEX = Regex("(?i)project[_\\s-]?number\\s*[:=]?\\s*([0-9]{5,})")
    private val RETRY_DELAY_JSON_REGEX = Regex("(?i)\"retryDelay\"\\s*:\\s*\"([0-9]+(?:\\.[0-9]+)?)s\"")
    private val RETRY_IN_TEXT_REGEX = Regex("(?i)retry\\s+(?:in|after)\\s+([0-9]+(?:\\.[0-9]+)?)\\s*(ms|s|sec|seconds|m|min|minutes|h|hr|hours)?")

    private val INVALID_KEY_MARKERS = listOf(
        "api_key_invalid",
        "api key not valid",
        "api_key_revoked",
        "api key expired",
        "api_key_expired",
        "api_key_service_blocked",
        "invalid api key",
        "key not found",
        "deleted api key"
    )

    private val BILLING_MARKERS = listOf(
        "billing_disabled",
        "billing is not enabled",
        "enable billing",
        "billing account",
        "cloud billing",
        "precondition check failed"
    )

    private val PROJECT_QUOTA_MARKERS = listOf(
        "perprojectpermodel",
        "perdayperproject",
        "perminuteperproject",
        "project quota",
        "exceeded your current quota",
        "quota_exceeded",
        "free_tier_requests",
        "free_tier_input_token",
        "consumer_suspended",
        "check your plan and billing"
    )

    fun maskKey(rawKey: String): String {
        val clean = rawKey.trim()
        if (clean.length <= 8) return "••••"
        val prefixLen = if (clean.startsWith("AIza")) 4 else if (clean.startsWith("AQ.")) 3 else 3
        val suffix = clean.takeLast(4)
        return "${clean.take(prefixLen)}••••$suffix"
    }

    fun sha256Prefix(rawKey: String, length: Int = 16): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawKey.trim().toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex, 0, min(length, hex.size))
    }

    fun redactSecrets(raw: String, knownSecrets: Collection<String> = emptyList()): String {
        if (raw.isEmpty()) return ""
        var out = raw
        for (secret in knownSecrets) {
            val s = secret.trim()
            if (s.length >= 6 && out.contains(s)) {
                out = out.replace(s, "[REDACTED_KEY]")
            }
        }
        out = QUERY_KEY_REGEX.replace(out, "$1[REDACTED]")
        out = HEADER_KEY_REGEX.replace(out, "$1[REDACTED]")
        out = SECRET_REGEX.replace(out, "[REDACTED_KEY]")
        return out.replace(Regex("\\s+"), " ").trim().take(240)
    }

    fun parseRetryAfterMs(
        retryAfterHeader: String?,
        errorBody: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Long? {
        val header = retryAfterHeader?.trim().orEmpty()
        if (header.isNotEmpty()) {
            header.toDoubleOrNull()?.let { seconds ->
                if (seconds >= 0.0) {
                    return (seconds * 1000.0).toLong().coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
                }
            }
            runCatching {
                val parsed = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)
                val delta = parsed.toInstant().toEpochMilli() - nowMs
                return delta.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            }
        }

        if (errorBody.isNotBlank()) {
            RETRY_DELAY_JSON_REGEX.find(errorBody)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { sec ->
                return ceil(sec * 1000.0).toLong().coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            }
            RETRY_IN_TEXT_REGEX.find(errorBody)?.let { match ->
                val value = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return@let
                val unit = match.groupValues.getOrNull(2).orEmpty().lowercase(Locale.US)
                val multiplier = when {
                    unit.startsWith("ms") -> 1.0
                    unit.startsWith("h") -> 3_600_000.0
                    unit.startsWith("m") -> 60_000.0
                    else -> 1_000.0
                }
                return ceil(value * multiplier).toLong().coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            }
        }
        return null
    }

    fun extractProjectScope(errorBody: String): String {
        if (errorBody.isBlank()) return ""
        runCatching {
            val root = json.parseToJsonElement(errorBody).jsonObject
            val details = root["error"]?.jsonObject?.get("details") as? JsonArray
            if (details != null) {
                for (el in details) {
                    val obj = el as? JsonObject ?: continue
                    val metadata = obj["metadata"] as? JsonObject
                    val consumer = metadata?.get("consumer")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (consumer.isNotBlank()) {
                        return consumer.removePrefix("projects/").take(64)
                    }
                    val quotaDims = (obj["violations"] as? JsonArray)
                        ?.firstOrNull()?.let { it as? JsonObject }
                        ?.get("quotaDimensions") as? JsonObject
                    val proj = quotaDims?.get("project")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (proj.isNotBlank()) return proj.take(64)
                }
            }
        }
        PROJECT_PATH_REGEX.find(errorBody)?.groupValues?.getOrNull(1)?.let { return it.take(64) }
        PROJECT_NUMBER_REGEX.find(errorBody)?.groupValues?.getOrNull(1)?.let { return "project:$it" }
        return ""
    }

    fun extractRateLimitInfo(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        val lower = headers.entries.associate { it.key.lowercase(Locale.US) to it.value.trim() }
        val parts = mutableListOf<String>()
        lower["x-ratelimit-remaining-requests"]?.takeIf { it.isNotBlank() }?.let { parts.add("rem=$it") }
        lower["x-ratelimit-limit-requests"]?.takeIf { it.isNotBlank() }?.let { parts.add("lim=$it") }
        lower["x-ratelimit-reset-requests"]?.takeIf { it.isNotBlank() }?.let { parts.add("reset=$it") }
        lower["x-ratelimit-remaining"]?.takeIf { it.isNotBlank() && parts.isEmpty() }?.let { parts.add("rem=$it") }
        lower["retry-after"]?.takeIf { it.isNotBlank() }?.let { parts.add("retry-after=$it") }
        return parts.joinToString(", ").take(120)
    }

    fun classifyHttpFailure(
        statusCode: Int,
        errorBody: String,
        retryAfterHeader: String? = null,
        rateLimitHeaders: Map<String, String> = emptyMap(),
        consecutiveFailures: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        knownSecrets: Collection<String> = emptyList()
    ): GeminiErrorClassification {
        val rawLower = errorBody.lowercase(Locale.US)
        val parsedMsg = extractProviderMessage(errorBody)
        val safeMsg = redactSecrets(
            parsedMsg.ifBlank { "HTTP $statusCode from Gemini provider." },
            knownSecrets
        )
        val retryAfterMs = parseRetryAfterMs(retryAfterHeader, errorBody, nowMs)
        val observedProject = extractProjectScope(errorBody)
        val rateInfo = extractRateLimitInfo(
            if (retryAfterHeader.isNullOrBlank()) rateLimitHeaders
            else rateLimitHeaders + ("retry-after" to retryAfterHeader)
        )
        val expFactor = 1L shl consecutiveFailures.coerceIn(0, 4)

        val isInvalidKey = INVALID_KEY_MARKERS.any { rawLower.contains(it) }
        val isBillingIssue = BILLING_MARKERS.any { rawLower.contains(it) }
        val isProjectQuota = PROJECT_QUOTA_MARKERS.any { rawLower.contains(it) } ||
            (statusCode == 429 && observedProject.isNotBlank())

        return when {
            isInvalidKey -> GeminiErrorClassification(
                category = GeminiKeyErrorCategory.INVALID_OR_REVOKED,
                healthState = GeminiKeyHealthState.INVALID,
                cooldownMs = 0L,
                retryAfterMs = null,
                shouldFailoverToAnotherKey = true,
                isProjectOrBillingLevel = false,
                safeSummary = safeMsg,
                observedProjectId = observedProject,
                observedRateLimitInfo = rateInfo
            )

            isBillingIssue && (statusCode == 400 || statusCode == 403 || statusCode == 429) -> GeminiErrorClassification(
                category = GeminiKeyErrorCategory.BILLING_DISABLED,
                healthState = GeminiKeyHealthState.QUOTA_SHARED,
                cooldownMs = retryAfterMs ?: DEFAULT_BILLING_COOLDOWN_MS,
                retryAfterMs = retryAfterMs,
                shouldFailoverToAnotherKey = true,
                isProjectOrBillingLevel = true,
                safeSummary = safeMsg,
                quotaResetHint = formatResetHint(retryAfterMs ?: DEFAULT_BILLING_COOLDOWN_MS),
                observedProjectId = observedProject,
                observedRateLimitInfo = rateInfo
            )

            statusCode == 429 && isProjectQuota -> {
                val cool = retryAfterMs ?: (DEFAULT_PROJECT_QUOTA_BASE_MS * expFactor).coerceAtMost(15L * 60_000L)
                GeminiErrorClassification(
                    category = GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED,
                    healthState = GeminiKeyHealthState.QUOTA_SHARED,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    shouldFailoverToAnotherKey = true,
                    isProjectOrBillingLevel = true,
                    safeSummary = safeMsg,
                    quotaResetHint = formatResetHint(cool),
                    observedProjectId = observedProject,
                    observedRateLimitInfo = rateInfo
                )
            }

            statusCode == 429 -> {
                val cool = retryAfterMs ?: (DEFAULT_429_BASE_MS * expFactor).coerceAtMost(10L * 60_000L)
                GeminiErrorClassification(
                    category = GeminiKeyErrorCategory.RATE_LIMIT_429,
                    healthState = GeminiKeyHealthState.COOLDOWN,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    shouldFailoverToAnotherKey = true,
                    isProjectOrBillingLevel = false,
                    safeSummary = safeMsg,
                    quotaResetHint = formatResetHint(cool),
                    observedProjectId = observedProject,
                    observedRateLimitInfo = rateInfo
                )
            }

            statusCode == 401 || statusCode == 403 -> GeminiErrorClassification(
                category = GeminiKeyErrorCategory.AUTH_401_403,
                healthState = GeminiKeyHealthState.AUTH_ERROR,
                cooldownMs = 0L,
                retryAfterMs = null,
                shouldFailoverToAnotherKey = true,
                isProjectOrBillingLevel = false,
                safeSummary = safeMsg,
                observedProjectId = observedProject,
                observedRateLimitInfo = rateInfo
            )

            statusCode in 500..599 -> {
                val cool = retryAfterMs ?: (DEFAULT_5XX_BASE_MS * expFactor).coerceAtMost(60_000L)
                GeminiErrorClassification(
                    category = GeminiKeyErrorCategory.SERVER_5XX,
                    healthState = GeminiKeyHealthState.COOLDOWN,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    shouldFailoverToAnotherKey = true,
                    isProjectOrBillingLevel = false,
                    safeSummary = safeMsg,
                    quotaResetHint = formatResetHint(cool),
                    observedProjectId = observedProject,
                    observedRateLimitInfo = rateInfo
                )
            }

            else -> GeminiErrorClassification(
                category = GeminiKeyErrorCategory.UNKNOWN,
                healthState = GeminiKeyHealthState.DEGRADED,
                cooldownMs = 0L,
                retryAfterMs = retryAfterMs,
                shouldFailoverToAnotherKey = false,
                isProjectOrBillingLevel = false,
                safeSummary = safeMsg,
                observedProjectId = observedProject,
                observedRateLimitInfo = rateInfo
            )
        }
    }

    fun classifyNetworkFailure(
        error: Throwable,
        consecutiveFailures: Int = 0,
        knownSecrets: Collection<String> = emptyList()
    ): GeminiErrorClassification {
        val isNetwork = error is SocketTimeoutException ||
            error is InterruptedIOException ||
            error is ConnectException ||
            error is UnknownHostException ||
            error is java.io.IOException
        val safeMsg = redactSecrets(
            "${error.javaClass.simpleName}: ${error.message.orEmpty()}".trim().trimEnd(':'),
            knownSecrets
        )
        val cool = (DEFAULT_NETWORK_COOLDOWN_MS * (1L shl consecutiveFailures.coerceIn(0, 3)))
            .coerceAtMost(30_000L)
        return GeminiErrorClassification(
            category = if (isNetwork) GeminiKeyErrorCategory.NETWORK_TIMEOUT else GeminiKeyErrorCategory.UNKNOWN,
            healthState = GeminiKeyHealthState.DEGRADED,
            cooldownMs = if (isNetwork) cool else 0L,
            retryAfterMs = null,
            shouldFailoverToAnotherKey = false,
            isProjectOrBillingLevel = false,
            safeSummary = safeMsg,
            quotaResetHint = if (isNetwork) formatResetHint(cool) else ""
        )
    }

    private fun extractProviderMessage(errorBody: String): String {
        if (errorBody.isBlank()) return ""
        return runCatching {
            val obj = json.parseToJsonElement(errorBody).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
        }.getOrDefault(errorBody.take(200))
    }

    private fun formatResetHint(durationMs: Long): String {
        val secs = ((durationMs + 999L) / 1000L).coerceAtLeast(1L)
        return when {
            secs >= 3600L -> "Retry in ~${secs / 3600L}h ${(secs % 3600L) / 60L}m"
            secs >= 60L -> "Retry in ~${secs / 60L}m ${secs % 60L}s"
            else -> "Retry in ~${secs}s"
        }
    }
}
