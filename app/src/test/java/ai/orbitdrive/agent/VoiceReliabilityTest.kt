package ai.orbitdrive.agent

import ai.orbitdrive.agent.voice.OrbitDriveLiveAudioEngine
import ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine
import ai.orbitdrive.agent.voice.LiveVoiceMode
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.*
import org.junit.Test

class VoiceReliabilityTest {
    @Test fun zeroPlaybackHeadCannotExtendTheLastWriteDeadline() {
        val now = 5000L
        val end = now + OrbitDriveLoudAudioEngine.computeRemainingPlaybackMs(
            totalFramesWritten = 24_000L * 3600L, playbackHeadFrames = 0,
            queuedBytes = 9600L, trackBufferFrames = 9600L)
        assertEquals(now + 200L + 400L, end)
        val tail = OrbitDriveLoudAudioEngine.LOUDSPEAKER_TAIL_GUARD_MS
        assertTrue(OrbitDriveLoudAudioEngine.playbackBusy(end + tail - 1, end, tail, 0))
        repeat(100) { assertFalse(OrbitDriveLoudAudioEngine.playbackBusy(end + tail + it, end, tail, 0)) }
        assertTrue(OrbitDriveLoudAudioEngine.playbackBusy(end + tail, end, tail, 80))
        assertFalse(OrbitDriveLoudAudioEngine.playbackBusy(1, 0, tail, 0))
    }

    @Test fun onsetHangoverAndServerVadAgree() {
        assertEquals(220.0, OrbitDriveLoudAudioEngine.speechThreshold(80.0), 0.01)
        assertEquals(440.0, OrbitDriveLoudAudioEngine.speechThreshold(200.0), 0.01)
        assertEquals(40, OrbitDriveLoudAudioEngine.SPEECH_ONSET_FRAMES * 20)
        assertEquals(280, OrbitDriveLoudAudioEngine.HANGOVER_FRAMES * 20)
        val packet = OrbitDriveLiveAudioEngine.buildLiveSetupJson("test-live", "", "Kore",
            LiveVoiceMode.GEMINI_NATIVE_AUDIO, JsonArray(emptyList()))
        assertTrue(packet.contains("START_SENSITIVITY_HIGH"))
        assertTrue(packet.contains("\"silenceDurationMs\":280"))
        assertEquals(15000, OrbitDriveLiveAudioEngine.HEARTBEAT_TIMEOUT_MS)
        assertTrue(OrbitDriveLiveAudioEngine.PING_INTERVAL_MS < OrbitDriveLiveAudioEngine.HEARTBEAT_TIMEOUT_MS)
    }
}
