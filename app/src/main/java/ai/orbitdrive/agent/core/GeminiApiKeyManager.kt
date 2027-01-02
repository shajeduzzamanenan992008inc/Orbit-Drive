package ai.orbitdrive.agent.core

import android.content.Context
import ai.orbitdrive.agent.service.McpState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Concurrency-safe, unlimited Multi-Gemini API Key Manager & Intelligent Failover Engine.
 *
 * - No hardcoded maximum key count (supports as many keys as device storage safely holds).
 * - Encrypts every key independently at rest via [GeminiKeyStore] / Android Keystore AES-256-GCM.
 * - Tracks per-key health, latency, error classification, Retry-After cooldowns, and shared GCP project quotas.
 * - Supports Priority, Round-Robin, and Health-Aware selection strategies.
 * - Prevents duplicate execution and blind replay of non-idempotent actions via [GeminiKeyExecutionGuard].
 * - Supports Gemini Live WebSocket reconnection with key rotation (explicitly closing and reopening the socket).
 * - Never logs, prints, or persists raw API keys in metadata or UI snapshots.
 */
object GeminiApiKeyManager {

    private val lock = Any()
    private val roundRobinCursor = AtomicInteger(0)
    private var store = GeminiKeyStore()

    private val records = ArrayList<GeminiKeyRecord>()
    private val switchHistory = ArrayDeque<GeminiKeySwitchEvent>()

    @Volatile
    private var strategy: GeminiKeySelectionStrategy = GeminiKeySelectionStrategy.HEALTH_AWARE

    @Volatile
    private var activeKeyId: String? = null

    @Volatile
    private var lastRoundRobinKeyId: String? = null

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var syncingLegacy: Boolean = false

    private val _snapshot = MutableStateFlow(GeminiKeyPoolSnapshot())
    val snapshot: StateFlow<GeminiKeyPoolSnapshot> = _snapshot.asStateFlow()

    fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            val meta = store.loadMeta(context)
            records.clear()
            records.addAll(meta.keys)
            switchHistory.clear()
            meta.recentSwitches.takeLast(GeminiKeyStore.MAX_PERSISTED_SWITCH_EVENTS).forEach {
                switchHistory.addLast(it)
            }
            strategy = meta.strategy
            loaded = true
            syncLegacyFromAgentPrefsLocked(context)
            publishSnapshotLocked()
        }
    }

    fun reload(context: Context) {
        synchronized(lock) {
            loaded = false
            ensureLoaded(context)
        }
    }

    fun addKey(
        context: Context,
        rawKey: String,
        label: String = "",
        projectGroup: String = "",
        isPaidSlot: Boolean = false,
        priority: Int? = null,
        nowMs: Long = System.currentTimeMillis()
    ): GeminiKeyMutationResult {
        val cleaned = cleanKey(rawKey)
        val validationError = validateKeyFormat(cleaned)
        if (validationError != null) return GeminiKeyMutationResult.Error(validationError)

        synchronized(lock) {
            ensureLoaded(context)
            val hash = GeminiErrorClassifier.sha256Prefix(cleaned)
            if (records.any { it.sha256Prefix == hash }) {
                return GeminiKeyMutationResult.Error("This API key is already registered in the pool.")
            }
            val id = UUID.randomUUID().toString()
            val nextPriority = priority ?: ((records.maxOfOrNull { it.priority } ?: -1) + 1)
            val safeLabel = label.trim().ifBlank {
                if (isPaidSlot) "Gemini Paid #${records.count { it.isPaidSlot } + 1}"
                else "Gemini Key #${records.size + 1}"
            }.take(48)
            val record = GeminiKeyRecord(
                id = id,
                label = safeLabel,
                projectGroup = projectGroup.trim().take(64),
                maskedFingerprint = GeminiErrorClassifier.maskKey(cleaned),
                sha256Prefix = hash,
                isPaidSlot = isPaidSlot,
                enabled = true,
                priority = nextPriority,
                healthState = GeminiKeyHealthState.HEALTHY,
                createdAtMs = nowMs
            )
            store.writeSecret(context, id, cleaned, revokeOld = false)
            records.add(record)
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context, nowMs)
            safeLog("GeminiPool added key '${record.label}' (${record.maskedFingerprint}, total=${records.size})")
            return GeminiKeyMutationResult.Success(record, "Added '${record.label}' securely.")
        }
    }

    fun updateKey(
        context: Context,
        keyId: String,
        label: String? = null,
        projectGroup: String? = null,
        isPaidSlot: Boolean? = null,
        priority: Int? = null,
        newRawKey: String? = null
    ): GeminiKeyMutationResult {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            if (idx < 0) return GeminiKeyMutationResult.Error("Key not found.")
            var updated = records[idx]

            if (!newRawKey.isNullOrBlank()) {
                val cleaned = cleanKey(newRawKey)
                val err = validateKeyFormat(cleaned)
                if (err != null) return GeminiKeyMutationResult.Error(err)
                val newHash = GeminiErrorClassifier.sha256Prefix(cleaned)
                if (records.any { it.id != keyId && it.sha256Prefix == newHash }) {
                    return GeminiKeyMutationResult.Error("Another registered entry already uses this API key.")
                }
                store.writeSecret(context, keyId, cleaned, revokeOld = true)
                updated = updated.copy(
                    maskedFingerprint = GeminiErrorClassifier.maskKey(cleaned),
                    sha256Prefix = newHash,
                    healthState = if (updated.enabled) GeminiKeyHealthState.HEALTHY else GeminiKeyHealthState.DISABLED,
                    cooldownUntilMs = 0L,
                    consecutiveFailures = 0,
                    lastErrorCategory = GeminiKeyErrorCategory.NONE,
                    lastErrorCode = null,
                    lastErrorSummary = "",
                    lastQuotaResetHint = "",
                    sharedQuotaSuspected = false,
                    sharedQuotaNote = ""
                )
            }

            updated = updated.copy(
                label = label?.trim()?.takeIf { it.isNotEmpty() }?.take(48) ?: updated.label,
                projectGroup = projectGroup?.trim()?.take(64) ?: updated.projectGroup,
                isPaidSlot = isPaidSlot ?: updated.isPaidSlot,
                priority = priority ?: updated.priority
            )
            records[idx] = updated
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context)
            return GeminiKeyMutationResult.Success(updated, "Updated '${updated.label}'.")
        }
    }

    fun setEnabled(context: Context, keyId: String, enabled: Boolean): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            if (idx < 0) return false
            val cur = records[idx]
            val nextHealth = when {
                !enabled -> GeminiKeyHealthState.DISABLED
                cur.healthState == GeminiKeyHealthState.DISABLED -> GeminiKeyHealthState.HEALTHY
                else -> cur.healthState
            }
            records[idx] = cur.copy(enabled = enabled, healthState = nextHealth)
            if (!enabled && activeKeyId == keyId) activeKeyId = null
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context)
            safeLog("GeminiPool ${if (enabled) "enabled" else "disabled"} '${cur.label}'")
            return true
        }
    }

    fun removeKey(context: Context, keyId: String): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            if (idx < 0) return false
            val removed = records.removeAt(idx)
            store.deleteSecret(context, keyId)
            if (activeKeyId == keyId) activeKeyId = null
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context)
            safeLog("GeminiPool removed '${removed.label}' (remaining=${records.size})")
            return true
        }
    }

    fun clearCooldown(context: Context, keyId: String): Boolean {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            if (idx < 0) return false
            val cur = records[idx]
            records[idx] = cur.copy(
                cooldownUntilMs = 0L,
                consecutiveFailures = 0,
                healthState = if (cur.enabled) GeminiKeyHealthState.HEALTHY else GeminiKeyHealthState.DISABLED,
                lastErrorCategory = GeminiKeyErrorCategory.NONE,
                lastErrorCode = null,
                lastErrorSummary = "",
                lastQuotaResetHint = "",
                sharedQuotaSuspected = false,
                sharedQuotaNote = ""
            )
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context)
            return true
        }
    }

    fun setStrategy(context: Context, next: GeminiKeySelectionStrategy) {
        synchronized(lock) {
            ensureLoaded(context)
            if (strategy == next) return
            strategy = next
            persistAndPublishLocked(context)
            safeLog("GeminiPool strategy set to ${next.displayLabel}")
        }
    }

    fun getStrategy(context: Context? = null): GeminiKeySelectionStrategy {
        if (context != null) ensureLoaded(context)
        return strategy
    }

    fun syncLegacySlot(context: Context, slotName: String, rawKey: String, isPaidSlot: Boolean) {
        if (syncingLegacy) return
        synchronized(lock) {
            if (!loaded) {
                val meta = store.loadMeta(context)
                records.clear()
                records.addAll(meta.keys)
                switchHistory.clear()
                meta.recentSwitches.takeLast(GeminiKeyStore.MAX_PERSISTED_SWITCH_EVENTS).forEach {
                    switchHistory.addLast(it)
                }
                strategy = meta.strategy
                loaded = true
            }
            val cleaned = cleanKey(rawKey)
            val existingIdx = records.indexOfFirst { it.legacySlot == slotName }
            if (cleaned.isEmpty()) {
                if (existingIdx >= 0) {
                    val removed = records.removeAt(existingIdx)
                    store.deleteSecret(context, removed.id)
                    if (activeKeyId == removed.id) activeKeyId = null
                    refreshSharedQuotaFlagsLocked()
                    persistAndPublishLocked(context)
                }
                return
            }
            if (validateKeyFormat(cleaned) != null) return
            val hash = GeminiErrorClassifier.sha256Prefix(cleaned)
            val dupIdx = records.indexOfFirst { it.sha256Prefix == hash }
            if (dupIdx >= 0) {
                if (records[dupIdx].legacySlot.isBlank()) {
                    records[dupIdx] = records[dupIdx].copy(legacySlot = slotName, isPaidSlot = isPaidSlot)
                    persistAndPublishLocked(context)
                }
                return
            }
            if (existingIdx >= 0) {
                val existing = records[existingIdx]
                store.writeSecret(context, existing.id, cleaned, revokeOld = true)
                records[existingIdx] = existing.copy(
                    maskedFingerprint = GeminiErrorClassifier.maskKey(cleaned),
                    sha256Prefix = hash,
                    isPaidSlot = isPaidSlot,
                    healthState = if (existing.enabled) GeminiKeyHealthState.HEALTHY else GeminiKeyHealthState.DISABLED,
                    cooldownUntilMs = 0L,
                    consecutiveFailures = 0,
                    lastErrorCategory = GeminiKeyErrorCategory.NONE,
                    lastErrorSummary = ""
                )
            } else {
                val id = UUID.randomUUID().toString()
                val label = if (isPaidSlot) "Primary Paid Gemini Key" else "Primary Gemini Key"
                store.writeSecret(context, id, cleaned, revokeOld = false)
                records.add(
                    0,
                    GeminiKeyRecord(
                        id = id,
                        label = label,
                        maskedFingerprint = GeminiErrorClassifier.maskKey(cleaned),
                        sha256Prefix = hash,
                        isPaidSlot = isPaidSlot,
                        enabled = true,
                        priority = if (isPaidSlot) 0 else -1,
                        healthState = GeminiKeyHealthState.HEALTHY,
                        createdAtMs = System.currentTimeMillis(),
                        legacySlot = slotName
                    )
                )
            }
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context)
        }
    }

    /**
     * Non-mutating lookup of the best currently eligible key.
     * Does NOT increment request counters or advance the round-robin cursor, making it safe
     * for UI status badges and capability checks.
     */
    fun peekBestKey(
        context: Context,
        requiresPaid: Boolean = false,
        excludedKeyIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        allowPaidFallback: Boolean = true
    ): ResolvedGeminiKey? {
        synchronized(lock) {
            ensureLoaded(context)
            recoverExpiredCooldownsLocked(nowMs)
            val tierMode = AgentPrefs.getPaidApiTierMode(context)
            if (requiresPaid && tierMode == PaidApiTierMode.FREE_ONLY) return null

            val eligibleAll = records.filter { it.id !in excludedKeyIds && it.isEligible(nowMs) }
            if (eligibleAll.isEmpty()) return null

            val candidates = when {
                requiresPaid -> eligibleAll.filter { it.isPaidSlot }
                tierMode == PaidApiTierMode.FREE_ONLY -> eligibleAll.filter { !it.isPaidSlot }
                tierMode == PaidApiTierMode.PREFER_PAID -> {
                    val paid = eligibleAll.filter { it.isPaidSlot }
                    paid.ifEmpty { eligibleAll }
                }
                else -> {
                    val free = eligibleAll.filter { !it.isPaidSlot }
                    if (free.isNotEmpty()) free else if (allowPaidFallback) eligibleAll else emptyList()
                }
            }
            if (candidates.isEmpty()) return null
            val chosen = if (strategy == GeminiKeySelectionStrategy.ROUND_ROBIN) {
                pickRoundRobinLocked(candidates, advance = false)
            } else {
                pickByStrategyLocked(candidates)
            }
            val secret = store.readSecret(context, chosen.id)
            if (secret.isBlank()) return null
            return ResolvedGeminiKey(
                id = chosen.id,
                label = chosen.label,
                apiKey = secret,
                isPaidSlot = chosen.isPaidSlot,
                maskedFingerprint = chosen.maskedFingerprint,
                projectScope = chosen.effectiveProjectScope()
            )
        }
    }

    fun selectBestKey(
        context: Context,
        requiresPaid: Boolean = false,
        excludedKeyIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        allowPaidFallback: Boolean = true
    ): ResolvedGeminiKey? {
        synchronized(lock) {
            ensureLoaded(context)
            recoverExpiredCooldownsLocked(nowMs)
            val tierMode = AgentPrefs.getPaidApiTierMode(context)
            if (requiresPaid && tierMode == PaidApiTierMode.FREE_ONLY) return null

            val eligibleAll = records.filter { it.id !in excludedKeyIds && it.isEligible(nowMs) }
            if (eligibleAll.isEmpty()) return null

            val candidates = when {
                requiresPaid -> eligibleAll.filter { it.isPaidSlot }
                tierMode == PaidApiTierMode.FREE_ONLY -> eligibleAll.filter { !it.isPaidSlot }
                tierMode == PaidApiTierMode.PREFER_PAID -> {
                    val paid = eligibleAll.filter { it.isPaidSlot }
                    paid.ifEmpty { eligibleAll }
                }
                else -> {
                    val free = eligibleAll.filter { !it.isPaidSlot }
                    if (free.isNotEmpty()) free else if (allowPaidFallback) eligibleAll else emptyList()
                }
            }
            if (candidates.isEmpty()) return null

            val chosen = pickByStrategyLocked(candidates)
            val secret = store.readSecret(context, chosen.id)
            if (secret.isBlank()) {
                val idx = records.indexOfFirst { it.id == chosen.id }
                if (idx >= 0) {
                    records[idx] = records[idx].copy(
                        healthState = GeminiKeyHealthState.INVALID,
                        lastErrorCategory = GeminiKeyErrorCategory.INVALID_OR_REVOKED,
                        lastErrorSummary = "Encrypted credential unavailable in Keystore."
                    )
                    persistAndPublishLocked(context, nowMs)
                }
                return null
            }

            val idx = records.indexOfFirst { it.id == chosen.id }
            if (idx >= 0) {
                records[idx] = records[idx].copy(
                    lastUsedMs = nowMs,
                    totalRequests = records[idx].totalRequests + 1L
                )
            }
            activeKeyId = chosen.id
            publishSnapshotLocked(nowMs)
            return ResolvedGeminiKey(
                id = chosen.id,
                label = chosen.label,
                apiKey = secret,
                isPaidSlot = chosen.isPaidSlot,
                maskedFingerprint = chosen.maskedFingerprint,
                projectScope = chosen.effectiveProjectScope()
            )
        }
    }

    fun findKeyIdBySecret(context: Context, rawApiKey: String): String? {
        val cleaned = cleanKey(rawApiKey)
        if (cleaned.isEmpty()) return null
        val hash = GeminiErrorClassifier.sha256Prefix(cleaned)
        synchronized(lock) {
            ensureLoaded(context)
            return records.firstOrNull { it.sha256Prefix == hash }?.id
        }
    }

    fun recordSuccess(
        context: Context,
        keyId: String,
        latencyMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            if (idx < 0) return
            val cur = records[idx]
            val nextAvg = when {
                latencyMs <= 0L -> cur.avgLatencyMs
                cur.avgLatencyMs <= 0L -> latencyMs
                else -> ((cur.avgLatencyMs * 3L) + latencyMs) / 4L
            }
            records[idx] = cur.copy(
                healthState = if (cur.enabled) GeminiKeyHealthState.HEALTHY else GeminiKeyHealthState.DISABLED,
                lastSuccessMs = nowMs,
                lastUsedMs = nowMs,
                cooldownUntilMs = 0L,
                consecutiveFailures = 0,
                totalSuccesses = cur.totalSuccesses + 1L,
                avgLatencyMs = nextAvg,
                lastErrorCategory = GeminiKeyErrorCategory.NONE,
                lastErrorCode = null,
                lastErrorSummary = "",
                lastQuotaResetHint = "",
                sharedQuotaSuspected = false,
                sharedQuotaNote = ""
            )
            refreshSharedQuotaFlagsLocked()
            persistAndPublishLocked(context, nowMs)
        }
    }

    fun recordHttpFailure(
        context: Context,
        keyId: String,
        statusCode: Int,
        errorBody: String = "",
        retryAfterHeader: String? = null,
        rateLimitHeaders: Map<String, String> = emptyMap(),
        endpointKind: String = "rest",
        nowMs: Long = System.currentTimeMillis()
    ): GeminiErrorClassification {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            val currentFailures = if (idx >= 0) records[idx].consecutiveFailures else 0
            val knownSecrets = records.mapNotNull { r ->
                store.readSecret(context, r.id).takeIf { it.isNotBlank() }
            }
            val classification = GeminiErrorClassifier.classifyHttpFailure(
                statusCode = statusCode,
                errorBody = errorBody,
                retryAfterHeader = retryAfterHeader,
                rateLimitHeaders = rateLimitHeaders,
                consecutiveFailures = currentFailures,
                nowMs = nowMs,
                knownSecrets = knownSecrets
            )
            if (idx >= 0) {
                val cur = records[idx]
                val nextCooldownUntil = if (classification.cooldownMs > 0L) nowMs + classification.cooldownMs else 0L
                val observedProj = classification.observedProjectId.ifBlank { cur.observedProjectId }
                records[idx] = cur.copy(
                    observedProjectId = observedProj,
                    healthState = if (cur.enabled) classification.healthState else GeminiKeyHealthState.DISABLED,
                    lastFailureMs = nowMs,
                    cooldownUntilMs = maxOf(cur.cooldownUntilMs, nextCooldownUntil),
                    lastErrorCategory = classification.category,
                    lastErrorCode = statusCode,
                    lastErrorSummary = classification.safeSummary,
                    lastQuotaResetHint = classification.quotaResetHint,
                    observedRateLimitInfo = classification.observedRateLimitInfo.ifBlank { cur.observedRateLimitInfo },
                    consecutiveFailures = cur.consecutiveFailures + 1,
                    totalFailures = cur.totalFailures + 1L,
                    sharedQuotaSuspected = cur.sharedQuotaSuspected || classification.isProjectOrBillingLevel,
                    sharedQuotaNote = if (classification.isProjectOrBillingLevel) {
                        val scopeLabel = observedProj.ifBlank { cur.projectGroup.ifBlank { "shared project" } }
                        "Provider reported project/billing quota limit ($scopeLabel)."
                    } else cur.sharedQuotaNote
                )

                // Propagate shared-project quota cooldown honestly to sibling keys sharing the same project!
                if (classification.isProjectOrBillingLevel) {
                    val scope = records[idx].effectiveProjectScope()
                    if (scope.isNotBlank()) {
                        for (i in records.indices) {
                            if (i == idx) continue
                            val sibling = records[i]
                            if (sibling.enabled && sibling.effectiveProjectScope().equals(scope, ignoreCase = true)) {
                                records[i] = sibling.copy(
                                    healthState = GeminiKeyHealthState.QUOTA_SHARED,
                                    cooldownUntilMs = maxOf(sibling.cooldownUntilMs, nextCooldownUntil),
                                    lastErrorCategory = classification.category,
                                    lastQuotaResetHint = classification.quotaResetHint,
                                    sharedQuotaSuspected = true,
                                    sharedQuotaNote = "Shares project '$scope' with '${cur.label}' — quota may be shared."
                                )
                            }
                        }
                    }
                }
                refreshSharedQuotaFlagsLocked()
                persistAndPublishLocked(context, nowMs)
                safeLog("GeminiPool [$endpointKind] '${cur.label}' HTTP $statusCode -> ${classification.category.displayLabel}")
            }
            return classification
        }
    }

    fun recordNetworkFailure(
        context: Context,
        keyId: String,
        error: Throwable,
        endpointKind: String = "rest",
        nowMs: Long = System.currentTimeMillis()
    ): GeminiErrorClassification {
        synchronized(lock) {
            ensureLoaded(context)
            val idx = records.indexOfFirst { it.id == keyId }
            val currentFailures = if (idx >= 0) records[idx].consecutiveFailures else 0
            val classification = GeminiErrorClassifier.classifyNetworkFailure(error, currentFailures)
            if (idx >= 0) {
                val cur = records[idx]
                val nextCooldownUntil = if (classification.cooldownMs > 0L) nowMs + classification.cooldownMs else 0L
                records[idx] = cur.copy(
                    healthState = if (cur.enabled) classification.healthState else GeminiKeyHealthState.DISABLED,
                    lastFailureMs = nowMs,
                    cooldownUntilMs = maxOf(cur.cooldownUntilMs, nextCooldownUntil),
                    lastErrorCategory = classification.category,
                    lastErrorCode = null,
                    lastErrorSummary = classification.safeSummary,
                    lastQuotaResetHint = classification.quotaResetHint,
                    consecutiveFailures = cur.consecutiveFailures + 1,
                    totalFailures = cur.totalFailures + 1L
                )
                persistAndPublishLocked(context, nowMs)
                safeLog("GeminiPool [$endpointKind] '${cur.label}' network error -> ${classification.safeSummary}")
            }
            return classification
        }
    }

    fun recordSwitchEvent(
        context: Context,
        fromKeyId: String?,
        toKey: ResolvedGeminiKey?,
        category: GeminiKeyErrorCategory,
        endpointKind: String,
        reason: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            ensureLoaded(context)
            val fromIdx = fromKeyId?.let { id -> records.indexOfFirst { it.id == id } } ?: -1
            val fromLabel = if (fromIdx >= 0) {
                records[fromIdx] = records[fromIdx].copy(totalFailoversFrom = records[fromIdx].totalFailoversFrom + 1L)
                "${records[fromIdx].label} (${records[fromIdx].maskedFingerprint})"
            } else "none"
            val toLabel = toKey?.let { "${it.label} (${it.maskedFingerprint})" } ?: "none"
            val event = GeminiKeySwitchEvent(
                timestampMs = nowMs,
                fromKeyId = fromKeyId,
                fromLabel = fromLabel,
                toKeyId = toKey?.id,
                toLabel = toLabel,
                errorCategory = category,
                endpointKind = endpointKind,
                reason = GeminiErrorClassifier.redactSecrets(reason)
            )
            switchHistory.addLast(event)
            while (switchHistory.size > GeminiKeyStore.MAX_PERSISTED_SWITCH_EVENTS) {
                switchHistory.removeFirst()
            }
            persistAndPublishLocked(context, nowMs)
        }
    }

    /**
     * Resolves the next eligible key when a Gemini Live WebSocket session must reconnect.
     * NOTE: Active WebSocket connections cannot transparently switch API keys in place; the caller
     * MUST close the current socket and establish a new WebSocket connection with the returned key.
     */
    fun resolveNextKeyForLiveReconnect(
        context: Context,
        currentRawKey: String,
        failureReason: String,
        statusCode: Int? = null,
        errorBody: String = "",
        retryAfterHeader: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedGeminiKey? {
        val currentId = findKeyIdBySecret(context, currentRawKey)
        val classification = if (currentId != null && statusCode != null) {
            recordHttpFailure(context, currentId, statusCode, errorBody, retryAfterHeader, endpointKind = "live_ws", nowMs = nowMs)
        } else null
        val excluded = if (currentId != null) setOf(currentId) else emptySet()
        val next = selectBestKey(context, requiresPaid = false, excludedKeyIds = excluded, nowMs = nowMs)
        if (next != null) {
            recordSwitchEvent(
                context = context,
                fromKeyId = currentId,
                toKey = next,
                category = classification?.category ?: GeminiKeyErrorCategory.NETWORK_TIMEOUT,
                endpointKind = "live_ws",
                reason = "Live WebSocket reconnect required: ${GeminiErrorClassifier.redactSecrets(failureReason)}",
                nowMs = nowMs
            )
        }
        return next
    }

    /**
     * Executes a Gemini request across all eligible keys in the pool with automatic failover,
     * Retry-After cooldown awareness, and strict non-idempotent duplicate-action protection.
     */
    fun <T> executeWithFailover(
        context: Context,
        requestId: String,
        isIdempotent: Boolean,
        requiresPaid: Boolean = false,
        endpointKind: String = "rest",
        nowMs: () -> Long = { System.currentTimeMillis() },
        attempt: (ResolvedGeminiKey) -> AttemptOutcome<T>
    ): GeminiFailoverResult<T> {
        if (!GeminiKeyExecutionGuard.tryAcquire(requestId, isIdempotent, nowMs())) {
            val phase = GeminiKeyExecutionGuard.phaseOf(requestId)
            return if (phase == GeminiKeyExecutionGuard.Phase.UNCERTAIN_RECONCILE_REQUIRED) {
                GeminiFailoverResult.ReconcileRequired(
                    requestId = requestId,
                    reason = "Previous attempt ended in an uncertain state; reconcile execution state before retrying.",
                    lastErrorCategory = GeminiKeyErrorCategory.NETWORK_TIMEOUT
                )
            } else {
                GeminiFailoverResult.DuplicateBlocked(requestId)
            }
        }

        val attemptedIds = LinkedHashSet<String>()
        var lastCategory = GeminiKeyErrorCategory.NONE
        var lastReason = "No eligible Gemini API keys available."

        while (true) {
            val tStart = nowMs()
            val candidate = selectBestKey(context, requiresPaid = requiresPaid, excludedKeyIds = attemptedIds, nowMs = tStart)
                ?: break
            attemptedIds.add(candidate.id)

            val outcome = attempt(candidate)
            val latency = (nowMs() - tStart).coerceAtLeast(0L)
            when (outcome) {
                is AttemptOutcome.Succeeded -> {
                    recordSuccess(context, candidate.id, latencyMs = latency, nowMs = nowMs())
                    GeminiKeyExecutionGuard.markCompleted(requestId, nowMs())
                    return GeminiFailoverResult.Success(outcome.value, candidate, attemptedIds.size)
                }

                is AttemptOutcome.HttpFailed -> {
                    val classified = recordHttpFailure(
                        context = context,
                        keyId = candidate.id,
                        statusCode = outcome.statusCode,
                        errorBody = outcome.errorBody,
                        retryAfterHeader = outcome.retryAfterHeader,
                        rateLimitHeaders = outcome.rateLimitHeaders,
                        endpointKind = endpointKind,
                        nowMs = nowMs()
                    )
                    lastCategory = classified.category
                    lastReason = classified.safeSummary
                    val canRotate = GeminiKeyExecutionGuard.canFailoverAfterFailure(
                        isIdempotent = isIdempotent,
                        category = classified.category,
                        sideEffectPossiblyDispatched = outcome.sideEffectPossiblyDispatched,
                        emittedAnyOutput = outcome.emittedAnyOutput
                    )
                    if (!canRotate) {
                        if (!isIdempotent && outcome.sideEffectPossiblyDispatched) {
                            GeminiKeyExecutionGuard.markUncertain(requestId, nowMs())
                            return GeminiFailoverResult.ReconcileRequired(requestId, lastReason, lastCategory)
                        }
                        GeminiKeyExecutionGuard.releaseSafeToRetry(requestId)
                        return GeminiFailoverResult.Exhausted(lastReason, lastCategory, attemptedIds.size)
                    }
                    val peekNext = peekBestKey(context, requiresPaid = requiresPaid, excludedKeyIds = attemptedIds, nowMs = nowMs())
                    if (peekNext != null) {
                        recordSwitchEvent(context, candidate.id, peekNext, classified.category, endpointKind, classified.safeSummary, nowMs())
                    }
                }

                is AttemptOutcome.NetworkFailed -> {
                    val classified = recordNetworkFailure(context, candidate.id, outcome.error, endpointKind, nowMs())
                    lastCategory = classified.category
                    lastReason = classified.safeSummary
                    if (!isIdempotent && outcome.sideEffectPossiblyDispatched) {
                        GeminiKeyExecutionGuard.markUncertain(requestId, nowMs())
                        return GeminiFailoverResult.ReconcileRequired(requestId, lastReason, lastCategory)
                    }
                    GeminiKeyExecutionGuard.releaseSafeToRetry(requestId)
                    return GeminiFailoverResult.Exhausted(lastReason, lastCategory, attemptedIds.size)
                }
            }
        }

        GeminiKeyExecutionGuard.releaseSafeToRetry(requestId)
        return GeminiFailoverResult.Exhausted(lastReason, lastCategory, attemptedIds.size)
    }

    sealed class AttemptOutcome<out T> {
        data class Succeeded<T>(val value: T) : AttemptOutcome<T>()
        data class HttpFailed(
            val statusCode: Int,
            val errorBody: String = "",
            val retryAfterHeader: String? = null,
            val rateLimitHeaders: Map<String, String> = emptyMap(),
            val sideEffectPossiblyDispatched: Boolean = false,
            val emittedAnyOutput: Boolean = false
        ) : AttemptOutcome<Nothing>()
        data class NetworkFailed(
            val error: Throwable,
            val sideEffectPossiblyDispatched: Boolean = false
        ) : AttemptOutcome<Nothing>()
    }

    fun getPoolSummary(context: Context): String {
        ensureLoaded(context)
        val snap = _snapshot.value
        val now = System.currentTimeMillis()
        val eligible = snap.keys.count { it.isEligible(now) }
        val cooling = snap.keys.count { it.enabled && it.isInCooldown(now) }
        return "${snap.keys.size} key(s) · $eligible ready · $cooling cooldown"
    }

    internal fun readSecretForRegistrySync(context: Context, keyId: String): String =
        store.readSecret(context, keyId)

    internal fun resetForTest(customStore: GeminiKeyStore? = null) {
        synchronized(lock) {
            if (customStore != null) store = customStore
            records.clear()
            switchHistory.clear()
            strategy = GeminiKeySelectionStrategy.HEALTH_AWARE
            activeKeyId = null
            lastRoundRobinKeyId = null
            loaded = false
            roundRobinCursor.set(0)
            GeminiKeyExecutionGuard.resetForTest()
            _snapshot.value = GeminiKeyPoolSnapshot()
        }
    }

    private fun pickByStrategyLocked(candidates: List<GeminiKeyRecord>): GeminiKeyRecord = when (strategy) {
        GeminiKeySelectionStrategy.PRIORITY ->
            candidates.minWith(compareBy<GeminiKeyRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id })

        GeminiKeySelectionStrategy.ROUND_ROBIN -> pickRoundRobinLocked(candidates, advance = true)

        GeminiKeySelectionStrategy.HEALTH_AWARE -> {
            candidates.minWith(
                compareBy<GeminiKeyRecord>(
                    { if (it.healthState == GeminiKeyHealthState.HEALTHY) 0 else 1 },
                    { if (it.sharedQuotaSuspected) 1 else 0 },
                    { -((it.successRate() * 100f).toInt()) },
                    { it.consecutiveFailures },
                    { if (it.avgLatencyMs > 0L) it.avgLatencyMs else Long.MAX_VALUE / 4 },
                    { it.priority },
                    { it.lastUsedMs }
                )
            )
        }
    }

    private fun pickRoundRobinLocked(candidates: List<GeminiKeyRecord>, advance: Boolean): GeminiKeyRecord {
        val fullOrder = records.sortedWith(compareBy<GeminiKeyRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id })
        val eligibleIds = candidates.asSequence().map { it.id }.toHashSet()
        val chosen = if (fullOrder.isNotEmpty() && lastRoundRobinKeyId != null) {
            val prevIdx = fullOrder.indexOfFirst { it.id == lastRoundRobinKeyId }
            if (prevIdx >= 0) {
                var picked: GeminiKeyRecord? = null
                for (offset in 1..fullOrder.size) {
                    val candidate = fullOrder[(prevIdx + offset) % fullOrder.size]
                    if (candidate.id in eligibleIds) {
                        picked = candidate
                        break
                    }
                }
                picked
            } else null
        } else null
        val result = chosen ?: candidates.minWith(
            compareBy<GeminiKeyRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id }
        )
        if (advance) {
            lastRoundRobinKeyId = result.id
            roundRobinCursor.incrementAndGet()
        }
        return result
    }

    private fun recoverExpiredCooldownsLocked(nowMs: Long) {
        var changed = false
        for (i in records.indices) {
            val r = records[i]
            if (r.enabled && r.cooldownUntilMs in 1..nowMs &&
                (r.healthState == GeminiKeyHealthState.COOLDOWN || r.healthState == GeminiKeyHealthState.QUOTA_SHARED)
            ) {
                records[i] = r.copy(
                    cooldownUntilMs = 0L,
                    healthState = GeminiKeyHealthState.HEALTHY,
                    lastQuotaResetHint = ""
                )
                changed = true
            }
        }
        if (changed) refreshSharedQuotaFlagsLocked()
    }

    private fun refreshSharedQuotaFlagsLocked() {
        val grouped = records.filter { it.enabled && it.effectiveProjectScope().isNotBlank() }
            .groupBy { it.effectiveProjectScope().lowercase() }
        for (i in records.indices) {
            val r = records[i]
            val scope = r.effectiveProjectScope().lowercase()
            if (scope.isNotBlank() && (grouped[scope]?.size ?: 0) >= 2 && !r.sharedQuotaSuspected) {
                records[i] = r.copy(
                    sharedQuotaNote = "Shares project '${r.effectiveProjectScope()}' with ${(grouped[scope]?.size ?: 1) - 1} other key(s); Google Cloud quotas may be shared."
                )
            }
        }
    }

    private fun computeSharedQuotaWarningLocked(): String {
        val sharedGroups = records
            .filter { it.enabled && it.effectiveProjectScope().isNotBlank() }
            .groupBy { it.effectiveProjectScope() }
            .filter { it.value.size >= 2 }
        if (sharedGroups.isNotEmpty()) {
            val summary = sharedGroups.entries.joinToString("; ") { (proj, list) -> "${list.size} keys in '$proj'" }
            return "Shared project warning: $summary. Multiple keys in the same Google Cloud project share quota and do not provide independent limits."
        }
        val hitProjectQuota = records.any { it.enabled && it.sharedQuotaSuspected }
        if (hitProjectQuota) {
            return "Provider reported a project- or billing-level quota limit. Separate Google Cloud projects/billing accounts are required for independent quotas."
        }
        return ""
    }

    private fun syncLegacyFromAgentPrefsLocked(context: Context) {
        if (syncingLegacy) return
        syncingLegacy = true
        try {
            val freeKey = AgentPrefs.readLegacyGeminiFreeKey(context)
            if (freeKey.isNotBlank() && records.none { it.sha256Prefix == GeminiErrorClassifier.sha256Prefix(freeKey) }) {
                val id = UUID.randomUUID().toString()
                store.writeSecret(context, id, freeKey, revokeOld = false)
                records.add(
                    GeminiKeyRecord(
                        id = id,
                        label = "Primary Gemini Key",
                        maskedFingerprint = GeminiErrorClassifier.maskKey(freeKey),
                        sha256Prefix = GeminiErrorClassifier.sha256Prefix(freeKey),
                        isPaidSlot = false,
                        enabled = true,
                        priority = 0,
                        createdAtMs = System.currentTimeMillis(),
                        legacySlot = LEGACY_FREE_SLOT
                    )
                )
            }
            val paidKey = AgentPrefs.readLegacyPaidGeminiKey(context)
            if (paidKey.isNotBlank() && records.none { it.sha256Prefix == GeminiErrorClassifier.sha256Prefix(paidKey) }) {
                val id = UUID.randomUUID().toString()
                store.writeSecret(context, id, paidKey, revokeOld = false)
                records.add(
                    GeminiKeyRecord(
                        id = id,
                        label = "Primary Paid Gemini Key",
                        maskedFingerprint = GeminiErrorClassifier.maskKey(paidKey),
                        sha256Prefix = GeminiErrorClassifier.sha256Prefix(paidKey),
                        isPaidSlot = true,
                        enabled = true,
                        priority = 0,
                        createdAtMs = System.currentTimeMillis(),
                        legacySlot = LEGACY_PAID_SLOT
                    )
                )
            }
        } finally {
            syncingLegacy = false
        }
    }

    private fun persistAndPublishLocked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        store.saveMeta(
            context,
            GeminiKeyStore.PersistedPoolMeta(
                schemaVersion = 1,
                strategy = strategy,
                keys = records.toList(),
                recentSwitches = switchHistory.toList()
            )
        )
        publishSnapshotLocked(nowMs)
    }

    private fun publishSnapshotLocked(nowMs: Long = System.currentTimeMillis()) {
        _snapshot.value = GeminiKeyPoolSnapshot(
            keys = records.sortedWith(compareBy<GeminiKeyRecord> { it.priority }.thenBy { it.createdAtMs }.thenBy { it.id }),
            strategy = strategy,
            activeKeyId = activeKeyId,
            sharedQuotaWarning = computeSharedQuotaWarningLocked(),
            recentSwitches = switchHistory.toList().asReversed(),
            lastUpdatedMs = nowMs
        )
    }

    private fun cleanKey(raw: String): String = raw.trim().replace(Regex("\\s+"), "")

    private fun validateKeyFormat(cleaned: String): String? {
        if (cleaned.isBlank()) return "Enter a Gemini API key."
        val lower = cleaned.lowercase()
        if (lower.contains("your_api_key") || lower.contains("paste_key") || lower == "api_key") {
            return "Replace placeholder text with a real Google AI Studio API key."
        }
        if (cleaned.length < 24 || (!cleaned.startsWith("AIza") && !cleaned.startsWith("AQ."))) {
            return "Invalid Gemini API key format (expected AIza… or AQ.…)."
        }
        return null
    }

    private fun safeLog(message: String) {
        runCatching { McpState.appendLog(GeminiErrorClassifier.redactSecrets(message)) }
    }

    const val LEGACY_FREE_SLOT = "legacy_free"
    const val LEGACY_PAID_SLOT = "legacy_paid"
}
