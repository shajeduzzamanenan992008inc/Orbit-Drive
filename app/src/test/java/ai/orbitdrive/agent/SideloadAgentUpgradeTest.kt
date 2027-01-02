package ai.orbitdrive.agent

import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AppNavigationAdapters
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ContactMatchResult
import ai.orbitdrive.agent.computeruse.MultiAppTaskPlanner
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.StepTraceBuffer
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.core.AutomationFeature
import ai.orbitdrive.agent.core.AutomationSettings
import ai.orbitdrive.agent.permissions.OrbitDrivePermissionsState
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SideloadAgentUpgradeTest {

    @Before
    fun setUp() {
        AndroidComputerUseEngine.resetForTest()
        StepTraceBuffer.clear()
    }

    private fun el(
        id: String,
        text: String = "",
        desc: String = "",
        hint: String = "",
        resId: String = "",
        top: Int = 400,
        bottom: Int = 520,
        clickable: Boolean = true,
        editable: Boolean = false,
        password: Boolean = false,
        focused: Boolean = false,
        index: Int = 0
    ) = ScreenElement(
        index = index,
        id = id,
        className = if (editable) "android.widget.EditText" else "android.widget.TextView",
        text = text,
        contentDescription = desc,
        hint = hint,
        resourceId = resId,
        bounds = IntRect(40, top, 1000, bottom),
        clickable = clickable,
        editable = editable,
        enabled = true,
        visible = true,
        focused = focused,
        password = password
    )

    @Test
    fun compoundEnglishCommandBuildsDraftFirstPlan() {
        val plan = MultiAppTaskPlanner.decompose(
            "Open WhatsApp, go to Fahim's chat, and type this message: I'm on my way"
        )
        assertNotNull(plan)
        val steps = plan!!.steps
        assertEquals(3, steps.size)
        assertEquals(ComputerActionType.OPEN_APP, steps[0].actionHint.type)
        assertEquals("WhatsApp", steps[0].targetApp)
        assertEquals(ComputerActionType.TAP, steps[1].actionHint.type)
        assertEquals("Fahim", steps[1].actionHint.targetQuery)
        assertEquals(ComputerActionType.TYPE_TEXT, steps[2].actionHint.type)
        assertEquals("I'm on my way", steps[2].actionHint.text)
        assertFalse(steps[2].actionHint.submitAfterType)
        assertFalse(steps[2].requiresConfirmation)
        assertEquals("draft_only", steps[2].riskCategory)
    }

    @Test
    fun compoundArrowNotationAndExplicitSendRequireConfirmation() {
        val draftPlan = MultiAppTaskPlanner.decompose("Open WhatsApp -> Fahim -> type hello there")
        assertNotNull(draftPlan)
        assertEquals(3, draftPlan!!.steps.size)
        assertEquals("Fahim", draftPlan.steps[1].actionHint.targetQuery)
        assertEquals("hello there", draftPlan.steps[2].actionHint.text)

        val sendPlan = MultiAppTaskPlanner.decompose("Open Telegram, go to Sara's chat, and send this message: See you soon")
        assertNotNull(sendPlan)
        assertEquals(4, sendPlan!!.steps.size)
        assertEquals("outbound_send", sendPlan.steps[3].riskCategory)
        assertTrue(sendPlan.steps[3].requiresConfirmation)
    }

    @Test
    fun compoundBanglaCommandBuildsDraftFirstPlan() {
        val plan = MultiAppTaskPlanner.decompose(
            "হোয়াটসঅ্যাপ খোলো, ফাহিমের চ্যাটে যাও এবং এই মেসেজটা টাইপ করো: আমি আসছি"
        )
        assertNotNull(plan)
        val steps = plan!!.steps
        assertEquals(3, steps.size)
        assertEquals("WhatsApp", steps[0].targetApp)
        assertEquals("ফাহিম", steps[1].actionHint.targetQuery)
        assertEquals("আমি আসছি", steps[2].actionHint.text)
        assertFalse(steps[2].actionHint.submitAfterType)
    }

    @Test
    fun appNavigationAdaptersResolveAllCoreAppsAndVerifyDraft() {
        assertEquals(AppNavigationAdapters.WHATSAPP, AppNavigationAdapters.forPackage("com.whatsapp"))
        assertEquals(AppNavigationAdapters.WHATSAPP, AppNavigationAdapters.forPackage("com.whatsapp.w4b"))
        assertEquals(AppNavigationAdapters.MESSENGER, AppNavigationAdapters.forPackage("com.facebook.orca"))
        assertEquals(AppNavigationAdapters.TELEGRAM, AppNavigationAdapters.forPackage("org.telegram.messenger"))
        assertEquals(AppNavigationAdapters.SMS, AppNavigationAdapters.forPackage("com.google.android.apps.messaging"))
        assertEquals(AppNavigationAdapters.PHONE, AppNavigationAdapters.forPackage("com.google.android.dialer"))
        assertEquals(AppNavigationAdapters.SETTINGS, AppNavigationAdapters.forPackage("com.android.settings"))

        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.whatsapp",
            windowId = 1,
            elements = listOf(
                el("#S1", desc = "Search", resId = "com.whatsapp:id/menuitem_search", top = 80, bottom = 180),
                el("#C1", text = "Hello Fahim", hint = "Message", resId = "com.whatsapp:id/entry", top = 2100, bottom = 2240, editable = true),
                el("#B1", desc = "Send", resId = "com.whatsapp:id/send", top = 2100, bottom = 2240)
            ),
            epochId = 10L
        )
        assertEquals("#S1", AppNavigationAdapters.findSearchTarget(obs)?.id)
        assertEquals("#C1", AppNavigationAdapters.findComposer(obs)?.id)
        assertEquals("#B1", AppNavigationAdapters.findSendButton(obs)?.id)
        val draftOk = AppNavigationAdapters.verifyDraft(obs, "Hello Fahim")
        assertTrue(draftOk.verified)
        assertFalse(draftOk.foundText.contains("Hello Fahim"))
    }

    @Test
    fun contactMatchingReturnsDisambiguationPromptWhenMultipleChatsMatch() {
        val obs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.whatsapp",
            windowId = 2,
            elements = listOf(
                el("#R1", text = "Fahim Ahmed", top = 360, bottom = 500),
                el("#R2", text = "Fahim Khan", top = 540, bottom = 680),
                el("#P1", text = "Fahim preview message", resId = "com.whatsapp:id/message_text", top = 500, bottom = 530)
            ),
            epochId = 11L
        )
        val match = AppNavigationAdapters.findContactMatches(obs, "Fahim", preferBangla = false)
        assertTrue(match is ContactMatchResult.Ambiguous)
        val amb = match as ContactMatchResult.Ambiguous
        assertEquals(2, amb.candidates.size)
        assertTrue(amb.prompt.contains("Fahim Ahmed"))
        assertTrue(amb.prompt.contains("Fahim Khan"))

        val bnMatch = AppNavigationAdapters.findContactMatches(obs, "Fahim", preferBangla = true) as ContactMatchResult.Ambiguous
        assertTrue(bnMatch.prompt.contains("একাধিক চ্যাট"))
    }

    @Test
    fun safetyGatePausesOnOtpConsentAndProtectedScreens() {
        val otpObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.bank",
            windowId = 3,
            elements = listOf(
                el("#T1", text = "Enter OTP verification code", top = 300, bottom = 400, clickable = false),
                el("#I1", hint = "Code", top = 500, bottom = 620, editable = true, focused = true)
            ),
            epochId = 12L
        )
        assertNotNull(AppNavigationAdapters.detectTakeoverReason(otpObs))
        val assessment = AndroidComputerUseEngine.validateActionRequest(
            ComputerActionRequest(type = ComputerActionType.TYPE_TEXT, text = "123456"),
            otpObs
        )
        assertEquals(SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION, assessment.decision)
        assertEquals("takeover_required", assessment.riskCategory)

        val protectedObs = otpObs.copy(isProtected = true)
        assertTrue(AppNavigationAdapters.detectTakeoverReason(protectedObs)?.contains("Take Over") == true)
        assertNull(AppNavigationAdapters.findDismissiblePopup(protectedObs.copy(dialogDetected = true)))
    }

    @Test
    fun popupDismissalAllowsBenignPromoButBlocksPermissionDialogs() {
        val benign = VisualGroundingAndObservation.buildObservation(
            packageName = "com.whatsapp",
            windowId = 4,
            elements = listOf(
                el("#D1", text = "Try new stickers!", top = 900, bottom = 1000, clickable = false),
                el("#D2", text = "Not now", top = 1100, bottom = 1200)
            ),
            epochId = 13L
        ).copy(dialogDetected = true)
        assertEquals("#D2", AppNavigationAdapters.findDismissiblePopup(benign)?.id)

        val perm = benign.copy(permissionDialogDetected = true)
        assertNull(AppNavigationAdapters.findDismissiblePopup(perm))
    }

    @Test
    fun stepTraceBufferRedactsSensitiveBodiesAndBoundsSize() {
        repeat(50) { idx ->
            StepTraceBuffer.record(
                stepNumber = idx,
                actionType = ComputerActionType.TYPE_TEXT,
                packageName = "com.whatsapp",
                targetLabel = "Message OTP 492817",
                outcome = "verified",
                latencyMs = 42L,
                typedTextLength = 19
            )
        }
        val traces = StepTraceBuffer.snapshot()
        assertEquals(StepTraceBuffer.MAX_ENTRIES, traces.size)
        val latest = traces.last()
        assertFalse(latest.targetLabel.contains("492817"))
        assertTrue(latest.targetLabel.contains("[redacted 19c]"))
        assertEquals(42L, latest.latencyMs)
    }

    @Test
    fun stuckScreenTriggersTakeoverAfterRepeatedIdenticalFingerprints() = runBlocking {
        val frozenObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.whatsapp",
            windowId = 9,
            elements = listOf(el("#B1", text = "Continue", top = 600, bottom = 700)),
            epochId = 20L
        )
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = frozenObs.copy(timestampMs = System.currentTimeMillis())
        }
        val executor = object : ComputerActionExecutor {
            override suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome =
                ActionExecutionOutcome(dispatched = true, verified = true, detail = "ok", nextObservation = frozenObs)
        }
        val actions = List(5) {
            ComputerActionRequest(type = ComputerActionType.WAIT_FOR_STATE, expectedState = "tick_$it")
        }
        val finalState = AndroidComputerUseEngine.runBoundedWorkflow(
            goal = "Wait loop test",
            plannedActions = actions,
            observer = observer,
            executor = executor
        )
        assertEquals(ComputerUseState.USER_TAKEOVER, finalState.state)
        assertTrue(finalState.executionStatus.contains("Take Over"))
    }

    @Test
    fun playSafeManifestStrictlyIsolatesSideloadOnlyPermissionsAndServices() {
        val manifest = File("src/main/AndroidManifest.xml").let {
            if (it.exists()) it else File("app/src/main/AndroidManifest.xml")
        }
        assertTrue("Expected main AndroidManifest.xml to exist", manifest.exists())
        val xml = manifest.readText()
        val forbiddenInPlaySafe = listOf(
            "MANAGE_EXTERNAL_STORAGE",
            "SYSTEM_ALERT_WINDOW",
            "FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "BIND_ACCESSIBILITY_SERVICE",
            "BIND_NOTIFICATION_LISTENER_SERVICE",
            "OrbitDriveAccessibilityService",
            "OrbitDriveNotificationService",
            "OverlayService",
            "SEND_SMS",
            "CALL_PHONE",
            "READ_CONTACTS"
        )
        forbiddenInPlaySafe.forEach { token ->
            assertFalse("Sideload-only token leaked into main manifest: $token", xml.contains(token))
        }
        assertEquals(28, AutomationFeature.entries.size)
        assertEquals(8, AutomationFeature.entries.count { it.requiresScreenControlBuild })
        val permsState = OrbitDrivePermissionsState()
        assertEquals(if (BuildConfig.ENABLE_SCREEN_CONTROL) 18 else 10, permsState.totalAvailableCount)
    }

    @Test
    fun observationSourcePreservesMediaProjectionFallbackMetadata() {
        val fallbackObs = VisualGroundingAndObservation.buildObservation(
            packageName = "com.example.webview",
            windowId = 5,
            elements = emptyList(),
            epochId = 15L,
            source = ObservationSource.MEDIA_PROJECTION
        ).copy(screenshotBytes = byteArrayOf(1, 2, 3))
        assertEquals(ObservationSource.MEDIA_PROJECTION, fallbackObs.source)
        assertTrue(fallbackObs.summary.contains("img"))
    }
}
