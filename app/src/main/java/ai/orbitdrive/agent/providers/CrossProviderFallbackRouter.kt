package ai.orbitdrive.agent.providers

import ai.orbitdrive.agent.core.GeminiKeyExecutionGuard
import ai.orbitdrive.agent.service.McpState
import android.content.Context

/**
 * Capability-aware, safety-respecting Cross-Provider Fallback Router.
 *
 * Execution order:
 * 1. Evaluates primary provider, fallback eligibility, required capabilities, context window, and cooldowns.
 * 2. Rotates through eligible credentials within a provider on key-specific failures (429/401/403/invalid/5xx).
 * 3. Never rotates sibling keys sharing an exhausted project-level or billing quota; switches provider instead.
 * 4. NEVER bypasses `CONTENT_SAFETY_REFUSAL` or `MALFORMED_REQUEST`.
 * 5. Enforces `GeminiKeyExecutionGuard` for duplicate prevention and non-idempotent reconciliation.
 * 6. Never routes live audio sessions to non-Live-capable text providers.
 */
object CrossProviderFallbackRouter {

    data class LiveCandidate(
        val provider: AiProviderConfig,
        val credential: ResolvedAiCredential
    )

    fun execute(
        context: Context,
        request: AiUnifiedRequest,
        transport: AiHttpTransport = AiProviderRegistry.getTransport(),
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): AiRouteOutcome<AiUnifiedResponse> {
        AiProviderRegistry.ensureLoaded(context)
        val guardId = request.correlationId.ifBlank { "ai-${System.nanoTime()}" }
        if (!GeminiKeyExecutionGuard.tryAcquire(guardId, request.isIdempotent, nowMs())) {
            val phase = GeminiKeyExecutionGuard.phaseOf(guardId)
            return if (phase == GeminiKeyExecutionGuard.Phase.UNCERTAIN_RECONCILE_REQUIRED) {
                AiRouteOutcome.ReconcileRequired(
                    correlationId = guardId,
                    reason = "Previous attempt ended in an uncertain state; reconcile execution state before retrying.",
                    category = AiFailureCategory.TIMEOUT,
                    providerId = ""
                )
            } else {
                AiRouteOutcome.DuplicateBlocked(guardId)
            }
        }

        val settings = AiProviderRegistry.snapshot.value.settings
        val candidateProviders = AiProviderRegistry.selectCandidateProviders(
            context = context,
            requiredCapabilities = request.requiredCapabilities,
            estimatedContextTokens = request.estimatedContextTokens,
            nowMs = nowMs()
        )
        if (candidateProviders.isEmpty()) {
            GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
            return AiRouteOutcome.Exhausted(
                reason = "No configured, healthy provider supports: ${request.requiredCapabilities.joinToString { it.displayLabel }}.",
                lastCategory = AiFailureCategory.UNSUPPORTED_CAPABILITY,
                attempts = 0,
                triedProviders = emptyList()
            )
        }

        val primaryId = settings.primaryProviderId
        val triedProviders = ArrayList<String>()
        var totalAttempts = 0
        var lastCategory = AiFailureCategory.NONE
        var lastReason = "All eligible providers failed."
        var previousProviderId: String? = null
        var previousCredId: String? = null
        var previousLabel = ""

        for (provider in candidateProviders) {
            if (!settings.autoFallbackEnabled && triedProviders.isNotEmpty()) break
            triedProviders.add(provider.id)
            val adapter = AiProviderAdapterFactory.forProtocol(provider.protocolType)
            val excludedCredIds = LinkedHashSet<String>()
            var retriesForProvider = 0

            while (retriesForProvider <= settings.maxSafeRetries.coerceAtLeast(1)) {
                val resolvedCred = if (provider.requiresCredential) {
                    AiProviderRegistry.resolveCredential(
                        context = context,
                        providerId = provider.id,
                        excludedIds = excludedCredIds,
                        requiresPaidTier = request.requiresPaidTier,
                        advanceRotation = true,
                        nowMs = nowMs()
                    ) ?: break
                } else {
                    ResolvedAiCredential(
                        id = "local_none_${provider.id}",
                        providerId = provider.id,
                        label = "Local Endpoint",
                        secret = "",
                        maskedFingerprint = "local",
                        projectScope = "",
                        isPaidTier = false
                    )
                }

                if (previousProviderId != null && (previousProviderId != provider.id || previousCredId != resolvedCred.id)) {
                    val event = AiSwitchDiagnosticEvent(
                        timestampMs = nowMs(),
                        correlationId = guardId,
                        fromProviderId = previousProviderId,
                        fromCredentialId = previousCredId.orEmpty(),
                        fromLabel = previousLabel,
                        toProviderId = provider.id,
                        toCredentialId = resolvedCred.id,
                        toLabel = "${provider.displayName} · ${resolvedCred.label} (${resolvedCred.maskedFingerprint})",
                        failureCategory = lastCategory,
                        reason = lastReason,
                        retryCount = totalAttempts,
                        outcome = "switched",
                        endpointKind = request.endpointKind
                    )
                    AiProviderRegistry.recordDiagnosticEvent(context, event)
                    if (settings.notifyOnSwitch && previousProviderId != provider.id) {
                        runCatching {
                            McpState.setCaption("Switched AI provider to ${provider.displayName}")
                        }
                    }
                }

                totalAttempts++
                retriesForProvider++
                excludedCredIds.add(resolvedCred.id)
                val outcome = adapter.execute(provider, resolvedCred.secret, request, transport)

                when (outcome) {
                    is AdapterCallOutcome.Succeeded -> {
                        if (provider.requiresCredential) {
                            AiProviderRegistry.recordSuccess(context, provider.id, resolvedCred.id, outcome.latencyMs, nowMs())
                        }
                        AiProviderRegistry.recordDiagnosticEvent(
                            context,
                            AiSwitchDiagnosticEvent(
                                timestampMs = nowMs(),
                                correlationId = guardId,
                                fromProviderId = primaryId,
                                toProviderId = provider.id,
                                toCredentialId = resolvedCred.id,
                                toLabel = "${provider.displayName} (${resolvedCred.maskedFingerprint})",
                                failureCategory = AiFailureCategory.NONE,
                                reason = "Completed",
                                retryCount = totalAttempts - 1,
                                latencyMs = outcome.latencyMs,
                                outcome = "success",
                                endpointKind = request.endpointKind
                            )
                        )
                        GeminiKeyExecutionGuard.markCompleted(guardId, nowMs())
                        return AiRouteOutcome.Success(
                            value = AiUnifiedResponse(
                                text = outcome.text,
                                finishReason = outcome.finishReason,
                                providerId = provider.id,
                                modelUsed = outcome.modelUsed,
                                credentialId = resolvedCred.id,
                                credentialLabel = resolvedCred.label,
                                latencyMs = outcome.latencyMs,
                                emittedStreamingOutput = outcome.emittedStreamingOutput
                            ),
                            providerId = provider.id,
                            credentialId = resolvedCred.id,
                            attempts = totalAttempts,
                            switchedFromProviderId = if (provider.id != primaryId) primaryId else null
                        )
                    }

                    is AdapterCallOutcome.HttpFailed -> {
                        val cls = if (provider.requiresCredential) {
                            AiProviderRegistry.recordHttpFailure(
                                context = context,
                                providerId = provider.id,
                                credentialId = resolvedCred.id,
                                statusCode = outcome.statusCode,
                                errorBody = outcome.errorBody,
                                retryAfterHeader = outcome.retryAfterHeader,
                                rateLimitHeaders = outcome.rateLimitHeaders,
                                endpointKind = request.endpointKind,
                                nowMs = nowMs()
                            )
                        } else {
                            AiFailureClassifier.classifyHttpFailure(
                                outcome.statusCode, outcome.errorBody, outcome.retryAfterHeader, outcome.rateLimitHeaders
                            )
                        }
                        lastCategory = cls.category
                        lastReason = cls.safeSummary
                        previousProviderId = provider.id
                        previousCredId = resolvedCred.id
                        previousLabel = "${provider.displayName} · ${resolvedCred.label} (${resolvedCred.maskedFingerprint})"

                        // NEVER bypass safety refusals or spin on malformed requests!
                        if (cls.category == AiFailureCategory.CONTENT_SAFETY_REFUSAL ||
                            cls.category == AiFailureCategory.MALFORMED_REQUEST
                        ) {
                            GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
                            return AiRouteOutcome.BlockedBySafetyOrRequest(cls.safeSummary, cls.category, provider.id)
                        }

                        // NEVER replay after streaming output emitted or uncertain non-idempotent dispatch!
                        if (!request.isIdempotent && outcome.sideEffectPossiblyDispatched) {
                            GeminiKeyExecutionGuard.markUncertain(guardId, nowMs())
                            return AiRouteOutcome.ReconcileRequired(guardId, cls.safeSummary, cls.category, provider.id)
                        }
                        if (outcome.emittedStreamingOutput) {
                            GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
                            return AiRouteOutcome.Exhausted("Stream interrupted after partial output: ${cls.safeSummary}", cls.category, totalAttempts, triedProviders)
                        }

                        if (!cls.allowKeyRotation) {
                            if (!cls.allowCrossProviderFallback) {
                                GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
                                return AiRouteOutcome.Exhausted(cls.safeSummary, cls.category, totalAttempts, triedProviders)
                            }
                            break // Move immediately to next compatible provider
                        }
                        if (!provider.requiresCredential) break
                    }

                    is AdapterCallOutcome.ExceptionFailed -> {
                        val cls = if (provider.requiresCredential) {
                            AiProviderRegistry.recordExceptionFailure(
                                context, provider.id, resolvedCred.id, outcome.error, request.endpointKind, nowMs()
                            )
                        } else {
                            AiFailureClassifier.classifyException(outcome.error)
                        }
                        lastCategory = cls.category
                        lastReason = cls.safeSummary
                        previousProviderId = provider.id
                        previousCredId = resolvedCred.id
                        previousLabel = "${provider.displayName} · ${resolvedCred.label} (${resolvedCred.maskedFingerprint})"

                        if (!request.isIdempotent && outcome.sideEffectPossiblyDispatched) {
                            GeminiKeyExecutionGuard.markUncertain(guardId, nowMs())
                            return AiRouteOutcome.ReconcileRequired(guardId, cls.safeSummary, cls.category, provider.id)
                        }
                        if (outcome.emittedStreamingOutput) {
                            GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
                            return AiRouteOutcome.Exhausted("Stream interrupted: ${cls.safeSummary}", cls.category, totalAttempts, triedProviders)
                        }
                        if (!cls.allowCrossProviderFallback) {
                            GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
                            return AiRouteOutcome.Exhausted(cls.safeSummary, cls.category, totalAttempts, triedProviders)
                        }
                        break
                    }
                }
            }
        }

        GeminiKeyExecutionGuard.releaseSafeToRetry(guardId)
        return AiRouteOutcome.Exhausted(lastReason, lastCategory, totalAttempts, triedProviders)
    }

    /**
     * Resolves an eligible Live bidirectional audio provider and credential.
     * Text-only providers (e.g., DeepSeek, Claude without live audio) are strictly excluded.
     */
    fun resolveLiveSessionCandidate(
        context: Context,
        excludedProviderIds: Set<String> = emptySet(),
        excludedCredentialIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): LiveCandidate? {
        AiProviderRegistry.ensureLoaded(context)
        val liveProviders = AiProviderRegistry.selectCandidateProviders(
            context = context,
            requiredCapabilities = setOf(AiCapability.LIVE_BIDIRECTIONAL_AUDIO),
            nowMs = nowMs
        ).filter { it.id !in excludedProviderIds }
        for (p in liveProviders) {
            val cred = AiProviderRegistry.resolveCredential(
                context = context,
                providerId = p.id,
                excludedIds = excludedCredentialIds,
                advanceRotation = true,
                nowMs = nowMs
            )
            if (cred != null) return LiveCandidate(p, cred)
        }
        return null
    }
}
