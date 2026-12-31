package ai.orbitdrive.agent.providers

import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.BrainProviderType
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyStore
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.service.McpState
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Extensible central registry for all AI providers, unlimited per-provider encrypted credentials,
 * routing preferences, and safe structured diagnostic events.
 */
object AiProviderRegistry {

    private val lock = Any()
    private var vault = AiCredentialVault()
    private var transport: AiHttpTransport = DefaultHttpTransport

    private val providers = ArrayList<AiProviderConfig>()
    private val credentials = ArrayList<AiCredentialRecord>()
    private val diagnostics = ArrayDeque<AiSwitchDiagnosticEvent>()
    private val lastRoundRobinByProvider = ConcurrentHashMap<String, String>()

    @Volatile private var settings = AiRouterSettings()
    @Volatile private var activeProviderId: String? = null
    @Volatile private var activeCredentialId: String? = null
    @Volatile private var lastSwitchNotice: String = ""
    @Volatile private var loaded: Boolean = false
    @Volatile private var syncingGemini: Boolean = false

    private val _snapshot = MutableStateFlow(AiProviderCenterSnapshot())
    val snapshot: StateFlow<AiProviderCenterSnapshot> = _snapshot.asStateFlow()

    fun defaultBuiltInProviders(): List<AiProviderConfig> = listOf(
        AiProviderConfig(
            id = BUILTIN_GEMINI_ID,
            displayName = "Google Gemini",
            vendorIdentity = "Google AI Studio · REST / SSE / Live WebSocket",
            protocolType = AiProtocolType.GEMINI_NATIVE,
            authMethod = AiAuthMethod.X_GOOG_API_KEY,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            enabled = true,
            fallbackEligible = true,
            priority = 0,
            defaultModel = "gemini-2.5-flash",
            configuredModels = listOf(
                "gemini-2.5-flash",
                "gemini-2.5-pro",
                "gemini-2.5-flash-lite",
                "gemini-3.8-live"
            ),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING,
                AiCapability.IMAGE_UNDERSTANDING,
                AiCapability.AUDIO_INPUT,
                AiCapability.AUDIO_OUTPUT,
                AiCapability.LIVE_BIDIRECTIONAL_AUDIO,
                AiCapability.EMBEDDINGS,
                AiCapability.WEB_GROUNDING,
                AiCapability.THINKING_REASONING
            ),
            contextWindowTokens = 1_000_000,
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = BUILTIN_CLAUDE_ID,
            displayName = "Anthropic Claude",
            vendorIdentity = "Anthropic Messages API",
            protocolType = AiProtocolType.ANTHROPIC_MESSAGES,
            authMethod = AiAuthMethod.X_API_KEY_ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            enabled = true,
            fallbackEligible = true,
            priority = 1,
            defaultModel = "claude-sonnet-4-20250514",
            configuredModels = listOf(
                "claude-sonnet-4-20250514",
                "claude-opus-4-20250514",
                "claude-3-5-haiku-20241022"
            ),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING,
                AiCapability.IMAGE_UNDERSTANDING,
                AiCapability.THINKING_REASONING
            ),
            contextWindowTokens = 200_000,
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = BUILTIN_DEEPSEEK_ID,
            displayName = "DeepSeek",
            vendorIdentity = "DeepSeek API (OpenAI-compatible)",
            protocolType = AiProtocolType.OPENAI_CHAT_COMPLETIONS,
            authMethod = AiAuthMethod.BEARER_TOKEN,
            baseUrl = "https://api.deepseek.com/v1",
            enabled = true,
            fallbackEligible = true,
            priority = 2,
            defaultModel = "deepseek-chat",
            configuredModels = listOf("deepseek-chat", "deepseek-reasoner"),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING,
                AiCapability.THINKING_REASONING
            ),
            contextWindowTokens = 128_000,
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = BUILTIN_OPENAI_ID,
            displayName = "OpenAI",
            vendorIdentity = "OpenAI Platform API",
            protocolType = AiProtocolType.OPENAI_CHAT_COMPLETIONS,
            authMethod = AiAuthMethod.BEARER_TOKEN,
            baseUrl = "https://api.openai.com/v1",
            enabled = true,
            fallbackEligible = true,
            priority = 3,
            defaultModel = "gpt-4o-mini",
            configuredModels = listOf("gpt-4o-mini", "gpt-4o", "o3-mini"),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING,
                AiCapability.IMAGE_UNDERSTANDING,
                AiCapability.AUDIO_INPUT,
                AiCapability.AUDIO_OUTPUT,
                AiCapability.EMBEDDINGS,
                AiCapability.THINKING_REASONING
            ),
            contextWindowTokens = 128_000,
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = BUILTIN_OPENROUTER_ID,
            displayName = "OpenRouter",
            vendorIdentity = "OpenRouter Multi-Model Gateway",
            protocolType = AiProtocolType.CUSTOM_OPENAI_COMPATIBLE,
            authMethod = AiAuthMethod.BEARER_TOKEN,
            baseUrl = "https://openrouter.ai/api/v1",
            enabled = true,
            fallbackEligible = true,
            priority = 4,
            defaultModel = "openrouter/free",
            configuredModels = listOf("openrouter/free", "anthropic/claude-3.5-sonnet", "deepseek/deepseek-chat"),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING,
                AiCapability.IMAGE_UNDERSTANDING
            ),
            contextWindowTokens = 128_000,
            isBuiltIn = true,
            isRegistryExtra = true
        ),
        AiProviderConfig(
            id = BUILTIN_GROQ_ID,
            displayName = "Groq",
            vendorIdentity = "Groq Fast Inference API",
            protocolType = AiProtocolType.CUSTOM_OPENAI_COMPATIBLE,
            authMethod = AiAuthMethod.BEARER_TOKEN,
            baseUrl = "https://api.groq.com/openai/v1",
            enabled = true,
            fallbackEligible = true,
            priority = 5,
            defaultModel = "openai/gpt-oss-20b",
            configuredModels = listOf("openai/gpt-oss-20b", "llama-3.3-70b-versatile"),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.TOOL_CALLING
            ),
            contextWindowTokens = 128_000,
            isBuiltIn = true,
            isRegistryExtra = true
        ),
        AiProviderConfig(
            id = BUILTIN_LOCAL_ID,
            displayName = "Local / Ollama",
            vendorIdentity = "On-Device / Loopback OpenAI-Compatible Endpoint",
            protocolType = AiProtocolType.CUSTOM_OPENAI_COMPATIBLE,
            authMethod = AiAuthMethod.NONE,
            baseUrl = "http://127.0.0.1:11434/v1",
            enabled = true,
            fallbackEligible = false,
            priority = 10,
            defaultModel = "qwen2.5:1.5b",
            configuredModels = listOf("qwen2.5:1.5b"),
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING_TEXT
            ),
            contextWindowTokens = 32_000,
            isBuiltIn = true,
            isRegistryExtra = true,
            requiresCredential = false
        )
    )

    fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            val meta = vault.loadMeta(context)
            providers.clear()
            if (meta.providers.isEmpty()) {
                providers.addAll(defaultBuiltInProviders())
            } else {
                providers.addAll(meta.providers)
                // Ensure any newly introduced built-in provider entries exist without overwriting user edits.
                defaultBuiltInProviders().forEach { def ->
                    if (providers.none { it.id == def.id }) {
                        providers.add(def)
                    }
                }
            }
            credentials.clear()
            credentials.addAll(meta.credentials)
            diagnostics.clear()
            meta.diagnostics.takeLast(AiCredentialVault.MAX_DIAGNOSTICS_EVENTS).forEach {
                diagnostics.addLast(it)
            }
            settings = meta.settings
            loaded = true
            syncLegacyCredentialsLocked(context)
            publishLocked()
        }
    }

    fun reload(context: Context) {
        synchronized(lock) {
            loaded = false
            ensureLoaded(context)
        }
    }

    fun syncFromGeminiPool(context: Context) {
        if (syncingGemini) return
        synchronized(lock) {
            if (!loaded) return
            syncingGemini = true
            try {
                syncGeminiPoolLocked(context)
                publishLocked()
            } finally {
                syncingGemini = false
            }
        }
    }

    fun registerCustomProvider(
        context: Context,
        displayName: String,
        baseUrl: String,
        protocolType: AiProtocolType,
        authMethod: AiAuthMethod,
        defaultModel: String,
        capabilities: Set<AiCapability>,
        customAuthHeaderName: String = "",
        customSystemField: String = "system",
        customPromptField: String = "prompt",
        customResponseTextPath: String = "text",
        contextWindowTokens: Int = 64_000,
        fallbackEligible: Boolean = true,
        priority: Int? = null,
        initialApiKey: String = ""
    ): AiProviderMutationResult {
        val cleanName = displayName.trim().take(48)
        if (cleanName.isBlank()) return AiProviderMutationResult.Error("Enter a provider display name.")
        val urlCheck = AiEndpointValidator.validateBaseUrl(baseUrl)
        if (!urlCheck.valid) return AiProviderMutationResult.Error(urlCheck.error)
        if (authMethod == AiAuthMethod.CUSTOM_HEADER && customAuthHeaderName.trim().isBlank()) {
            return AiProviderMutationResult.Error("Enter the custom authentication header name.")
        }
        val cleanModel = defaultModel.trim().take(96)
        if (cleanModel.isBlank()) return AiProviderMutationResult.Error("Enter a model identifier.")
        val effectiveCaps = capabilities.ifEmpty { setOf(AiCapability.TEXT_GENERATION) }

        synchronized(lock) {
            ensureLoaded(context)
            val id = "custom_${UUID.randomUUID().toString().take(8)}"
            val nextPriority = priority ?: ((providers.maxOfOrNull { it.priority } ?: 0) + 1)
            val config = AiProviderConfig(
                id = id,
                displayName = cleanName,
                vendorIdentity = "${protocolType.displayLabel} · Custom Endpoint",
                protocolType = protocolType,
                authMethod = authMethod,
                baseUrl = urlCheck.normalizedUrl,
                customAuthHeaderName = customAuthHeaderName.trim().take(64),
                enabled = true,
                fallbackEligible = fallbackEligible,
                priority = nextPriority,
                defaultModel = cleanModel,
                configuredModels = listOf(cleanModel),
                capabilities = effectiveCaps,
                contextWindowTokens = contextWindowTokens.coerceIn(1_024, 2_000_000),
                isBuiltIn = false,
                isRegistryExtra = false,
                requiresCredential = authMethod != AiAuthMethod.NONE
            ).copy(
                customSystemField = customSystemField.trim().ifBlank { "system" },
                customPromptField = customPromptField.trim().ifBlank { "prompt" },
                customResponseTextPath = customResponseTextPath.trim().ifBlank { "text" }
            )
            providers.add(config)
            if (initialApiKey.isNotBlank()) {
                val cleanSecret = initialApiKey.trim()
                val credId = UUID.randomUUID().toString()
                vault.writeSecret(context, credId, cleanSecret, revokeOld = false)
                credentials.add(
                    AiCredentialRecord(
                        id = credId,
                        providerId = id,
                        label = "$cleanName Key #1",
                        maskedFingerprint = AiFailureClassifier.maskCredential(cleanSecret),
                        sha256Prefix = AiFailureClassifier.sha256Prefix(cleanSecret),
                        priority = 0,
                        createdAtMs = System.currentTimeMillis()
                    )
                )
            }
            persistAndPublishLocked(context)
            safeLog("AiCenter added custom provider '$cleanName' (${config.protocolType.wireValue})")
            return AiProviderMutationResult.Success("Added custom provider '$cleanName'.", providerId = id)
        }
    }

    fun updateProvider(
        context: Context,
        providerId: String,
        displayName: String? = null,
        baseUrl: String? = null,
        enabled: Boolean? = null,
        fallbackEligible: Boolean? = null,
        priority: Int? = null,
        defaultModel: String? = null,
        configuredModels: List<String>? = null,
        capabilities: Set<AiCapability>? = null,
        authMethod: AiAuthMethod? = null,
        customAuthHeaderName: String? = null
    ): AiProviderMutationResult {
        if (!baseUrl.isNullOrBlank()) {
            val check = AiEndpointValidator.validateBaseUrl(baseUrl)
            if (!check.valid) return AiProviderMutationResult.Error(check.error)
        }
        synchronized(lock) {
            ensureLoaded(context)
            val idx = providers.indexOfFirst { it.id == providerId }
            if (idx < 0) return AiProviderMutationResult.Error("Provider not found.")
            val cur = providers[idx]
            val cleanModel = defaultModel?.trim()?.takeIf { it.isNotEmpty() } ?: cur.defaultModel
            val nextModels = (configuredModels ?: cur.configuredModels).toMutableList().apply {
                if (cleanModel.isNotBlank() && none { it == cleanModel }) add(0, cleanModel)
            }.distinct()
            providers[idx] = cur.copy(
                displayName = displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(48) ?: cur.displayName,
                baseUrl = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: cur.baseUrl,
                enabled = enabled ?: cur.enabled,
                fallbackEligible = fallbackEligible ?: cur.fallbackEligible,
                priority = priority ?: cur.priority,
                defaultModel = cleanModel,
                configuredModels = nextModels,
                capabilities = capabilities?.takeIf { it.isNotEmpty() } ?: cur.capabilities,
                authMethod = authMethod ?: cur.authMethod,
                customAuthHeaderName = customAuthHeaderName?.trim() ?: cur.customAuthHeaderName
            )
            persistAndPublishLocked(context)
            return AiProviderMutationResult.Success("Updated ${providers[idx].displayName}.", providerId = providerId)
        }
    }

    fun removeCustomProvider(context: Context, providerId: String): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val target = providers.firstOrNull { it.id == providerId } ?: return false
            if (target.isBuiltIn) return false
            providers.remove(target)
            val toDelete = credentials.filter { it.providerId == providerId }
            toDelete.forEach { vault.deleteSecret(context, it.id) }
            credentials.removeAll { it.providerId == providerId }
            if (settings.primaryProviderId == providerId) {
                settings = settings.copy(primaryProviderId = BUILTIN_GEMINI_ID)
            }
            if (activeProviderId == providerId) activeProviderId = null
            persistAndPublishLocked(context)
            safeLog("AiCenter removed custom provider '${target.displayName}'")
            return true
        }
    }

    fun addCredential(
        context: Context,
        providerId: String,
        rawSecret: String,
        label: String = "",
        projectScope: String = "",
        isPaidTier: Boolean = false,
        priority: Int? = null,
        nowMs: Long = System.currentTimeMillis()
    ): AiProviderMutationResult {
        val cleaned = rawSecret.trim().replace(Regex("\\s+"), "")
        val err = validateCredential(cleaned)
        if (err != null) return AiProviderMutationResult.Error(err)

        synchronized(lock) {
            ensureLoaded(context)
            val provider = providers.firstOrNull { it.id == providerId }
                ?: return AiProviderMutationResult.Error("Provider not found.")
            val hash = AiFailureClassifier.sha256Prefix(cleaned)
            if (credentials.any { it.providerId == providerId && it.sha256Prefix == hash }) {
                return AiProviderMutationResult.Error("This credential is already registered for ${provider.displayName}.")
            }
            val existingCount = credentials.count { it.providerId == providerId }
            val nextPriority = priority ?: ((credentials.filter { it.providerId == providerId }.maxOfOrNull { it.priority } ?: -1) + 1)
            val safeLabel = label.trim().ifBlank { "${provider.displayName} Key #${existingCount + 1}" }.take(48)
            val id = UUID.randomUUID().toString()
            vault.writeSecret(context, id, cleaned, revokeOld = false)
            credentials.add(
                AiCredentialRecord(
                    id = id,
                    providerId = providerId,
                    label = safeLabel,
                    maskedFingerprint = AiFailureClassifier.maskCredential(cleaned),
                    sha256Prefix = hash,
                    projectScope = projectScope.trim().take(64),
                    isPaidTier = isPaidTier,
                    priority = nextPriority,
                    createdAtMs = nowMs
                )
            )
            persistAndPublishLocked(context, nowMs)
            safeLog("AiCenter added credential '$safeLabel' for ${provider.id} (${AiFailureClassifier.maskCredential(cleaned)})")
            return AiProviderMutationResult.Success("Saved '$safeLabel' encrypted at rest.", providerId = providerId, credentialId = id)
        }
    }

    fun updateCredential(
        context: Context,
        credentialId: String,
        label: String? = null,
        projectScope: String? = null,
        isPaidTier: Boolean? = null,
        priority: Int? = null,
        newRawSecret: String? = null
    ): AiProviderMutationResult {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            if (idx < 0) return AiProviderMutationResult.Error("Credential not found.")
            var updated = credentials[idx]
            if (!newRawSecret.isNullOrBlank()) {
                val cleaned = newRawSecret.trim().replace(Regex("\\s+"), "")
                val err = validateCredential(cleaned)
                if (err != null) return AiProviderMutationResult.Error(err)
                val newHash = AiFailureClassifier.sha256Prefix(cleaned)
                if (credentials.any { it.id != credentialId && it.providerId == updated.providerId && it.sha256Prefix == newHash }) {
                    return AiProviderMutationResult.Error("Another credential for this provider already uses this secret.")
                }
                vault.writeSecret(context, credentialId, cleaned, revokeOld = true)
                updated = updated.copy(
                    maskedFingerprint = AiFailureClassifier.maskCredential(cleaned),
                    sha256Prefix = newHash,
                    healthState = if (updated.enabled) AiCredentialHealthState.HEALTHY else AiCredentialHealthState.DISABLED,
                    authVerified = null,
                    cooldownUntilMs = 0L,
                    consecutiveFailures = 0,
                    lastFailureCategory = AiFailureCategory.NONE,
                    lastErrorCode = null,
                    lastErrorSummary = "",
                    lastQuotaResetHint = "",
                    sharedQuotaSuspected = false,
                    sharedQuotaNote = ""
                )
            }
            updated = updated.copy(
                label = label?.trim()?.takeIf { it.isNotEmpty() }?.take(48) ?: updated.label,
                projectScope = projectScope?.trim()?.take(64) ?: updated.projectScope,
                isPaidTier = isPaidTier ?: updated.isPaidTier,
                priority = priority ?: updated.priority
            )
            credentials[idx] = updated
            persistAndPublishLocked(context)
            return AiProviderMutationResult.Success("Updated '${updated.label}'.", updated.providerId, updated.id)
        }
    }

    fun setCredentialEnabled(context: Context, credentialId: String, enabled: Boolean): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            if (idx < 0) return false
            val cur = credentials[idx]
            val nextHealth = when {
                !enabled -> AiCredentialHealthState.DISABLED
                cur.healthState == AiCredentialHealthState.DISABLED -> AiCredentialHealthState.HEALTHY
                else -> cur.healthState
            }
            credentials[idx] = cur.copy(enabled = enabled, healthState = nextHealth)
            if (!enabled && activeCredentialId == credentialId) activeCredentialId = null
            persistAndPublishLocked(context)
            return true
        }
    }

    fun resetCredentialHealth(context: Context, credentialId: String): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            if (idx < 0) return false
            val cur = credentials[idx]
            credentials[idx] = cur.copy(
                healthState = if (cur.enabled) AiCredentialHealthState.HEALTHY else AiCredentialHealthState.DISABLED,
                cooldownUntilMs = 0L,
                consecutiveFailures = 0,
                lastFailureCategory = AiFailureCategory.NONE,
                lastErrorCode = null,
                lastErrorSummary = "",
                lastQuotaResetHint = "",
                sharedQuotaSuspected = false,
                sharedQuotaNote = ""
            )
            persistAndPublishLocked(context)
            return true
        }
    }

    fun removeCredential(context: Context, credentialId: String): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            if (idx < 0) return false
            val removed = credentials.removeAt(idx)
            vault.deleteSecret(context, credentialId)
            if (activeCredentialId == credentialId) activeCredentialId = null
            persistAndPublishLocked(context)
            safeLog("AiCenter removed credential '${removed.label}' from ${removed.providerId}")
            return true
        }
    }

    fun updateSettings(context: Context, transform: (AiRouterSettings) -> AiRouterSettings) {
        synchronized(lock) {
            ensureLoaded(context)
            settings = transform(settings)
            persistAndPublishLocked(context)
        }
    }

    fun setPrimaryProvider(context: Context, providerId: String) {
        synchronized(lock) {
            ensureLoaded(context)
            if (providers.none { it.id == providerId }) return
            settings = settings.copy(primaryProviderId = providerId)
            persistAndPublishLocked(context)
            safeLog("AiCenter primary provider set to $providerId")
        }
    }

    fun testProviderConnection(
        context: Context,
        providerId: String,
        credentialId: String? = null
    ): AiConnectionTestResult {
        ensureLoaded(context)
        val config = synchronized(lock) { providers.firstOrNull { it.id == providerId } }
            ?: return AiConnectionTestResult(false, providerId, message = "Provider not found.")
        val resolved = resolveCredential(
            context = context,
            providerId = providerId,
            preferredCredentialId = credentialId,
            advanceRotation = false
        )
        val secret = resolved?.secret.orEmpty()
        if (config.requiresCredential && secret.isBlank()) {
            val res = AiConnectionTestResult(false, providerId, message = "No eligible credential configured for ${config.displayName}.", failureCategory = AiFailureCategory.AUTH_401)
            recordConnectionTestStatus(context, providerId, res)
            return res
        }
        val adapter = AiProviderAdapterFactory.forProtocol(config.protocolType)
        val res = adapter.testConnection(config, secret, transport)
        recordConnectionTestStatus(context, providerId, res)
        if (resolved != null) {
            if (res.ok) recordSuccess(context, providerId, resolved.id, res.latencyMs)
            else if (res.statusCode != null) {
                recordHttpFailure(context, providerId, resolved.id, res.statusCode, res.message, endpointKind = "conn_test")
            }
        }
        return res
    }

    fun selectCandidateProviders(
        context: Context,
        requiredCapabilities: Set<AiCapability>,
        estimatedContextTokens: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ): List<AiProviderConfig> {
        synchronized(lock) {
            ensureLoaded(context)
            recoverExpiredCooldownsLocked(nowMs)
            val s = settings
            val eligible = providers.filter { cfg ->
                if (!cfg.enabled) return@filter false
                val isPrimary = cfg.id == s.primaryProviderId
                if (!isPrimary && (!s.autoFallbackEnabled || !cfg.fallbackEligible)) return@filter false
                if (s.strictCapabilityMatching && !cfg.supportsAll(requiredCapabilities)) return@filter false
                if (estimatedContextTokens > 0 && cfg.contextWindowTokens < estimatedContextTokens) return@filter false
                if (cfg.requiresCredential) {
                    credentials.any { it.providerId == cfg.id && it.isEligible(nowMs) }
                } else {
                    true
                }
            }

            return when (s.routingStrategy) {
                AiRoutingStrategy.PRIMARY_WITH_FALLBACK -> eligible.sortedWith(
                    compareBy<AiProviderConfig>(
                        { if (it.id == s.primaryProviderId) 0 else 1 },
                        { it.priority },
                        { if (s.preferLowerLatency) avgLatencyForProviderLocked(it.id) else 0L }
                    )
                )
                AiRoutingStrategy.PRIORITY_FALLBACK -> eligible.sortedBy { it.priority }
                AiRoutingStrategy.HEALTH_AWARE -> eligible.sortedWith(
                    compareBy<AiProviderConfig>(
                        { providerHealthRankLocked(it.id, nowMs) },
                        { if (s.preferLowerLatency) avgLatencyForProviderLocked(it.id) else 0L },
                        { it.priority }
                    )
                )
                AiRoutingStrategy.LATENCY_AWARE -> eligible.sortedWith(
                    compareBy<AiProviderConfig>(
                        { providerHealthRankLocked(it.id, nowMs) },
                        { avgLatencyForProviderLocked(it.id) },
                        { it.priority }
                    )
                )
            }
        }
    }

    fun resolveCredential(
        context: Context,
        providerId: String,
        preferredCredentialId: String? = null,
        excludedIds: Set<String> = emptySet(),
        requiresPaidTier: Boolean = false,
        advanceRotation: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedAiCredential? {
        synchronized(lock) {
            ensureLoaded(context)
            recoverExpiredCooldownsLocked(nowMs)
            val tierMode = AgentPrefs.getPaidApiTierMode(context)
            if (requiresPaidTier && tierMode == PaidApiTierMode.FREE_ONLY) return null

            val allForProvider = credentials.filter { it.providerId == providerId }
            val eligible = allForProvider.filter { it.id !in excludedIds && it.isEligible(nowMs) }
                .let { list ->
                    when {
                        requiresPaidTier -> list.filter { it.isPaidTier }
                        tierMode == PaidApiTierMode.FREE_ONLY -> list.filter { !it.isPaidTier }
                        else -> list
                    }
                }
            if (eligible.isEmpty()) return null

            val chosen = if (preferredCredentialId != null) {
                eligible.firstOrNull { it.id == preferredCredentialId } ?: return null
            } else {
                when (settings.keyRotationStrategy) {
                    AiKeyRotationStrategy.PRIORITY_ORDER ->
                        eligible.minWith(compareBy<AiCredentialRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id })
                    AiKeyRotationStrategy.HEALTH_AWARE ->
                        eligible.minWith(
                            compareBy<AiCredentialRecord>(
                                { if (it.healthState == AiCredentialHealthState.HEALTHY) 0 else 1 },
                                { if (it.sharedQuotaSuspected) 1 else 0 },
                                { -((it.successRate() * 100f).toInt()) },
                                { if (it.avgLatencyMs > 0L) it.avgLatencyMs else Long.MAX_VALUE / 4 },
                                { it.priority }
                            )
                        )
                    AiKeyRotationStrategy.ROUND_ROBIN -> {
                        val fullOrder = allForProvider.sortedWith(
                            compareBy<AiCredentialRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id }
                        )
                        val eligibleIds = eligible.map { it.id }.toHashSet()
                        val prevId = lastRoundRobinByProvider[providerId]
                        val picked = if (prevId != null) {
                            val idx = fullOrder.indexOfFirst { it.id == prevId }
                            if (idx >= 0) {
                                (1..fullOrder.size)
                                    .map { fullOrder[(idx + it) % fullOrder.size] }
                                    .firstOrNull { it.id in eligibleIds }
                            } else null
                        } else null
                        (picked ?: eligible.minWith(compareBy<AiCredentialRecord> { it.priority }.thenBy { it.createdAtMs }))
                            .also { if (advanceRotation) lastRoundRobinByProvider[providerId] = it.id }
                    }
                }
            }

            val secret = vault.readSecret(context, chosen.id)
            if (secret.isBlank()) {
                val idx = credentials.indexOfFirst { it.id == chosen.id }
                if (idx >= 0) {
                    credentials[idx] = credentials[idx].copy(
                        healthState = AiCredentialHealthState.INVALID,
                        lastFailureCategory = AiFailureCategory.INVALID_API_KEY,
                        lastErrorSummary = "Encrypted credential missing from Keystore vault."
                    )
                    persistAndPublishLocked(context, nowMs)
                }
                return null
            }

            if (advanceRotation) {
                val idx = credentials.indexOfFirst { it.id == chosen.id }
                if (idx >= 0) {
                    credentials[idx] = credentials[idx].copy(
                        lastUsedMs = nowMs,
                        totalRequests = credentials[idx].totalRequests + 1L
                    )
                }
                activeProviderId = providerId
                activeCredentialId = chosen.id
                publishLocked(nowMs)
            }
            return ResolvedAiCredential(
                id = chosen.id,
                providerId = providerId,
                label = chosen.label,
                secret = secret,
                maskedFingerprint = chosen.maskedFingerprint,
                projectScope = chosen.effectiveProjectScope(),
                isPaidTier = chosen.isPaidTier
            )
        }
    }

    fun recordSuccess(
        context: Context,
        providerId: String,
        credentialId: String,
        latencyMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            if (idx >= 0) {
                val cur = credentials[idx]
                val nextAvg = when {
                    latencyMs <= 0L -> cur.avgLatencyMs
                    cur.avgLatencyMs <= 0L -> latencyMs
                    else -> ((cur.avgLatencyMs * 3L) + latencyMs) / 4L
                }
                credentials[idx] = cur.copy(
                    healthState = if (cur.enabled) AiCredentialHealthState.HEALTHY else AiCredentialHealthState.DISABLED,
                    authVerified = true,
                    lastSuccessMs = nowMs,
                    lastUsedMs = nowMs,
                    cooldownUntilMs = 0L,
                    consecutiveFailures = 0,
                    totalSuccesses = cur.totalSuccesses + 1L,
                    avgLatencyMs = nextAvg,
                    lastFailureCategory = AiFailureCategory.NONE,
                    lastErrorCode = null,
                    lastErrorSummary = "",
                    lastQuotaResetHint = "",
                    sharedQuotaSuspected = false,
                    sharedQuotaNote = ""
                )
            }
            activeProviderId = providerId
            activeCredentialId = credentialId
            persistAndPublishLocked(context, nowMs)
        }
    }

    fun recordHttpFailure(
        context: Context,
        providerId: String,
        credentialId: String,
        statusCode: Int,
        errorBody: String = "",
        retryAfterHeader: String? = null,
        rateLimitHeaders: Map<String, String> = emptyMap(),
        endpointKind: String = "chat",
        nowMs: Long = System.currentTimeMillis()
    ): AiFailureClassification {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            val failures = if (idx >= 0) credentials[idx].consecutiveFailures else 0
            val knownSecrets = if (idx >= 0) {
                vault.readSecret(context, credentials[idx].id).takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty()
            } else {
                emptyList()
            }
            val cls = AiFailureClassifier.classifyHttpFailure(
                statusCode = statusCode,
                errorBody = errorBody,
                retryAfterHeader = retryAfterHeader,
                rateLimitHeaders = rateLimitHeaders,
                consecutiveFailures = failures,
                baseCooldownMs = settings.baseCooldownMs,
                maxCooldownMs = settings.maxCooldownMs,
                nowMs = nowMs,
                knownSecrets = knownSecrets
            )
            if (idx >= 0) {
                val cur = credentials[idx]
                val nextCool = if (cls.cooldownMs > 0L) nowMs + cls.cooldownMs else 0L
                val obsProj = cls.observedProjectId.ifBlank { cur.observedProjectId }
                credentials[idx] = cur.copy(
                    observedProjectId = obsProj,
                    healthState = if (cur.enabled) cls.healthState else AiCredentialHealthState.DISABLED,
                    authVerified = if (cls.category in setOf(AiFailureCategory.INVALID_API_KEY, AiFailureCategory.REVOKED_CREDENTIAL, AiFailureCategory.AUTH_401)) false else cur.authVerified,
                    lastFailureMs = nowMs,
                    cooldownUntilMs = maxOf(cur.cooldownUntilMs, nextCool),
                    lastFailureCategory = cls.category,
                    lastErrorCode = statusCode,
                    lastErrorSummary = cls.safeSummary,
                    lastQuotaResetHint = cls.quotaResetHint,
                    observedQuotaInfo = cls.observedQuotaInfo.ifBlank { cur.observedQuotaInfo },
                    consecutiveFailures = cur.consecutiveFailures + 1,
                    totalFailures = cur.totalFailures + 1L,
                    sharedQuotaSuspected = cur.sharedQuotaSuspected || cls.isProjectOrBillingScoped,
                    sharedQuotaNote = if (cls.isProjectOrBillingScoped) {
                        val scopeName = obsProj.ifBlank { cur.projectScope.ifBlank { "shared project" } }
                        "Project/billing quota limit detected ($scopeName)."
                    } else cur.sharedQuotaNote
                )
                if (cls.isProjectOrBillingScoped) {
                    val scope = credentials[idx].effectiveProjectScope()
                    if (scope.isNotBlank()) {
                        for (i in credentials.indices) {
                            if (i == idx) continue
                            val sib = credentials[i]
                            if (sib.providerId == providerId && sib.enabled && sib.effectiveProjectScope().equals(scope, ignoreCase = true)) {
                                credentials[i] = sib.copy(
                                    healthState = if (cls.category == AiFailureCategory.BILLING_SUSPENDED) AiCredentialHealthState.BILLING_ERROR else AiCredentialHealthState.QUOTA_SHARED,
                                    cooldownUntilMs = maxOf(sib.cooldownUntilMs, nextCool),
                                    lastFailureCategory = cls.category,
                                    lastQuotaResetHint = cls.quotaResetHint,
                                    sharedQuotaSuspected = true,
                                    sharedQuotaNote = "Shares project '$scope' with '${cur.label}'."
                                )
                            }
                        }
                    }
                }
                persistAndPublishLocked(context, nowMs)
            }
            safeLog("AiCenter [$providerId/$endpointKind] HTTP $statusCode -> ${cls.category.displayLabel}")
            return cls
        }
    }

    fun recordExceptionFailure(
        context: Context,
        providerId: String,
        credentialId: String,
        error: Throwable,
        endpointKind: String = "chat",
        nowMs: Long = System.currentTimeMillis()
    ): AiFailureClassification {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = credentials.indexOfFirst { it.id == credentialId }
            val failures = if (idx >= 0) credentials[idx].consecutiveFailures else 0
            val cls = AiFailureClassifier.classifyException(error, failures)
            if (idx >= 0) {
                val cur = credentials[idx]
                val nextCool = if (cls.cooldownMs > 0L) nowMs + cls.cooldownMs else 0L
                credentials[idx] = cur.copy(
                    healthState = if (cur.enabled) cls.healthState else AiCredentialHealthState.DISABLED,
                    lastFailureMs = nowMs,
                    cooldownUntilMs = maxOf(cur.cooldownUntilMs, nextCool),
                    lastFailureCategory = cls.category,
                    lastErrorSummary = cls.safeSummary,
                    lastQuotaResetHint = cls.quotaResetHint,
                    consecutiveFailures = cur.consecutiveFailures + 1,
                    totalFailures = cur.totalFailures + 1L
                )
                persistAndPublishLocked(context, nowMs)
            }
            return cls
        }
    }

    fun recordDiagnosticEvent(context: Context, event: AiSwitchDiagnosticEvent) {
        synchronized(lock) {
            ensureLoaded(context)
            if (event.fromCredentialId.isNotBlank() && event.fromCredentialId != event.toCredentialId) {
                val idx = credentials.indexOfFirst { it.id == event.fromCredentialId }
                if (idx >= 0) {
                    credentials[idx] = credentials[idx].copy(totalRotationsFrom = credentials[idx].totalRotationsFrom + 1L)
                }
            }
            val safeEvent = event.copy(reason = AiFailureClassifier.redactSecrets(event.reason))
            diagnostics.addLast(safeEvent)
            while (diagnostics.size > AiCredentialVault.MAX_DIAGNOSTICS_EVENTS) {
                diagnostics.removeFirst()
            }
            if (event.fromProviderId.isNotBlank() && event.toProviderId.isNotBlank() && event.fromProviderId != event.toProviderId) {
                lastSwitchNotice = "Switched from ${event.fromProviderId} to ${event.toProviderId} (${event.failureCategory.displayLabel})."
            }
            persistAndPublishLocked(context, event.timestampMs)
        }
    }

    internal fun setTransportForTest(customTransport: AiHttpTransport) {
        transport = customTransport
    }

    internal fun getTransport(): AiHttpTransport = transport

    internal fun resetForTest(customVault: AiCredentialVault? = null, customTransport: AiHttpTransport? = null) {
        synchronized(lock) {
            if (customVault != null) vault = customVault
            if (customTransport != null) transport = customTransport
            providers.clear()
            credentials.clear()
            diagnostics.clear()
            lastRoundRobinByProvider.clear()
            settings = AiRouterSettings()
            activeProviderId = null
            activeCredentialId = null
            lastSwitchNotice = ""
            loaded = false
            _snapshot.value = AiProviderCenterSnapshot()
        }
    }

    private fun recordConnectionTestStatus(context: Context, providerId: String, result: AiConnectionTestResult) {
        synchronized(lock) {
            val idx = providers.indexOfFirst { it.id == providerId }
            if (idx >= 0) {
                providers[idx] = providers[idx].copy(
                    lastConnectionStatus = AiFailureClassifier.redactSecrets(result.message),
                    lastConnectionOk = result.ok,
                    lastTestedMs = System.currentTimeMillis()
                )
                persistAndPublishLocked(context)
            }
        }
    }

    private fun syncLegacyCredentialsLocked(context: Context) {
        syncGeminiPoolLocked(context)
        val brainProv = AgentPrefs.getBrainProvider(context)
        val brainKey = AgentPrefs.getBrainApiKey(context).trim()
        if (brainKey.isNotEmpty()) {
            val targetId = when (brainProv) {
                BrainProviderType.OPENROUTER_FREE -> BUILTIN_OPENROUTER_ID
                BrainProviderType.GROQ_FREE -> BUILTIN_GROQ_ID
                else -> null
            }
            if (targetId != null) {
                val hash = AiFailureClassifier.sha256Prefix(brainKey)
                if (credentials.none { it.providerId == targetId && it.sha256Prefix == hash }) {
                    val id = UUID.randomUUID().toString()
                    vault.writeSecret(context, id, brainKey, revokeOld = false)
                    credentials.add(
                        AiCredentialRecord(
                            id = id,
                            providerId = targetId,
                            label = "Migrated ${brainProv.displayLabel} Key",
                            maskedFingerprint = AiFailureClassifier.maskCredential(brainKey),
                            sha256Prefix = hash,
                            priority = 0,
                            createdAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    private fun syncGeminiPoolLocked(context: Context) {
        GeminiApiKeyManager.ensureLoaded(context)
        val poolSnap = GeminiApiKeyManager.snapshot.value
        val activePoolIds = poolSnap.keys.mapTo(HashSet()) { it.id }
        val orphans = credentials.filter {
            it.providerId == BUILTIN_GEMINI_ID &&
                it.linkedGeminiPoolKeyId.isNotBlank() &&
                it.linkedGeminiPoolKeyId !in activePoolIds
        }
        for (orphan in orphans) {
            credentials.remove(orphan)
            vault.deleteSecret(context, orphan.id)
            if (activeCredentialId == orphan.id) activeCredentialId = null
        }
        for (rec in poolSnap.keys) {
            val existingIdx = credentials.indexOfFirst {
                it.providerId == BUILTIN_GEMINI_ID &&
                    (it.linkedGeminiPoolKeyId == rec.id || it.sha256Prefix == rec.sha256Prefix)
            }
            if (existingIdx >= 0) {
                credentials[existingIdx] = credentials[existingIdx].copy(
                    label = rec.label,
                    enabled = rec.enabled,
                    priority = rec.priority,
                    projectScope = rec.projectGroup,
                    observedProjectId = rec.observedProjectId,
                    isPaidTier = rec.isPaidSlot,
                    linkedGeminiPoolKeyId = rec.id
                )
            } else {
                val raw = runCatching { GeminiApiKeyManager.readSecretForRegistrySync(context, rec.id) }.getOrDefault("")
                if (raw.isNotBlank()) {
                    val credId = UUID.randomUUID().toString()
                    vault.writeSecret(context, credId, raw, revokeOld = false)
                    credentials.add(
                        AiCredentialRecord(
                            id = credId,
                            providerId = BUILTIN_GEMINI_ID,
                            label = rec.label,
                            maskedFingerprint = rec.maskedFingerprint,
                            sha256Prefix = rec.sha256Prefix,
                            projectScope = rec.projectGroup,
                            observedProjectId = rec.observedProjectId,
                            isPaidTier = rec.isPaidSlot,
                            enabled = rec.enabled,
                            priority = rec.priority,
                            createdAtMs = rec.createdAtMs,
                            linkedGeminiPoolKeyId = rec.id
                        )
                    )
                }
            }
        }
    }

    private fun recoverExpiredCooldownsLocked(nowMs: Long) {
        for (i in credentials.indices) {
            val c = credentials[i]
            if (c.enabled && c.cooldownUntilMs in 1..nowMs &&
                (c.healthState == AiCredentialHealthState.COOLDOWN || c.healthState == AiCredentialHealthState.QUOTA_SHARED)
            ) {
                credentials[i] = c.copy(
                    cooldownUntilMs = 0L,
                    healthState = AiCredentialHealthState.HEALTHY,
                    lastQuotaResetHint = ""
                )
            }
        }
    }

    private fun providerHealthRankLocked(providerId: String, nowMs: Long): Int {
        val creds = credentials.filter { it.providerId == providerId && it.isEligible(nowMs) }
        return when {
            creds.any { it.healthState == AiCredentialHealthState.HEALTHY } -> 0
            creds.isNotEmpty() -> 1
            else -> 2
        }
    }

    private fun avgLatencyForProviderLocked(providerId: String): Long {
        val measured = credentials.filter { it.providerId == providerId && it.avgLatencyMs > 0L }.map { it.avgLatencyMs }
        return if (measured.isEmpty()) Long.MAX_VALUE / 4 else measured.average().toLong()
    }

    private fun computeSharedQuotaWarningsLocked(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        providers.forEach { p ->
            val pCreds = credentials.filter { it.providerId == p.id && it.enabled }
            val sharedGroups = pCreds
                .filter { it.effectiveProjectScope().isNotBlank() }
                .groupBy { it.effectiveProjectScope() }
                .filter { it.value.size >= 2 }
            if (sharedGroups.isNotEmpty()) {
                val desc = sharedGroups.entries.joinToString("; ") { (proj, list) -> "${list.size} keys in '$proj'" }
                map[p.id] = "Shared project warning: $desc. Keys in the same project share quota and are not independent."
            } else if (pCreds.any { it.sharedQuotaSuspected }) {
                map[p.id] = "Provider reported a project- or billing-level quota limit. Use a separate project or fallback provider."
            }
        }
        return map
    }

    private fun persistAndPublishLocked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        vault.saveMeta(
            context,
            AiCredentialVault.PersistedCenterMeta(
                schemaVersion = 1,
                providers = providers.toList(),
                credentials = credentials.toList(),
                settings = settings,
                diagnostics = diagnostics.toList()
            )
        )
        publishLocked(nowMs)
    }

    private fun publishLocked(nowMs: Long = System.currentTimeMillis()) {
        _snapshot.value = AiProviderCenterSnapshot(
            providers = providers.sortedWith(compareBy<AiProviderConfig> { it.priority }.thenBy { it.displayName }),
            credentials = credentials.sortedWith(compareBy<AiCredentialRecord> { it.priority }.thenBy { it.createdAtMs }),
            settings = settings,
            activeProviderId = activeProviderId,
            activeCredentialId = activeCredentialId,
            lastSwitchNotice = lastSwitchNotice,
            sharedQuotaWarnings = computeSharedQuotaWarningsLocked(),
            recentDiagnostics = diagnostics.toList().asReversed(),
            lastUpdatedMs = nowMs
        )
    }

    private fun validateCredential(cleaned: String): String? {
        if (cleaned.isBlank()) return "Enter an API key or credential."
        val low = cleaned.lowercase()
        if (low.contains("your_api_key") || low.contains("paste_key") || low == "api_key") {
            return "Replace placeholder text with a real API credential."
        }
        if (cleaned.length < 12) return "Credential is too short."
        return null
    }

    private fun safeLog(msg: String) {
        runCatching { McpState.appendLog(AiFailureClassifier.redactSecrets(msg)) }
    }
}
