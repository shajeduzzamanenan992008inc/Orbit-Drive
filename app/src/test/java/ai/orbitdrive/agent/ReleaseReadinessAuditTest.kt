package ai.orbitdrive.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.automation.SmartTaskPilot
import ai.orbitdrive.agent.capabilities.FileOpsHub
import ai.orbitdrive.agent.capabilities.InstantIntentRouter
import ai.orbitdrive.agent.core.MemoryStore
import ai.orbitdrive.agent.vision.IndexedScreenButton
import ai.orbitdrive.agent.vision.LiveScreenMemoryEngine
import ai.orbitdrive.agent.vision.LiveScreenSnapshot
import ai.orbitdrive.agent.voice.CartesiaWebSocketPool
import ai.orbitdrive.agent.voice.OrbitDriveLiveAudioEngine
import ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine
import ai.orbitdrive.agent.voice.SilentContinuousAudioSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseReadinessAuditTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun fileOpsBlocksRecursiveSelfCopyDirectory() {
        val parent = File(context.filesDir, "audit_parent_dir").apply { mkdirs() }
        val child = File(parent, "nested_child").apply { mkdirs() }
        var threw = false
        try {
            FileOpsHub.copyFile(context, parent.path, child.path, overwrite = true, confirmed = true)
        } catch (_: IllegalArgumentException) {
            threw = true
        } finally {
            parent.deleteRecursively()
        }
        assertTrue("Copying a folder inside itself must be rejected", threw)
    }

    @Test
    fun memoryStoreBlocksExpandedSecretFormats() {
        assertTrue(MemoryStore.containsBlockedSecret("my key is sk-proj-1234567890abcdefghijklmnop"))
        assertTrue(MemoryStore.containsBlockedSecret("token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.signature123456"))
        assertFalse(MemoryStore.containsBlockedSecret("Loves watching cricket and building Android apps"))
    }

    @Test
    fun cartesia20260814WsFramingUsesStringUuidAndHinglishNormalization() {
        val frame = CartesiaWebSocketPool.buildWsRequestJson(
            contextId = "ctx_1",
            transcript = "Namaste dost!",
            voiceId = "47c38ca4-5f35-497b-b1a3-415245fb35e1",
            modelId = "sonic-3.6",
            language = "hi",
            sampleRate = 24000,
            speed = 1.0f,
            volume = 1.0f,
            continueContext = true,
            maxBufferDelayMs = 160,
            normalization = "en-IN"
        )
        val obj = json.parseToJsonElement(frame).jsonObject
        assertEquals("47c38ca4-5f35-497b-b1a3-415245fb35e1", obj["voice"]!!.jsonPrimitive.content)
        assertEquals("en-IN", obj["normalization"]!!.jsonPrimitive.content)
        assertEquals(true, obj["continue"]!!.jsonPrimitive.booleanOrNull)
    }

    @Test
    fun audioAccountingFadeInAndBidiOrderWorkWithoutGlitches() {
        assertEquals(
            0L,
            OrbitDriveLoudAudioEngine.computeRemainingPlaybackMs(
                totalFramesWritten = 48_000L,
                playbackHeadFrames = 48_000L,
                queuedBytes = 0L,
                trackBufferFrames = 9_600L
            )
        )
        val pcm = ByteArray(200)
        for (i in 0 until 100) {
            pcm[i * 2] = (10_000 and 0xFF).toByte()
            pcm[i * 2 + 1] = ((10_000 ushr 8) and 0xFF).toByte()
        }
        OrbitDriveLoudAudioEngine.applySoftFadeInPcm16(pcm, pcm.size, rampSamples = 72)
        val s0 = ((pcm[1].toInt() shl 8) or (pcm[0].toInt() and 0xFF)).toShort().toInt()
        val s90 = ((pcm[181].toInt() shl 8) or (pcm[180].toInt() and 0xFF)).toShort().toInt()
        assertEquals(0, s0)
        assertEquals(10_000, s90)

        val order = OrbitDriveLiveAudioEngine.bidiCandidateOrder("gemini-3.5-flash-lite")
        assertEquals("gemini-3.8-live", order[0])
        assertEquals("gemini-3.8-live-extended-thinking", order[1])
        assertEquals("", SilentContinuousAudioSession.sanitizeTranscript("¿Qué?"))
    }

    @Test
    fun zeroGapScreenWatchInstagramLiteReelsAndMessengerPilotHold() {
        InstantIntentRouter.resetRecentLaunchForTest()
        val reels = InstantIntentRouter.parseAction("open Instagram Lite and start any reel and auto scroll up")
        assertNotNull(reels)
        assertEquals("reels_autoscroll", reels!!.kind)
        assertEquals("instagram lite", reels.target)
        assertNull(InstantIntentRouter.parseAction("don't open WhatsApp"))

        val msg = SmartTaskPilot.parseMessageOrder("message Hi to Ramesh inside my Messenger")
        assertNotNull(msg)
        assertEquals("Messenger", msg!!.appLabel)
        assertEquals("Ramesh", msg.recipient)
        assertEquals("Hi", msg.messageText)
        assertEquals("ok", SmartTaskPilot.parseInstantButtonClick("lick ok btton"))

        val home = LiveScreenSnapshot(
            timestampMs = System.currentTimeMillis(),
            packageName = "com.google.android.apps.nexuslauncher",
            appName = "Home Screen",
            isHomeScreenWallpaper = true,
            screenKind = "Home Screen (Wallpaper)",
            headerLabels = emptyList(),
            contentSnippets = listOf("Facebook", "Messenger"),
            buttons = listOf(IndexedScreenButton("#P1", "OK", "k", android.graphics.Rect(0, 0, 100, 100), true, false)),
            jpegBytes = null
        )
        LiveScreenMemoryEngine.setSnapshotForTest(home)
        assertTrue(home.toInstantSpokenSummary(false).lowercase().contains("wallpaper"))
        assertEquals("OK", LiveScreenMemoryEngine.findInstantButton("okay")?.label)
        LiveScreenMemoryEngine.setSnapshotForTest(null)
    }

    @Test
    fun bundledPlayStoreRuntimeAndFlavorIsolation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expectBundled = !BuildConfig.ALLOW_DYNAMIC_SO_DOWNLOAD
        assertEquals(expectBundled, ai.orbitdrive.agent.brain.OnDeviceLiteRtBrain.shouldUseBundledRuntime())
        // With no downloaded .so file in filesDir, bundled builds report runtime ready only on supported 64-bit ABIs
        val expectRuntimeReady = expectBundled && ai.orbitdrive.agent.brain.LocalModelManager.supportedAbi() != null
        assertEquals(expectRuntimeReady, ai.orbitdrive.agent.brain.LocalModelManager.isRuntimeInstalled(context))
        // Application class wiring avoids static Context leaks
        assertTrue(context.applicationContext is OrbitDriveApplication)
        // Play 2026 AI consent & anonymized reporting persistence
        ai.orbitdrive.agent.core.AgentPrefs.setAiConsentAccepted(context, false)
        assertFalse(ai.orbitdrive.agent.core.AgentPrefs.isAiConsentAccepted(context))
        ai.orbitdrive.agent.core.AgentPrefs.setAiConsentAccepted(context, true)
        assertTrue(ai.orbitdrive.agent.core.AgentPrefs.isAiConsentAccepted(context))
        val beforeFlags = ai.orbitdrive.agent.core.AgentPrefs.getAiContentFlagCount(context)
        ai.orbitdrive.agent.core.AgentPrefs.recordAiContentFlag(context, "Inaccurate")
        assertEquals(beforeFlags + 1, ai.orbitdrive.agent.core.AgentPrefs.getAiContentFlagCount(context))
    }
}
