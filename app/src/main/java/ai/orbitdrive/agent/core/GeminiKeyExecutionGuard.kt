package ai.orbitdrive.agent.core

import java.util.concurrent.ConcurrentHashMap

/**
 * Concurrency-safe duplicate-execution & idempotency guard for Multi-Gemini API failover.
 *
 * Guarantees:
 * - Prevents duplicate concurrent execution of the same logical `requestId` during failover.
 * - For non-idempotent AI computer-use or action requests (`isIdempotent = false`), once an
 *   attempt may have been dispatched and returns an uncertain outcome (timeout, connection drop,
 *   5xx, partial response), this guard blocks blind replay on another key and requires explicit
 *   state reconciliation first.
 */
object GeminiKeyExecutionGuard {

    enum class Phase {
        IN_FLIGHT,
        UNCERTAIN_RECONCILE_REQUIRED,
        COMPLETED
    }

    private data class Entry(
        val phase: Phase,
        val isIdempotent: Boolean,
        val updatedAtMs: Long
    )

    private const val RETENTION_MS = 10L * 60_000L
    private const val MAX_ENTRIES = 2_000

    private val entries = ConcurrentHashMap<String, Entry>()

    fun tryAcquire(requestId: String, isIdempotent: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean {
        val id = requestId.trim()
        if (id.isEmpty()) return true
        pruneIfNeeded(nowMs)
        var acquired = false
        entries.compute(id) { _, existing ->
            if (existing == null || nowMs - existing.updatedAtMs > RETENTION_MS) {
                acquired = true
                Entry(Phase.IN_FLIGHT, isIdempotent, nowMs)
            } else {
                // Never allow duplicate execution while in-flight, completed, or awaiting reconciliation.
                acquired = false
                existing
            }
        }
        return acquired
    }

    fun markUncertain(requestId: String, nowMs: Long = System.currentTimeMillis()) {
        val id = requestId.trim()
        if (id.isEmpty()) return
        entries.computeIfPresent(id) { _, existing ->
            existing.copy(phase = Phase.UNCERTAIN_RECONCILE_REQUIRED, updatedAtMs = nowMs)
        }
    }

    fun markCompleted(requestId: String, nowMs: Long = System.currentTimeMillis()) {
        val id = requestId.trim()
        if (id.isEmpty()) return
        entries.computeIfPresent(id) { _, existing ->
            existing.copy(phase = Phase.COMPLETED, updatedAtMs = nowMs)
        }
    }

    /**
     * Releases a lease only when the attempt definitely did NOT execute (e.g. local validation error
     * or HTTP 429/401/403 rejected before side effects).
     */
    fun releaseSafeToRetry(requestId: String) {
        val id = requestId.trim()
        if (id.isEmpty()) return
        entries.computeIfPresent(id) { _, existing ->
            if (existing.phase == Phase.UNCERTAIN_RECONCILE_REQUIRED) existing else null
        }
    }

    /**
     * Explicitly clears a `UNCERTAIN_RECONCILE_REQUIRED` marker AFTER the caller has reconciled
     * actual device/execution state.
     */
    fun clearAfterReconciliation(requestId: String) {
        val id = requestId.trim()
        if (id.isEmpty()) return
        entries.remove(id)
    }

    fun phaseOf(requestId: String): Phase? = entries[requestId.trim()]?.phase

    /**
     * Returns true iff failing over to another API key is safe without risking duplicate side effects.
     */
    fun canFailoverAfterFailure(
        isIdempotent: Boolean,
        category: GeminiKeyErrorCategory,
        sideEffectPossiblyDispatched: Boolean,
        emittedAnyOutput: Boolean
    ): Boolean {
        if (emittedAnyOutput) return false
        if (isIdempotent) {
            return category in setOf(
                GeminiKeyErrorCategory.RATE_LIMIT_429,
                GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED,
                GeminiKeyErrorCategory.BILLING_DISABLED,
                GeminiKeyErrorCategory.AUTH_401_403,
                GeminiKeyErrorCategory.INVALID_OR_REVOKED,
                GeminiKeyErrorCategory.SERVER_5XX
            )
        }
        // Non-idempotent requests may ONLY rotate keys on explicit pre-execution rejections
        // (429 / 401 / 403 / invalid / billing) where the provider definitely did not execute the action.
        if (sideEffectPossiblyDispatched) return false
        return category in setOf(
            GeminiKeyErrorCategory.RATE_LIMIT_429,
            GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED,
            GeminiKeyErrorCategory.BILLING_DISABLED,
            GeminiKeyErrorCategory.AUTH_401_403,
            GeminiKeyErrorCategory.INVALID_OR_REVOKED
        )
    }

    fun resetForTest() {
        entries.clear()
    }

    private fun pruneIfNeeded(nowMs: Long) {
        if (entries.size < MAX_ENTRIES) return
        val iter = entries.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (nowMs - e.value.updatedAtMs > RETENTION_MS) {
                iter.remove()
            }
        }
    }
}
