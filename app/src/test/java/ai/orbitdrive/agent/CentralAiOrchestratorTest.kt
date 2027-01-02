package ai.orbitdrive.agent

import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyExecutionGuard
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.core.SecurePreferences
import ai.orbitdrive.agent.providers.AdapterHttpResponse
import ai.orbitdrive.agent.providers.AiAuthMethod
import ai.orbitdrive.agent.providers.AiCapability
import ai.orbitdrive.agent.providers.AiCredentialVault
import ai.orbitdrive.agent.providers.AiEmbeddingRequest
import ai.orbitdrive.agent.providers.AiEmbeddingResult
import ai.orbitdrive.agent.providers.AiFailureCategory
import ai.orbitdrive.agent.providers.AiHttpTransport
import ai.orbitdrive.agent.providers.AiProtocolType
import ai.orbitdrive.agent.providers.AiProviderMutationResult
import ai.orbitdrive.agent.providers.AiProviderRegistry
import ai.orbitdrive.agent.providers.AiRouteOutcome
import ai.orbitdrive.agent.providers.AiUnifiedMessage
import ai.orbitdrive.agent.providers.AiUnifiedToolDef
import ai.orbitdrive.agent.providers.BUILTIN_CLAUDE_ID
import ai.orbitdrive.agent.providers.BUILTIN_DEEPSEEK_ID
import ai.orbitdrive.agent.providers.BUILTIN_GEMINI_ID
import ai.orbitdrive.agent.providers.BUILTIN_OPENAI_ID
import ai.orbitdrive.agent.providers.CentralAiOrchestrator
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
class CentralAiOrchestratorTest {

    private lateinit var context: Context
    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private lateinit var securePrefs: SecurePreferences
    private lateinit var testVault: AiCredentialVault

    private fun geminiSecret(n: Int) = "AIzaSyOrchTestKey${n.toString().padStart(4, '0')}AbCdEfGhIjKl"
    private fun claudeSecret(n: Int) = "sk-ant-api03-orch${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun deepseekSecret(n: Int) = "sk-deepseek-orch${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun openAiSecret(n: Int) = "sk-proj-openai${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun customSecret(n: Int) = "sk-custom-orch${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"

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
        GeminiKeyExecutionGuard.resetForTest()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiCredentialVault.META_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun fullChainFallback_geminiThreeKeys_claude_deepseek_openai_custom() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1", projectScope = "proj-a")
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(2), label = "G2", projectScope = "proj-b")
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(3), label = "G3", projectScope = "proj-c")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")
        AiProviderRegistry.addCredential(context, BUILTIN_DEEPSEEK_ID, rawSecret = deepseekSecret(1), label = "D1")
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, rawSecret = openAiSecret(1), label = "O1")
        val customAdded = AiProviderRegistry.registerCustomProvider(
            context = context,
            displayName = "Custom Relay",
            baseUrl = "https://relay.example.com/v1",
            protocolType = AiProtocolType.CUSTOM_OPENAI_COMPATIBLE,
            authMethod = AiAuthMethod.BEARER_TOKEN,
            defaultModel = "relay-model",
            capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING_TEXT),
            priority = 9
        ) as AiProviderMutationResult.Success
        AiProviderRegistry.addCredential(context, customAdded.providerId, rawSecret = customSecret(1), label = "Custom1")

        val hitHosts = mutableListOf<String>()
        val transport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                hitHosts.add(url)
                return when {
                    url.contains("generativelanguage.googleapis.com") ->
                        AdapterHttpResponse(429, """{"error":{"message":"Quota exceeded"}}""", retryAfterHeader = "60")
                    url.contains("api.anthropic.com") ->
                        AdapterHttpResponse(503, """{"error":{"message":"Overloaded"}}""")
                    url.contains("api.deepseek.com") ->
                        AdapterHttpResponse(401, """{"error":{"message":"Invalid API key"}}""")
                    url.contains("api.openai.com") ->
                        AdapterHttpResponse(402, """{"error":{"message":"Insufficient credits"}}""")
                    url.contains("relay.example.com") ->
                        AdapterHttpResponse(
                            200,
                            """{"choices":[{"finish_reason":"stop","message":{"content":"custom-ok"}}]}"""
                        )
                    else -> AdapterHttpResponse(500, "unexpected")
                }
            }
        }

        val outcome = CentralAiOrchestrator.executeText(
            context = context,
            correlationId = "full-chain-1",
            prompt = "Hello central orchestrator",
            endpointKind = "chat",
            transport = transport
        )
        assertTrue("Expected Success from custom relay, got $outcome", outcome is AiRouteOutcome.Success)
        val ok = outcome as AiRouteOutcome.Success
        assertEquals(customAdded.providerId, ok.providerId)
        assertEquals("custom-ok", ok.value.text)
        assertEquals(BUILTIN_GEMINI_ID, ok.switchedFromProviderId)
        assertEquals(3, hitHosts.count { it.contains("generativelanguage.googleapis.com") })

        val status = CentralAiOrchestrator.status.value
        assertEquals(1L, status.totalRouted)
        assertEquals(1L, status.totalFallbacks)
        assertEquals(0, status.inFlightCount)
        assertEquals(customAdded.providerId, status.lastProviderId)
        assertEquals("relay-model", status.lastModelUsed)
        assertFalse(status.toString().contains("sk-custom-orch"))
    }

    @Test
    fun executeVisionJson_skipsTextOnlyDeepSeekAndFallsBackToClaudeVision() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_DEEPSEEK_ID, rawSecret = deepseekSecret(1), label = "D1")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")

        val seenUrls = mutableListOf<String>()
        val transport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                seenUrls.add(url)
                return when {
                    url.contains("generativelanguage.googleapis.com") ->
                        AdapterHttpResponse(429, """{"error":{"message":"rate limit"}}""", retryAfterHeader = "30")
                    url.contains("api.anthropic.com") ->
                        AdapterHttpResponse(200, """{"stop_reason":"end_turn","content":[{"type":"text","text":"{\"title\":\"OK\"}"}]}""")
                    else -> AdapterHttpResponse(500, "unexpected")
                }
            }
        }

        val outcome = CentralAiOrchestrator.executeVisionJson(
            context = context,
            correlationId = "vision-orch-1",
            prompt = "Describe screen JSON",
            jpegBase64 = "ZmFrZQ==",
            endpointKind = "vision_json",
            transport = transport
        )
        assertTrue(outcome is AiRouteOutcome.Success)
        assertEquals(BUILTIN_CLAUDE_ID, (outcome as AiRouteOutcome.Success).providerId)
        assertTrue(seenUrls.none { it.contains("api.deepseek.com") })
        assertTrue(outcome.value.text.contains("OK"))
    }

    @Test
    fun executeStream_andExecuteToolTurn_andSafetyRefusalBlocksFallback() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")

        val deltas = StringBuilder()
        val streamTransport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                streamLineListener?.invoke("""data: {"candidates":[{"content":{"parts":[{"text":"Hel"}]}}]}""")
                streamLineListener?.invoke("""data: {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"lo"}]}}]}""")
                return AdapterHttpResponse(200, "")
            }
        }
        val streamOut = CentralAiOrchestrator.executeStream(
            context = context,
            correlationId = "stream-1",
            prompt = "Hi",
            transport = streamTransport
        ) { deltas.append(it) }
        assertTrue(streamOut is AiRouteOutcome.Success)
        assertEquals("Hello", deltas.toString())

        val toolOut = CentralAiOrchestrator.executeToolTurn(
            context = context,
            correlationId = "tool-1",
            messages = listOf(AiUnifiedMessage("user", "Check battery")),
            tools = listOf(AiUnifiedToolDef("get_battery", "Returns device battery level")),
            transport = object : AiHttpTransport {
                override fun execute(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    jsonBody: String?,
                    timeoutMs: Int,
                    streamLineListener: ((String) -> Unit)?
                ): AdapterHttpResponse {
                    assertTrue(jsonBody.orEmpty().contains("get_battery"))
                    return AdapterHttpResponse(
                        200,
                        """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"battery ok"}]}}]}"""
                    )
                }
            }
        )
        assertTrue(toolOut is AiRouteOutcome.Success)

        var safetyCalls = 0
        val safetyTransport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                safetyCalls++
                return AdapterHttpResponse(400, """{"error":{"message":"Blocked by safety policy filter"}}""")
            }
        }
        val safetyOut = CentralAiOrchestrator.executeText(
            context = context,
            correlationId = "safety-block-1",
            prompt = "blocked",
            transport = safetyTransport
        )
        assertTrue(safetyOut is AiRouteOutcome.BlockedBySafetyOrRequest)
        assertEquals(AiFailureCategory.CONTENT_SAFETY_REFUSAL, (safetyOut as AiRouteOutcome.BlockedBySafetyOrRequest).category)
        assertEquals(1, safetyCalls)
        assertEquals(1L, CentralAiOrchestrator.status.value.totalBlockedBySafety)
    }

    @Test
    fun nonIdempotentUncertainFailure_returnsReconcileRequired() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")

        var calls = 0
        val timeoutTransport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                calls++
                throw SocketTimeoutException("read timed out")
            }
        }

        val outcome = CentralAiOrchestrator.executeStructuredJson(
            context = context,
            correlationId = "planner-non-idem-1",
            prompt = "tap confirm",
            endpointKind = "computer_use_planner",
            isIdempotent = false,
            transport = timeoutTransport
        )
        assertTrue(outcome is AiRouteOutcome.ReconcileRequired)
        assertEquals(1, calls)
        assertEquals(1L, CentralAiOrchestrator.status.value.totalReconcileRequired)
    }

    @Test
    fun embeddings_honestUnsupportedWhenNoEmbeddingProvider_andWorksWithGeminiOrOpenAi() = runBlocking {
        // Only Claude configured (no EMBEDDINGS capability)
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")
        val unsupported = CentralAiOrchestrator.executeEmbeddings(
            context = context,
            request = AiEmbeddingRequest("emb-none", "hello")
        )
        assertTrue(unsupported is AiEmbeddingResult.Unsupported)

        // Add Gemini embedding-capable credential
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        val embTransport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                assertTrue(url.contains("embedContent"))
                return AdapterHttpResponse(200, """{"embedding":{"values":[0.1,0.2,0.3]}}""")
            }
        }
        val ok = CentralAiOrchestrator.executeEmbeddings(
            context = context,
            request = AiEmbeddingRequest("emb-gemini", "hello"),
            transport = embTransport
        )
        assertTrue(ok is AiEmbeddingResult.Success)
        val vec = (ok as AiEmbeddingResult.Success).values
        assertEquals(3, vec.size)
        assertEquals(0.2f, vec[1], 0.0001f)
    }

    @Test
    fun resolveLiveSession_excludesTextOnlyProvidersAndRecordsReconnectEvent() {
        AiProviderRegistry.addCredential(context, BUILTIN_DEEPSEEK_ID, rawSecret = deepseekSecret(1), label = "D1")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, rawSecret = claudeSecret(1), label = "C1")
        assertNull(CentralAiOrchestrator.resolveLiveSession(context))

        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        val candidate = CentralAiOrchestrator.resolveLiveSession(
            context = context,
            reason = "HTTP 429 on Live socket",
            failureStatusCode = 429
        )
        assertNotNull(candidate)
        assertEquals(BUILTIN_GEMINI_ID, candidate!!.provider.id)
        val diag = AiProviderRegistry.snapshot.value.recentDiagnostics.firstOrNull { it.outcome == "live_reconnect" }
        assertNotNull(diag)
        assertTrue(diag!!.reason.contains("Socket reconnect required"))
        assertFalse(diag.reason.contains(geminiSecret(1)))
    }

    @Test
    fun boundedConcurrency_andCancellationSafety() = runBlocking {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, rawSecret = geminiSecret(1), label = "G1")
        val activePeak = AtomicInteger(0)
        val activeNow = AtomicInteger(0)
        val slowTransport = object : AiHttpTransport {
            override fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?,
                timeoutMs: Int,
                streamLineListener: ((String) -> Unit)?
            ): AdapterHttpResponse {
                val cur = activeNow.incrementAndGet()
                activePeak.updateAndGet { maxOf(it, cur) }
                try {
                    Thread.sleep(60L)
                } finally {
                    activeNow.decrementAndGet()
                }
                return AdapterHttpResponse(200, """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"ok"}]}}]}""")
            }
        }

        val jobs = (1..12).map { i ->
            async {
                CentralAiOrchestrator.executeText(
                    context = context,
                    correlationId = "conc-$i",
                    prompt = "ping $i",
                    transport = slowTransport
                )
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it is AiRouteOutcome.Success })
        assertTrue("Expected bounded concurrency <= ${CentralAiOrchestrator.MAX_CONCURRENCY}, got ${activePeak.get()}",
            activePeak.get() <= CentralAiOrchestrator.MAX_CONCURRENCY)
        assertEquals(0, CentralAiOrchestrator.status.value.inFlightCount)

        // Cooperative cancellation check
        var caughtCancel = false
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val cancelJob = launch {
            try {
                started.complete(Unit)
                delay(200)
                CentralAiOrchestrator.executeText(
                    context = context,
                    correlationId = "cancel-1",
                    prompt = "cancel me",
                    transport = slowTransport
                )
            } catch (_: CancellationException) {
                caughtCancel = true
                throw CancellationException()
            }
        }
        started.await()
        cancelJob.cancelAndJoin()
        assertTrue(caughtCancel)
        assertEquals(0, CentralAiOrchestrator.status.value.inFlightCount)
    }

    @Test
    fun buildConfig_screenControlRemainsFalse() {
        assertFalse(BuildConfig.ENABLE_SCREEN_CONTROL)
    }
}
