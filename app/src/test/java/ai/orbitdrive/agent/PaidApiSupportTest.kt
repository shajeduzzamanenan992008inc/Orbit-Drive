package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.PaidApiCatalog
import ai.orbitdrive.agent.brain.PaidApiClient
import ai.orbitdrive.agent.brain.PaidApiResult
import ai.orbitdrive.agent.brain.PaidCapabilityId
import ai.orbitdrive.agent.brain.PaidCapabilityStatus
import ai.orbitdrive.agent.computeruse.AnnotationKind
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.OverlayAnnotationBridge
import ai.orbitdrive.agent.computeruse.OverlayVisualSettings
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.VisualAnnotationSpec
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.MemoryStore
import ai.orbitdrive.agent.core.PaidApiTierMode
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.service.McpState
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PaidApiSupportTest {

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        AgentPrefs.clearPaidGeminiApiKey(ctx)
        AgentPrefs.setDedicatedGeminiApiKey(ctx, "")
        AgentPrefs.setBrainApiKey(ctx, "")
        AgentPrefs.setPaidApiTierMode(ctx, PaidApiTierMode.AUTO_PAID_WHEN_CONFIGURED)
    }

    @Test
    fun keyFormatValidationAcceptsGoogleKeysAndRejectsGarbage() {
        // Build the fake key at runtime so secret scanning does not flag this test fixture.
        val fakeKey = "AIza" + "SyFakeExampleKeyForUnitTesting12345"
        assertTrue(PaidApiClient.isValidPaidKeyFormat(fakeKey))
        assertTrue(PaidApiClient.isValidPaidKeyFormat("  AQ.AbCdEfGhIjKlMnOpQrStUvWxYz1234  "))
        assertFalse(PaidApiClient.isValidPaidKeyFormat(""))
        assertFalse(PaidApiClient.isValidPaidKeyFormat("AIzaShort"))
        assertFalse(PaidApiClient.isValidPaidKeyFormat("sk-not-a-google-key-1234567890"))
    }

    @Test
    fun keyRoutingRespectsTierModeAndPreservesPaidKeyOnMemoryReset() {
        val ctx = RuntimeEnvironment.getApplication()
        val freeKey = "AIzaSyFreeTierExampleKeyForTesting123456"
        val paidKey = "AIzaSyPaidTierExampleKeyForTesting654321"
        AgentPrefs.setDedicatedGeminiApiKey(ctx, freeKey)

        // Without paid key: free feature uses free slot, paid feature reports none
        val freeRes = AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = false)
        assertEquals(freeKey, freeRes.apiKey)
        assertFalse(freeRes.isPaidSlot)
        val paidMissing = AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = true)
        assertEquals("", paidMissing.apiKey)
        assertEquals("none", paidMissing.source)

        // With paid key + AUTO mode: paid feature uses paid slot, free feature uses free slot
        AgentPrefs.setPaidGeminiApiKey(ctx, paidKey)
        assertEquals(paidKey, AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = true).apiKey)
        assertTrue(AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = true).isPaidSlot)
        assertEquals(freeKey, AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = false).apiKey)

        // PREFER_PAID routes free-capable calls through paid slot too
        AgentPrefs.setPaidApiTierMode(ctx, PaidApiTierMode.PREFER_PAID)
        val preferPaidRes = AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = false)
        assertEquals(paidKey, preferPaidRes.apiKey)
        assertTrue(preferPaidRes.isPaidSlot)

        // FREE_ONLY blocks paid-only features even when a paid key is stored
        AgentPrefs.setPaidApiTierMode(ctx, PaidApiTierMode.FREE_ONLY)
        val blocked = AgentPrefs.resolveGeminiKeyForCapability(ctx, requiresPaid = true)
        assertEquals("", blocked.apiKey)
        assertEquals("blocked_by_free_only", blocked.source)

        // Resetting personal memory must NEVER wipe the paid API key or tier mode
        MemoryStore.resetAllPersonalData(ctx)
        assertEquals(paidKey, AgentPrefs.getPaidGeminiApiKey(ctx))
        assertEquals(PaidApiTierMode.FREE_ONLY, AgentPrefs.getPaidApiTierMode(ctx))
    }

    @Test
    fun catalogEvaluatesHonestlyAcrossStatesAndWebRtcPlatformFlag() {
        val noKeys = PaidApiCatalog.evaluate(PaidApiTierMode.AUTO_PAID_WHEN_CONFIGURED, hasPaidKey = false, hasFreeKey = false)
        assertEquals(
            PaidCapabilityStatus.NEEDS_PAID_KEY,
            noKeys.first { it.capability == PaidCapabilityId.DEEP_RESEARCH }.status
        )
        assertEquals(
            PaidCapabilityStatus.UNSUPPORTED_PLATFORM,
            noKeys.first { it.capability == PaidCapabilityId.PLAYABLE_WORLD }.status
        )

        val paidActive = PaidApiCatalog.evaluate(PaidApiTierMode.AUTO_PAID_WHEN_CONFIGURED, hasPaidKey = true, hasFreeKey = true)
        assertEquals(
            PaidCapabilityStatus.READY_PAID,
            paidActive.first { it.capability == PaidCapabilityId.DEEP_RESEARCH }.status
        )
        assertEquals(
            PaidCapabilityStatus.READY_PAID,
            paidActive.first { it.capability == PaidCapabilityId.VIDEO_GEN }.status
        )
        assertEquals(
            PaidCapabilityStatus.READY_FREE_FALLBACK,
            paidActive.first { it.capability == PaidCapabilityId.SEARCH_GROUNDING }.status
        )
        assertEquals(
            PaidCapabilityStatus.UNSUPPORTED_PLATFORM,
            paidActive.first { it.capability == PaidCapabilityId.PLAYABLE_WORLD }.status
        )
    }

    @Test
    fun executeJsonPostReturnsNeedsPaidKeyWhenNoPaidKeyConfigured() {
        val ctx = RuntimeEnvironment.getApplication()
        val body = PaidApiClient.buildInteractionRequest("deep-research-preview-04-2026", "Compare Android phones")
        val res = PaidApiClient.executeJsonPost(ctx, "interactions", body, PaidCapabilityId.DEEP_RESEARCH)
        assertTrue(res is PaidApiResult.NeedsPaidKey)
    }

    @Test
    fun requestBuildersGenerateExpectedRealPayloadsAndCosineSimilarity() {
        val grounded = PaidApiClient.buildGenerateContentRequest(
            prompt = "Best cafes near Dhaka",
            enableGoogleSearch = true,
            enableGoogleMaps = true,
            inlineMimeType = "application/pdf",
            inlineBase64 = "JVBERi0x"
        )
        assertEquals(2, grounded["tools"]!!.jsonArray.size)
        assertEquals(
            "application/pdf",
            grounded["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["inlineData"]!!.jsonObject["mimeType"]!!.jsonPrimitive.content
        )

        val video = PaidApiClient.buildInteractionRequest(
            model = "gemini-omni-1.2-flash",
            prompt = "Ocean waves at sunset",
            aspectRatio = "9:16"
        )
        assertEquals("9:16", video["generation_config"]!!.jsonObject["aspect_ratio"]!!.jsonPrimitive.content)

        val music = PaidApiClient.buildMusicRequest(prompt = "Warm lo-fi guitar loop", model = "lyria-3-clip-preview")
        assertEquals("lyria-3-clip-preview", music["model"]!!.jsonPrimitive.content)

        val decision = PaidApiClient.buildDecisionRequest("Is this safe to tap?", listOf("yes", "no"))
        assertEquals("gemini-decision-2", decision["model"]!!.jsonPrimitive.content)

        val embedding = PaidApiClient.buildEmbeddingRequest("Orbit-Drive memory search")
        assertEquals("models/gemini-embedding-2", embedding["model"]!!.jsonPrimitive.content)

        // Cosine similarity sanity checks
        assertEquals(1.0f, PaidApiClient.cosineSimilarity(floatArrayOf(1f, 2f, 3f), floatArrayOf(2f, 4f, 6f)), 0.0001f)
        assertEquals(0.0f, PaidApiClient.cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 0.0001f)
        assertEquals(-1.0f, PaidApiClient.cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(-1f, 0f)), 0.0001f)
        assertEquals(0.0f, PaidApiClient.cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f)), 0.0001f)
    }

    @Test
    fun dailyPaidRequestGuardrailClampsBlocksRollsOverAndResets() {
        val ctx = RuntimeEnvironment.getApplication()
        AgentPrefs.setPaidDailyLimit(ctx, 50)
        AgentPrefs.resetPaidUsageToday(ctx, "2026-12-29")
        assertEquals(50, AgentPrefs.getPaidDailyLimit(ctx))
        assertEquals(0, AgentPrefs.getPaidUsageToday(ctx, "2026-12-29"))
        assertTrue(AgentPrefs.canMakePaidRequest(ctx, "2026-12-29"))

        // Clamping range 1..500
        AgentPrefs.setPaidDailyLimit(ctx, 0)
        assertEquals(1, AgentPrefs.getPaidDailyLimit(ctx))
        AgentPrefs.setPaidDailyLimit(ctx, 9999)
        assertEquals(500, AgentPrefs.getPaidDailyLimit(ctx))

        // Block at limit and reset on next day rollover
        AgentPrefs.setPaidDailyLimit(ctx, 2)
        assertEquals(1, AgentPrefs.recordPaidRequestUsage(ctx, "2026-12-29"))
        assertTrue(AgentPrefs.canMakePaidRequest(ctx, "2026-12-29"))
        assertEquals(2, AgentPrefs.recordPaidRequestUsage(ctx, "2026-12-29"))
        assertFalse(AgentPrefs.canMakePaidRequest(ctx, "2026-12-29"))

        // Next day automatically reads 0 and allows requests again
        assertEquals(0, AgentPrefs.getPaidUsageToday(ctx, "2026-12-30"))
        assertTrue(AgentPrefs.canMakePaidRequest(ctx, "2026-12-30"))

        // Manual reset clears current day
        AgentPrefs.resetPaidUsageToday(ctx, "2026-12-29")
        assertEquals(0, AgentPrefs.getPaidUsageToday(ctx, "2026-12-29"))
        assertTrue(AgentPrefs.canMakePaidRequest(ctx, "2026-12-29"))
    }

    @Test
    fun parseEmbeddingValuesAndExtractReadableTextHandleExpectedAndMalformedShapes() {
        val embJson = """{"embedding":{"values":[0.25,-0.5,1.0]}}"""
        val vec = PaidApiClient.parseEmbeddingValues(embJson)
        assertNotNull(vec)
        assertEquals(3, vec!!.size)
        assertEquals(0.25f, vec[0], 0.0001f)
        assertEquals(-0.5f, vec[1], 0.0001f)
        assertEquals(1.0f, vec[2], 0.0001f)
        assertNull(PaidApiClient.parseEmbeddingValues("not-json"))
        assertNull(PaidApiClient.parseEmbeddingValues("""{"other":[]}"""))

        val genJson = """{"candidates":[{"content":{"parts":[{"text":"Line one"},{"text":"Line two"}]}}]}"""
        assertEquals("Line one\nLine two", PaidApiClient.extractReadableText(genJson))
        assertEquals("Deep summary", PaidApiClient.extractReadableText("""{"output_text":"Deep summary"}"""))
        assertEquals("yes", PaidApiClient.extractReadableText("""{"decision":"yes"}"""))
        assertEquals("raw plain text", PaidApiClient.extractReadableText("raw plain text"))
    }

    @Test
    fun overlayAnnotationBridgeForwardsIndependentVisualSettingsToHighlight() {
        ExecutionControlGate.resetForTest()
        val now = System.currentTimeMillis()
        val obs = ScreenObservation(
            packageName = "com.example.app",
            screenTitle = "Home",
            windowId = 7,
            timestampMs = now,
            epochId = 1L,
            source = ObservationSource.ACCESSIBILITY_TREE,
            elements = emptyList(),
            visibleTexts = listOf("Search"),
            interactiveCount = 1,
            loadingDetected = false,
            dialogDetected = false,
            permissionDialogDetected = false,
            fingerprintFnv1a = 42L,
            confidence = 0.9f,
            isProtected = false,
            displayRotation = 0
        )
        val spec = VisualAnnotationSpec(
            kind = AnnotationKind.RECT,
            bounds = IntRect(10, 20, 210, 120),
            text = "Tap Search",
            stepNumber = 1,
            observationFingerprint = 42L,
            createdAtMs = now,
            displayRotation = 0,
            autoExpireMs = 5_000L
        )
        val settings = OverlayVisualSettings(
            accentColorHex = "#34D399",
            textColorHex = "#FDE68A",
            backgroundColorHex = "#1E293B",
            alpha = 0.72f,
            strokeColorHex = "#F87171",
            strokeWidthDp = 6.5f,
            highlightStyle = "ring",
            annotationsVisible = true,
            textScale = 1.2f,
            animationsEnabled = false
        )

        val published = OverlayAnnotationBridge.publish(spec, obs, settings)
        assertTrue(published)
        val hl = McpState.highlight.value
        assertNotNull(hl)
        assertEquals("#FDE68A", hl!!.textColorHex)
        assertEquals("#1E293B", hl.backgroundColorHex)
        assertEquals(0.72f, hl.alpha, 0.001f)
        assertEquals("#F87171", hl.strokeColorHex)
        assertEquals(6.5f, hl.strokeWidthDp, 0.001f)
        OverlayAnnotationBridge.clear()
        assertNull(McpState.highlight.value)
    }
}
