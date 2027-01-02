package ai.orbitdrive.agent.providers

import ai.orbitdrive.agent.core.GeminiErrorClassifier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

/**
 * Unified failure classifier & secret redactor for Gemini, Anthropic Claude, DeepSeek,
 * OpenAI, and custom provider responses.
 */
object AiFailureClassifier {

    private val json = Json { ignoreUnknownKeys = true }

    private val EXTRA_SECRET_REGEX = Regex(
        "(?i)(sk-ant-[0-9A-Za-z_-]{12,}|sk-proj-[0-9A-Za-z_-]{12,}|sk-[0-9A-Za-z_-]{16,}|Bearer\\s+[0-9A-Za-z._-]{16,})"
    )

    private val SAFETY_REFUSAL_MARKERS = listOf(
        "content_filter",
        "content_policy",
        "safety",
        "prohibited_content",
        "blockreason",
        "moderation",
        "violates our usage",
        "refusal",
        "policy violation",
        "harmful content",
        "cannot fulfill this request due to safety"
    )

    private val CONTEXT_LIMIT_MARKERS = listOf(
        "context_length_exceeded",
        "maximum context length",
        "context window",
        "prompt is too long",
        "too many tokens",
        "input token count",
        "exceeds the maximum number of tokens",
        "max_tokens"
    )

    private val UNSUPPORTED_MODEL_MARKERS = listOf(
        "model_not_found",
        "does not exist",
        "unknown model",
        "not found: model",
        "models/",
        "unsupported model",
        "no such model",
        "decommissioned"
    )

    private val UNSUPPORTED_CAPABILITY_MARKERS = listOf(
        "does not support image",
        "image input not supported",
        "does not support vision",
        "does not support audio",
        "does not support tools",
        "function calling is not supported",
        "structured output not supported",
        "response_format is not supported",
        "unsupported modality"
    )

    private val REVOKED_MARKERS = listOf(
        "api_key_revoked",
        "revoked",
        "key expired",
        "api_key_expired",
        "deactivated api key",
        "deleted api key"
    )

    private val INVALID_KEY_MARKERS = listOf(
        "api_key_invalid",
        "invalid_api_key",
        "invalid api key",
        "api key not valid",
        "incorrect api key",
        "invalid x-api-key",
        "authentication_error"
    )

    private val BILLING_MARKERS = listOf(
        "billing_disabled",
        "billing is not enabled",
        "insufficient_quota",
        "insufficient balance",
        "credit balance is too low",
        "account_deactivated",
        "account suspended",
        "billing account",
        "payment required",
        "check your plan and billing"
    )

    private val PROJECT_QUOTA_MARKERS = listOf(
        "perprojectpermodel",
        "perdayperproject",
        "perminuteperproject",
        "project quota",
        "organization quota",
        "org-level quota",
        "workspace quota"
    )

    private val PROVIDER_QUOTA_MARKERS = listOf(
        "exceeded your current quota",
        "quota_exceeded",
        "daily quota",
        "monthly quota",
        "free_tier_requests",
        "rate limit reached for requests per day"
    )

    fun maskCredential(rawSecret: String): String = GeminiErrorClassifier.maskKey(rawSecret)

    fun sha256Prefix(rawSecret: String): String = GeminiErrorClassifier.sha256Prefix(rawSecret)

    fun redactSecrets(raw: String, knownSecrets: Collection<String> = emptyList()): String {
        if (raw.isEmpty()) return ""
        var out = GeminiErrorClassifier.redactSecrets(raw, knownSecrets)
        out = EXTRA_SECRET_REGEX.replace(out, "[REDACTED_KEY]")
        return out.take(260)
    }

    fun classifyHttpFailure(
        statusCode: Int,
        errorBody: String = "",
        retryAfterHeader: String? = null,
        rateLimitHeaders: Map<String, String> = emptyMap(),
        consecutiveFailures: Int = 0,
        baseCooldownMs: Long = 15_000L,
        maxCooldownMs: Long = 15L * 60_000L,
        nowMs: Long = System.currentTimeMillis(),
        knownSecrets: Collection<String> = emptyList()
    ): AiFailureClassification {
        val rawLower = errorBody.lowercase(Locale.US)
        val parsedMsg = extractErrorMessage(errorBody)
        val safeMsg = redactSecrets(parsedMsg.ifBlank { "HTTP $statusCode from provider." }, knownSecrets)
        val retryAfterMs = GeminiErrorClassifier.parseRetryAfterMs(retryAfterHeader, errorBody, nowMs)
        val projectScope = GeminiErrorClassifier.extractProjectScope(errorBody)
        val quotaInfo = GeminiErrorClassifier.extractRateLimitInfo(
            if (retryAfterHeader.isNullOrBlank()) rateLimitHeaders
            else rateLimitHeaders + ("retry-after" to retryAfterHeader)
        )
        val expFactor = 1L shl consecutiveFailures.coerceIn(0, 4)

        val hasSafety = SAFETY_REFUSAL_MARKERS.any { rawLower.contains(it) }
        val hasContextLimit = CONTEXT_LIMIT_MARKERS.any { rawLower.contains(it) }
        val hasUnsupportedModel = (statusCode == 404 || statusCode == 400) &&
            UNSUPPORTED_MODEL_MARKERS.any { rawLower.contains(it) }
        val hasUnsupportedCapability = (statusCode == 400 || statusCode == 422) &&
            UNSUPPORTED_CAPABILITY_MARKERS.any { rawLower.contains(it) }
        val hasRevoked = REVOKED_MARKERS.any { rawLower.contains(it) }
        val hasInvalidKey = INVALID_KEY_MARKERS.any { rawLower.contains(it) }
        val hasBilling = statusCode == 402 || BILLING_MARKERS.any { rawLower.contains(it) }
        val hasProjectQuota = PROJECT_QUOTA_MARKERS.any { rawLower.contains(it) } ||
            (statusCode == 429 && projectScope.isNotBlank())
        val hasProviderQuota = PROVIDER_QUOTA_MARKERS.any { rawLower.contains(it) }

        return when {
            // SAFETY REFUSAL: NEVER rotate keys or forward prohibited content to another provider!
            hasSafety && statusCode in listOf(200, 400, 403, 422, 451) -> AiFailureClassification(
                category = AiFailureCategory.CONTENT_SAFETY_REFUSAL,
                healthState = AiCredentialHealthState.HEALTHY,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = false,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasContextLimit && statusCode in listOf(400, 413, 422) -> AiFailureClassification(
                category = AiFailureCategory.CONTEXT_WINDOW_LIMIT,
                healthState = AiCredentialHealthState.HEALTHY,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasUnsupportedCapability -> AiFailureClassification(
                category = AiFailureCategory.UNSUPPORTED_CAPABILITY,
                healthState = AiCredentialHealthState.HEALTHY,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasUnsupportedModel -> AiFailureClassification(
                category = AiFailureCategory.UNSUPPORTED_MODEL,
                healthState = AiCredentialHealthState.DEGRADED,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasRevoked -> AiFailureClassification(
                category = AiFailureCategory.REVOKED_CREDENTIAL,
                healthState = AiCredentialHealthState.INVALID,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = true,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasInvalidKey -> AiFailureClassification(
                category = AiFailureCategory.INVALID_API_KEY,
                healthState = AiCredentialHealthState.INVALID,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = true,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            hasBilling && statusCode in listOf(400, 402, 403, 429) -> AiFailureClassification(
                category = AiFailureCategory.BILLING_SUSPENDED,
                healthState = AiCredentialHealthState.BILLING_ERROR,
                cooldownMs = retryAfterMs ?: maxCooldownMs,
                retryAfterMs = retryAfterMs,
                allowKeyRotation = false, // Billing is account/project-scoped; move to another provider.
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = true,
                safeSummary = safeMsg,
                quotaResetHint = formatReset(retryAfterMs ?: maxCooldownMs),
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            statusCode == 429 && hasProjectQuota -> {
                val cool = (retryAfterMs ?: (baseCooldownMs * 4L * expFactor)).coerceAtMost(maxCooldownMs)
                AiFailureClassification(
                    category = AiFailureCategory.PROJECT_QUOTA_EXHAUSTED,
                    healthState = AiCredentialHealthState.QUOTA_SHARED,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    allowKeyRotation = false, // Sibling keys sharing this project won't help.
                    allowCrossProviderFallback = true,
                    isProjectOrBillingScoped = true,
                    safeSummary = safeMsg,
                    quotaResetHint = formatReset(cool),
                    observedProjectId = projectScope,
                    observedQuotaInfo = quotaInfo
                )
            }

            statusCode == 429 && hasProviderQuota -> {
                val cool = (retryAfterMs ?: (baseCooldownMs * 3L * expFactor)).coerceAtMost(maxCooldownMs)
                AiFailureClassification(
                    category = AiFailureCategory.PROVIDER_QUOTA_EXHAUSTED,
                    healthState = AiCredentialHealthState.COOLDOWN,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    allowKeyRotation = true,
                    allowCrossProviderFallback = true,
                    isProjectOrBillingScoped = false,
                    safeSummary = safeMsg,
                    quotaResetHint = formatReset(cool),
                    observedProjectId = projectScope,
                    observedQuotaInfo = quotaInfo
                )
            }

            statusCode == 429 -> {
                val cool = (retryAfterMs ?: (baseCooldownMs * expFactor)).coerceAtMost(maxCooldownMs)
                AiFailureClassification(
                    category = AiFailureCategory.RATE_LIMIT_429,
                    healthState = AiCredentialHealthState.COOLDOWN,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    allowKeyRotation = true,
                    allowCrossProviderFallback = true,
                    isProjectOrBillingScoped = false,
                    safeSummary = safeMsg,
                    quotaResetHint = formatReset(cool),
                    observedProjectId = projectScope,
                    observedQuotaInfo = quotaInfo
                )
            }

            statusCode == 401 -> AiFailureClassification(
                category = AiFailureCategory.AUTH_401,
                healthState = AiCredentialHealthState.AUTH_ERROR,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = true,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            statusCode == 403 -> AiFailureClassification(
                category = AiFailureCategory.PERMISSION_403,
                healthState = AiCredentialHealthState.AUTH_ERROR,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = true,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            statusCode in 500..599 -> {
                val cool = (retryAfterMs ?: (5_000L * expFactor)).coerceAtMost(120_000L)
                AiFailureClassification(
                    category = AiFailureCategory.SERVER_5XX,
                    healthState = AiCredentialHealthState.COOLDOWN,
                    cooldownMs = cool,
                    retryAfterMs = retryAfterMs,
                    allowKeyRotation = true,
                    allowCrossProviderFallback = true,
                    isProjectOrBillingScoped = false,
                    safeSummary = safeMsg,
                    quotaResetHint = formatReset(cool),
                    observedProjectId = projectScope,
                    observedQuotaInfo = quotaInfo
                )
            }

            statusCode in listOf(400, 415, 422) -> AiFailureClassification(
                category = AiFailureCategory.MALFORMED_REQUEST,
                healthState = AiCredentialHealthState.HEALTHY,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = false,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )

            else -> AiFailureClassification(
                category = AiFailureCategory.UNKNOWN,
                healthState = AiCredentialHealthState.DEGRADED,
                cooldownMs = 0L,
                retryAfterMs = retryAfterMs,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                observedProjectId = projectScope,
                observedQuotaInfo = quotaInfo
            )
        }
    }

    fun classifyException(
        error: Throwable,
        consecutiveFailures: Int = 0,
        knownSecrets: Collection<String> = emptyList()
    ): AiFailureClassification {
        val isTimeout = error is SocketTimeoutException || error is InterruptedIOException
        val isNetwork = error is ConnectException || error is UnknownHostException || error is java.io.IOException
        val expFactor = 1L shl consecutiveFailures.coerceIn(0, 3)
        val cool = (3_000L * expFactor).coerceAtMost(30_000L)
        val safeMsg = redactSecrets(
            "${error.javaClass.simpleName}: ${error.message.orEmpty()}".trim().trimEnd(':'),
            knownSecrets
        )
        return when {
            isTimeout -> AiFailureClassification(
                category = AiFailureCategory.TIMEOUT,
                healthState = AiCredentialHealthState.DEGRADED,
                cooldownMs = cool,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                quotaResetHint = formatReset(cool)
            )
            isNetwork -> AiFailureClassification(
                category = AiFailureCategory.NETWORK_FAILURE,
                healthState = AiCredentialHealthState.DEGRADED,
                cooldownMs = cool,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = false,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg,
                quotaResetHint = formatReset(cool)
            )
            else -> AiFailureClassification(
                category = AiFailureCategory.UNKNOWN,
                healthState = AiCredentialHealthState.DEGRADED,
                cooldownMs = 0L,
                retryAfterMs = null,
                allowKeyRotation = false,
                allowCrossProviderFallback = true,
                isProjectOrBillingScoped = false,
                safeSummary = safeMsg
            )
        }
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: obj["message"]?.jsonPrimitive?.contentOrNull
                ?: body.take(200)
        }.getOrDefault(body.take(200))
    }

    private fun formatReset(durationMs: Long): String {
        val secs = ((durationMs + 999L) / 1000L).coerceAtLeast(1L)
        return when {
            secs >= 3600L -> "Retry in ~${secs / 3600L}h ${(secs % 3600L) / 60L}m"
            secs >= 60L -> "Retry in ~${secs / 60L}m ${secs % 60L}s"
            else -> "Retry in ~${secs}s"
        }
    }
}
