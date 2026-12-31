package ai.orbitdrive.agent.providers

import kotlinx.serialization.Serializable

/**
 * Capability flags advertised by every AI provider adapter.
 * Routing refuses to fall back to a provider missing any capability required by a request.
 */
@Serializable
enum class AiCapability(val displayLabel: String) {
    TEXT_GENERATION("Text"),
    STREAMING_TEXT("Streaming"),
    STRUCTURED_OUTPUT("Structured JSON"),
    TOOL_CALLING("Tool Calling"),
    IMAGE_UNDERSTANDING("Vision"),
    AUDIO_INPUT("Audio In"),
    AUDIO_OUTPUT("Audio Out"),
    LIVE_BIDIRECTIONAL_AUDIO("Live Audio"),
    EMBEDDINGS("Embeddings"),
    WEB_GROUNDING("Web Grounding"),
    THINKING_REASONING("Reasoning")
}

@Serializable
enum class AiProtocolType(val displayLabel: String, val wireValue: String) {
    GEMINI_NATIVE("Google Gemini REST/SSE/Live", "gemini_native"),
    ANTHROPIC_MESSAGES("Anthropic Messages API", "anthropic_messages"),
    OPENAI_CHAT_COMPLETIONS("OpenAI Chat Completions", "openai_chat"),
    CUSTOM_OPENAI_COMPATIBLE("Custom OpenAI-Compatible", "custom_openai"),
    CUSTOM_HTTP_JSON("Custom HTTP JSON Protocol", "custom_http_json")
}

@Serializable
enum class AiAuthMethod(val displayLabel: String) {
    BEARER_TOKEN("Authorization: Bearer"),
    X_GOOG_API_KEY("x-goog-api-key header"),
    X_API_KEY_ANTHROPIC("x-api-key (Anthropic)"),
    CUSTOM_HEADER("Custom header"),
    NONE("No auth (local loopback)")
}

@Serializable
enum class AiCredentialHealthState(val displayLabel: String) {
    HEALTHY("Healthy"),
    DEGRADED("Degraded"),
    COOLDOWN("Cooldown"),
    QUOTA_SHARED("Quota shared"),
    AUTH_ERROR("Auth error"),
    BILLING_ERROR("Billing error"),
    INVALID("Invalid"),
    DISABLED("Disabled")
}

/**
 * Comprehensive normalized failure taxonomy distinguishing key-specific, project-level,
 * billing, capability, malformed, context-limit, and safety-refusal errors.
 */
@Serializable
enum class AiFailureCategory(val displayLabel: String) {
    NONE("None"),
    RATE_LIMIT_429("Rate limit (HTTP 429)"),
    PROVIDER_QUOTA_EXHAUSTED("Provider quota exhausted"),
    PROJECT_QUOTA_EXHAUSTED("Project-level quota exhausted"),
    INVALID_API_KEY("Invalid API key"),
    REVOKED_CREDENTIAL("Revoked credential"),
    AUTH_401("Authentication failure (401)"),
    PERMISSION_403("Permission failure (403)"),
    BILLING_SUSPENDED("Billing or account suspended"),
    SERVER_5XX("Temporary server error (5xx)"),
    NETWORK_FAILURE("Network failure"),
    TIMEOUT("Request timeout"),
    UNSUPPORTED_MODEL("Unsupported model"),
    UNSUPPORTED_CAPABILITY("Unsupported capability"),
    MALFORMED_REQUEST("Malformed request"),
    CONTEXT_WINDOW_LIMIT("Context-window limit"),
    CONTENT_SAFETY_REFUSAL("Content or safety refusal"),
    UNKNOWN("Provider error")
}

@Serializable
enum class AiRoutingStrategy(val wireValue: String, val displayLabel: String, val summary: String) {
    PRIMARY_WITH_FALLBACK(
        "primary_fallback",
        "Primary + fallback",
        "Always tries your selected primary provider first, then falls back in priority order."
    ),
    PRIORITY_FALLBACK(
        "priority_fallback",
        "Priority order",
        "Routes strictly by lowest priority number among eligible compatible providers."
    ),
    HEALTH_AWARE(
        "health_aware",
        "Health-aware",
        "Prefers healthy providers with the highest observed reliability before degraded peers."
    ),
    LATENCY_AWARE(
        "latency_aware",
        "Latency-aware",
        "Prefers healthy providers with the lowest measured average response latency."
    )
}

@Serializable
enum class AiKeyRotationStrategy(val wireValue: String, val displayLabel: String) {
    ROUND_ROBIN("round_robin", "Round robin"),
    PRIORITY_ORDER("priority_order", "Priority order"),
    HEALTH_AWARE("health_aware", "Health-aware")
}

@Serializable
data class AiProviderConfig(
    val id: String,
    val displayName: String,
    val vendorIdentity: String,
    val protocolType: AiProtocolType,
    val authMethod: AiAuthMethod,
    val baseUrl: String,
    val customAuthHeaderName: String = "",
    val enabled: Boolean = true,
    val fallbackEligible: Boolean = true,
    val priority: Int = 0,
    val defaultModel: String = "",
    val configuredModels: List<String> = emptyList(),
    val capabilities: Set<AiCapability> = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING_TEXT),
    val contextWindowTokens: Int = 128_000,
    val requestTimeoutMs: Int = 18_000,
    val isBuiltIn: Boolean = false,
    val isRegistryExtra: Boolean = false,
    val requiresCredential: Boolean = true,
    val customSystemField: String = "system",
    val customPromptField: String = "prompt",
    val customResponseTextPath: String = "text",
    val lastConnectionStatus: String = "Not tested",
    val lastConnectionOk: Boolean? = null,
    val lastTestedMs: Long = 0L
) {
    fun supportsAll(required: Set<AiCapability>): Boolean = capabilities.containsAll(required)
}

/**
 * Metadata-only credential entry persisted safely. Raw secrets NEVER reside in this model.
 */
@Serializable
data class AiCredentialRecord(
    val id: String,
    val providerId: String,
    val label: String,
    val maskedFingerprint: String,
    val sha256Prefix: String,
    val projectScope: String = "",
    val observedProjectId: String = "",
    val isPaidTier: Boolean = false,
    val enabled: Boolean = true,
    val priority: Int = 0,
    val healthState: AiCredentialHealthState = AiCredentialHealthState.HEALTHY,
    val authVerified: Boolean? = null,
    val lastUsedMs: Long = 0L,
    val lastSuccessMs: Long = 0L,
    val lastFailureMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val lastFailureCategory: AiFailureCategory = AiFailureCategory.NONE,
    val lastErrorCode: Int? = null,
    val lastErrorSummary: String = "",
    val lastQuotaResetHint: String = "",
    val observedQuotaInfo: String = "",
    val consecutiveFailures: Int = 0,
    val totalRequests: Long = 0L,
    val totalSuccesses: Long = 0L,
    val totalFailures: Long = 0L,
    val totalRotationsFrom: Long = 0L,
    val avgLatencyMs: Long = 0L,
    val sharedQuotaSuspected: Boolean = false,
    val sharedQuotaNote: String = "",
    val createdAtMs: Long = 0L,
    val linkedGeminiPoolKeyId: String = ""
) {
    fun effectiveProjectScope(): String = observedProjectId.trim().ifBlank { projectScope.trim() }

    fun isInCooldown(nowMs: Long): Boolean = cooldownUntilMs > nowMs

    fun remainingCooldownMs(nowMs: Long): Long = (cooldownUntilMs - nowMs).coerceAtLeast(0L)

    fun isEligible(nowMs: Long): Boolean {
        if (!enabled) return false
        if (healthState == AiCredentialHealthState.INVALID ||
            healthState == AiCredentialHealthState.AUTH_ERROR ||
            healthState == AiCredentialHealthState.BILLING_ERROR ||
            healthState == AiCredentialHealthState.DISABLED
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
 * In-memory resolved credential. Overrides [toString] so accidental logging never leaks secrets.
 */
data class ResolvedAiCredential(
    val id: String,
    val providerId: String,
    val label: String,
    val secret: String,
    val maskedFingerprint: String,
    val projectScope: String,
    val isPaidTier: Boolean
) {
    override fun toString(): String =
        "ResolvedAiCredential(id=$id, provider=$providerId, label=$label, fp=$maskedFingerprint)"
}

data class AiFailureClassification(
    val category: AiFailureCategory,
    val healthState: AiCredentialHealthState,
    val cooldownMs: Long,
    val retryAfterMs: Long?,
    val allowKeyRotation: Boolean,
    val allowCrossProviderFallback: Boolean,
    val isProjectOrBillingScoped: Boolean,
    val safeSummary: String,
    val quotaResetHint: String = "",
    val observedProjectId: String = "",
    val observedQuotaInfo: String = ""
)

@Serializable
data class AiSwitchDiagnosticEvent(
    val timestampMs: Long,
    val correlationId: String = "",
    val fromProviderId: String = "",
    val fromCredentialId: String = "",
    val fromLabel: String = "",
    val toProviderId: String = "",
    val toCredentialId: String = "",
    val toLabel: String = "",
    val failureCategory: AiFailureCategory = AiFailureCategory.NONE,
    val reason: String = "",
    val retryCount: Int = 0,
    val latencyMs: Long = 0L,
    val outcome: String = "",
    val endpointKind: String = ""
)

@Serializable
data class AiRouterSettings(
    val autoFallbackEnabled: Boolean = true,
    val primaryProviderId: String = BUILTIN_GEMINI_ID,
    val routingStrategy: AiRoutingStrategy = AiRoutingStrategy.PRIMARY_WITH_FALLBACK,
    val keyRotationStrategy: AiKeyRotationStrategy = AiKeyRotationStrategy.ROUND_ROBIN,
    val preferLowerLatency: Boolean = false,
    val strictCapabilityMatching: Boolean = true,
    val notifyOnSwitch: Boolean = true,
    val maxSafeRetries: Int = 3,
    val baseCooldownMs: Long = 15_000L,
    val maxCooldownMs: Long = 15L * 60_000L
)

data class AiUnifiedMessage(
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val imageBase64Jpeg: String? = null
)

data class AiUnifiedToolDef(
    val name: String,
    val description: String,
    val jsonSchemaParameters: String = """{"type":"object","properties":{}}"""
)

data class AiUnifiedRequest(
    val correlationId: String,
    val systemPrompt: String = "",
    val messages: List<AiUnifiedMessage> = emptyList(),
    val tools: List<AiUnifiedToolDef> = emptyList(),
    val requiredCapabilities: Set<AiCapability> = setOf(AiCapability.TEXT_GENERATION),
    val requireJsonStructuredOutput: Boolean = false,
    val maxOutputTokens: Int = 1024,
    val temperature: Double = 0.4,
    val estimatedContextTokens: Int = 0,
    val isIdempotent: Boolean = true,
    val requiresPaidTier: Boolean = false,
    val endpointKind: String = "chat",
    val allowLocalWithoutKey: Boolean = false,
    val onStreamDelta: ((String) -> Unit)? = null
)

data class AiUnifiedResponse(
    val text: String,
    val finishReason: String = "",
    val providerId: String,
    val modelUsed: String,
    val credentialId: String,
    val credentialLabel: String,
    val latencyMs: Long,
    val emittedStreamingOutput: Boolean = false,
    val providerMetadata: Map<String, String> = emptyMap()
)

/**
 * Real-time operational status exposed by the single authoritative [CentralAiOrchestrator].
 * Contains strictly non-secret metadata and counters.
 */
data class AiOrchestratorStatus(
    val inFlightCount: Int = 0,
    val maxConcurrency: Int = 8,
    val totalRouted: Long = 0L,
    val totalFallbacks: Long = 0L,
    val totalBlockedBySafety: Long = 0L,
    val totalReconcileRequired: Long = 0L,
    val totalSpecializedRouted: Long = 0L,
    val lastProviderId: String = "",
    val lastModelUsed: String = "",
    val lastCredentialId: String = "",
    val lastEndpointKind: String = "",
    val lastFailureCategory: AiFailureCategory = AiFailureCategory.NONE,
    val lastLatencyMs: Long = 0L,
    val lastUpdatedMs: Long = 0L
)

data class AiEmbeddingRequest(
    val correlationId: String,
    val text: String,
    val taskType: String = "SEMANTIC_SIMILARITY",
    val endpointKind: String = "embeddings"
)

sealed class AiEmbeddingResult {
    data class Success(
        val values: FloatArray,
        val providerId: String,
        val modelUsed: String,
        val credentialId: String,
        val latencyMs: Long
    ) : AiEmbeddingResult()

    data class Unsupported(val reason: String) : AiEmbeddingResult()

    data class Failure(
        val reason: String,
        val category: AiFailureCategory,
        val triedProviders: List<String> = emptyList()
    ) : AiEmbeddingResult()
}

data class AiConnectionTestResult(
    val ok: Boolean,
    val providerId: String,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
    val message: String,
    val failureCategory: AiFailureCategory = AiFailureCategory.NONE
)

sealed class AiProviderMutationResult {
    data class Success(val message: String, val providerId: String = "", val credentialId: String = "") : AiProviderMutationResult()
    data class Error(val message: String) : AiProviderMutationResult()
}

sealed class AiRouteOutcome<out T> {
    data class Success<T>(
        val value: T,
        val providerId: String,
        val credentialId: String,
        val attempts: Int,
        val switchedFromProviderId: String? = null
    ) : AiRouteOutcome<T>()

    data class BlockedBySafetyOrRequest(
        val reason: String,
        val category: AiFailureCategory,
        val providerId: String
    ) : AiRouteOutcome<Nothing>()

    data class ReconcileRequired(
        val correlationId: String,
        val reason: String,
        val category: AiFailureCategory,
        val providerId: String
    ) : AiRouteOutcome<Nothing>()

    data class DuplicateBlocked(val correlationId: String) : AiRouteOutcome<Nothing>()

    data class Exhausted(
        val reason: String,
        val lastCategory: AiFailureCategory,
        val attempts: Int,
        val triedProviders: List<String>
    ) : AiRouteOutcome<Nothing>()
}

data class AiProviderCenterSnapshot(
    val providers: List<AiProviderConfig> = emptyList(),
    val credentials: List<AiCredentialRecord> = emptyList(),
    val settings: AiRouterSettings = AiRouterSettings(),
    val activeProviderId: String? = null,
    val activeCredentialId: String? = null,
    val lastSwitchNotice: String = "",
    val sharedQuotaWarnings: Map<String, String> = emptyMap(),
    val recentDiagnostics: List<AiSwitchDiagnosticEvent> = emptyList(),
    val liveReconnectNotice: String = LIVE_SESSION_NOTICE,
    val lastUpdatedMs: Long = 0L
) {
    fun credentialsFor(providerId: String): List<AiCredentialRecord> =
        credentials.filter { it.providerId == providerId }

    fun eligibleCredentialCount(providerId: String, nowMs: Long = System.currentTimeMillis()): Int =
        credentials.count { it.providerId == providerId && it.isEligible(nowMs) }

    fun providerById(providerId: String): AiProviderConfig? =
        providers.firstOrNull { it.id == providerId }

    companion object {
        const val LIVE_SESSION_NOTICE =
            "Active bidirectional live audio sessions cannot transparently migrate mid-socket. Reconnecting closes the existing socket and opens a new session with an eligible Live-capable provider and credential."
    }
}

const val BUILTIN_GEMINI_ID = "gemini"
const val BUILTIN_CLAUDE_ID = "claude"
const val BUILTIN_DEEPSEEK_ID = "deepseek"
const val BUILTIN_OPENAI_ID = "openai"
const val BUILTIN_OPENROUTER_ID = "openrouter"
const val BUILTIN_GROQ_ID = "groq"
const val BUILTIN_LOCAL_ID = "local_openai"
