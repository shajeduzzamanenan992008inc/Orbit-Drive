package ai.orbitdrive.agent

import ai.orbitdrive.agent.automation.PlaybackControl
import ai.orbitdrive.agent.automation.ScreenCommands
import ai.orbitdrive.agent.automation.SmartTaskPilot
import ai.orbitdrive.agent.capabilities.ContactsAndCommsHub
import ai.orbitdrive.agent.capabilities.ImportantContacts
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.control.ExecutionOwner
import ai.orbitdrive.agent.control.ExecutionRoute
import ai.orbitdrive.agent.ui.CompanionStatus
import ai.orbitdrive.agent.ui.PrefPage
import ai.orbitdrive.agent.ui.mainPages
import ai.orbitdrive.agent.ui.searchPages
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test

class Session320Test {
    @Test fun fatherAndNepaliAliases() {
        assertEquals("father", ContactsAndCommsHub.canonicalAliasKey("Dad"))
        assertEquals("father", ContactsAndCommsHub.canonicalAliasKey("my father"))
        assertEquals("father", ContactsAndCommsHub.canonicalAliasKey("buba"))
        assertEquals("father", ContactsAndCommsHub.canonicalAliasKey("बुवा"))
        assertEquals("mother", ContactsAndCommsHub.canonicalAliasKey("aama"))
        assertNotNull(ImportantContacts.callAlias("Call to my father, Dad"))
        assertNotNull(ImportantContacts.callAlias("Call to dad"))
        assertNull(ImportantContacts.callAlias("Don't call my father"))
    }

    @Test fun messageButtonAndHeaderVerification() {
        assertEquals("message", SmartTaskPilot.parseInstantButtonClick("click on a message button"))
        assertEquals("message", SmartTaskPilot.parseInstantButtonClick("tap the message icon"))
        assertTrue(ScreenCommands.headerMatchesRecipient("Sandeep · Active now", "Sandeep"))
        assertTrue(ScreenCommands.headerMatchesRecipient("Sandeep\nOnline", "Sandeep"))
        assertFalse(ScreenCommands.headerMatchesRecipient("Sandeep Sharma", "Sandeep"))
        assertFalse(ScreenCommands.headerMatchesRecipient("Sand", "Sandeep"))
    }

    @Test fun autoReleaseAndTimedReelsScroll() {
        assertTrue(PlaybackControl.requestedReels("auto release scroll"))
        assertEquals(15, PlaybackControl.intervalSeconds("auto scroll reels every 15 seconds"))
        assertTrue(PlaybackControl.requestedReels("scroll every 12 seconds"))
        assertFalse(PlaybackControl.requestedReels("don't scroll every 12 seconds"))
    }

    @Test fun permissionsAndControlsVisibleInSettings() {
        assertTrue(mainPages.contains(PrefPage.ACCESS))
        assertTrue(mainPages.contains(PrefPage.PHONE))
        assertEquals(PrefPage.ACCESS, searchPages("screen control").first())
    }

    @Test fun emojiPapaAliasAndPhoneDedup() {
        assertEquals("Papa", ImportantContacts.callAlias("Call Papa 🥰😍🥰"))
        assertTrue(ScreenCommands.headerMatchesRecipient("Papa 🥰😍🥰", "Papa"))
        assertTrue(ContactsAndCommsHub.numbersMatch("+9779800000001", "980-0000001"))
        assertTrue(ContactsAndCommsHub.numbersMatch("+44 7700 900123", "07700900123"))
        assertFalse(ContactsAndCommsHub.numbersMatch("+19800000001", "+9779800000001"))
        assertEquals("+447700900123", ContactsAndCommsHub.normalizeToE164("0044 7700 900123"))
        assertEquals("+14155550100", ContactsAndCommsHub.normalizeToE164("+1 (415) 555-0100"))
        assertEquals("+4915100000000", ContactsAndCommsHub.normalizeToE164("015100000000", defaultRegionIso = "DE"))
        assertEquals("+819000000000", ContactsAndCommsHub.normalizeToE164("090-0000-0000", defaultRegionIso = "JP"))
        assertEquals("+6590000000", ContactsAndCommsHub.normalizeToE164("90000000", defaultRegionIso = "SG"))
        assertEquals("+2348000000000", ContactsAndCommsHub.normalizeToE164("08000000000", defaultRegionIso = "NG"))
        assertEquals("+971500000000", ContactsAndCommsHub.normalizeToE164("0500000000", defaultRegionIso = "AE"))
        assertEquals("+9779800000001", ContactsAndCommsHub.normalizeToE164("9800000001", defaultRegionIso = "NP"))
        assertNull(ContactsAndCommsHub.dialCodeForIso("XX"))
        assertNull(ContactsAndCommsHub.normalizeToE164("9000000000", defaultRegionIso = "XX"))
        assertEquals("+819000000000", ContactsAndCommsHub.normalizeToE164("011 81 90 0000 0000", defaultRegionIso = "US"))
    }

    @Test fun companionStatusDeepTaskPercentContract() {
        val normal = CompanionStatus("Thinking", percent = null, isDeepTask = false)
        assertFalse(normal.isDeepTask)
        assertNull(normal.percent)
        assertFalse(normal.format(1).contains("%"))

        val deep = CompanionStatus("Generating", percent = 42, isDeepTask = true)
        assertTrue(deep.isDeepTask)
        assertEquals(42, deep.percent)
        assertTrue(deep.format(2).contains("42%"))
    }

    @Test fun executionGateHonorsIgnoreUserPauseLease() {
        ExecutionControlGate.resetForSession()
        ExecutionControlGate.pauseByUserTakeover(reason = "test")
        assertNull(
            ExecutionControlGate.beginRun(
                owner = ExecutionOwner.MCP_TOOL,
                route = ExecutionRoute.ANTIGEM_MCP,
                ignoreUserPause = false
            )
        )
        val voiceLease = ExecutionControlGate.beginRun(
            owner = ExecutionOwner.VOICE_TASK,
            route = ExecutionRoute.LOCAL_REFLEX,
            preemptPrevious = true,
            ignoreUserPause = true
        )
        assertNotNull(voiceLease)
        assertTrue(ExecutionControlGate.ownsTurn(voiceLease!!))
        ExecutionControlGate.resetForSession()
    }

    @Test fun unifiedMedallionProgressAndSpeakingScale() {
        assertEquals(0f, ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeProgressSweepDeg(null), 0.01f)
        assertEquals(180f, ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeProgressSweepDeg(50), 0.01f)
        assertEquals(360f, ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeProgressSweepDeg(100), 0.01f)
        val idle = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(
            ai.orbitdrive.agent.service.VoiceOrbState.IDLE, 0f, 0f
        )
        val loading = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(
            ai.orbitdrive.agent.service.VoiceOrbState.IDLE, 0f, 0f, isLoadingProgress = true
        )
        val speaking = ai.orbitdrive.agent.overlay.OrbitDriveRobotView.computeSpeakingScale(
            ai.orbitdrive.agent.service.VoiceOrbState.SPEAKING, 0.8f, 0f
        )
        assertEquals(1.0f, idle, 0.001f)
        assertTrue(loading > idle && loading <= 1.03f)
        // Professionalism rule: body stays calm & rock-steady while speaking (ONLY the mouth animates!)
        assertTrue(speaking >= idle && speaking <= 1.03f)
    }

    @Test fun adaptiveBargeInAndFadeOutWorkOnLoudspeaker() {
        // Residual loudspeaker echo during "Tiger" explanation must NOT false-trigger
        assertFalse(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 1050.0, micZcr = 0.11f, speakerRms = 3500.0,
                echoCouplingRatio = 0.18, externalHeadsetActive = false
            )
        )
        // Non-vocal click/noise burst must NOT false-trigger
        assertFalse(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 3800.0, micZcr = 0.65f, speakerRms = 2000.0,
                echoCouplingRatio = 0.18, externalHeadsetActive = false
            )
        )
        // Clear human "No, no, explain Leopard" MUST trigger immediately even on loudspeaker
        assertTrue(
            ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.detectAdaptiveBargeIn(
                micRms = 2400.0, micZcr = 0.15f, speakerRms = 3500.0,
                echoCouplingRatio = 0.18, externalHeadsetActive = false
            )
        )
        // Soft fade-out ramps last PCM16 sample down to exact zero (click-free cut)
        val pcm = ByteArray(120)
        for (i in 0 until 60) {
            val s = 12000
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        ai.orbitdrive.agent.voice.OrbitDriveLoudAudioEngine.applySoftFadeOutPcm16(pcm, pcm.size, rampSamples = 48)
        val last = ((pcm[119].toInt() shl 8) or (pcm[118].toInt() and 0xFF)).toShort().toInt()
        assertEquals(0, last)
    }

    @Test fun cursorEventsNeverConflateRapidSwipePairs() {
        val received = mutableListOf<ai.orbitdrive.agent.service.CursorEvent>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val job = scope.launch {
            ai.orbitdrive.agent.service.McpState.cursorEvents.collect { received.add(it) }
        }
        try {
            ai.orbitdrive.agent.service.McpState.notifyCursorPoint(100f, 900f, press = true, travelMs = 50L, label = "Start")
            ai.orbitdrive.agent.service.McpState.notifyCursorPoint(100f, 200f, press = false, travelMs = 110L, label = "End")
            assertEquals(2, received.size)
            assertEquals(900f, received[0].yPx, 0.01f)
            assertEquals(200f, received[1].yPx, 0.01f)
            assertTrue(received[0].press)
            assertFalse(received[1].press)
        } finally {
            job.cancel()
        }
    }
}
