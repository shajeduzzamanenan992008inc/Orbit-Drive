package ai.orbitdrive.agent

import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiErrorClassifier
import ai.orbitdrive.agent.core.GeminiFailoverResult
import ai.orbitdrive.agent.core.GeminiKeyErrorCategory
import ai.orbitdrive.agent.core.GeminiKeyExecutionGuard
import ai.orbitdrive.agent.core.GeminiKeyHealthState
import ai.orbitdrive.agent.core.GeminiKeyMutationResult
import ai.orbitdrive.agent.core.GeminiKeyPoolSnapshot
import ai.orbitdrive.agent.core.GeminiKeySelectionStrategy
import ai.orbitdrive.agent.core.GeminiKeyStore
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.core.SecurePreferences
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiApiKeyManagerTest {

    private lateinit var context: Context
    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private lateinit var securePrefs: SecurePreferences
    private lateinit var testStore: GeminiKeyStore

    private fun fakeKey(index: Int): String =
        "AIzaSyTestPoolKey" + index.toString().padStart(4, '0') + "AbCdEfGhIjKlMnOpQr"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(GeminiKeyStore.POOL_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        securePrefs = SecurePreferences({ aesKey })
        testStore = GeminiKeyStore(
            secretRead = { ctx, name -> securePrefs.read(ctx, name) },
            secretWrite = { ctx, name, value, revokeOld -> securePrefs.write(ctx, name, value, revokeOld) }
        )
        AgentPrefs.setPaidApiTierMode(context, PaidApiTierMode.AUTO_PAID_WHEN_CONFIGURED)
        GeminiApiKeyManager.resetForTest(testStore)
    }

    @After
    fun tearDown() {
        GeminiApiKeyManager.resetForTest()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(GeminiKeyStore.POOL_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun supportsUnlimitedKeyRegistrationAndFullCrudLifecycle() {
        // Verify no hardcoded small limit (3, 5, 10, 50, etc.)
        val total = 150
        for (i in 1..total) {
            val res = GeminiApiKeyManager.addKey(context, fakeKey(i), label = "Key-$i", priority = i)
            assertTrue("Expected key #$i to register cleanly", res is GeminiKeyMutationResult.Success)
        }
        assertEquals(total, GeminiApiKeyManager.snapshot.value.keys.size)

        // Duplicate & placeholder rejection
        assertTrue(GeminiApiKeyManager.addKey(context, fakeKey(1)) is GeminiKeyMutationResult.Error)
        assertTrue(GeminiApiKeyManager.addKey(context, "YOUR_API_KEY_HERE") is GeminiKeyMutationResult.Error)
        assertTrue(GeminiApiKeyManager.addKey(context, "short") is GeminiKeyMutationResult.Error)

        val first = GeminiApiKeyManager.snapshot.value.keys.first { it.label == "Key-1" }
        val upd = GeminiApiKeyManager.updateKey(
            context = context,
            keyId = first.id,
            label = "Primary-Renamed",
            projectGroup = "gcp-alpha",
            priority = 0,
            newRawKey = fakeKey(999)
        )
        assertTrue(upd is GeminiKeyMutationResult.Success)
        val updated = (upd as GeminiKeyMutationResult.Success).record
        assertEquals("Primary-Renamed", updated.label)
        assertEquals("gcp-alpha", updated.projectGroup)
        assertEquals(0, updated.priority)

        assertTrue(GeminiApiKeyManager.setEnabled(context, first.id, false))
        assertFalse(GeminiApiKeyManager.snapshot.value.keys.first { it.id == first.id }.enabled)
        assertTrue(GeminiApiKeyManager.setEnabled(context, first.id, true))
        assertTrue(GeminiApiKeyManager.snapshot.value.keys.first { it.id == first.id }.enabled)

        assertTrue(GeminiApiKeyManager.removeKey(context, first.id))
        assertEquals(total - 1, GeminiApiKeyManager.snapshot.value.keys.size)
    }

    @Test
    fun encryptsSecretsAtRestAndNeverLeaksRawKeysInMetadataOrToString() {
        val raw = fakeKey(77)
        val added = GeminiApiKeyManager.addKey(context, raw, label = "Vault-Key") as GeminiKeyMutationResult.Success
        val keyId = added.record.id

        // Ciphertext stored in AgentPrefs SharedPreferences must use enc1: and hide plaintext
        val agentSp = context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        val storedCiphertext = agentSp.getString(GeminiKeyStore.secretEntryName(keyId), "").orEmpty()
        assertTrue("Expected AES-GCM enc1: prefix", storedCiphertext.startsWith("enc1:"))
        assertFalse(storedCiphertext.contains(raw))

        // Metadata prefs must contain zero raw secrets
        val metaSp = context.getSharedPreferences(GeminiKeyStore.POOL_PREFS_NAME, Context.MODE_PRIVATE)
        val metaJson = metaSp.getString(GeminiKeyStore.KEY_META_JSON, "").orEmpty()
        assertFalse(metaJson.contains(raw))
        assertTrue(metaJson.contains(added.record.maskedFingerprint))

        // ResolvedGeminiKey.toString() must never expose apiKey
        val resolved = GeminiApiKeyManager.selectBestKey(context)
        assertNotNull(resolved)
        assertEquals(raw, resolved!!.apiKey)
        assertFalse(resolved.toString().contains(raw))

        // Removing key wipes encrypted credential
        assertTrue(GeminiApiKeyManager.removeKey(context, keyId))
        assertEquals("", agentSp.getString(GeminiKeyStore.secretEntryName(keyId), ""))
    }

    @Test
    fun selectionStrategiesPriorityRoundRobinAndHealthAwareWorkCorrectly() {
        val k1 = (GeminiApiKeyManager.addKey(context, fakeKey(1), label = "P2", priority = 2) as GeminiKeyMutationResult.Success).record
        val k2 = (GeminiApiKeyManager.addKey(context, fakeKey(2), label = "P0", priority = 0) as GeminiKeyMutationResult.Success).record
        val k3 = (GeminiApiKeyManager.addKey(context, fakeKey(3), label = "P1", priority = 1) as GeminiKeyMutationResult.Success).record

        // Priority order always picks lowest priority number (P0)
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.PRIORITY)
        assertEquals(k2.id, GeminiApiKeyManager.selectBestKey(context)?.id)
        assertEquals(k2.id, GeminiApiKeyManager.selectBestKey(context)?.id)

        // Round robin rotates evenly through P0 -> P1 -> P2 -> P0
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.ROUND_ROBIN)
        val picks = (1..4).map { GeminiApiKeyManager.selectBestKey(context)?.id }
        assertEquals(listOf(k2.id, k3.id, k1.id, k2.id), picks)

        // Health-aware prefers healthy low-latency key over degraded/slow key
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.HEALTH_AWARE)
        GeminiApiKeyManager.recordSuccess(context, k1.id, latencyMs = 90L)
        GeminiApiKeyManager.recordSuccess(context, k2.id, latencyMs = 650L)
        GeminiApiKeyManager.recordHttpFailure(context, k3.id, statusCode = 503, errorBody = "Unavailable")
        assertEquals(k1.id, GeminiApiKeyManager.selectBestKey(context)?.id)
    }

    @Test
    fun classifiesAllErrorTypesAndRedactsSecretsFromSummaries() {
        val secret = fakeKey(55)
        val secrets = listOf(secret)

        val c429 = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 429,
            errorBody = """{"error":{"message":"Rate limit exceeded for key $secret. Please retry in 18s."}}""",
            retryAfterHeader = "22",
            rateLimitHeaders = mapOf("x-ratelimit-remaining-requests" to "0"),
            knownSecrets = secrets
        )
        assertEquals(GeminiKeyErrorCategory.RATE_LIMIT_429, c429.category)
        assertEquals(22_000L, c429.retryAfterMs)
        assertTrue(c429.shouldFailoverToAnotherKey)
        assertFalse(c429.safeSummary.contains(secret))
        assertTrue(c429.observedRateLimitInfo.contains("rem=0"))

        val cInvalid = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 400,
            errorBody = """{"error":{"status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}],"message":"API key not valid"}}"""
        )
        assertEquals(GeminiKeyErrorCategory.INVALID_OR_REVOKED, cInvalid.category)
        assertEquals(GeminiKeyHealthState.INVALID, cInvalid.healthState)

        val cRevoked = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 401,
            errorBody = """{"error":{"message":"API_KEY_REVOKED"}}"""
        )
        assertEquals(GeminiKeyErrorCategory.INVALID_OR_REVOKED, cRevoked.category)
        assertEquals(GeminiKeyHealthState.INVALID, cRevoked.healthState)

        val cAuth = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 403,
            errorBody = """{"error":{"message":"Caller does not have permission"}}"""
        )
        assertEquals(GeminiKeyErrorCategory.AUTH_401_403, cAuth.category)
        assertEquals(GeminiKeyHealthState.AUTH_ERROR, cAuth.healthState)

        val cBilling = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 403,
            errorBody = """{"error":{"message":"Billing account disabled for project 123456"}}"""
        )
        assertEquals(GeminiKeyErrorCategory.BILLING_DISABLED, cBilling.category)
        assertTrue(cBilling.isProjectOrBillingLevel)

        val cShared = GeminiErrorClassifier.classifyHttpFailure(
            statusCode = 429,
            errorBody = """{"error":{"message":"Quota exceeded for quota metric 'PerProjectPerModel' on projects/my-shared-proj"}}"""
        )
        assertEquals(GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED, cShared.category)
        assertTrue(cShared.isProjectOrBillingLevel)
        assertEquals("my-shared-proj", cShared.observedProjectId)

        val c5xx = GeminiErrorClassifier.classifyHttpFailure(statusCode = 503, errorBody = "Service unavailable")
        assertEquals(GeminiKeyErrorCategory.SERVER_5XX, c5xx.category)
        assertTrue(c5xx.shouldFailoverToAnotherKey)

        val cTimeout = GeminiErrorClassifier.classifyNetworkFailure(SocketTimeoutException("read timed out"))
        assertEquals(GeminiKeyErrorCategory.NETWORK_TIMEOUT, cTimeout.category)
        assertFalse(cTimeout.shouldFailoverToAnotherKey)

        val cNet = GeminiErrorClassifier.classifyNetworkFailure(IOException("Unable to resolve host"))
        assertEquals(GeminiKeyErrorCategory.NETWORK_TIMEOUT, cNet.category)
    }

    @Test
    fun parsesRetryAfterFormatsAndEnforcesCooldownUntilExpiry() {
        val now = 1_700_000_000_000L
        assertEquals(15_000L, GeminiErrorClassifier.parseRetryAfterMs("15", "", now))
        assertEquals(18_000L, GeminiErrorClassifier.parseRetryAfterMs(null, """{"retryDelay":"18s"}""", now))
        assertEquals(12_000L, GeminiErrorClassifier.parseRetryAfterMs(null, "Please retry in 12s.", now))

        val rfcFmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        val futureDate = rfcFmt.format(Date(now + 45_000L))
        val parsedDateMs = GeminiErrorClassifier.parseRetryAfterMs(futureDate, "", now)
        assertNotNull(parsedDateMs)
        assertTrue("Expected ~45s Retry-After, got $parsedDateMs", parsedDateMs!! in 43_000L..47_000L)

        val k1 = (GeminiApiKeyManager.addKey(context, fakeKey(10), label = "Primary", priority = 0, nowMs = now) as GeminiKeyMutationResult.Success).record
        val k2 = (GeminiApiKeyManager.addKey(context, fakeKey(11), label = "Backup", priority = 1, nowMs = now) as GeminiKeyMutationResult.Success).record
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.PRIORITY)

        GeminiApiKeyManager.recordHttpFailure(
            context = context,
            keyId = k1.id,
            statusCode = 429,
            retryAfterHeader = "30",
            nowMs = now
        )

        // During cooldown, k1 must never be picked
        assertEquals(k2.id, GeminiApiKeyManager.selectBestKey(context, nowMs = now + 5_000L)?.id)
        assertEquals(k2.id, GeminiApiKeyManager.selectBestKey(context, nowMs = now + 29_000L)?.id)

        // After cooldown expires, k1 recovers automatically
        assertEquals(k1.id, GeminiApiKeyManager.selectBestKey(context, nowMs = now + 31_000L)?.id)
    }

    @Test
    fun automaticFailoverPreservesContextRecordsSwitchHistoryAndAvoidsCursorDoubleAdvance() {
        val k1 = (GeminiApiKeyManager.addKey(context, fakeKey(21), label = "First", priority = 0) as GeminiKeyMutationResult.Success).record
        val k2 = (GeminiApiKeyManager.addKey(context, fakeKey(22), label = "Second", priority = 1) as GeminiKeyMutationResult.Success).record
        val k3 = (GeminiApiKeyManager.addKey(context, fakeKey(23), label = "Third", priority = 2) as GeminiKeyMutationResult.Success).record
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.ROUND_ROBIN)

        val seenKeys = mutableListOf<String>()
        val result = GeminiApiKeyManager.executeWithFailover(
            context = context,
            requestId = "req-failover-1",
            isIdempotent = true,
            endpointKind = "rest"
        ) { candidate ->
            seenKeys.add(candidate.id)
            if (candidate.id == k1.id) {
                GeminiApiKeyManager.AttemptOutcome.HttpFailed(statusCode = 429, retryAfterHeader = "60")
            } else {
                GeminiApiKeyManager.AttemptOutcome.Succeeded("ctx-preserved-ok")
            }
        }

        assertTrue(result is GeminiFailoverResult.Success)
        val ok = result as GeminiFailoverResult.Success
        assertEquals("ctx-preserved-ok", ok.value)
        assertEquals(k2.id, ok.usedKey.id)
        assertEquals(2, ok.attempts)
        assertEquals(listOf(k1.id, k2.id), seenKeys)

        val snap = GeminiApiKeyManager.snapshot.value
        assertEquals(1, snap.recentSwitches.size)
        assertEquals(k1.id, snap.recentSwitches.first().fromKeyId)
        assertEquals(k2.id, snap.recentSwitches.first().toKeyId)
        assertEquals(1L, snap.keys.first { it.id == k1.id }.totalFailoversFrom)

        // Because peekBestKey was used for switch logging, k2's totalRequests is 1 (not 2)
        assertEquals(1L, snap.keys.first { it.id == k2.id }.totalRequests)
        assertEquals(0L, snap.keys.first { it.id == k3.id }.totalRequests)
    }

    @Test
    fun sharedProjectQuotaPropagatesCooldownAndSurfacesWarning() {
        val now = 1_700_000_000_000L
        val a1 = (GeminiApiKeyManager.addKey(context, fakeKey(31), label = "A1", projectGroup = "proj-shared", priority = 0, nowMs = now) as GeminiKeyMutationResult.Success).record
        val a2 = (GeminiApiKeyManager.addKey(context, fakeKey(32), label = "A2", projectGroup = "proj-shared", priority = 1, nowMs = now) as GeminiKeyMutationResult.Success).record
        val b1 = (GeminiApiKeyManager.addKey(context, fakeKey(33), label = "B1", projectGroup = "proj-separate", priority = 2, nowMs = now) as GeminiKeyMutationResult.Success).record

        assertTrue(GeminiApiKeyManager.snapshot.value.sharedQuotaWarning.contains("proj-shared"))

        GeminiApiKeyManager.recordHttpFailure(
            context = context,
            keyId = a1.id,
            statusCode = 429,
            errorBody = """{"error":{"message":"Quota exceeded for PerProjectPerModel on projects/proj-shared"}}""",
            retryAfterHeader = "45",
            nowMs = now
        )

        val snap = GeminiApiKeyManager.snapshot.value
        val updatedA2 = snap.keys.first { it.id == a2.id }
        assertEquals(GeminiKeyHealthState.QUOTA_SHARED, updatedA2.healthState)
        assertTrue(updatedA2.isInCooldown(now + 10_000L))
        assertTrue(updatedA2.sharedQuotaSuspected)

        // Next selected key skips both proj-shared keys and selects proj-separate
        assertEquals(b1.id, GeminiApiKeyManager.selectBestKey(context, nowMs = now + 10_000L)?.id)
    }

    @Test
    fun duplicateActionAndNonIdempotentReconciliationGuardPreventsBlindReplay() {
        GeminiApiKeyManager.addKey(context, fakeKey(41), label = "K1", priority = 0)
        GeminiApiKeyManager.addKey(context, fakeKey(42), label = "K2", priority = 1)

        // Concurrent duplicate acquisition blocked
        assertTrue(GeminiKeyExecutionGuard.tryAcquire("action-1", isIdempotent = false, nowMs = 1_000L))
        assertFalse(GeminiKeyExecutionGuard.tryAcquire("action-1", isIdempotent = false, nowMs = 1_001L))
        GeminiKeyExecutionGuard.releaseSafeToRetry("action-1")

        // Non-idempotent failure after side effect possibly dispatched MUST require reconciliation
        val attempts = AtomicInteger(0)
        val firstRes = GeminiApiKeyManager.executeWithFailover<String>(
            context = context,
            requestId = "tap-submit-order",
            isIdempotent = false,
            endpointKind = "computer_use"
        ) {
            attempts.incrementAndGet()
            GeminiApiKeyManager.AttemptOutcome.HttpFailed(
                statusCode = 503,
                sideEffectPossiblyDispatched = true
            )
        }
        assertTrue(firstRes is GeminiFailoverResult.ReconcileRequired)
        assertEquals("Must NOT failover or replay after uncertain non-idempotent failure", 1, attempts.get())

        // Retry remains blocked until reconciled
        val blockedRetry = GeminiApiKeyManager.executeWithFailover<String>(
            context = context,
            requestId = "tap-submit-order",
            isIdempotent = false
        ) {
            GeminiApiKeyManager.AttemptOutcome.Succeeded("should-not-run")
        }
        assertTrue(blockedRetry is GeminiFailoverResult.ReconcileRequired)

        // After explicit reconciliation, execution may proceed cleanly
        GeminiKeyExecutionGuard.clearAfterReconciliation("tap-submit-order")
        val afterReconcile = GeminiApiKeyManager.executeWithFailover(
            context = context,
            requestId = "tap-submit-order",
            isIdempotent = false
        ) {
            GeminiApiKeyManager.AttemptOutcome.Succeeded("reconciled-ok")
        }
        assertTrue(afterReconcile is GeminiFailoverResult.Success)
    }

    @Test
    fun concurrentSelectionAndTelemetryRemainThreadSafe() {
        for (i in 1..20) {
            GeminiApiKeyManager.addKey(context, fakeKey(100 + i), label = "C$i", priority = i)
        }
        GeminiApiKeyManager.setStrategy(context, GeminiKeySelectionStrategy.ROUND_ROBIN)

        val threads = 8
        val opsPerThread = 25
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val exceptions = AtomicInteger(0)
        val acquired = AtomicInteger(0)

        repeat(threads) { t ->
            pool.execute {
                try {
                    start.await()
                    repeat(opsPerThread) { i ->
                        val key = GeminiApiKeyManager.selectBestKey(context)
                        if (key != null) {
                            acquired.incrementAndGet()
                            // Inject transient 5xx only on a subset so healthy keys remain available under load
                            if ((t + i) % 10 == 0 && key.label in setOf("C1", "C2", "C3")) {
                                GeminiApiKeyManager.recordHttpFailure(context, key.id, statusCode = 500, errorBody = "err")
                            } else {
                                GeminiApiKeyManager.recordSuccess(context, key.id, latencyMs = 120L)
                            }
                        }
                    }
                } catch (_: Throwable) {
                    exceptions.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertTrue(done.await(15, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(0, exceptions.get())
        assertEquals(threads * opsPerThread, acquired.get())
        val totalReqs = GeminiApiKeyManager.snapshot.value.keys.sumOf { it.totalRequests }
        assertEquals((threads * opsPerThread).toLong(), totalReqs)
    }

    @Test
    fun liveReconnectRotatesAwayFromFailedKeyAndReportsHonestNotice() {
        val raw1 = fakeKey(61)
        val raw2 = fakeKey(62)
        val k1 = (GeminiApiKeyManager.addKey(context, raw1, label = "Live-1", priority = 0) as GeminiKeyMutationResult.Success).record
        val k2 = (GeminiApiKeyManager.addKey(context, raw2, label = "Live-2", priority = 1) as GeminiKeyMutationResult.Success).record

        val next = GeminiApiKeyManager.resolveNextKeyForLiveReconnect(
            context = context,
            currentRawKey = raw1,
            failureReason = "Gemini Live HTTP 429",
            statusCode = 429,
            retryAfterHeader = "60"
        )
        assertNotNull(next)
        assertEquals(k2.id, next!!.id)

        val snap = GeminiApiKeyManager.snapshot.value
        assertEquals(GeminiKeyHealthState.COOLDOWN, snap.keys.first { it.id == k1.id }.healthState)
        assertEquals("live_ws", snap.recentSwitches.first().endpointKind)
        assertTrue(GeminiKeyPoolSnapshot.LIVE_RECONNECT_NOTICE.contains("cannot swap API keys mid-connection"))
        assertNull(
            GeminiApiKeyManager.resolveNextKeyForLiveReconnect(
                context = context,
                currentRawKey = raw2,
                failureReason = "Gemini Live HTTP 401",
                statusCode = 401
            )
        )
    }

    @Test
    fun preservesPlaySafeDefaultsAndFreeOnlyTierBlocking() {
        assertFalse(BuildConfig.ENABLE_SCREEN_CONTROL)
        val paidRaw = fakeKey(88)
        GeminiApiKeyManager.addKey(context, paidRaw, label = "PaidOnly", isPaidSlot = true, priority = 0)
        AgentPrefs.setPaidApiTierMode(context, PaidApiTierMode.FREE_ONLY)
        assertNull(GeminiApiKeyManager.peekBestKey(context, requiresPaid = true))
        assertNull(GeminiApiKeyManager.peekBestKey(context, requiresPaid = false))
    }
}
