package ai.orbitdrive.agent.providers

import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyErrorCategory
import ai.orbitdrive.agent.core.ResolvedGeminiKey
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Single authoritative **Central AI Orchestrator** for Orbit-Drive.
 *
 * Architecture:
 * ```
 * CENTRAL AI ORCHESTRATOR (this object)
 *     └── delegates strictly to AiProviderRegistry + CrossProviderFallbackRouter + AiProviderAdapterFactory
 *           ├── Gemini Provider (unlimited encrypted keys, synced with GeminiApiKeyManager)
 *           ├── Claude Provider (unlimited encrypted keys)
 *           ├── DeepSeek Provider (unlimited encrypted keys)
 *           ├── OpenAI Provider (unlimited encrypted keys)
 *           └── Custom & Registry Providers (OpenRouter, Groq, Local/Ollama, Custom HTTP/OpenAI)
 * ```
 *
 * Responsibilities:
 * - Single entry point for text, streaming, vision JSON, structured JSON, tool-calling, embeddings,
 *   Live bidirectional audio credential resolution, and specialized Gemini-native telemetry hooks.
 * - Enforces `Dispatchers.IO` on all `suspend` entry points (never executes network I/O on main thread).
 * - Bounded concurrency via [Semaphore] (`MAX_CONCURRENCY = 8`) with cooperative cancellation.
 * - Exposes live non-secret [status] counters (`inFlightCount`, `totalRouted`, `totalFallbacks`,
 *   `totalBlockedBySafety`, `totalReconcileRequired`, `lastProviderId`, `lastModelUsed`, etc.).
 * - Preserves safety refusals, malformed-request non-looping, non-idempotent reconciliation guards,
 *   capability gating (e.g., never routes Live audio to text-only providers), and secret redaction.
 */
object CentralAiOrchestrator {

    const val MAX_CONCURRENCY = 8

    private val json = Json { ignoreUnknownKeys = true }
    private val concurrencyGate = Semaphore(permits = MAX_CONCURRENCY)

    private val inFlight = AtomicInteger(0)
    private val totalRouted = AtomicLong(0L)
    private val totalFallbacks = AtomicLong(0L)
    private val totalBlockedBySafety = AtomicLong(0L)
    private val totalReconcileRequired = AtomicLong(0L)
    private val totalSpecializedRouted = AtomicLong(0L)

    private val _status = MutableStateFlow(AiOrchestratorStatus(maxConcurrency = MAX_CONCURRENCY))
    val status: StateFlow<AiOrchestratorStatus> = _status.asStateFlow()

    /**
     * Authoritative read-only snapshot of the underlying provider registry.
     */
    fun providerSnapshot(): AiProviderCenterSnapshot = AiProviderRegistry.snapshot.value

    /**
     * Returns true when at least one enabled, healthy provider supports all [requiredCapabilities].
     */
    fun hasEligibleProvider(
        context: Context,
        requiredCapabilities: Set<AiCapability> = setOf(AiCapability.TEXT_GENERATION),
        estimatedContextTokens: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        AiProviderRegistry.ensureLoaded(context)
        return AiProviderRegistry.selectCandidateProviders(
            context = context,
            requiredCapabilities = requiredCapabilities,
            estimatedContextTokens = estimatedContextTokens,
            nowMs = nowMs
        ).isNotEmpty()
    }

    /**
     * Core suspending execution path with IO dispatcher enforcement, bounded concurrency,
     * cooperative cancellation, and normalized status telemetry.
     */
    suspend fun execute(
        context: Context,
        request: AiUnifiedRequest,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        concurrencyGate.withPermit {
            currentCoroutineContext().ensureActive()
            executeTracked(context, request, transport, nowMs)
        }
    }

    /**
     * Blocking execution path for existing background worker threads (e.g., `OrbitDriveBrain`
     * SSE loop, `SilentContinuousAudioSession`). Must never be called on the Android main thread.
     */
    fun executeBlocking(
        context: Context,
        request: AiUnifiedRequest,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> = executeTracked(context, request, transport, nowMs)

    private fun executeTracked(
        context: Context,
        request: AiUnifiedRequest,
        transport: AiHttpTransport,
        nowMs: () -> Long
    ): AiRouteOutcome<AiUnifiedResponse> {
        val currentInFlight = inFlight.incrementAndGet()
        _status.update { it.copy(inFlightCount = currentInFlight, lastEndpointKind = request.endpointKind) }
        return try {
            val outcome = CrossProviderFallbackRouter.execute(context, request, transport, nowMs)
            recordOutcomeTelemetry(request, outcome, nowMs())
            outcome
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            val remaining = inFlight.decrementAndGet().coerceAtLeast(0)
            _status.update { it.copy(inFlightCount = remaining) }
        }
    }

    suspend fun executeText(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        prompt: String,
        priorMessages: List<AiUnifiedMessage> = emptyList(),
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.4,
        endpointKind: String = "chat",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = priorMessages + AiUnifiedMessage("user", prompt),
            requiredCapabilities = setOf(AiCapability.TEXT_GENERATION),
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind
        )
        return execute(context, req, transport, nowMs)
    }

    suspend fun executeStream(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        prompt: String,
        priorMessages: List<AiUnifiedMessage> = emptyList(),
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.4,
        endpointKind: String = "stream",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() },
        onDelta: (String) -> Unit
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = priorMessages + AiUnifiedMessage("user", prompt),
            requiredCapabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING_TEXT),
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind,
            onStreamDelta = onDelta
        )
        return execute(context, req, transport, nowMs)
    }

    fun executeStreamBlocking(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        messages: List<AiUnifiedMessage>,
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.4,
        endpointKind: String = "brain_stream",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() },
        onDelta: (String) -> Unit
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = messages,
            requiredCapabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING_TEXT),
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind,
            onStreamDelta = onDelta
        )
        return executeBlocking(context, req, transport, nowMs)
    }

    suspend fun executeStructuredJson(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        prompt: String,
        maxOutputTokens: Int = 512,
        temperature: Double = 0.15,
        endpointKind: String = "structured_json",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = listOf(AiUnifiedMessage("user", prompt)),
            requiredCapabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STRUCTURED_OUTPUT),
            requireJsonStructuredOutput = true,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind
        )
        return execute(context, req, transport, nowMs)
    }

    suspend fun executeVisionJson(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        prompt: String,
        jpegBase64: String,
        maxOutputTokens: Int = 900,
        temperature: Double = 0.4,
        endpointKind: String = "vision_json",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = listOf(AiUnifiedMessage("user", prompt, imageBase64Jpeg = jpegBase64)),
            requiredCapabilities = setOf(AiCapability.IMAGE_UNDERSTANDING, AiCapability.STRUCTURED_OUTPUT),
            requireJsonStructuredOutput = true,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind
        )
        return execute(context, req, transport, nowMs)
    }

    fun executeVisionJsonBlocking(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        prompt: String,
        jpegBase64: String,
        maxOutputTokens: Int = 900,
        temperature: Double = 0.4,
        endpointKind: String = "vision_json",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = listOf(AiUnifiedMessage("user", prompt, imageBase64Jpeg = jpegBase64)),
            requiredCapabilities = setOf(AiCapability.IMAGE_UNDERSTANDING, AiCapability.STRUCTURED_OUTPUT),
            requireJsonStructuredOutput = true,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind
        )
        return executeBlocking(context, req, transport, nowMs)
    }

    suspend fun executeToolTurn(
        context: Context,
        correlationId: String,
        systemPrompt: String = "",
        messages: List<AiUnifiedMessage>,
        tools: List<AiUnifiedToolDef>,
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.2,
        endpointKind: String = "tool_calling",
        isIdempotent: Boolean = true,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        val req = AiUnifiedRequest(
            correlationId = correlationId,
            systemPrompt = systemPrompt,
            messages = messages,
            tools = tools,
            requiredCapabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.TOOL_CALLING),
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            isIdempotent = isIdempotent,
            endpointKind = endpointKind
        )
        return execute(context, req, transport, nowMs)
    }

    /**
     * Executes vector embedding generation strictly against providers advertising [AiCapability.EMBEDDINGS].
     * Never fabricates placeholder vectors when no embedding-capable provider is configured or healthy.
     */
    suspend fun executeEmbeddings(
        context: Context,
        request: AiEmbeddingRequest,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiEmbeddingResult = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        AiProviderRegistry.ensureLoaded(context)
        val candidates = AiProviderRegistry.selectCandidateProviders(
            context = context,
            requiredCapabilities = setOf(AiCapability.EMBEDDINGS),
            nowMs = nowMs()
        ).filter {
            it.protocolType == AiProtocolType.GEMINI_NATIVE ||
                it.protocolType == AiProtocolType.OPENAI_CHAT_COMPLETIONS ||
                it.protocolType == AiProtocolType.CUSTOM_OPENAI_COMPATIBLE
        }
        if (candidates.isEmpty()) {
            return@withContext AiEmbeddingResult.Unsupported(
                "No configured, healthy provider supports Embeddings."
            )
        }

        val currentInFlight = inFlight.incrementAndGet()
        _status.update { it.copy(inFlightCount = currentInFlight, lastEndpointKind = request.endpointKind) }
        val triedProviders = ArrayList<String>()
        var lastCategory = AiFailureCategory.UNSUPPORTED_CAPABILITY
        var lastReason = "All embedding-capable providers failed."
        try {
            return@withContext concurrencyGate.withPermit {
                for (provider in candidates) {
                    currentCoroutineContext().ensureActive()
                    triedProviders.add(provider.id)
                    val excluded = LinkedHashSet<String>()
                    val maxAttempts = AiProviderRegistry.snapshot.value.settings.maxSafeRetries.coerceAtLeast(1)
                    var attempts = 0
                    while (attempts < maxAttempts) {
                        currentCoroutineContext().ensureActive()
                        val cred = if (provider.requiresCredential) {
                            AiProviderRegistry.resolveCredential(
                                context = context,
                                providerId = provider.id,
                                excludedIds = excluded,
                                advanceRotation = true,
                                nowMs = nowMs()
                            ) ?: break
                        } else {
                            ResolvedAiCredential("local_none_${provider.id}", provider.id, "Local", "", "local", "", false)
                        }
                        excluded.add(cred.id)
                        attempts++

                        val urlCheck = AiEndpointValidator.validateBaseUrl(provider.baseUrl)
                        if (!urlCheck.valid) {
                            lastCategory = AiFailureCategory.MALFORMED_REQUEST
                            lastReason = urlCheck.error
                            break
                        }

                        val (url, bodyJson, modelUsed) = buildEmbeddingPayload(provider, request)
                        val headers = AiProviderAdapterFactory.forProtocol(provider.protocolType)
                            .buildAuthHeaders(provider, cred.secret)
                        val resp = try {
                            transport.execute(
                                method = "POST",
                                url = url,
                                headers = headers,
                                jsonBody = bodyJson,
                                timeoutMs = provider.requestTimeoutMs,
                                streamLineListener = null
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            val cls = if (provider.requiresCredential) {
                                AiProviderRegistry.recordExceptionFailure(context, provider.id, cred.id, t, request.endpointKind, nowMs())
                            } else {
                                AiFailureClassifier.classifyException(t)
                            }
                            lastCategory = cls.category
                            lastReason = cls.safeSummary
                            if (!cls.allowCrossProviderFallback) {
                                return@withPermit AiEmbeddingResult.Failure(lastReason, lastCategory, triedProviders)
                            }
                            break
                        }

                        if (resp.statusCode in 200..299) {
                            val vector = parseEmbeddingVector(provider.protocolType, resp.body)
                            if (vector != null && vector.isNotEmpty()) {
                                if (provider.requiresCredential) {
                                    AiProviderRegistry.recordSuccess(context, provider.id, cred.id, resp.latencyMs, nowMs())
                                }
                                totalRouted.incrementAndGet()
                                _status.update {
                                    it.copy(
                                        totalRouted = totalRouted.get(),
                                        lastProviderId = provider.id,
                                        lastModelUsed = modelUsed,
                                        lastCredentialId = cred.id,
                                        lastEndpointKind = request.endpointKind,
                                        lastFailureCategory = AiFailureCategory.NONE,
                                        lastLatencyMs = resp.latencyMs,
                                        lastUpdatedMs = nowMs()
                                    )
                                }
                                return@withPermit AiEmbeddingResult.Success(
                                    values = vector,
                                    providerId = provider.id,
                                    modelUsed = modelUsed,
                                    credentialId = cred.id,
                                    latencyMs = resp.latencyMs
                                )
                            } else {
                                lastCategory = AiFailureCategory.UNKNOWN
                                lastReason = "Embedding response did not contain a valid vector."
                                break
                            }
                        } else {
                            val cls = if (provider.requiresCredential) {
                                AiProviderRegistry.recordHttpFailure(
                                    context, provider.id, cred.id, resp.statusCode, resp.body,
                                    resp.retryAfterHeader, resp.rateLimitHeaders, request.endpointKind, nowMs()
                                )
                            } else {
                                AiFailureClassifier.classifyHttpFailure(resp.statusCode, resp.body, resp.retryAfterHeader, resp.rateLimitHeaders)
                            }
                            lastCategory = cls.category
                            lastReason = cls.safeSummary
                            if (cls.category == AiFailureCategory.CONTENT_SAFETY_REFUSAL ||
                                cls.category == AiFailureCategory.MALFORMED_REQUEST
                            ) {
                                totalBlockedBySafety.incrementAndGet()
                                _status.update {
                                    it.copy(
                                        totalBlockedBySafety = totalBlockedBySafety.get(),
                                        lastFailureCategory = cls.category,
                                        lastUpdatedMs = nowMs()
                                    )
                                }
                                return@withPermit AiEmbeddingResult.Failure(lastReason, lastCategory, triedProviders)
                            }
                            if (!cls.allowKeyRotation) break
                        }
                    }
                }
                AiEmbeddingResult.Failure(lastReason, lastCategory, triedProviders)
            }
        } finally {
            val remaining = inFlight.decrementAndGet().coerceAtLeast(0)
            _status.update { it.copy(inFlightCount = remaining) }
        }
    }

    /**
     * Resolves an eligible Live bidirectional audio provider and credential.
     * Strictly excludes text-only providers and records an honest reconnect notice when called
     * after a socket error (active WebSockets cannot migrate mid-connection).
     */
    fun resolveLiveSession(
        context: Context,
        excludedProviderIds: Set<String> = emptySet(),
        excludedCredentialIds: Set<String> = emptySet(),
        reason: String = "",
        previousCredentialId: String = "",
        failureStatusCode: Int? = null,
        nowMs: Long = System.currentTimeMillis()
    ): CrossProviderFallbackRouter.LiveCandidate? {
        val candidate = CrossProviderFallbackRouter.resolveLiveSessionCandidate(
            context = context,
            excludedProviderIds = excludedProviderIds,
            excludedCredentialIds = excludedCredentialIds,
            nowMs = nowMs
        )
        if (candidate != null) {
            totalSpecializedRouted.incrementAndGet()
            if (reason.isNotBlank()) {
                val category = if (failureStatusCode != null) {
                    AiFailureClassifier.classifyHttpFailure(failureStatusCode).category
                } else {
                    AiFailureCategory.NETWORK_FAILURE
                }
                AiProviderRegistry.recordDiagnosticEvent(
                    context = context,
                    event = AiSwitchDiagnosticEvent(
                        timestampMs = nowMs,
                        correlationId = "live-${nowMs}",
                        fromProviderId = BUILTIN_GEMINI_ID,
                        fromCredentialId = previousCredentialId,
                        toProviderId = candidate.provider.id,
                        toCredentialId = candidate.credential.id,
                        toLabel = "${candidate.provider.displayName} · ${candidate.credential.label} (${candidate.credential.maskedFingerprint})",
                        failureCategory = category,
                        reason = AiFailureClassifier.redactSecrets("Socket reconnect required: $reason"),
                        outcome = "live_reconnect",
                        endpointKind = "live_ws"
                    )
                )
            }
            _status.update {
                it.copy(
                    totalSpecializedRouted = totalSpecializedRouted.get(),
                    lastProviderId = candidate.provider.id,
                    lastCredentialId = candidate.credential.id,
                    lastEndpointKind = "live_ws",
                    lastUpdatedMs = nowMs
                )
            }
        }
        return candidate
    }

    /**
     * Records an honest Gemini Live WebSocket reconnect transition using the exact credential
     * selected by the Live reconnect path, avoiding duplicate round-robin rotation.
     */
    fun recordLiveReconnect(
        context: Context,
        fromCredentialId: String,
        toCredentialId: String,
        toLabel: String,
        reason: String,
        failureStatusCode: Int? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        totalSpecializedRouted.incrementAndGet()
        val category = if (failureStatusCode != null) {
            AiFailureClassifier.classifyHttpFailure(failureStatusCode).category
        } else {
            AiFailureCategory.NETWORK_FAILURE
        }
        AiProviderRegistry.recordDiagnosticEvent(
            context = context,
            event = AiSwitchDiagnosticEvent(
                timestampMs = nowMs,
                correlationId = "live-$nowMs",
                fromProviderId = BUILTIN_GEMINI_ID,
                fromCredentialId = fromCredentialId,
                toProviderId = BUILTIN_GEMINI_ID,
                toCredentialId = toCredentialId,
                toLabel = toLabel,
                failureCategory = category,
                reason = AiFailureClassifier.redactSecrets("Socket reconnect required: $reason"),
                outcome = "live_reconnect",
                endpointKind = "live_ws"
            )
        )
        _status.update {
            it.copy(
                totalSpecializedRouted = totalSpecializedRouted.get(),
                lastProviderId = BUILTIN_GEMINI_ID,
                lastCredentialId = toCredentialId,
                lastEndpointKind = "live_ws",
                lastFailureCategory = category,
                lastUpdatedMs = nowMs
            )
        }
    }

    /**
     * Resolves a Gemini credential for intentionally Gemini-native protocol operations
     * (e.g., Google Search `WEB_GROUNDING`, `IMAGE` generation in HoloImageEngine,
     * raw WAV `inlineData` transcription in SilentContinuousAudioSession) so credential
     * selection and diagnostics remain unified through the single central system.
     */
    fun resolveSpecializedGeminiCredential(
        context: Context,
        endpointKind: String,
        excludedKeyIds: Set<String> = emptySet(),
        requiresPaid: Boolean = false,
        allowPaidFallback: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedGeminiKey? {
        GeminiApiKeyManager.ensureLoaded(context)
        AiProviderRegistry.ensureLoaded(context)
        val picked = GeminiApiKeyManager.selectBestKey(
            context = context,
            requiresPaid = requiresPaid,
            excludedKeyIds = excludedKeyIds,
            allowPaidFallback = allowPaidFallback,
            nowMs = nowMs
        )
        if (picked != null) {
            totalSpecializedRouted.incrementAndGet()
            _status.update {
                it.copy(
                    totalSpecializedRouted = totalSpecializedRouted.get(),
                    lastProviderId = BUILTIN_GEMINI_ID,
                    lastCredentialId = picked.id,
                    lastEndpointKind = endpointKind,
                    lastUpdatedMs = nowMs
                )
            }
        }
        return picked
    }

    fun recordSpecializedGeminiSuccess(
        context: Context,
        keyId: String?,
        model: String,
        latencyMs: Long,
        endpointKind: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!keyId.isNullOrBlank()) {
            GeminiApiKeyManager.recordSuccess(context, keyId, latencyMs, nowMs)
        }
        _status.update {
            it.copy(
                lastProviderId = BUILTIN_GEMINI_ID,
                lastModelUsed = model,
                lastCredentialId = keyId.orEmpty(),
                lastEndpointKind = endpointKind,
                lastFailureCategory = AiFailureCategory.NONE,
                lastLatencyMs = latencyMs,
                lastUpdatedMs = nowMs
            )
        }
    }

    fun recordSpecializedGeminiHttpFailure(
        context: Context,
        keyId: String?,
        statusCode: Int,
        errorBody: String = "",
        retryAfterHeader: String? = null,
        endpointKind: String,
        nowMs: Long = System.currentTimeMillis()
    ): GeminiKeyErrorCategory {
        val cat = if (!keyId.isNullOrBlank()) {
            GeminiApiKeyManager.recordHttpFailure(
                context = context,
                keyId = keyId,
                statusCode = statusCode,
                errorBody = errorBody,
                retryAfterHeader = retryAfterHeader,
                endpointKind = endpointKind,
                nowMs = nowMs
            ).category
        } else {
            GeminiKeyErrorCategory.UNKNOWN
        }
        val mapped = when (cat) {
            GeminiKeyErrorCategory.RATE_LIMIT_429 -> AiFailureCategory.RATE_LIMIT_429
            GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED -> AiFailureCategory.PROJECT_QUOTA_EXHAUSTED
            GeminiKeyErrorCategory.BILLING_DISABLED -> AiFailureCategory.BILLING_SUSPENDED
            GeminiKeyErrorCategory.AUTH_401_403 -> if (statusCode == 401) AiFailureCategory.AUTH_401 else AiFailureCategory.PERMISSION_403
            GeminiKeyErrorCategory.INVALID_OR_REVOKED -> AiFailureCategory.INVALID_API_KEY
            GeminiKeyErrorCategory.SERVER_5XX -> AiFailureCategory.SERVER_5XX
            GeminiKeyErrorCategory.NETWORK_TIMEOUT -> AiFailureCategory.NETWORK_FAILURE
            else -> AiFailureCategory.UNKNOWN
        }
        _status.update {
            it.copy(
                lastProviderId = BUILTIN_GEMINI_ID,
                lastCredentialId = keyId.orEmpty(),
                lastEndpointKind = endpointKind,
                lastFailureCategory = mapped,
                lastUpdatedMs = nowMs
            )
        }
        return cat
    }

    fun recordSpecializedGeminiNetworkFailure(
        context: Context,
        keyId: String?,
        error: Throwable,
        endpointKind: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!keyId.isNullOrBlank()) {
            GeminiApiKeyManager.recordNetworkFailure(context, keyId, error, endpointKind, nowMs)
        }
        _status.update {
            it.copy(
                lastProviderId = BUILTIN_GEMINI_ID,
                lastCredentialId = keyId.orEmpty(),
                lastEndpointKind = endpointKind,
                lastFailureCategory = AiFailureCategory.NETWORK_FAILURE,
                lastUpdatedMs = nowMs
            )
        }
    }

    fun recordSpecializedGeminiSwitch(
        context: Context,
        fromKeyId: String?,
        toKey: ResolvedGeminiKey?,
        category: GeminiKeyErrorCategory,
        endpointKind: String,
        reason: String
    ) {
        GeminiApiKeyManager.recordSwitchEvent(context, fromKeyId, toKey, category, endpointKind, reason)
    }

    private fun recordOutcomeTelemetry(
        request: AiUnifiedRequest,
        outcome: AiRouteOutcome<AiUnifiedResponse>,
        nowMs: Long
    ) {
        when (outcome) {
            is AiRouteOutcome.Success -> {
                totalRouted.incrementAndGet()
                if (outcome.switchedFromProviderId != null) {
                    totalFallbacks.incrementAndGet()
                }
                _status.update {
                    it.copy(
                        totalRouted = totalRouted.get(),
                        totalFallbacks = totalFallbacks.get(),
                        lastProviderId = outcome.providerId,
                        lastModelUsed = outcome.value.modelUsed,
                        lastCredentialId = outcome.credentialId,
                        lastEndpointKind = request.endpointKind,
                        lastFailureCategory = AiFailureCategory.NONE,
                        lastLatencyMs = outcome.value.latencyMs,
                        lastUpdatedMs = nowMs
                    )
                }
            }

            is AiRouteOutcome.BlockedBySafetyOrRequest -> {
                totalBlockedBySafety.incrementAndGet()
                _status.update {
                    it.copy(
                        totalBlockedBySafety = totalBlockedBySafety.get(),
                        lastProviderId = outcome.providerId,
                        lastEndpointKind = request.endpointKind,
                        lastFailureCategory = outcome.category,
                        lastUpdatedMs = nowMs
                    )
                }
            }

            is AiRouteOutcome.ReconcileRequired -> {
                totalReconcileRequired.incrementAndGet()
                _status.update {
                    it.copy(
                        totalReconcileRequired = totalReconcileRequired.get(),
                        lastProviderId = outcome.providerId,
                        lastEndpointKind = request.endpointKind,
                        lastFailureCategory = outcome.category,
                        lastUpdatedMs = nowMs
                    )
                }
            }

            is AiRouteOutcome.DuplicateBlocked -> {
                _status.update {
                    it.copy(
                        lastEndpointKind = request.endpointKind,
                        lastUpdatedMs = nowMs
                    )
                }
            }

            is AiRouteOutcome.Exhausted -> {
                _status.update {
                    it.copy(
                        lastEndpointKind = request.endpointKind,
                        lastFailureCategory = outcome.lastCategory,
                        lastUpdatedMs = nowMs
                    )
                }
            }
        }
    }

    private fun buildEmbeddingPayload(
        provider: AiProviderConfig,
        request: AiEmbeddingRequest
    ): Triple<String, String, String> {
        val base = provider.baseUrl.trimEnd('/')
        return if (provider.protocolType == AiProtocolType.GEMINI_NATIVE) {
            val model = "text-embedding-004"
            val url = "$base/models/$model:embedContent"
            val body = buildJsonObject {
                put("model", "models/$model")
                put("taskType", request.taskType)
                putJsonObject("content") {
                    putJsonArray("parts") {
                        addJsonObject { put("text", request.text) }
                    }
                }
            }.toString()
            Triple(url, body, model)
        } else {
            val model = if (provider.id == BUILTIN_OPENAI_ID) "text-embedding-3-small"
            else provider.defaultModel.ifBlank { "text-embedding-3-small" }
            val url = if (base.endsWith("/embeddings")) base else "$base/embeddings"
            val body = buildJsonObject {
                put("model", model)
                put("input", request.text)
            }.toString()
            Triple(url, body, model)
        }
    }

    private fun parseEmbeddingVector(protocolType: AiProtocolType, body: String): FloatArray? =
        runCatching {
            val root = json.parseToJsonElement(body) as? JsonObject ?: return null
            val valuesArr = if (protocolType == AiProtocolType.GEMINI_NATIVE) {
                root["embedding"]?.jsonObject?.get("values")?.jsonArray
            } else {
                root["data"]?.jsonArray?.firstOrNull()?.jsonObject?.get("embedding")?.jsonArray
            } ?: return null
            val out = FloatArray(valuesArr.size)
            for (i in valuesArr.indices) {
                out[i] = valuesArr[i].jsonPrimitive.floatOrNull
                    ?: valuesArr[i].jsonPrimitive.contentOrNull?.toFloatOrNull()
                    ?: return null
            }
            out
        }.getOrNull()

    internal fun resetStatsForTest() {
        inFlight.set(0)
        totalRouted.set(0L)
        totalFallbacks.set(0L)
        totalBlockedBySafety.set(0L)
        totalReconcileRequired.set(0L)
        totalSpecializedRouted.set(0L)
        _status.value = AiOrchestratorStatus(maxConcurrency = MAX_CONCURRENCY)
    }
}
