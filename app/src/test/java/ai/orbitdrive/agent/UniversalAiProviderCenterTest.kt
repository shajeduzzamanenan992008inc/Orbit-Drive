package ai.orbitdrive.agent

import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyExecutionGuard
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.core.SecurePreferences
import ai.orbitdrive.agent.providers.AdapterHttpResponse
import ai.orbitdrive.agent.providers.AiAuthMethod
import ai.orbitdrive.agent.providers.AiCapability
import ai.orbitdrive.agent.providers.AiCredentialHealthState
import ai.orbitdrive.agent.providers.AiCredentialVault
import ai.orbitdrive.agent.providers.AiEndpointValidator
import ai.orbitdrive.agent.providers.AiFailureCategory
import ai.orbitdrive.agent.providers.AiFailureClassifier
import ai.orbitdrive.agent.providers.AiHttpTransport
import ai.orbitdrive.agent.providers.AiKeyRotationStrategy
import ai.orbitdrive.agent.providers.AiProtocolType
import ai.orbitdrive.agent.providers.AiProviderMutationResult
import ai.orbitdrive.agent.providers.AiProviderRegistry
import ai.orbitdrive.agent.providers.AiRouteOutcome
import ai.orbitdrive.agent.providers.AiRoutingStrategy
import ai.orbitdrive.agent.providers.AiUnifiedMessage
import ai.orbitdrive.agent.providers.AiUnifiedRequest
import ai.orbitdrive.agent.providers.AiUnifiedToolDef
import ai.orbitdrive.agent.providers.AnthropicClaudeProviderAdapter
import ai.orbitdrive.agent.providers.BUILTIN_CLAUDE_ID
import ai.orbitdrive.agent.providers.BUILTIN_DEEPSEEK_ID
import ai.orbitdrive.agent.providers.BUILTIN_GEMINI_ID
import ai.orbitdrive.agent.providers.BUILTIN_OPENAI_ID
import ai.orbitdrive.agent.providers.CrossProviderFallbackRouter
import ai.orbitdrive.agent.providers.CustomHttpJsonProviderAdapter
import ai.orbitdrive.agent.providers.GeminiProviderAdapter
import ai.orbitdrive.agent.providers.OpenAiCompatibleProviderAdapter
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.net.SocketTimeoutException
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
class UniversalAiProviderCenterTest {

    private lateinit var context: Context
    private val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private lateinit var securePrefs: SecurePreferences
    private lateinit var testVault: AiCredentialVault

    private fun geminiSecret(n: Int) = "AIzaSyCenterTestKey${n.toString().padStart(4, '0')}AbCdEfGhIjKl"
    private fun claudeSecret(n: Int) = "sk-ant-api03-test${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun deepseekSecret(n: Int) = "sk-deepseek-test${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"
    private fun openAiSecret(n: Int) = "sk-proj-openai${n.toString().padStart(4, '0')}ABCDEFGHIJKLMN"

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
    }

    @After
    fun tearDown() {
        AiProviderRegistry.resetForTest()
        GeminiKeyExecutionGuard.resetForTest()
        context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiCredentialVault.META_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun seedsBuiltInProvidersAndSupportsUnlimitedCredentialsEncryptedAtRest() {
        AiProviderRegistry.ensureLoaded(context)
        val ids = AiProviderRegistry.snapshot.value.providers.map { it.id }.toSet()
        assertTrue(ids.containsAll(setOf(BUILTIN_GEMINI_ID, BUILTIN_CLAUDE_ID, BUILTIN_DEEPSEEK_ID, BUILTIN_OPENAI_ID)))

        // Register 120 credentials under Claude with no artificial limit
        for (i in 1..120) {
            val res = AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(i), label = "Claude-$i", priority = i)
            assertTrue("Expected Claude key #$i saved", res is AiProviderMutationResult.Success)
        }
        assertEquals(120, AiProviderRegistry.snapshot.value.credentialsFor(BUILTIN_CLAUDE_ID).size)

        // Verify AES-GCM enc1: encryption and zero secret leakage in metadata or toString()
        val firstCred = AiProviderRegistry.snapshot.value.credentialsFor(BUILTIN_CLAUDE_ID).first()
        val agentSp = context.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        val cipher = agentSp.getString(AiCredentialVault.secretEntryName(firstCred.id), "").orEmpty()
        assertTrue(cipher.startsWith("enc1:"))
        assertFalse(cipher.contains(claudeSecret(1)))

        val metaJson = context.getSharedPreferences(AiCredentialVault.META_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(AiCredentialVault.KEY_META_JSON, "").orEmpty()
        assertFalse(metaJson.contains(claudeSecret(1)))

        val resolved = AiProviderRegistry.resolveCredential(context, BUILTIN_CLAUDE_ID, preferredCredentialId = firstCred.id, advanceRotation = false)
        assertNotNull(resolved)
        assertFalse(resolved.toString().contains(claudeSecret(1)))

        // Deleting wipes encrypted ciphertext
        assertTrue(AiProviderRegistry.removeCredential(context, firstCred.id))
        assertEquals("", agentSp.getString(AiCredentialVault.secretEntryName(firstCred.id), ""))
    }

    @Test
    fun crossProviderFallbackChainGeminiToClaudeToDeepSeekToOpenAiWorks() {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1), label = "G1")
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(1), label = "C1")
        AiProviderRegistry.addCredential(context, BUILTIN_DEEPSEEK_ID, deepseekSecret(1), label = "D1")
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, openAiSecret(1), label = "O1")
        AiProviderRegistry.setPrimaryProvider(context, BUILTIN_GEMINI_ID)

        val calledHosts = mutableListOf<String>()
        val transport = AiHttpTransport { _, url, _, _, _, _ ->
            calledHosts.add(url)
            when {
                url.contains("generativelanguage") -> AdapterHttpResponse(429, """{"error":{"message":"Quota exceeded"}}""", "60")
                url.contains("anthropic") -> AdapterHttpResponse(503, """{"error":{"message":"Overloaded"}}""")
                url.contains("deepseek") -> AdapterHttpResponse(401, """{"error":{"message":"invalid_api_key"}}""")
                url.contains("openai") -> AdapterHttpResponse(200, """{"choices":[{"message":{"content":"hello from openai"},"finish_reason":"stop"}]}""", latencyMs = 110L)
                else -> AdapterHttpResponse(500, "unexpected")
            }
        }

        val outcome = CrossProviderFallbackRouter.execute(
            context = context,
            request = AiUnifiedRequest(
                correlationId = "chain-1",
                systemPrompt = "Be concise",
                messages = listOf(AiUnifiedMessage("user", "Say hi"))
            ),
            transport = transport
        )

        assertTrue(outcome is AiRouteOutcome.Success)
        val ok = outcome as AiRouteOutcome.Success
        assertEquals(BUILTIN_OPENAI_ID, ok.providerId)
        assertEquals(BUILTIN_GEMINI_ID, ok.switchedFromProviderId)
        assertEquals("hello from openai", ok.value.text)
        assertEquals(4, calledHosts.size)
        // Primary provider must NEVER be silently mutated
        assertEquals(BUILTIN_GEMINI_ID, AiProviderRegistry.snapshot.value.settings.primaryProviderId)
        assertTrue(AiProviderRegistry.snapshot.value.recentDiagnostics.isNotEmpty())
    }

    @Test
    fun sameProviderKeyRotationAndSharedProjectQuotaNonSpinningWork() {
        val now = 1_700_000_000_000L
        val g1 = (AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1), label = "G-Shared-1", projectScope = "proj-x", priority = 0, nowMs = now) as AiProviderMutationResult.Success).credentialId
        val g2 = (AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(2), label = "G-Shared-2", projectScope = "proj-x", priority = 1, nowMs = now) as AiProviderMutationResult.Success).credentialId
        val g3 = (AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(3), label = "G-Indep", projectScope = "proj-y", priority = 2, nowMs = now) as AiProviderMutationResult.Success).credentialId

        assertTrue(AiProviderRegistry.snapshot.value.sharedQuotaWarnings[BUILTIN_GEMINI_ID].orEmpty().contains("proj-x"))

        // Round-robin rotates across eligible keys on normal requests
        AiProviderRegistry.updateSettings(context) { it.copy(keyRotationStrategy = AiKeyRotationStrategy.ROUND_ROBIN) }
        val picks = (1..4).map { AiProviderRegistry.resolveCredential(context, BUILTIN_GEMINI_ID, nowMs = now)?.id }
        assertEquals(listOf(g1, g2, g3, g1), picks)

        // Project-level quota error on g1 propagates to sibling g2 (proj-x) so router does NOT spin on g2
        AiProviderRegistry.recordHttpFailure(
            context, BUILTIN_GEMINI_ID, g1, 429,
            """{"error":{"message":"Quota exceeded PerProjectPerModel on projects/proj-x"}}""",
            retryAfterHeader = "60", nowMs = now
        )
        val snap = AiProviderRegistry.snapshot.value
        assertEquals(AiCredentialHealthState.QUOTA_SHARED, snap.credentials.first { it.id == g2 }.healthState)
        assertEquals(g3, AiProviderRegistry.resolveCredential(context, BUILTIN_GEMINI_ID, nowMs = now + 5_000L)?.id)
    }

    @Test
    fun respectsFallbackEligibilityAndDisabledProviders() {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_OPENAI_ID, openAiSecret(1))
        // Disable Claude from fallback participation while keeping its credential intact
        AiProviderRegistry.updateProvider(context, BUILTIN_CLAUDE_ID, fallbackEligible = false)

        val candidates = AiProviderRegistry.selectCandidateProviders(context, setOf(AiCapability.TEXT_GENERATION)).map { it.id }
        assertFalse(candidates.contains(BUILTIN_CLAUDE_ID))
        assertEquals(listOf(BUILTIN_GEMINI_ID, BUILTIN_OPENAI_ID), candidates)
        assertEquals(1, AiProviderRegistry.snapshot.value.credentialsFor(BUILTIN_CLAUDE_ID).size)
    }

    @Test
    fun classifiesAll16FailureCategoriesAndBlocksSafetyRefusalBypass() {
        val secret = claudeSecret(99)
        assertEquals(AiFailureCategory.RATE_LIMIT_429, AiFailureClassifier.classifyHttpFailure(429, "slow down").category)
        assertEquals(AiFailureCategory.PROVIDER_QUOTA_EXHAUSTED, AiFailureClassifier.classifyHttpFailure(429, "exceeded your current quota").category)
        assertEquals(AiFailureCategory.PROJECT_QUOTA_EXHAUSTED, AiFailureClassifier.classifyHttpFailure(429, "PerProjectPerModel projects/my-proj").category)
        assertEquals(AiFailureCategory.INVALID_API_KEY, AiFailureClassifier.classifyHttpFailure(401, "invalid_api_key").category)
        assertEquals(AiFailureCategory.REVOKED_CREDENTIAL, AiFailureClassifier.classifyHttpFailure(401, "API_KEY_REVOKED").category)
        assertEquals(AiFailureCategory.AUTH_401, AiFailureClassifier.classifyHttpFailure(401, "unauthorized").category)
        assertEquals(AiFailureCategory.PERMISSION_403, AiFailureClassifier.classifyHttpFailure(403, "forbidden").category)
        assertEquals(AiFailureCategory.BILLING_SUSPENDED, AiFailureClassifier.classifyHttpFailure(402, "insufficient balance").category)
        assertEquals(AiFailureCategory.SERVER_5XX, AiFailureClassifier.classifyHttpFailure(502, "bad gateway").category)
        assertEquals(AiFailureCategory.TIMEOUT, AiFailureClassifier.classifyException(SocketTimeoutException("timeout")).category)
        assertEquals(AiFailureCategory.NETWORK_FAILURE, AiFailureClassifier.classifyException(IOException("offline")).category)
        assertEquals(AiFailureCategory.UNSUPPORTED_MODEL, AiFailureClassifier.classifyHttpFailure(404, "model_not_found").category)
        assertEquals(AiFailureCategory.UNSUPPORTED_CAPABILITY, AiFailureClassifier.classifyHttpFailure(400, "does not support vision").category)
        assertEquals(AiFailureCategory.MALFORMED_REQUEST, AiFailureClassifier.classifyHttpFailure(400, "invalid JSON field").category)
        assertEquals(AiFailureCategory.CONTEXT_WINDOW_LIMIT, AiFailureClassifier.classifyHttpFailure(400, "context_length_exceeded").category)

        val safety = AiFailureClassifier.classifyHttpFailure(400, "content_policy violation: $secret", knownSecrets = listOf(secret))
        assertEquals(AiFailureCategory.CONTENT_SAFETY_REFUSAL, safety.category)
        assertFalse(safety.allowCrossProviderFallback)
        assertFalse(safety.allowKeyRotation)
        assertFalse(safety.safeSummary.contains(secret))

        // Router MUST block safety refusal without forwarding to backup provider
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(1))
        var calls = 0
        val blocked = CrossProviderFallbackRouter.execute(
            context = context,
            request = AiUnifiedRequest("safe-1", messages = listOf(AiUnifiedMessage("user", "blocked prompt"))),
            transport = AiHttpTransport { _, _, _, _, _, _ ->
                calls++
                AdapterHttpResponse(400, """{"error":{"message":"content_policy refusal"}}""")
            }
        )
        assertTrue(blocked is AiRouteOutcome.BlockedBySafetyOrRequest)
        assertEquals("Safety refusal must NEVER fall back to another provider", 1, calls)
    }

    @Test
    fun capabilityMatchingAndLiveAudioGateExcludeIncompatibleProviders() {
        AiProviderRegistry.addCredential(context, BUILTIN_DEEPSEEK_ID, deepseekSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1))

        // DeepSeek does not support Vision — must be excluded
        val visionProviders = AiProviderRegistry.selectCandidateProviders(
            context, setOf(AiCapability.IMAGE_UNDERSTANDING)
        ).map { it.id }
        assertFalse(visionProviders.contains(BUILTIN_DEEPSEEK_ID))
        assertTrue(visionProviders.containsAll(setOf(BUILTIN_GEMINI_ID, BUILTIN_CLAUDE_ID)))

        // Only Gemini advertises LIVE_BIDIRECTIONAL_AUDIO
        val live = CrossProviderFallbackRouter.resolveLiveSessionCandidate(context)
        assertNotNull(live)
        assertEquals(BUILTIN_GEMINI_ID, live!!.provider.id)
        AiProviderRegistry.updateProvider(context, BUILTIN_GEMINI_ID, enabled = false)
        assertNull("Text-only providers must NEVER serve live bidirectional audio", CrossProviderFallbackRouter.resolveLiveSessionCandidate(context))
    }

    @Test
    fun contextTransformationAndStreamingSseParsingWorkForAllProtocols() {
        AiProviderRegistry.ensureLoaded(context)
        val snap = AiProviderRegistry.snapshot.value
        val req = AiUnifiedRequest(
            correlationId = "fmt-1",
            systemPrompt = "SYS_PROMPT",
            messages = listOf(AiUnifiedMessage("user", "Hello")),
            tools = listOf(AiUnifiedToolDef("get_time", "Get current time"))
        )

        val geminiBody = GeminiProviderAdapter.buildRequestBody(snap.providerById(BUILTIN_GEMINI_ID)!!, req, streaming = false)
        assertTrue(geminiBody.contains("systemInstruction") && geminiBody.contains("functionDeclarations"))
        assertEquals("Hi!" to "STOP", GeminiProviderAdapter.parseStreamDelta("""data: {"candidates":[{"content":{"parts":[{"text":"Hi!"}]},"finishReason":"STOP"}]}"""))

        val claudeBody = AnthropicClaudeProviderAdapter.buildRequestBody(snap.providerById(BUILTIN_CLAUDE_ID)!!, req, streaming = true)
        assertTrue(claudeBody.contains("\"system\":\"SYS_PROMPT\"") && claudeBody.contains("\"input_schema\""))
        assertEquals("Hello" to null, AnthropicClaudeProviderAdapter.parseStreamDelta("""data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Hello"}}"""))

        val openAiBody = OpenAiCompatibleProviderAdapter.buildRequestBody(snap.providerById(BUILTIN_OPENAI_ID)!!, req, streaming = true)
        assertTrue(openAiBody.contains("\"role\":\"system\"") && openAiBody.contains("\"function\""))
        assertEquals("World" to "stop", OpenAiCompatibleProviderAdapter.parseStreamDelta("""data: {"choices":[{"delta":{"content":"World"},"finish_reason":"stop"}]}"""))

        // Custom non-OpenAI JSON protocol
        val customRes = AiProviderRegistry.registerCustomProvider(
            context = context,
            displayName = "Custom JSON",
            baseUrl = "https://example.org/infer",
            protocolType = AiProtocolType.CUSTOM_HTTP_JSON,
            authMethod = AiAuthMethod.CUSTOM_HEADER,
            customAuthHeaderName = "X-Custom-Token",
            customResponseTextPath = "result.output",
            defaultModel = "my-model-v1",
            capabilities = setOf(AiCapability.TEXT_GENERATION)
        ) as AiProviderMutationResult.Success
        val customCfg = AiProviderRegistry.snapshot.value.providerById(customRes.providerId)!!
        assertEquals("custom-answer" to "stop", CustomHttpJsonProviderAdapter.parseNonStreamResponse(customCfg, """{"result":{"output":"custom-answer"}}"""))
    }

    @Test
    fun customProviderEndpointValidatorBlocksUnsafeUrlsAndAllowsLoopback() {
        assertTrue(AiEndpointValidator.validateBaseUrl("https://api.together.xyz/v1").valid)
        assertTrue(AiEndpointValidator.validateBaseUrl("http://127.0.0.1:11434/v1").valid)
        assertTrue(AiEndpointValidator.validateBaseUrl("http://localhost:8080/v1").valid)
        assertFalse(AiEndpointValidator.validateBaseUrl("http://remote-server.example.com/v1").valid)
        assertFalse(AiEndpointValidator.validateBaseUrl("file:///etc/passwd").valid)
        assertFalse(AiEndpointValidator.validateBaseUrl("https://user:pass@api.example.com/v1").valid)
        assertFalse(AiEndpointValidator.validateBaseUrl("https://169.254.169.254/latest/meta-data").valid)
        assertFalse(AiEndpointValidator.validateBaseUrl("javascript:alert(1)").valid)
    }

    @Test
    fun nonIdempotentActionsRequireReconciliationAndConcurrencyIsThreadSafe() {
        AiProviderRegistry.addCredential(context, BUILTIN_GEMINI_ID, geminiSecret(1))
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(1))

        val attempts = AtomicInteger(0)
        val first = CrossProviderFallbackRouter.execute(
            context = context,
            request = AiUnifiedRequest("tap-buy-1", messages = listOf(AiUnifiedMessage("user", "confirm")), isIdempotent = false),
            transport = AiHttpTransport { _, _, _, _, _, _ ->
                attempts.incrementAndGet()
                AdapterHttpResponse(503, "gateway timeout")
            }
        )
        assertTrue(first is AiRouteOutcome.ReconcileRequired)
        assertEquals(1, attempts.get())

        val second = CrossProviderFallbackRouter.execute(
            context = context,
            request = AiUnifiedRequest("tap-buy-1", messages = listOf(AiUnifiedMessage("user", "confirm")), isIdempotent = false),
            transport = AiHttpTransport { _, _, _, _, _, _ -> AdapterHttpResponse(200, "{}") }
        )
        assertTrue(second is AiRouteOutcome.ReconcileRequired)

        // Concurrent routing safety check
        val pool = Executors.newFixedThreadPool(6)
        val start = CountDownLatch(1)
        val done = CountDownLatch(6)
        val errors = AtomicInteger(0)
        repeat(6) { t ->
            pool.execute {
                try {
                    start.await()
                    repeat(15) { i ->
                        val out = CrossProviderFallbackRouter.execute(
                            context = context,
                            request = AiUnifiedRequest("conc-$t-$i", messages = listOf(AiUnifiedMessage("user", "hi"))),
                            transport = AiHttpTransport { _, _, _, _, _, _ ->
                                AdapterHttpResponse(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""", latencyMs = 20L)
                            }
                        )
                        if (out !is AiRouteOutcome.Success) errors.incrementAndGet()
                    }
                } catch (_: Throwable) {
                    errors.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertTrue(done.await(15, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(0, errors.get())
    }

    @Test
    fun persistsConfigurationAcrossRestartAndPreservesPlaySafeDefaults() {
        assertFalse(BuildConfig.ENABLE_SCREEN_CONTROL)
        AiProviderRegistry.addCredential(context, BUILTIN_CLAUDE_ID, claudeSecret(7), label = "Main Claude")
        AiProviderRegistry.setPrimaryProvider(context, BUILTIN_CLAUDE_ID)
        AiProviderRegistry.updateSettings(context) { it.copy(routingStrategy = AiRoutingStrategy.LATENCY_AWARE) }

        AiProviderRegistry.reload(context)
        val snap = AiProviderRegistry.snapshot.value
        assertEquals(BUILTIN_CLAUDE_ID, snap.settings.primaryProviderId)
        assertEquals(AiRoutingStrategy.LATENCY_AWARE, snap.settings.routingStrategy)
        assertEquals(1, snap.credentialsFor(BUILTIN_CLAUDE_ID).size)
        assertEquals("Main Claude", snap.credentialsFor(BUILTIN_CLAUDE_ID).first().label)
    }

    @Test
    fun secretRedactorRemovesAllProviderTokenFormats() {
        val raw = "Failed using ${claudeSecret(1)} and ${openAiSecret(2)} and ${geminiSecret(3)} with Bearer eyJhbGciOiJIUzI1NiJ9.abcdef"
        val clean = AiFailureClassifier.redactSecrets(raw)
        assertFalse(clean.contains(claudeSecret(1)))
        assertFalse(clean.contains(openAiSecret(2)))
        assertFalse(clean.contains(geminiSecret(3)))
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
    }
}
