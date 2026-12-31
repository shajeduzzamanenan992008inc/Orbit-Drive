package ai.orbitdrive.agent

import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyExecutionGuard
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.core.SecurePreferences
import ai.orbitdrive.agent.providers.AdapterHttpResponse
import ai.orbitdrive.agent.providers.AiCapability
import ai.orbitdrive.agent.providers.AiCredentialHealthState
import ai.orbitdrive.agent.providers.AiCredentialVault
import ai.orbitdrive.agent.providers.AiFailureCategory
import ai.orbitdrive.agent.providers.AiHttpTransport
import ai.orbitdrive.agent.providers.AiKeyRotationStrategy
import ai.orbitdrive.agent.providers.AiProviderMutationResult
import ai.orbitdrive.agent.providers.AiProviderRegistry
import ai.orbitdrive.agent.providers.AiRouteOutcome
import ai.orbitdrive.agent.providers.BUILTIN_CLAUDE_ID
import ai.orbitdrive.agent.providers.BUILTIN_GEMINI_ID
import ai.orbitdrive.agent.providers.BUILTIN_OPENAI_ID
import ai.orbitdrive.agent.providers.CentralAiOrchestrator
import ai.orbitdrive.agent.providers.DefaultHttpTransport
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuditRegressionTest {

    private lateinit var context: Context
    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private lateinit var securePrefs: SecurePreferences
    private lateinit var testVault: AiCredentialVault

    private fun geminiSecret(n: Int) = "AIzaSyAuditTestKey${n.toString().padStart(4, '0')}AbCdEfGhIjKl"
    private fun claudeSecret(n: Int) = "sk-ant-api03-audit${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun openAiSecret(n: Int) = "sk-proj-audit${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiCredentialVault.META_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        securePrefs = SecurePreferences({ aesKey })
        testVault = AiCredentialVault(
            secretRead = { ctx, name -> securePrefs.read(ctx, name) },
            secretWrite = { ctx, name, value, revokeOld -> securePrefs.write(ctx, name, value, revokeOld) }
        )
        AgentPrefs.setPaidApiTierMode(context, PaidApiTierMode.AUTO_PAID_WHEN_CONFIGURED)
        GeminiApiKeyManager.resetForTest()
        AiProviderRegistry.resetForTest(testVault)
        GeminiKeyExecutionGuard.resetForTest()
        CentralAiOrchestrator.resetStatsForTest()
    }

    @After
    fun tearDown() {
        CentralAiOrchestrator.resetStatsForTest()
        AiProviderRegistry.resetForTest()
        GeminiApiKeyManager.resetForTest()
        GeminiKeyExecutionGuard.resetForTest()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiCredentialVault.META_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun nonGeminiOnlyProviderCenterConfig_isRecognizedByAgentPrefs() {
        assertFalse(AgentPrefs.hasLiveHybridBrainConfigured(context))
        val added = AiProviderRegistry.addCredential(
            context = context,
            providerId = BUILTIN_CLAUDE_ID,
            rawSecret = claudeSecret(1),
            label = "Claude Primary"
        )
        assertTrue(added is AiProviderMutationResult.Success)
        assertTrue(AgentPrefs.hasLiveHybridBrainConfigured(context))
    }

    @Test
    fun defaultHttpTransport_readBoundedText_capsOversizedResponses() {
        val oversized = ByteArray(100_000) { 'A'.code.toByte() }
        val result = DefaultHttpTransport.readBoundedText(ByteArrayInputStream(oversized), 64 * 1024)
        assertEquals(64 * 1024, result.toByteArray(Charsets.UTF_8).size)
    }

    @Test
    fun recordLiveReconnect_logsExactCredentialWithoutDoubleRotation() {
        AiProviderRegistry.updateSettings(context) {
            it.copy(keyRotationStrategy = AiKeyRotationStrategy.ROUND_ROBIN)
        }
        val g1 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1), "G1") as AiProviderMutationResult.Success
        val g2 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(2), "G2") as AiProviderMutationResult.Success
        val g3 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(3), "G3") as AiProviderMutationResult.Success

        CentralAiOrchestrator.recordLiveReconnect(
            context = context,
            fromCredentialId = g1.credentialId,
            toCredentialId = g2.credentialId,
            toLabel = "Google Gemini · G2",
            reason = "HTTP 429 — reopening Live WebSocket with ${geminiSecret(1)}",
            failureStatusCode = 429,
            nowMs = 10_000L
        )

        val snap = AiProviderRegistry.snapshot.value
        val event = snap.recentDiagnostics.lastOrNull()
        assertNotNull(event)
        assertEquals(g1.credentialId, event!!.fromCredentialId)
        assertEquals(g2.credentialId, event.toCredentialId)
        assertEquals("live_reconnect", event.outcome)
        assertEquals("live_ws", event.endpointKind)
        assertEquals(AiFailureCategory.RATE_LIMIT_429, event.failureCategory)
        assertTrue(event.reason.contains("Socket reconnect required"))
        assertFalse(event.reason.contains(geminiSecret(1)))
        assertEquals(g2.credentialId, CentralAiOrchestrator.status.value.lastCredentialId)

        // Confirm next regular resolveLiveSession still works cleanly and doesn't skip unexpectedly.
        val next = CentralAiOrchestrator.resolveLiveSession(
            context = context,
            excludedCredentialIds = setOf(g1.credentialId, g2.credentialId),
            nowMs = 10_001L
        )
        assertEquals(g3.credentialId, next?.credential?.id)
    }

    @Test
    fun recordHttpFailure_redactsCurrentSecretAndPropagatesSharedProjectCooldown() {
        val secret1 = geminiSecret(11)
        val g1 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, secret1, "G1", projectScope = "shared-proj") as AiProviderMutationResult.Success
        val g2 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(12), "G2", projectScope = "shared-proj") as AiProviderMutationResult.Success
        val g3 = AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(13), "G3", projectScope = "other-proj") as AiProviderMutationResult.Success

        val cls = AiProviderRegistry.recordHttpFailure(
            context = context,
            providerId = BUILTIN_GEMINI_ID,
            credentialId = g1.credentialId,
            statusCode = 429,
            errorBody = """{"error":{"message":"Quota exceeded for perProjectPerModel using $secret1"}}""",
            retryAfterHeader = "30",
            nowMs = 50_000L
        )

        assertEquals(AiFailureCategory.PROJECT_QUOTA_EXHAUSTED, cls.category)
        assertFalse(cls.safeSummary.contains(secret1))

        val creds = AiProviderRegistry.snapshot.value.credentials.associateBy { it.id }
        assertEquals(AiCredentialHealthState.QUOTA_SHARED, creds[g1.credentialId]?.healthState)
        assertEquals(AiCredentialHealthState.QUOTA_SHARED, creds[g2.credentialId]?.healthState)
        assertEquals(AiCredentialHealthState.HEALTHY, creds[g3.credentialId]?.healthState)
    }

    @Test
    fun syncGeminiPoolLocked_removesOrphanedDeletedPoolKeys() {
        val added = GeminiApiKeyManager.addKey(
            context = context,
            rawKey = geminiSecret(21),
            label = "Pool Key To Delete"
        )
        assertTrue(added is ai.orbitdrive.agent.core.GeminiKeyMutationResult.Success)
        val poolKeyId = (added as ai.orbitdrive.agent.core.GeminiKeyMutationResult.Success).record.id

        AiProviderRegistry.ensureLoaded(context)
        assertTrue(AiProviderRegistry.snapshot.value.credentials.any { it.linkedGeminiPoolKeyId == poolKeyId })

        assertTrue(GeminiApiKeyManager.removeKey(context, poolKeyId))
        AiProviderRegistry.resetForTest(testVault)
        AiProviderRegistry.ensureLoaded(context)
        assertFalse(AiProviderRegistry.snapshot.value.credentials.any { it.linkedGeminiPoolKeyId == poolKeyId })
    }

    @Test
    fun streamingFallback_afterPartialOutput_haltsWithoutDuplicateEmission() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(31), "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, openAiSecret(31), "O1")

        val providerCalls = AtomicInteger(0)
        val deltas = StringBuilder()
        val transport = AiHttpTransport { _, url, _, _, _, streamLineListener ->
            val call = providerCalls.incrementAndGet()
            if (url.contains("generativelanguage")) {
                streamLineListener?.invoke("""data: {"candidates":[{"content":{"parts":[{"text":"Hello "}]}}]}""")
                throw IOException("socket reset mid-stream")
            }
            AdapterHttpResponse(
                statusCode = 200,
                body = """{"choices":[{"message":{"content":"SHOULD NOT BE CALLED"},"finish_reason":"stop"}]}"""
            )
        }

        val outcome = CentralAiOrchestrator.executeStream(
            context = context,
            correlationId = "partial-stream-guard",
            prompt = "Say hello",
            transport = transport,
            onDelta = { deltas.append(it) }
        )

        assertTrue(outcome !is AiRouteOutcome.Success)
        assertEquals(1, providerCalls.get())
        assertEquals("Hello ", deltas.toString())
    }

    @Test
    fun concurrencyGate_cancelledWaiterDoesNotLeakPermitsOrInFlightCount() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(41), "G1")
        val entered = CountDownLatch(CentralAiOrchestrator.MAX_CONCURRENCY)
        val release = CountDownLatch(1)
        val totalCalls = AtomicInteger(0)

        val blockingTransport = AiHttpTransport { _, _, _, _, _, _ ->
            totalCalls.incrementAndGet()
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            AdapterHttpResponse(
                statusCode = 200,
                body = """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}"""
            )
        }

        val holders = (1..CentralAiOrchestrator.MAX_CONCURRENCY).map { i ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                CentralAiOrchestrator.executeText(
                    context = context,
                    correlationId = "hold-$i",
                    prompt = "hi",
                    transport = blockingTransport
                )
            }
        }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        assertEquals(CentralAiOrchestrator.MAX_CONCURRENCY, CentralAiOrchestrator.status.value.inFlightCount)

        val waiter = async(kotlinx.coroutines.Dispatchers.IO) {
            CentralAiOrchestrator.executeText(
                context = context,
                correlationId = "waiter-cancel",
                prompt = "hi",
                transport = blockingTransport
            )
        }
        delay(80L)
        waiter.cancelAndJoin()

        release.countDown()
        holders.forEach { assertTrue(it.await() is AiRouteOutcome.Success) }

        assertEquals(CentralAiOrchestrator.MAX_CONCURRENCY, totalCalls.get())
        assertEquals(0, CentralAiOrchestrator.status.value.inFlightCount)

        // Confirm all permits are healthy afterward by running another full batch.
        val postOutcome = CentralAiOrchestrator.executeText(
            context = context,
            correlationId = "post-cancel-check",
            prompt = "hi",
            transport = AiHttpTransport { _, _, _, _, _, _ ->
                AdapterHttpResponse(
                    statusCode = 200,
                    body = """{"candidates":[{"content":{"parts":[{"text":"healthy"}]},"finishReason":"STOP"}]}"""
                )
            }
        )
        assertTrue(postOutcome is AiRouteOutcome.Success)
        assertEquals(0, CentralAiOrchestrator.status.value.inFlightCount)
    }

    @Test
    fun capabilities_rejectTextOnlyFallbackForLiveAudioSession() {
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(99), "Claude Only")
        val liveCandidate = CentralAiOrchestrator.resolveLiveSession(context)
        assertEquals(null, liveCandidate)
        assertFalse(CentralAiOrchestrator.hasEligibleProvider(context, setOf(AiCapability.LIVE_BIDIRECTIONAL_AUDIO)))
    }

    @Test
    fun fastRoute_localOpenAiStaysOfflineEvenWhenProviderCenterHasKeys() {
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(77), "Claude Cloud")
        AgentPrefs.setBrainProvider(context, ai.orbitdrive.agent.core.BrainProviderType.LOCAL_OPENAI)
        assertFalse(
            ai.orbitdrive.agent.brain.FastRoute.preferNetwork(
                context,
                ai.orbitdrive.agent.control.OneTaskModelOverride.AUTO
            )
        )
        assertFalse(
            ai.orbitdrive.agent.brain.FastRoute.preferNetwork(
                context,
                ai.orbitdrive.agent.control.OneTaskModelOverride.CLOUD
            )
        )
    }

    @Test
    fun nonIdempotentAction_withAmbiguousTimeout_returnsReconcileRequiredWithoutReplay() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(51), "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, openAiSecret(51), "O1")
        val calls = AtomicInteger(0)
        val transport = AiHttpTransport { _, _, _, _, _, _ ->
            calls.incrementAndGet()
            throw java.net.SocketTimeoutException("read timed out after request sent")
        }

        val outcome = CentralAiOrchestrator.executeText(
            context = context,
            correlationId = "non-idemp-action-1",
            prompt = "Send transfer",
            isIdempotent = false,
            transport = transport
        )

        assertTrue(outcome is AiRouteOutcome.ReconcileRequired)
        assertEquals(1, calls.get())
    }

    @Test
    fun safetyRefusal_haltsCrossProviderFallbackAndRedactsError() = runBlocking {
        val secret = geminiSecret(61)
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, secret, "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, openAiSecret(61), "O1")
        val calls = AtomicInteger(0)
        val transport = AiHttpTransport { _, _, _, _, _, _ ->
            calls.incrementAndGet()
            AdapterHttpResponse(
                statusCode = 400,
                body = """{"error":{"message":"Blocked due to content_policy safety refusal ($secret)"}}"""
            )
        }

        val outcome = CentralAiOrchestrator.executeText(
            context = context,
            correlationId = "safety-halt-1",
            prompt = "disallowed prompt",
            transport = transport
        )

        assertTrue(outcome is AiRouteOutcome.BlockedBySafetyOrRequest)
        val blocked = outcome as AiRouteOutcome.BlockedBySafetyOrRequest
        assertEquals(AiFailureCategory.CONTENT_SAFETY_REFUSAL, blocked.category)
        assertFalse(blocked.reason.contains(secret))
        assertEquals(1, calls.get())
    }

    @Test
    fun endpointValidator_blocksMetadataRemoteHttpAndUserInfo() {
        assertFalse(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("http://169.254.169.254/latest/meta-data").valid)
        assertFalse(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("http://metadata.google.internal/computeMetadata/v1").valid)
        assertFalse(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("http://api.example.com/v1").valid)
        assertFalse(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("https://user:pass@api.example.com/v1").valid)
        assertFalse(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("https://api.example.com/v1#frag").valid)
        assertTrue(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("http://127.0.0.1:11434/v1/chat/completions").valid)
        assertTrue(ai.orbitdrive.agent.providers.AiEndpointValidator.validateBaseUrl("https://api.example.com/v1").valid)
    }

    @Test
    fun readBoundedTextOrThrow_preservesUtf8AndThrowsWhileReadingOversizedStream() {
        val utf8Sample = "नमस्ते Orbit-Drive — OK"
        val valid = DefaultHttpTransport.readBoundedTextOrThrow(
            ByteArrayInputStream(utf8Sample.toByteArray(Charsets.UTF_8)),
            maxBytes = 1024,
            label = "Test UTF-8"
        )
        assertEquals(utf8Sample, valid)

        // Track bytes pulled from a simulated 10 MB infinite-like stream to prove cap triggers while reading.
        val bytesRead = AtomicInteger(0)
        val totalSimulatedBytes = 10 * 1024 * 1024
        val countingStream = object : java.io.InputStream() {
            override fun read(): Int = if (bytesRead.incrementAndGet() <= totalSimulatedBytes) 'X'.code else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val remaining = totalSimulatedBytes - bytesRead.get()
                if (remaining <= 0) return -1
                val n = minOf(len, remaining)
                java.util.Arrays.fill(b, off, off + n, 'X'.code.toByte())
                bytesRead.addAndGet(n)
                return n
            }
        }
        val cap = 32 * 1024
        var threw = false
        try {
            DefaultHttpTransport.readBoundedTextOrThrow(countingStream, cap, "Oversized")
        } catch (e: IOException) {
            threw = e.message?.contains("exceeded") == true
        }
        assertTrue("Expected IOException when stream exceeds cap", threw)
        assertTrue(
            "Expected stream read to stop promptly near cap, read=${bytesRead.get()}",
            bytesRead.get() <= cap + 8192
        )
    }
}
