package ai.orbitdrive.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.brain.LiveTemporalContext
import ai.orbitdrive.agent.capabilities.InstantIntentRouter
import ai.orbitdrive.agent.core.ExplicitVaultStore
import ai.orbitdrive.agent.core.OrbitDriveBrainMemoryDb
import ai.orbitdrive.agent.core.MemoryStore
import ai.orbitdrive.agent.core.VoiceLanguagePref
import ai.orbitdrive.agent.holo.HoloHudTemplate
import ai.orbitdrive.agent.holo.OrbitDriveDeepResearchEngine
import ai.orbitdrive.agent.voice.GeminiLiveWebSocketClient
import ai.orbitdrive.agent.voice.OrbitDriveLiveAudioEngine
import ai.orbitdrive.agent.voice.OrbitDriveLiveToolsDispatcher
import ai.orbitdrive.agent.voice.LiveVoiceMode
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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
class JarvisLiveCompanionTest {

    private lateinit var context: Context
    private lateinit var db: OrbitDriveBrainMemoryDb
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OrbitDriveBrainMemoryDb.resetInstanceForTest()
        MemoryStore.resetForTest(context)
        context.deleteDatabase(OrbitDriveBrainMemoryDb.DB_NAME)
        db = OrbitDriveBrainMemoryDb.getInstance(context)
    }

    @After
    fun tearDown() {
        db.clearAll()
        OrbitDriveBrainMemoryDb.resetInstanceForTest()
        MemoryStore.resetForTest(context)
    }

    @Test
    fun publicBuildsHaveNoRestrictedServicesOrPermissions() {
        if (BuildConfig.ENABLE_SCREEN_CONTROL) {
            return
        }
        val info = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS or android.content.pm.PackageManager.GET_SERVICES)
        val blocked = setOf("SYSTEM_ALERT_WINDOW", "READ_SMS", "SEND_SMS", "RECEIVE_SMS",
            "READ_CONTACTS", "CALL_PHONE", "QUERY_ALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_IMAGES", "READ_MEDIA_AUDIO", "READ_MEDIA_VIDEO", "REQUEST_INSTALL_PACKAGES")
        assertTrue(info.requestedPermissions.orEmpty().none { it.substringAfterLast('.') in blocked })
        assertTrue(info.services.orEmpty().none { it.name.substringAfterLast('.') in
            setOf("OrbitDriveAccessibilityService", "SkydiveNotificationService", "OverlayService") })
        assertEquals("Orbit-Drive", context.getString(R.string.app_name))
    }

    @Test
    fun sqliteMemoryPersistsFactsHistoryAndBuildsWarmPersonaPrompt() {
        assertTrue(db.upsertFact("family", "brother_name", "Rohan"))
        assertTrue(db.upsertFact("project", "current_project", "Skydive Jarvis Android app"))
        // Secret values must be blocked automatically
        assertFalse(db.upsertFact("secret", "my_api_key", "AIzaSyFakeKey123456789012345678901"))
        assertFalse(db.upsertFact("auth", "otp_code", "password is 1234"))

        // Verify upsert replaces cleanly
        assertTrue(db.upsertFact("project", "current_project", "Skydive Jarvis v3.5 Live Audio"))
        val hits = db.searchFacts("project")
        assertEquals(1, hits.size)
        assertEquals("Skydive Jarvis v3.5 Live Audio", hits.first().value)

        db.saveTurn("sess-1", "user", "Yaar kal raat der tak coding kar raha tha")
        db.saveTurn("sess-1", "jarvis", "Arre bhai thoda rest bhi le liya kar, coffee kam pi!")

        val prompt = db.buildCompanionSystemInstruction(
            userName = "Tosh",
            languagePreference = VoiceLanguagePref.AUTO,
            hasPhoneTools = true
        )
        assertTrue(prompt.contains("Tosh"))
        assertTrue(prompt.contains("Rohan"))
        assertTrue(prompt.contains("Skydive Jarvis v3.5 Live Audio"))
        assertTrue(prompt.contains("coding kar raha tha"))
        assertTrue(prompt.contains("Hinglish"))
        assertTrue(prompt.contains("remember_fact"))
        // Verify zero hardcoded catchphrases leaked into the prompt
        assertFalse(prompt.contains("अरे बोल भाई"))
        assertFalse(prompt.contains("टॉप पे तेरा"))
        assertFalse(prompt.contains("AIzaSyFakeKey"))
    }

    @Test
    fun liveToolsDispatcherHandlesMemoryRoundTrip() {
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val decls = dispatcher.buildGeminiToolsPayload()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
        val names = decls.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("remember_fact" in names)
        assertTrue("recall_memory" in names)
        assertTrue("forget_fact" in names)
        assertTrue("search_past_chats" in names)

        val saveRes = runBlocking {
            dispatcher.execute(
                "remember_fact",
                buildJsonObject {
                    put("category", "preference")
                    put("key", "fav_drink")
                    put("value", "Adrak wali chai")
                }
            )
        }
        assertEquals(true, saveRes["ok"]?.jsonPrimitive?.booleanOrNull)

        val recallRes = runBlocking {
            dispatcher.execute(
                "recall_memory",
                buildJsonObject { put("query", "chai") }
            )
        }
        val matches = recallRes["matches"]!!.jsonArray
        assertTrue(matches.any { it.jsonObject["value"]?.jsonPrimitive?.content == "Adrak wali chai" })

        val forgetRes = runBlocking {
            dispatcher.execute(
                "forget_fact",
                buildJsonObject { put("query", "fav_drink") }
            )
        }
        assertEquals(1, forgetRes["removed_count"]?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun gemini38LiveSetupPayloadMatchesOfficialSpec() {
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val setupStr = OrbitDriveLiveAudioEngine.buildLiveSetupJson(
            model = "gemini-3.8-live",
            systemPrompt = "Warm friend prompt",
            voiceName = "Puck",
            voiceMode = LiveVoiceMode.GEMINI_NATIVE_AUDIO,
            toolsPayload = dispatcher.buildGeminiToolsPayload()
        )
        val root = json.parseToJsonElement(setupStr).jsonObject
        val setup = root["setup"]!!.jsonObject
        assertEquals("models/gemini-3.8-live", setup["model"]!!.jsonPrimitive.content)

        val genCfg = setup["generationConfig"]!!.jsonObject
        assertEquals("AUDIO", genCfg["responseModalities"]!!.jsonArray.first().jsonPrimitive.content)
        // Must omit thinkingConfig on gemini-3.8-live to prevent WS 1007 rejection
        assertFalse(genCfg.containsKey("thinkingConfig"))

        val voiceName = genCfg["speechConfig"]!!.jsonObject["voiceConfig"]!!.jsonObject["prebuiltVoiceConfig"]!!
            .jsonObject["voiceName"]!!.jsonPrimitive.content
        assertEquals("Puck", voiceName)
        assertNotNull(setup["inputAudioTranscription"])
        assertNotNull(setup["outputAudioTranscription"])
        assertNotNull(setup["contextWindowCompression"])
        assertNotNull(setup["sessionResumption"])
        assertNotNull(setup["tools"])

        assertTrue(GeminiLiveWebSocketClient.supportsLiveWebSocket("gemini-3.8-live"))
        assertTrue(GeminiLiveWebSocketClient.supportsLiveWebSocket("gemini-3.8-live-extended-thinking"))
        assertTrue(GeminiLiveWebSocketClient.supportsLiveWebSocket("gemini-3.5-transcribe-live"))
        assertEquals("gemini-3.8-live", OrbitDriveLiveAudioEngine.LIVE_MODEL_CHAIN[0])
        assertEquals("gemini-3.8-live-extended-thinking", OrbitDriveLiveAudioEngine.LIVE_MODEL_CHAIN[1])
        assertEquals("gemini-3.5-transcribe-live", OrbitDriveLiveAudioEngine.LIVE_MODEL_CHAIN[2])
        assertEquals("Gemini 3.8 Live", OrbitDriveLiveAudioEngine.friendlyModelDisplay("gemini-3.8-live"))
        assertEquals("Gemini 3.8 Live Thinking", OrbitDriveLiveAudioEngine.friendlyModelDisplay("gemini-3.8-live-extended-thinking"))
        assertEquals("Gemini 3.5 Transcribe Live", OrbitDriveLiveAudioEngine.friendlyModelDisplay("gemini-3.5-transcribe-live"))
        assertEquals("Gemini Live Duplex 1", OrbitDriveLiveAudioEngine.friendlyModelDisplay("gemini-live-duplex-1"))
        assertEquals("Gemini Live 1", OrbitDriveLiveAudioEngine.friendlyModelDisplay("gemini-live-1"))
        assertTrue(GeminiLiveWebSocketClient.supportsLiveWebSocket("gemini-2.5-flash-native-audio-preview-12-2025"))
    }

    @Test
    fun audioChunkAndRmsHelpersWorkCleanly() {
        val pcm = ByteArray(1280)
        // Inject gentle 16-bit sine-like wave
        for (i in 0 until 640) {
            val sample = if (i % 4 < 2) 4000 else -4000
            pcm[i * 2] = (sample and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
        }
        val rms = OrbitDriveLiveAudioEngine.computeNormalizedRms(pcm, pcm.size)
        assertTrue("Expected non-zero RMS, got $rms", rms in 0.2f..0.95f)

        val pkt = OrbitDriveLiveAudioEngine.buildAudioChunkPacket(pcm, pcm.size)
        val obj = json.parseToJsonElement(pkt).jsonObject
        val audio = obj["realtimeInput"]!!.jsonObject["audio"]!!.jsonObject
        assertEquals("audio/pcm;rate=16000", audio["mimeType"]!!.jsonPrimitive.content)
        assertTrue(audio["data"]!!.jsonPrimitive.content.isNotBlank())

        val kick = OrbitDriveLiveAudioEngine.buildKickoffGreetingPacket("Tosh", isReturningSession = true)
        assertTrue(kick.contains("Tosh"))
    }

    @Test
    fun instantIntentRouterHandlesSearchBeforeGenericYouTubeOpen() {
        val search = InstantIntentRouter.parseAction("search on youtube lofi coding beats")
        assertNotNull(search)
        assertEquals("youtube_search", search!!.kind)
        assertTrue(search.target.lowercase().contains("lofi"))

        val play = InstantIntentRouter.parseAction("play Hanuman Chalisa on YouTube")
        assertNotNull(play)
        assertEquals("youtube_search", play!!.kind)
        assertTrue(play.target.lowercase().contains("hanuman chalisa"))

        val ytOpen = InstantIntentRouter.parseAction("youtube kholo")
        assertNotNull(ytOpen)
        assertEquals("youtube_home", ytOpen!!.kind)

        val wa = InstantIntentRouter.parseAction("open whatsapp")
        assertNotNull(wa)
        assertEquals("com.whatsapp", wa!!.target)

        val chrome = InstantIntentRouter.parseAction("open chrome")
        assertNotNull(chrome)
        assertEquals("com.android.chrome", chrome!!.target)

        // Casual question about YouTube must NOT hijack into launching the app
        assertEquals(null, InstantIntentRouter.parseAction("youtube pe kya chal raha hai"))
    }

    @Test
    fun liveVideoFrameAndRealtimeTextPacketsMatchOfficialSpec() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val videoPkt = json.parseToJsonElement(OrbitDriveLiveAudioEngine.buildVideoFramePacket(fakeJpeg)).jsonObject
        val videoObj = videoPkt["realtimeInput"]!!.jsonObject["video"]!!.jsonObject
        assertEquals("image/jpeg", videoObj["mimeType"]!!.jsonPrimitive.content)
        assertTrue(videoObj["data"]!!.jsonPrimitive.content.isNotBlank())

        val textPkt = json.parseToJsonElement(OrbitDriveLiveAudioEngine.buildRealtimeTextPacket("Check top video")).jsonObject
        assertEquals("Check top video", textPkt["realtimeInput"]!!.jsonObject["text"]!!.jsonPrimitive.content)

        assertTrue(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("screen pe kya chal raha hai"))
        assertTrue(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("mere screen mein kya hai?"))
        assertTrue(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("click on the reel button"))
        assertTrue(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("tap ok"))
        assertTrue(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("analyse my screen"))
        assertFalse(OrbitDriveLiveAudioEngine.isScreenQueryUtterance("tell me a joke"))

        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val names = dispatcher.buildGeminiToolsPayload()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("look_at_screen" in names)
        assertTrue("update_user_profile" in names)
        assertTrue("save_meaningful_memory" in names)
        assertTrue("schedule_proactive_reminder" in names)
        assertTrue("check_all_social_and_email_inboxes" in names)
        assertTrue("open_message_mark_seen_or_reply" in names)
        assertTrue("reels_autoscroll" in names)
    }

    @Test
    fun adaptiveProfileRemindersAndLiveTemporalContextWorkCleanly() {
        val christmas = LiveTemporalContext.buildLiveTimeSnapshot(
            java.time.ZonedDateTime.of(2026, 12, 25, 19, 30, 0, 0, java.time.ZoneId.of("UTC"))
        )
        assertTrue(christmas.contains("Christmas"))
        assertTrue(christmas.contains("2026-12-25"))
        assertTrue(christmas.contains("2026-12-26"))

        assertFalse(db.getUserProfile().onboardingDone)
        db.updateUserProfile(name = "Aarav", vibe = "RESPECTFUL", language = "Hindi")
        val updated = db.getUserProfile()
        assertTrue(updated.onboardingDone)
        assertEquals("Aarav", updated.userName)
        assertEquals("RESPECTFUL", updated.preferredVibe)

        val remId = db.scheduleReminder("Complete homework", "2026-12-25", "mentioned yesterday")
        assertTrue(remId > 0L)
        val due = db.getDueRemindersForDate("2026-12-25")
        assertEquals(1, due.size)
        assertEquals("Complete homework", due.first().taskText)
        db.markRemindersDelivered(listOf(remId))
        assertTrue(db.getDueRemindersForDate("2026-12-25").isEmpty())

        assertEquals(640, OrbitDriveLiveAudioEngine.MIC_CHUNK_BYTES)
    }

    @Test
    fun holoHudResearchAndToolsMatchSpecWithoutHardcodedDemoData() {
        val reqStr = OrbitDriveDeepResearchEngine.buildGroundedResearchRequest("Nepal GDP", "RADAR")
        val reqObj = json.parseToJsonElement(reqStr).jsonObject
        val tools = reqObj["tools"]!!.jsonArray
        assertTrue(tools.any { it.jsonObject.containsKey("google_search") })
        assertFalse(tools.any { it.jsonObject.containsKey("functionDeclarations") })
        assertTrue(reqStr.contains("RADAR"))

        val extracted = OrbitDriveDeepResearchEngine.extractJsonObject(
            "```json\n{\"title\":\"TEST\",\"heroMetric\":\"+4.1%\"}\n```"
        )
        assertEquals("{\"title\":\"TEST\",\"heroMetric\":\"+4.1%\"}", extracted)

        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val toolNames = dispatcher.buildGeminiToolsPayload()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("research_and_project_holo_hud" in toolNames)
        assertTrue("modify_active_holo_hud" in toolNames)
        assertTrue("convert_photo_to_hologram" in toolNames)
        assertTrue("close_holo_hud" in toolNames)

        // Ensure transparent glass HUD has no hardcoded Nepal demo numbers baked in
        assertTrue(HoloHudTemplate.HTML_ENGINE.contains("background: transparent !important"))
        assertTrue(HoloHudTemplate.HTML_ENGINE.contains("window.OrbitDriveHUD"))
        assertFalse(HoloHudTemplate.HTML_ENGINE.contains("NEPAL GDP TELEMETRY"))
    }

    @Test
    fun explicitVaultStoreCapsAt50NotesBlocksSecretsAndSyncsSilently() = runBlocking {
        ExplicitVaultStore.resetInstanceForTest()
        context.deleteDatabase(ExplicitVaultStore.DB_NAME)
        val vault = ExplicitVaultStore.getInstance(context)
        vault.clearForTest()

        // Secret must be rejected
        assertFalse(vault.pinExplicitNoteAsync("bank_pin", "password is 9999"))
        assertEquals(0, vault.noteCount())

        // Insert 55 explicit notes — RAM vault must auto-trim to MAX_PINNED_NOTES (50)
        for (i in 1..55) {
            assertTrue(vault.pinExplicitNoteAsync("note_$i", "Explicit user fact number $i"))
        }
        assertEquals(ExplicitVaultStore.MAX_PINNED_NOTES, vault.noteCount())

        val digest = vault.buildCompactMemoryDigestFromRam()
        assertTrue(digest.contains("note_55"))

        val removed = vault.forgetExplicitNoteAsync("note_55")
        assertEquals(1, removed)

        // Verify silent memory sync packet sets turnComplete = false (never interrupts live call)
        val syncJson = OrbitDriveLiveAudioEngine.buildSilentMemorySyncPacket(digest)
        val syncObj = json.parseToJsonElement(syncJson).jsonObject
        assertEquals(false, syncObj["clientContent"]!!.jsonObject["turnComplete"]!!.jsonPrimitive.booleanOrNull)

        vault.clearForTest()
        ExplicitVaultStore.resetInstanceForTest()
    }

    @Test
    fun v36SilentMicDualBrainAndZeroChatterDefaultsWork() {
        // 1. Zero unsolicited chatter defaults
        assertFalse(ai.orbitdrive.agent.core.AgentPrefs.getSpeakStartupGreeting(context))
        assertFalse(ai.orbitdrive.agent.core.AgentPrefs.getSpeakIdleCheckIn(context))

        // 2. Dual-key coexistence: Gemini Brain + Cartesia Sonic 3.6 Voice stay active together
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaApiKey(context, "sk_car_test_1234567890")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaVoiceId(context, "00000000-0000-0000-0000-000000000001")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaVoiceName(context, "Sonic Test")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaEnabled(context, true)
        ai.orbitdrive.agent.core.AgentPrefs.setActiveVoiceProvider(context, "cartesia")

        ai.orbitdrive.agent.core.AgentPrefs.setDedicatedGeminiApiKey(context, "AIzaSyFakeTestKeyForUnitTestsOnly12345")
        assertEquals(
            "AIzaSyFakeTestKeyForUnitTestsOnly12345",
            ai.orbitdrive.agent.core.AgentPrefs.getEffectiveGeminiApiKey(context)
        )
        assertTrue(ai.orbitdrive.agent.core.AgentPrefs.hasCartesiaConfigured(context))
        assertTrue(ai.orbitdrive.agent.core.AgentPrefs.hasLiveHybridBrainConfigured(context))

        // Cleanup
        ai.orbitdrive.agent.core.AgentPrefs.setDedicatedGeminiApiKey(context, "")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaApiKey(context, "")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaVoiceId(context, "")
        ai.orbitdrive.agent.core.AgentPrefs.setCartesiaVoiceName(context, "")
        ai.orbitdrive.agent.core.AgentPrefs.setActiveVoiceProvider(context, "auto")

        // 3. Valid RIFF/WAVE header encoding & noise hallucination filtering
        val samples = ShortArray(320) { i -> (i * 10).toShort() }
        val wav = ai.orbitdrive.agent.voice.SilentContinuousAudioSession.encodePcm16MonoToWav(samples)
        assertEquals(44 + 640, wav.size)
        assertEquals('R', wav[0].toInt().toChar())
        assertEquals('I', wav[1].toInt().toChar())
        assertEquals('F', wav[2].toInt().toChar())
        assertEquals('F', wav[3].toInt().toChar())
        assertEquals('W', wav[8].toInt().toChar())
        assertEquals('A', wav[9].toInt().toChar())
        assertEquals('V', wav[10].toInt().toChar())
        assertEquals('E', wav[11].toInt().toChar())

        assertEquals("", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("[noise]"))
        assertEquals("", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("empty string"))
        assertEquals("", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("..."))
        assertEquals("open YouTube", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("\"open YouTube\""))

        // 4. Instant music intent parsing (<5 ms local launch, zero cloud stall)
        assertEquals("music", ai.orbitdrive.agent.capabilities.InstantIntentRouter.parseAction("open music")?.kind)
        assertEquals("music", ai.orbitdrive.agent.capabilities.InstantIntentRouter.parseAction("play music")?.kind)
        assertEquals("music", ai.orbitdrive.agent.capabilities.InstantIntentRouter.parseAction("music kholo")?.kind)
        assertEquals("music", ai.orbitdrive.agent.capabilities.InstantIntentRouter.parseAction("gana bajao")?.kind)
    }

    @Test
    fun audioGlitchFixesEnforceSequentialCartesiaSentencesAndStrictEchoGate() {
        // Strict half-duplex echo gate thresholds prevent loud speaker self-barge-in
        assertEquals(4800.0, ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.DEFAULT_BARGE_IN_RMS_THRESHOLD, 0.01)
        assertEquals(6, ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.DEFAULT_BARGE_IN_FRAMES)
        assertEquals(260L, ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.PLAYBACK_REVERB_TAIL_MS)

        // Sentence buffering prevents overlapping token-by-token Cartesia TTS audio
        val buf = StringBuilder()
        buf.append("Hey, ")
        assertTrue(OrbitDriveLiveAudioEngine.extractCompleteSentences(buf, flushRemainder = false).isEmpty())
        buf.append("Gemini 3.5 is ready! Kya ")
        val first = OrbitDriveLiveAudioEngine.extractCompleteSentences(buf, flushRemainder = false)
        assertEquals(listOf("Hey, Gemini 3.5 is ready!"), first)
        assertEquals("Kya ", buf.toString())

        buf.append("karein? मैं यहीं हूँ। आखिरी")
        val second = OrbitDriveLiveAudioEngine.extractCompleteSentences(buf, flushRemainder = false)
        assertEquals(listOf("Kya karein?", "मैं यहीं हूँ।"), second)

        val tail = OrbitDriveLiveAudioEngine.extractCompleteSentences(buf, flushRemainder = true)
        assertEquals(listOf("आखिरी"), tail)
        assertEquals("", buf.toString())
    }

    @Test
    fun audioSmoothnessPlaybackAccountingNegationAndBidiOrderFixesHold() {
        // 1. Hardware playback accounting never double-counts burst PCM
        val remHalf = ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.computeRemainingPlaybackMs(
            totalFramesWritten = 48_000L,   // 2000 ms written
            playbackHeadFrames = 36_000L,   // 1500 ms already played
            queuedBytes = 24_000L,          // 500 ms queued
            trackBufferFrames = 9_600L
        )
        assertEquals(900L, remHalf) // 400ms clamped in-track + 500ms queued (never 4000ms!)

        val remDone = ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.computeRemainingPlaybackMs(
            totalFramesWritten = 48_000L,
            playbackHeadFrames = 48_000L,
            queuedBytes = 0L,
            trackBufferFrames = 9_600L
        )
        assertEquals(0L, remDone)

        // 2. Soft 3 ms fade-in ramps sample 0 to 0 while preserving full amplitude after ramp
        val pcm = ByteArray(200)
        for (i in 0 until 100) {
            val v = 10_000
            pcm[i * 2] = (v and 0xFF).toByte()
            pcm[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.applySoftFadeInPcm16(pcm, pcm.size, rampSamples = 72)
        val firstSample = ((pcm[1].toInt() shl 8) or (pcm[0].toInt() and 0xFF)).toShort().toInt()
        val lateSample = ((pcm[161].toInt() shl 8) or (pcm[160].toInt() and 0xFF)).toShort().toInt()
        assertEquals(0, firstSample)
        assertEquals(10_000, lateSample)

        // 3. audioStreamEnd packet matches official Gemini Live BidiGenerateContent spec
        val endObj = json.parseToJsonElement(OrbitDriveLiveAudioEngine.buildAudioStreamEndPacket()).jsonObject
        assertEquals(true, endObj["realtimeInput"]!!.jsonObject["audioStreamEnd"]!!.jsonPrimitive.booleanOrNull)

        // 4. Bidi connection order prefers official Google AI Studio GA Live models first
        val bidiOrder = OrbitDriveLiveAudioEngine.bidiCandidateOrder("gemini-3.5-flash-lite")
        assertEquals("gemini-3.8-live", bidiOrder[0])
        assertEquals("gemini-3.8-live-extended-thinking", bidiOrder[1])

        // 5. InstantIntentRouter blocks negated / meta phrases & deduplicates rapid repeats
        InstantIntentRouter.resetRecentLaunchForTest()
        assertEquals(null, InstantIntentRouter.parseAction("don't open WhatsApp"))
        assertEquals(null, InstantIntentRouter.parseAction("never open YouTube"))
        assertEquals(null, InstantIntentRouter.parseAction("should I open Chrome"))
        assertEquals(null, InstantIntentRouter.parseAction("WhatsApp mat kholo"))
        assertFalse(InstantIntentRouter.wasRecentlyLaunched("app", "com.whatsapp"))
        InstantIntentRouter.markLaunched("app", "com.whatsapp")
        assertTrue(InstantIntentRouter.wasRecentlyLaunched("app", "com.whatsapp"))

        // 6. Foreign single-word STT hallucinations are stripped cleanly
        assertEquals("", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("¿Qué?"))
        assertEquals("", ai.orbitdrive.agent.voice.SilentContinuousAudioSession.sanitizeTranscript("Wie"))
    }

    @Test
    fun instagramLiteReelsNeverHijacksYouTubeAndParallelMcpToolExists() {
        InstantIntentRouter.resetRecentLaunchForTest()
        val igLiteReels = InstantIntentRouter.parseAction(
            "open Instagram Lite and start any reel and when one reel over auto scroll up"
        )
        assertNotNull(igLiteReels)
        assertEquals("reels_autoscroll", igLiteReels!!.kind)
        assertEquals("instagram lite", igLiteReels.target)
        assertEquals(
            null,
            ai.orbitdrive.agent.voice.SmartLocalBrain.extractYouTubeQuery(
                "open Instagram Lite and start any reel and auto scroll up"
            )
        )

        val igLiteOpen = InstantIntentRouter.parseAction("open Instagram Lite")
        assertNotNull(igLiteOpen)
        assertEquals("com.instagram.lite", igLiteOpen!!.target)

        assertEquals(null, InstantIntentRouter.parseAction("don't open Instagram Lite"))
        assertEquals(null, InstantIntentRouter.parseAction("never open WhatsApp"))

        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val names = dispatcher.buildGeminiToolsPayload()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("delegate_to_antigem_mcp" in names)
        assertTrue("reels_autoscroll" in names)

        assertEquals(
            0L,
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.computeRemainingPlaybackMs(
                totalFramesWritten = 48_000L,
                playbackHeadFrames = 48_000L,
                queuedBytes = 0L,
                trackBufferFrames = 9_600L
            )
        )
    }

    @Test
    fun zeroGapScreenWatchInstantClickAndMessengerPilotWorkAccurately() {
        // 1. Home screen wallpaper vs Facebook instant spoken awareness
        val homeSnap = ai.orbitdrive.agent.vision.LiveScreenSnapshot(
            timestampMs = System.currentTimeMillis(),
            packageName = "com.google.android.apps.nexuslauncher",
            appName = "Home Screen",
            isHomeScreenWallpaper = true,
            screenKind = "Home Screen (Wallpaper)",
            headerLabels = emptyList(),
            contentSnippets = listOf("Facebook", "Messenger", "YouTube"),
            buttons = listOf(
                ai.orbitdrive.agent.vision.IndexedScreenButton(
                    "#P1",
                    "OK",
                    "k",
                    android.graphics.Rect(400, 900, 600, 1020),
                    true,
                    false
                )
            ),
            jpegBytes = null
        )
        ai.orbitdrive.agent.vision.LiveScreenMemoryEngine.setSnapshotForTest(homeSnap)
        assertTrue(homeSnap.toInstantSpokenSummary(false).lowercase().contains("wallpaper"))
        assertEquals("OK", ai.orbitdrive.agent.vision.LiveScreenMemoryEngine.findInstantButton("okay")?.label)

        val igSnap = homeSnap.copy(
            packageName = "com.instagram.android",
            appName = "Instagram",
            isHomeScreenWallpaper = false,
            screenKind = "Instagram",
            compactTree = "APP=com.instagram.android SIZE=1080x2400\n#P34[btn] \"Reels\" #clips_tab (700,955)\n"
        )
        val igCtx = igSnap.toPromptContextBlock()
        assertTrue(igCtx.contains("COMPACT_UI_TREE:"))
        assertTrue(igCtx.contains("#P34[btn] \"Reels\" #clips_tab (700,955)"))

        val fbSnap = homeSnap.copy(
            packageName = "com.facebook.katana",
            appName = "Facebook",
            isHomeScreenWallpaper = false,
            screenKind = "Facebook Feed / Screen",
            contentSnippets = listOf("Ramesh shared a post", "Reels")
        )
        assertTrue(fbSnap.toInstantSpokenSummary(false).contains("Facebook"))

        // 2. Instant button click parser handles normal speech & common STT slip ('lick ok btton')
        assertEquals("ok", ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("click ok button"))
        assertEquals("ok", ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("lick ok btton"))
        assertEquals("allow", ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("tap allow"))
        assertEquals(null, ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("don't click ok button"))

        // 3. Messenger / Instagram / Hinglish multi-step message parsing
        val msgOrder = ai.orbitdrive.agent.automation.SmartTaskPilot.parseMessageOrder("message hi to ramesh inside my messenger")
        assertNotNull(msgOrder)
        assertEquals("Messenger", msgOrder!!.appLabel)
        assertEquals("ramesh", msgOrder.recipient.lowercase())
        assertEquals("hi", msgOrder.messageText.lowercase())

        val hiOrder = ai.orbitdrive.agent.automation.SmartTaskPilot.parseMessageOrder("messenger pe Ramesh ko Hi bhejo")
        assertNotNull(hiOrder)
        assertEquals("Messenger", hiOrder!!.appLabel)
        assertEquals("Ramesh", hiOrder.recipient)
        assertEquals("Hi", hiOrder.messageText)

        // 4. Verify send_app_message tool is declared
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val names = dispatcher.buildGeminiToolsPayload()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("send_app_message" in names)

        ai.orbitdrive.agent.vision.LiveScreenMemoryEngine.setSnapshotForTest(null)
    }

    @Test
    fun speakingCharacterGrowsSmoothlyAndUniversalLanguagePersonaWorks() {
        // 1. Professionalism rule: body stays calm & rock-steady while speaking (no whole-body voice pumping/vibration!)
        val idleScale = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(ai.orbitdrive.agent.service.VoiceOrbState.IDLE, 0f, 0f)
        val quietSpeak = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(ai.orbitdrive.agent.service.VoiceOrbState.SPEAKING, 0.0f, 0f)
        val loudSpeak = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(ai.orbitdrive.agent.service.VoiceOrbState.SPEAKING, 0.9f, 0f)
        assertEquals(1.0f, idleScale, 0.001f)
        assertEquals("Body must NOT vibrate/pump on voice loudness", quietSpeak, loudSpeak, 0.0001f)
        assertTrue("Expected subtle calm poise <= 1.03x", quietSpeak in 1.0f..1.03f)

        // 2. UniversalLanguageRouter detects Nepali vs Hindi vs Japanese vs Arabic vs English accurately
        assertEquals("ne", ai.orbitdrive.agent.core.UniversalLanguageRouter.detectLanguageCode("तिमी कस्तो छौ दाइ?"))
        assertEquals("hi", ai.orbitdrive.agent.core.UniversalLanguageRouter.detectLanguageCode("भाई क्या हाल है आज?"))
        assertEquals("ja", ai.orbitdrive.agent.core.UniversalLanguageRouter.detectLanguageCode("こんにちは、元気ですか？"))
        assertEquals("ar", ai.orbitdrive.agent.core.UniversalLanguageRouter.detectLanguageCode("مرحبا كيف حالك"))
        assertEquals("en", ai.orbitdrive.agent.core.UniversalLanguageRouter.detectLanguageCode("Hey brother, how are you?"))

        // 3. CompanionPersonaEngine builds Brother / Best Friend prompts with polyglot fluency & zero canned scripts
        val brotherPrompt = ai.orbitdrive.agent.core.CompanionPersonaEngine.buildLiveCompanionPrompt(
            context = context,
            userName = "Dipesh",
            bond = ai.orbitdrive.agent.core.RelationshipBond.BROTHER
        )
        assertTrue(brotherPrompt.contains("BROTHER"))
        assertTrue(brotherPrompt.contains("UNIVERSAL POLYGLOT FLUENCY"))
        assertTrue(brotherPrompt.contains("Nepali"))
        assertFalse(brotherPrompt.contains("अरे बोल भाई"))

        // 4. Adaptive AEC real-time barge-in: rejects speaker echo on loudspeaker while accepting clear human interruption
        assertFalse(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 1100.0, micZcr = 0.12f, speakerRms = 3200.0,
                echoCouplingRatio = 0.18, externalHeadsetActive = false
            )
        )
        assertTrue(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 2600.0, micZcr = 0.14f, speakerRms = 3200.0,
                echoCouplingRatio = 0.18, externalHeadsetActive = false
            )
        )
        assertTrue(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 1500.0, micZcr = 0.14f, speakerRms = 3200.0,
                echoCouplingRatio = 0.04, externalHeadsetActive = true
            )
        )
        assertTrue(ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.LOUDSPEAKER_TAIL_GUARD_MS >= ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.PLAYBACK_REVERB_TAIL_MS)
    }

    @Test
    fun screenControlMatchesReelButtonPreservesBottomNavAndExposesPrecisionTools() {
        // 1. 'reel button' / 'reel' must score >= 0.90 against 'Reels' and 'clips_tab' (fixes 0.666 < 0.76 rejection)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("reel button", "Reels") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("reel", "clips_tab") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("click reel", "Reels") >= 0.85f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("tap on reels icon", "Reels") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("don't click reel", "Reels") < 0.76f)

        // 2. Prioritize bottom navigation bar & top bar so 40+ feed items never truncate Reels tab
        val screenW = 1080
        val screenH = 2400
        val rawNodes = ArrayList<ai.orbitdrive.agent.accessibility.UiNodeSnapshot>()
        rawNodes.add(
            ai.orbitdrive.agent.accessibility.UiNodeSnapshot(
                id = "", label = "Instagram", hint = "", className = "TextView",
                viewIdResourceName = "com.instagram.android:id/title_logo",
                leftPx = 30, topPx = 100, rightPx = 320, bottomPx = 220,
                normCenterX = 0.16f, normCenterY = 0.066f,
                clickable = false, editable = false, scrollable = false,
                checked = false, focused = false, password = false
            )
        )
        for (i in 1..45) {
            rawNodes.add(
                ai.orbitdrive.agent.accessibility.UiNodeSnapshot(
                    id = "", label = "Feed item $i", hint = "", className = "FrameLayout",
                    viewIdResourceName = "",
                    leftPx = 20, topPx = 350 + i * 25, rightPx = 1060, bottomPx = 370 + i * 25,
                    normCenterX = 0.5f, normCenterY = (360 + i * 25) / screenH.toFloat(),
                    clickable = true, editable = false, scrollable = false,
                    checked = false, focused = false, password = false
                )
            )
        }
        rawNodes.add(
            ai.orbitdrive.agent.accessibility.UiNodeSnapshot(
                id = "", label = "Reels", hint = "", className = "FrameLayout",
                viewIdResourceName = "com.instagram.android:id/clips_tab",
                leftPx = 560, topPx = 2180, rightPx = 740, bottomPx = 2360,
                normCenterX = 0.60f, normCenterY = 0.945f,
                clickable = true, editable = false, scrollable = false,
                checked = false, focused = false, password = false
            )
        )
        val prioritized = ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService.prioritizeUiNodes(
            rawList = rawNodes,
            screenH = screenH,
            maxNodes = 30
        )
        assertEquals(30, prioritized.size)
        assertTrue(prioritized.any { it.label == "Reels" && it.viewIdResourceName.endsWith("clips_tab") })
        assertTrue(prioritized.any { it.label == "Instagram" })
        assertEquals("#P1", prioritized.first().id)
        assertEquals("#P30", prioritized.last().id)

        // 3. compact_tree contains APP=, SIZE=, #clips_tab, and 0..1000 normalized coordinates
        val tree = ai.orbitdrive.agent.accessibility.UiTreeSnapshot(
            epochId = 7L,
            foregroundPackage = "com.instagram.android",
            screenWidth = screenW,
            screenHeight = screenH,
            capturedAtMs = 1L,
            nodes = prioritized
        )
        val compact = ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService.buildCompactTreeString(tree)
        assertTrue(compact.contains("APP=com.instagram.android SIZE=1080x2400"))
        assertTrue(compact.contains("[btn] \"Reels\" #clips_tab (600,945)"))

        // 4. Gemini Live dispatcher exposes tap_node, tap_normalized, scroll_and_open_item, open_settings_page, capture_photo
        val backend = ai.orbitdrive.agent.agent.PhoneAgentBackend(context)
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = backend)
        val names = dispatcher.buildGeminiToolsPayload().first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("tap_node" in names)
        assertTrue("tap_normalized" in names)
        assertTrue("scroll_and_open_item" in names)
        assertTrue("open_settings_page" in names)
        assertTrue("capture_photo" in names)

        // 5. Clicking Reels on Instagram must NEVER hijack into infinite reels_autoscroll!
        assertEquals(null, InstantIntentRouter.parseAction("click the reel button on Instagram"))
        assertEquals(null, InstantIntentRouter.parseAction("open Instagram and click the reel button"))
        assertEquals("reel", ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("click on the reel button"))
        assertEquals("reel", ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("click on the reels tab in Instagram"))
        assertEquals("reel", ai.orbitdrive.agent.vision.LiveScreenMemoryEngine.normalizeButtonQuery("on the reels tab"))

        // 6. Non-conflated cursorEvents delivers BOTH swipe start press and swipe end glide
        val received = ArrayList<ai.orbitdrive.agent.service.CursorEvent>()
        val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            ai.orbitdrive.agent.service.McpState.cursorEvents.collect { received.add(it) }
        }
        ai.orbitdrive.agent.service.McpState.notifyCursorPoint(540f, 1800f, press = true, travelMs = 155L, label = "Swiping")
        ai.orbitdrive.agent.service.McpState.notifyCursorPoint(540f, 600f, press = false, travelMs = 185L)
        collectJob.cancel()
        assertEquals(2, received.size)
        assertTrue(received[0].press)
        assertEquals(1800f, received[0].yPx, 0.1f)
        assertFalse(received[1].press)
        assertEquals(600f, received[1].yPx, 0.1f)
    }

    @Test
    fun realtimeKnowledgeEngineAndLiveSearchToolsAreWired() {
        assertTrue(ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.needsRealtimeWebSearch("What is the weather in Kathmandu today?"))
        assertTrue(ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.needsRealtimeWebSearch("आजको नेपाल समाचार के छ?"))
        assertTrue(ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.needsRealtimeWebSearch("Bitcoin price right now"))

        val req = ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.buildGoogleSearchGroundedRequest(
            query = "Kathmandu weather today",
            timeZoneId = "Asia/Kathmandu",
            todayIso = "2026-12-26"
        )
        val obj = json.parseToJsonElement(req).jsonObject
        assertTrue(obj["tools"]!!.jsonArray.any { it.jsonObject.containsKey("google_search") })
        assertTrue(req.contains("Asia/Kathmandu"))

        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = null)
        val names = dispatcher.buildGeminiToolsPayload().first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("search_realtime_web" in names)
        assertTrue("ask_antigem_mcp" in names)
        assertTrue("run_parallel_dual_brain" in names)
        assertTrue("delegate_to_antigem_mcp" in names)
        assertEquals("search_realtime_web", names[0])
        assertEquals("ask_antigem_mcp", names[1])
        assertEquals("run_parallel_dual_brain", names[2])
    }

    @Test
    fun dualBrainParallelPlannerAndPromptsTrainBothLanes() {
        // 1. All 5 parallel lane routing decisions
        assertEquals(
            ai.orbitdrive.agent.brain.DualBrainLane.PARALLEL_SPLIT,
            ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.routeParallelLanes(
                query = "deep research on Nepal economy",
                hasApiKey = true,
                hasAntiGem = true,
                isHeavyTask = true
            )
        )
        assertEquals(
            ai.orbitdrive.agent.brain.DualBrainLane.PARALLEL_RACE,
            ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.routeParallelLanes(
                query = "What is the weather in Kathmandu today?",
                hasApiKey = true,
                hasAntiGem = true,
                isHeavyTask = false
            )
        )
        assertEquals(
            ai.orbitdrive.agent.brain.DualBrainLane.FAST_API_ONLY,
            ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.routeParallelLanes(
                query = "Bitcoin price right now",
                hasApiKey = true,
                hasAntiGem = false,
                isHeavyTask = false
            )
        )
        assertEquals(
            ai.orbitdrive.agent.brain.DualBrainLane.ANTIGEM_ONLY,
            ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.routeParallelLanes(
                query = "write a python script",
                hasApiKey = false,
                hasAntiGem = true,
                isHeavyTask = true
            )
        )
        assertEquals(
            ai.orbitdrive.agent.brain.DualBrainLane.LOCAL_OFFLINE,
            ai.orbitdrive.agent.brain.RealtimeKnowledgeEngine.routeParallelLanes(
                query = "hello",
                hasApiKey = false,
                hasAntiGem = false,
                isHeavyTask = false
            )
        )

        // 2. Both Jarvis live prompt and AntiGem pairing prompt train parallel dual-brain protocol
        val livePrompt = ai.orbitdrive.agent.core.CompanionPersonaEngine.buildLiveCompanionPrompt(
            context = context,
            userName = "Dipesh",
            bond = ai.orbitdrive.agent.core.RelationshipBond.AUTO
        )
        assertTrue(livePrompt.contains("DUAL-BRAIN STATUS:"))
        assertTrue(livePrompt.contains("run_parallel_dual_brain"))
        assertTrue(livePrompt.contains("PARALLEL DUAL-BRAIN RULE"))

        val antiGemPrompt = ai.orbitdrive.agent.core.AgentPrefs.connectPrompt(context)
        assertTrue(antiGemPrompt.contains("[REALTIME_QUERY]"))
        assertTrue(antiGemPrompt.contains("[PARALLEL_TASK]"))
        assertTrue(antiGemPrompt.contains("speak=false"))
    }

    @Test
    fun deviceCornerAtlasAntiGemBridgeAndAutonomousToolsWorkCleanly() {
        // 1. 35+ deep Android Settings corner shortcuts
        val acc = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "accessibility")
        val ovl = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "overlay")
        val hot = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "hotspot")
        val batOpt = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "battery_optimization")
        val dev = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "developer")
        val hiAcc = ai.orbitdrive.agent.brain.DeviceCornerAtlas.buildSettingsIntent(context, "एक्सेसिबिलिटी खोलो")
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, acc?.first?.action)
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, ovl?.first?.action)
        assertEquals(android.provider.Settings.ACTION_WIRELESS_SETTINGS, hot?.first?.action)
        assertEquals(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, batOpt?.first?.action)
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, dev?.first?.action)
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, hiAcc?.first?.action)

        // 2. Landmark cache enforces 30-entry cap & lookup
        ai.orbitdrive.agent.brain.DeviceCornerAtlas.clearCacheForTest(context)
        for (i in 1..38) {
            ai.orbitdrive.agent.brain.DeviceCornerAtlas.recordVerifiedLandmark(
                context = context,
                packageName = "com.instagram.android",
                label = "Button $i",
                resourceId = "com.instagram.android:id/btn_$i",
                x1000 = i * 20,
                y1000 = 950
            )
        }
        assertEquals(30, ai.orbitdrive.agent.brain.DeviceCornerAtlas.learnedLandmarkCount(context))
        val found = ai.orbitdrive.agent.brain.DeviceCornerAtlas.findLearnedLandmark(context, "com.instagram.android", "btn_38")
        assertNotNull(found)
        assertEquals("Button 38", found?.label)
        assertEquals(760, found?.x1000)

        // 3. AntiGemSuperBridge 4-state telemetry reflects Direct HTTP cleanly
        ai.orbitdrive.agent.mcp.AntiGemSuperBridge.setDirectHttpUrl(context, "")
        assertTrue(
            ai.orbitdrive.agent.mcp.AntiGemSuperBridge.currentLinkState(context) in setOf(
                ai.orbitdrive.agent.mcp.AntiGemLinkState.STANDALONE_CLOUD,
                ai.orbitdrive.agent.mcp.AntiGemLinkState.PAIRED_LISTENER_IDLE,
                ai.orbitdrive.agent.mcp.AntiGemLinkState.LIVE_MCP
            )
        )
        ai.orbitdrive.agent.mcp.AntiGemSuperBridge.setDirectHttpUrl(context, "http://127.0.0.1:8765")
        if (!ai.orbitdrive.agent.service.McpState.isAgentActivelyListening()) {
            assertEquals(
                ai.orbitdrive.agent.mcp.AntiGemLinkState.DIRECT_HTTP,
                ai.orbitdrive.agent.mcp.AntiGemSuperBridge.currentLinkState(context)
            )
        }
        ai.orbitdrive.agent.mcp.AntiGemSuperBridge.setDirectHttpUrl(context, "")

        // 4. Companion prompt injects DEVICE_ATLAS header
        val livePrompt = ai.orbitdrive.agent.core.CompanionPersonaEngine.buildLiveCompanionPrompt(
            context = context,
            userName = "Dipesh",
            bond = ai.orbitdrive.agent.core.RelationshipBond.AUTO
        )
        assertTrue(livePrompt.contains("DEVICE_ATLAS:"))

        // 5. Gemini Live dispatcher exposes run_autonomous_screen_task + open_settings_page + tap_node + search_realtime_web
        val backend = ai.orbitdrive.agent.agent.PhoneAgentBackend(context)
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = backend)
        val names = dispatcher.buildGeminiToolsPayload().first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("run_autonomous_screen_task" in names)
        assertTrue("open_settings_page" in names)
        assertTrue("tap_node" in names)
        assertTrue("search_realtime_web" in names)

        // 6. McpState.cursorEvents delivers rapid arrow points without conflation
        val received = mutableListOf<ai.orbitdrive.agent.service.CursorEvent>()
        val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            ai.orbitdrive.agent.service.McpState.cursorEvents.collect { ev -> received.add(ev) }
        }
        ai.orbitdrive.agent.service.McpState.notifyCursorPoint(120f, 340f, press = true, travelMs = 55L, label = "Start")
        ai.orbitdrive.agent.service.McpState.notifyCursorPoint(700f, 955f, press = false, travelMs = 55L, label = "Reels")
        collectJob.cancel()
        assertTrue(received.any { it.label == "Start" })
        assertTrue(received.any { it.label == "Reels" })
        ai.orbitdrive.agent.brain.DeviceCornerAtlas.clearCacheForTest(context)
    }

    @Test
    fun atomicSendToolsOneWordSendReflexAndHardSafetyGuardsWorkCleanly() {
        // 1. Hands-free quick send defaults to BuildConfig.ENABLE_SCREEN_CONTROL (true on sideload, false on playStore)
        assertEquals(
            BuildConfig.ENABLE_SCREEN_CONTROL,
            ai.orbitdrive.agent.core.AgentPrefs.isHandsFreeQuickSendEnabled(context)
        )

        // 2. Gemini Live dispatcher exposes send_message_now and click_send_button
        val backend = ai.orbitdrive.agent.agent.PhoneAgentBackend(context)
        val dispatcher = OrbitDriveLiveToolsDispatcher(context, db, backend = backend)
        val names = dispatcher.buildGeminiToolsPayload().first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("send_message_now" in names)
        assertTrue("click_send_button" in names)

        // 3. SmartLocalBrain routes 1-word 'send' and 'भेज दो' directly to click_send_button
        val enSend = ai.orbitdrive.agent.voice.SmartLocalBrain.tryHandle(context, backend, "send")
        assertNotNull(enSend)
        assertEquals("click_send_button", enSend?.actionSummary)

        val hiSend = ai.orbitdrive.agent.voice.SmartLocalBrain.tryHandle(context, backend, "भेज दो")
        assertNotNull(hiSend)
        assertEquals("click_send_button", hiSend?.actionSummary)

        // 4. Companion prompt enforces ACT FIRST, SPEAK AFTER rule
        val livePrompt = ai.orbitdrive.agent.core.CompanionPersonaEngine.buildLiveCompanionPrompt(
            context = context,
            userName = "Dipesh",
            bond = ai.orbitdrive.agent.core.RelationshipBond.AUTO
        )
        assertTrue(livePrompt.contains("ACT FIRST, SPEAK AFTER"))

        // 5. Hard safety floor guards (passwords & destructive commands) remain unbroken
        assertEquals(
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.evaluateAction(
                toolName = "type_text",
                typedText = "1234",
                targetIsPasswordField = true
            ).decision
        )
        assertEquals(
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.evaluateAction(
                toolName = "type_text",
                typedText = "rm -rf /"
            ).decision
        )
        assertEquals(
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
            ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard.evaluateAction(
                toolName = "tap_text",
                targetLabel = "Send"
            ).decision
        )
    }

    @Test
    fun highlightMemoryStoreCapsAt25EntriesAndTruncatesTo100Chars() {
        ai.orbitdrive.agent.core.HighlightMemoryStore.clearForTest(context)
        val longText = "x".repeat(180)
        for (i in 1..32) {
            assertTrue(ai.orbitdrive.agent.core.HighlightMemoryStore.remember(context, "k$i", "Item $i $longText"))
        }
        val list = ai.orbitdrive.agent.core.HighlightMemoryStore.getHighlights(context)
        assertEquals(25, list.size)
        assertTrue(list.all { it.text.length <= 100 })
        assertTrue(list.any { it.id == "k32" })
        assertFalse(list.any { it.id == "k1" })
        assertTrue(ai.orbitdrive.agent.core.HighlightMemoryStore.forget(context, "k32"))
        assertEquals(24, ai.orbitdrive.agent.core.HighlightMemoryStore.getHighlights(context).size)
        ai.orbitdrive.agent.core.HighlightMemoryStore.clearForTest(context)
    }

    @Test
    fun accessibilityMatchersUnderstandHomeReelsTabsAndShortComponentNames() {
        // 1. Cross-script matcher understands Home / Reels / Search / Profile / Message button variants
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("home button", "Home, tab 1 of 6") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("home button", "feed_tab") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("reel button", "Reels") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("reel button", "clips_tab") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("search button", "Search and explore") >= 0.90f)
        assertTrue(ai.orbitdrive.agent.capabilities.CrossScriptMatcher.scoreCrossScriptMatch("message button", "action_bar_inbox_button") >= 0.80f ||
            ai.orbitdrive.agent.automation.SmartTaskPilot.parseInstantButtonClick("click message button") == "message")

        // 2. PermissionChecker recognizes short component names stored by Xiaomi/Samsung/ColorOS
        android.provider.Settings.Secure.putString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "${context.packageName}/.accessibility.OrbitDriveAccessibilityService"
        )
        assertTrue(ai.orbitdrive.agent.permissions.PermissionChecker.isAccessibilityEnabled(context))
        android.provider.Settings.Secure.putString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ""
        )
    }
}
