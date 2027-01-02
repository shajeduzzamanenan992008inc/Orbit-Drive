package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.AiResponseSpeed
import ai.orbitdrive.agent.brain.ModelSpeedResolver
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.BanglaEnglishIntentParser
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseSessionStore
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
import ai.orbitdrive.agent.computeruse.DrawPoint
import ai.orbitdrive.agent.computeruse.DrawStroke
import ai.orbitdrive.agent.computeruse.FreehandDrawingState
import ai.orbitdrive.agent.computeruse.InteractionSpeed
import ai.orbitdrive.agent.computeruse.InteractionSpeedConfig
import ai.orbitdrive.agent.computeruse.OverlayVisualSettings
import ai.orbitdrive.agent.computeruse.TextAnnotation
import ai.orbitdrive.agent.control.AndroidControlShortcuts
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.BrainProviderType
import ai.orbitdrive.agent.core.ExplicitVaultStore
import ai.orbitdrive.agent.core.HighlightMemoryStore
import ai.orbitdrive.agent.core.MemoryMode
import ai.orbitdrive.agent.core.MemoryStore
import ai.orbitdrive.agent.core.OrbitDriveBrainMemoryDb
import ai.orbitdrive.agent.core.PersonalMemory
import ai.orbitdrive.agent.automation.SmartTaskPilot
import ai.orbitdrive.agent.voice.SmartLocalBrain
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkydiveFinalParityTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        FreehandDrawingState.resetForTest()
        AndroidControlShortcuts.resetEscapeTrackerForTest()
        val ctx = RuntimeEnvironment.getApplication()
        PersonalMemory.resetForTest(ctx)
        OrbitDriveBrainMemoryDb.resetInstanceForTest()
    }

    @After
    fun tearDown() {
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        FreehandDrawingState.resetForTest()
        AndroidControlShortcuts.resetEscapeTrackerForTest()
        val ctx = RuntimeEnvironment.getApplication()
        PersonalMemory.resetForTest(ctx)
        OrbitDriveBrainMemoryDb.resetInstanceForTest()
    }

    @Test
    fun earlyActionFiresOnSafePartialAndDeduplicatesRepeats() {
        val launched = mutableListOf<String>()
        AndroidComputerUseEngine.earlyActionExecutor = { req ->
            launched.add(req.appName)
            true
        }

        AndroidComputerUseEngine.handlePartialSpeech("Open Chrome and search for weather")
        AndroidComputerUseEngine.handlePartialSpeech("Open Chrome and search for weather today")
        AndroidComputerUseEngine.handlePartialSpeech("Open Chrome and search for weather today in Dhaka")

        assertEquals(listOf("Chrome"), launched)
        assertEquals("Chrome", AndroidComputerUseEngine.pendingEarlyAction.value?.appName)
        assertTrue(AndroidComputerUseEngine.taskState.value.earlyActionStatus.contains("Chrome"))
    }

    @Test
    fun contradictoryPartialInvalidatesPendingEarlyAction() {
        val launched = mutableListOf<String>()
        AndroidComputerUseEngine.earlyActionExecutor = { req ->
            launched.add(req.appName)
            true
        }
        AndroidComputerUseEngine.startTask("Open Chrome", nowMs = 1_000L)
        AndroidComputerUseEngine.handlePartialSpeech("Open Chrome")
        assertEquals("Chrome", AndroidComputerUseEngine.pendingEarlyAction.value?.appName)
        val epochBefore = AndroidComputerUseEngine.currentEpoch()

        AndroidComputerUseEngine.handlePartialSpeech("Actually, open YouTube instead")

        assertNull(AndroidComputerUseEngine.pendingEarlyAction.value)
        assertTrue(AndroidComputerUseEngine.currentEpoch() > epochBefore)
        assertEquals("YouTube", AndroidComputerUseEngine.peekPendingRedirect()?.newAppOrGoal)
    }

    @Test
    fun unsafePartialCommandsNeverExecuteEarly() {
        val launched = mutableListOf<String>()
        AndroidComputerUseEngine.earlyActionExecutor = { req ->
            launched.add(req.appName)
            true
        }

        val unsafeUtterances = listOf(
            "Open Chrome and delete my history",
            "Open Gmail and send an email",
            "Open Bank and transfer money",
            "Open Wallet and pay now",
            "Open Notes and show password"
        )
        unsafeUtterances.forEach { AndroidComputerUseEngine.handlePartialSpeech(it) }

        assertTrue("Expected zero early launches for unsafe partials, got $launched", launched.isEmpty())
        assertNull(AndroidComputerUseEngine.pendingEarlyAction.value)
    }

    @Test
    fun partialInterruptionCancelsPendingEarlyAction() {
        AndroidComputerUseEngine.earlyActionExecutor = { true }

        AndroidComputerUseEngine.handlePartialSpeech("Open Spotify")
        assertNotNull(AndroidComputerUseEngine.pendingEarlyAction.value)

        AndroidComputerUseEngine.handlePartialSpeech("stop scrolling")
        assertNull(AndroidComputerUseEngine.pendingEarlyAction.value)

        AndroidComputerUseEngine.handlePartialSpeech("Open Maps")
        assertNotNull(AndroidComputerUseEngine.pendingEarlyAction.value)

        AndroidComputerUseEngine.handlePartialSpeech("pause")
        assertNull(AndroidComputerUseEngine.pendingEarlyAction.value)
        assertTrue(ExecutionControlGate.isUserPaused())
    }

    @Test
    fun freehandDrawingSupportsMultiStrokeUndoRedoEraserClearRotationAndExpiry() {
        val s1 = DrawStroke(
            id = "s1",
            points = listOf(DrawPoint(0.2f, 0.3f, toolType = "stylus"), DrawPoint(0.4f, 0.5f, toolType = "stylus")),
            colorHex = "#70EEFF",
            widthDp = 4f,
            createdAtMs = 1_000L,
            expiresAtMs = Long.MAX_VALUE
        )
        val aiStroke = DrawStroke(
            id = "ai1",
            points = listOf(DrawPoint(0.5f, 0.5f)),
            colorHex = "#34D399",
            widthDp = 6f,
            isAiGenerated = true,
            createdAtMs = 1_000L,
            expiresAtMs = 5_000L
        )
        val eraser = DrawStroke(
            id = "er1",
            points = listOf(DrawPoint(0.2f, 0.3f)),
            isEraser = true,
            widthDp = 10f
        )

        assertTrue(FreehandDrawingState.addStroke(s1))
        assertTrue(FreehandDrawingState.addStroke(aiStroke))
        assertTrue(FreehandDrawingState.addStroke(eraser))
        assertEquals(3, FreehandDrawingState.strokes.value.size)
        assertTrue(FreehandDrawingState.canUndo.value)

        // Undo & redo
        assertTrue(FreehandDrawingState.undo())
        assertEquals(2, FreehandDrawingState.strokes.value.size)
        assertTrue(FreehandDrawingState.canRedo.value)
        assertTrue(FreehandDrawingState.redo())
        assertEquals(3, FreehandDrawingState.strokes.value.size)

        // Expire stale AI stroke while keeping permanent user strokes
        assertEquals(1, FreehandDrawingState.pruneExpired(nowMs = 6_000L))
        assertEquals(listOf("s1", "er1"), FreehandDrawingState.strokes.value.map { it.id })

        // Clear all is undoable
        FreehandDrawingState.clearAll()
        assertTrue(FreehandDrawingState.strokes.value.isEmpty())
        assertTrue(FreehandDrawingState.undo())
        assertEquals(2, FreehandDrawingState.strokes.value.size)

        // Rotation projection round-trip (0 -> 90 -> 180 -> 270 -> 0)
        val (x1, y1) = FreehandDrawingState.projectPointForRotation(0.2f, 0.8f, 0, 1)
        val (x2, y2) = FreehandDrawingState.projectPointForRotation(x1, y1, 1, 2)
        val (x3, y3) = FreehandDrawingState.projectPointForRotation(x2, y2, 2, 3)
        val (x0, y0) = FreehandDrawingState.projectPointForRotation(x3, y3, 3, 0)
        assertEquals(0.2f, x0, 0.001f)
        assertEquals(0.8f, y0, 0.001f)
    }

    @Test
    fun overlayVisualSettingsPersistsIndependentColorsAlphaAndStrokeWidth() {
        val ctx = RuntimeEnvironment.getApplication()
        val custom = OverlayVisualSettings(
            accentColorHex = "#34D399",
            textColorHex = "#FDE68A",
            backgroundColorHex = "#1E293B",
            alpha = 0.72f,
            strokeColorHex = "#F87171",
            strokeWidthDp = 6.5f,
            highlightStyle = "ring",
            annotationsVisible = true,
            textScale = 1.25f,
            animationsEnabled = false
        )
        AndroidComputerUseEngine.updateOverlaySettings(custom)
        val state = AndroidComputerUseEngine.taskState.value.copy(
            sessionId = "sess_overlay_test",
            taskId = "task_overlay_test",
            goal = "Test overlay persistence",
            state = ComputerUseState.PAUSED
        )
        ComputerUseSessionStore.save(ctx, state)

        AndroidComputerUseEngine.resetForTest()
        assertTrue(AndroidComputerUseEngine.restoreRecoverableSession(ctx, expectedSessionId = "sess_overlay_test"))
        val restored = AndroidComputerUseEngine.taskState.value.overlaySettings
        assertEquals("#34D399", restored.accentColorHex)
        assertEquals("#FDE68A", restored.textColorHex)
        assertEquals("#1E293B", restored.backgroundColorHex)
        assertEquals(0.72f, restored.alpha, 0.001f)
        assertEquals("#F87171", restored.strokeColorHex)
        assertEquals(6.5f, restored.strokeWidthDp, 0.001f)
        assertEquals("ring", restored.highlightStyle)
        assertEquals(1.25f, restored.textScale, 0.001f)
        assertFalse(restored.animationsEnabled)
    }

    @Test
    fun overlayVisualSettingsRejectsInvalidHexAndClampsBounds() {
        AndroidComputerUseEngine.updateOverlaySettings(
            OverlayVisualSettings(
                accentColorHex = "not-a-color",
                textColorHex = "bad",
                backgroundColorHex = "#12",
                alpha = 0.02f,
                strokeWidthDp = 99f
            )
        )
        val normalized = AndroidComputerUseEngine.overlaySettings.value
        assertEquals("#70EEFF", normalized.accentColorHex)
        assertEquals("#FFFFFF", normalized.textColorHex)
        assertEquals("#0B1220", normalized.backgroundColorHex)
        assertEquals(0.25f, normalized.alpha, 0.001f)
        assertEquals(16.0f, normalized.strokeWidthDp, 0.001f)
    }

    @Test
    fun modelSpeedResolverUsesRealModelsAndSafelyFallsBack() {
        // Gemini Pro -> real gemini-3.8-flash when FAST requested
        val geminiProFast = ModelSpeedResolver.resolve(
            provider = BrainProviderType.GEMINI_FREE,
            configuredModel = "gemini-2.5-pro",
            requestedSpeed = AiResponseSpeed.FAST,
            isLiveAudio = false
        )
        assertTrue(geminiProFast.fasterTierSupported)
        assertEquals("gemini-3.8-flash", geminiProFast.effectiveModel)

        // Gemini Live Extended Thinking -> real gemini-3.8-live when FAST requested
        val liveFast = ModelSpeedResolver.resolve(
            provider = BrainProviderType.GEMINI_FREE,
            configuredModel = "gemini-3.8-live-extended-thinking",
            requestedSpeed = AiResponseSpeed.FAST,
            isLiveAudio = true
        )
        assertTrue(liveFast.fasterTierSupported)
        assertEquals("gemini-3.8-live", liveFast.effectiveModel)

        // Groq Free has no separate fast tier -> keeps provider & configured model honestly
        val groqFast = ModelSpeedResolver.resolve(
            provider = BrainProviderType.GROQ_FREE,
            configuredModel = "openai/gpt-oss-20b",
            requestedSpeed = AiResponseSpeed.FAST
        )
        assertFalse(groqFast.fasterTierSupported)
        assertEquals(BrainProviderType.GROQ_FREE, groqFast.provider)
        assertEquals("openai/gpt-oss-20b", groqFast.effectiveModel)

        // OpenRouter Free & Local never silently switch providers
        val localFast = ModelSpeedResolver.resolve(
            provider = BrainProviderType.LOCAL_OPENAI,
            configuredModel = "qwen2.5:1.5b",
            requestedSpeed = AiResponseSpeed.FAST
        )
        assertFalse(localFast.fasterTierSupported)
        assertEquals(BrainProviderType.LOCAL_OPENAI, localFast.provider)
        assertEquals("qwen2.5:1.5b", localFast.effectiveModel)
    }

    @Test
    fun multiStoreMemoryResetWipesAllPersonalDataAndPreservesCredentials() {
        val ctx = RuntimeEnvironment.getApplication()
        // Seed API key & MCP bearer token (must survive reset)
        AgentPrefs.setBrainApiKey(ctx, "AIzaSyTestFakeKeyDoNotDelete123456789")
        val mcpToken = AgentPrefs.getOrCreateToken(ctx)

        // Seed Markdown memory + opt-in history log
        MemoryStore.setSaveHistory(ctx, true)
        assertNotNull(
            MemoryStore.saveMemory(
                ctx,
                name = "favorite-drink",
                text = "User loves iced matcha",
                mode = MemoryMode.ALWAYS,
                description = "Favorite drink"
            )
        )
        MemoryStore.recordChatTurn(ctx, "Remember my coffee order", "Noted.")
        assertEquals(1, MemoryStore.listAll(ctx).size)
        assertEquals(1, MemoryStore.historyCount(ctx))

        // Seed PersonalMemory media recall
        PersonalMemory.recordMedia(ctx, "lofi beats", "com.google.android.youtube")
        assertNotNull(PersonalMemory.lastMedia(ctx))

        // Seed SQLite brain DB
        val db = OrbitDriveBrainMemoryDb.getInstance(ctx)
        db.upsertFact("habit", "wake_time", "7am", importance = 4)
        db.saveTurn("sess_1", "user", "Good morning")
        assertTrue(db.searchFacts(limit = 10).isNotEmpty())
        assertTrue(db.getRecentHistory(limit = 10).isNotEmpty())

        // Seed pinned notes, reminders, and highlight memory
        val vault = ExplicitVaultStore.getInstance(ctx)
        vault.clearForTest()
        HighlightMemoryStore.clearForTest(ctx)
        assertTrue(vault.pinExplicitNoteAsync("wake_time", "User wakes at 7am"))
        assertTrue(vault.scheduleReminderAsync("Call bank", "2030-01-01"))
        assertTrue(HighlightMemoryStore.remember(ctx, "drink", "User loves iced matcha"))
        assertEquals(1, vault.noteCount())
        // Pinned vault notes are mirrored into HighlightMemoryStore, plus the direct highlight above.
        assertEquals(2, HighlightMemoryStore.getHighlights(ctx).size)

        // Seed Computer Use session store
        ComputerUseSessionStore.save(
            ctx,
            AndroidComputerUseEngine.taskState.value.copy(
                sessionId = "sess_mem_reset",
                taskId = "task_mem_reset",
                goal = "Open Calculator",
                state = ComputerUseState.PAUSED
            )
        )
        assertNotNull(ComputerUseSessionStore.load(ctx))

        // Execute coordinated reset
        val report = MemoryStore.resetAllPersonalData(ctx)
        // 1 direct Markdown memory + 1 mirrored durable fact from OrbitDriveBrainMemoryDb.upsertFact()
        assertEquals(2, report.memoryFilesDeleted)
        assertEquals(1, report.historyFilesDeleted)
        assertTrue(report.sqliteCleared)
        assertTrue(report.mediaPrefsCleared)
        assertTrue(report.taskHistoryCleared)
        assertTrue(report.explicitVaultCleared)

        // Verify all personal stores empty immediately and in prompt context
        assertTrue(MemoryStore.items.value.isEmpty())
        assertEquals(0, MemoryStore.historyCount(ctx))
        assertNull(PersonalMemory.lastMedia(ctx))
        assertTrue(db.searchFacts(limit = 10).isEmpty())
        assertTrue(db.getRecentHistory(limit = 10).isEmpty())
        assertNull(ComputerUseSessionStore.load(ctx))
        assertEquals(0, vault.noteCount())
        assertTrue(HighlightMemoryStore.getHighlights(ctx).isEmpty())
        assertFalse(MemoryStore.buildPromptContext(ctx, "drink").contains("matcha", ignoreCase = true))

        // Verify credentials & unrelated preferences untouched
        assertEquals("AIzaSyTestFakeKeyDoNotDelete123456789", AgentPrefs.getBrainApiKey(ctx))
        assertEquals(mcpToken, AgentPrefs.getOrCreateToken(ctx))
    }

    @Test
    fun computerUseSessionStore_redactsSecretsFromPersistedFields() {
        val ctx = RuntimeEnvironment.getApplication()
        ComputerUseSessionStore.save(
            ctx,
            AndroidComputerUseEngine.taskState.value.copy(
                sessionId = "sess_secret_test",
                taskId = "task_secret_test",
                goal = "Email key AIzaSyTestFakeKeyDoNotDelete123456789 to contact",
                customInstructions = "Use bearer ghp_123456789012345678901234567890123456",
                state = ComputerUseState.PAUSED
            )
        )
        val loaded = ComputerUseSessionStore.load(ctx)
        assertNotNull(loaded)
        val saved = loaded!!
        assertFalse(saved.goal.contains("AIzaSyTestFakeKeyDoNotDelete123456789"))
        assertTrue(saved.goal.contains("[REDACTED]"))
        assertFalse(saved.customInstructions.contains("ghp_123456789012345678901234567890123456"))
        assertTrue(saved.customInstructions.contains("[REDACTED]"))
    }

    @Test
    fun doubleEscapeEmergencyStopRespectsWindowAndResets() {
        assertFalse(AndroidControlShortcuts.registerEscapePress(nowMs = 1_000L))
        // Too slow (> 700ms) -> must NOT trigger
        assertFalse(AndroidControlShortcuts.registerEscapePress(nowMs = 1_850L))
        // Within 700ms of 1_850 -> MUST trigger
        assertTrue(AndroidControlShortcuts.registerEscapePress(nowMs = 2_400L))
        // Immediately following 3rd press starts a fresh window (must NOT double-fire)
        assertFalse(AndroidControlShortcuts.registerEscapePress(nowMs = 2_500L))
    }

    @Test
    fun whatsappAndYouTubeCrossAppParsersUseProductionPaths() {
        val whatsappOrder = SmartTaskPilot.buildMessageOrder(
            appName = "whatsapp",
            recipient = "Fahima",
            message = "Hi"
        )
        assertNotNull(whatsappOrder)
        assertEquals("whatsapp", whatsappOrder!!.appKey)
        assertEquals("com.whatsapp", whatsappOrder.candidatePackages.first())
        assertEquals("Fahima", whatsappOrder.recipient)
        assertEquals("Hi", whatsappOrder.messageText)

        val youtubeQuery = SmartLocalBrain.extractYouTubeQuery(
            "open YouTube and play lo-fi beats"
        )
        assertEquals("lo-fi beats", youtubeQuery)

        val ordinal = BanglaEnglishIntentParser.parse("play the first video")
        assertTrue(ordinal is ParsedComputerIntent.SelectOrdinal)
        assertEquals(1, (ordinal as ParsedComputerIntent.SelectOrdinal).ordinal)
    }

    @Test
    fun textAnnotationsSupportSanitizationUndoRedoExpiryAndClearAll() {
        val permanent = TextAnnotation(
            id = "t1",
            text = "Tap\nhere\rnow",
            xNorm = -0.5f,
            yNorm = 1.4f,
            colorHex = "not-a-color",
            textScale = 3.0f,
            createdAtMs = 1_000L
        )
        val expiring = TextAnnotation(
            id = "t_ai",
            text = "AI hint",
            xNorm = 0.5f,
            yNorm = 0.5f,
            colorHex = "#34d399",
            isAiGenerated = true,
            createdAtMs = 1_000L,
            expiresAtMs = 5_000L
        )
        val stroke = DrawStroke(
            id = "s_mix",
            points = listOf(DrawPoint(0.2f, 0.2f), DrawPoint(0.4f, 0.4f))
        )

        assertFalse(FreehandDrawingState.addTextAnnotation(TextAnnotation(text = "   \n  ", xNorm = 0.5f, yNorm = 0.5f)))
        assertTrue(FreehandDrawingState.addTextAnnotation(permanent))
        assertTrue(FreehandDrawingState.addStroke(stroke))
        assertTrue(FreehandDrawingState.addTextAnnotation(expiring))

        val saved = FreehandDrawingState.textAnnotations.value.first()
        assertEquals("Tap here now", saved.text)
        assertEquals(0.03f, saved.xNorm, 0.001f)
        assertEquals(0.96f, saved.yNorm, 0.001f)
        assertEquals("#70EEFF", saved.colorHex)
        assertEquals(1.5f, saved.textScale, 0.001f)
        assertEquals(2, FreehandDrawingState.textAnnotations.value.size)
        assertEquals(1, FreehandDrawingState.strokes.value.size)

        // Undo/Redo spans both strokes and text annotations
        assertTrue(FreehandDrawingState.undo())
        assertEquals(1, FreehandDrawingState.textAnnotations.value.size)
        assertTrue(FreehandDrawingState.redo())
        assertEquals(2, FreehandDrawingState.textAnnotations.value.size)

        // Expiry removes only stale AI annotation
        assertEquals(1, FreehandDrawingState.pruneExpired(nowMs = 6_000L))
        assertEquals(listOf("t1"), FreehandDrawingState.textAnnotations.value.map { it.id })

        // Clear all clears both and is undoable
        FreehandDrawingState.clearAll()
        assertTrue(FreehandDrawingState.strokes.value.isEmpty())
        assertTrue(FreehandDrawingState.textAnnotations.value.isEmpty())
        assertTrue(FreehandDrawingState.undo())
        assertEquals(1, FreehandDrawingState.strokes.value.size)
        assertEquals(1, FreehandDrawingState.textAnnotations.value.size)
    }

    @Test
    fun startTaskAndClearHistoryPreserveInteractionSpeedAndScreenStreamStatus() {
        val customSpeed = InteractionSpeedConfig(
            mode = InteractionSpeed.CUSTOM,
            customDurationScale = 1.6f,
            customSettleMs = 640L
        )
        AndroidComputerUseEngine.setInteractionSpeed(customSpeed)
        AndroidComputerUseEngine.updateScreenStreamStatus(
            state = "STREAMING_ACTIVE",
            frames = 42L,
            resolution = "720x1280",
            rotation = 1
        )

        AndroidComputerUseEngine.startTask("Open calculator")
        var state = AndroidComputerUseEngine.taskState.value
        assertEquals(InteractionSpeed.CUSTOM, state.interactionSpeed.mode)
        assertEquals(1.6f, state.interactionSpeed.customDurationScale, 0.001f)
        assertEquals(640L, state.interactionSpeed.customSettleMs)
        assertEquals("STREAMING_ACTIVE", state.screenStreamState)
        assertEquals(42L, state.screenStreamFrames)
        assertEquals("720x1280", state.screenStreamResolution)
        assertEquals(1, state.screenStreamRotation)

        AndroidComputerUseEngine.clearTaskHistory()
        state = AndroidComputerUseEngine.taskState.value
        assertEquals(InteractionSpeed.CUSTOM, state.interactionSpeed.mode)
        assertEquals(640L, state.interactionSpeed.customSettleMs)
        assertEquals("STREAMING_ACTIVE", state.screenStreamState)
        assertEquals(42L, state.screenStreamFrames)
    }

    @Test
    fun userInteractionDetectedYieldsHumanPriorityAndInvalidatesBoundTokens() {
        SafetyFloorAndTaintGuard.clearAllTokensForTest()
        SafetyFloorAndTaintGuard.resetYieldFlag()
        ExecutionControlGate.resetForTest()

        val token = SafetyFloorAndTaintGuard.mintBoundApprovalToken(
            actionKey = "tap_send",
            packageName = "com.example.chat",
            fingerprintFnv1a = 12345L
        )
        assertEquals(1, SafetyFloorAndTaintGuard.activeBoundTokenCount())

        AndroidComputerUseEngine.startTask("Send draft")
        // Mint again after startTask (since startTask clears stale tokens)
        val activeToken = SafetyFloorAndTaintGuard.mintBoundApprovalToken(
            actionKey = "tap_send",
            packageName = "com.example.chat",
            fingerprintFnv1a = 12345L
        )
        assertTrue(activeToken.isNotBlank() && token != activeToken)
        assertEquals(1, SafetyFloorAndTaintGuard.activeBoundTokenCount())

        AndroidComputerUseEngine.onUserInteractionDetected("Real human touch")
        assertTrue(SafetyFloorAndTaintGuard.hasHumanYielded())
        assertEquals(0, SafetyFloorAndTaintGuard.activeBoundTokenCount())
        assertTrue(ExecutionControlGate.timeline.value.userPaused)
        SafetyFloorAndTaintGuard.resetYieldFlag()
        ExecutionControlGate.resetForTest()
    }

    @Test
    fun syncCustomInstructionsFromPrefsRespectsOverwriteFlag() {
        val ctx = RuntimeEnvironment.getApplication()
        AgentPrefs.setCustomInstructions(ctx, "Block: delete, uninstall")
        AndroidComputerUseEngine.setCustomInstructions("")

        AndroidComputerUseEngine.syncCustomInstructionsFromPrefs(ctx, overwrite = false)
        assertEquals("Block: delete, uninstall", AndroidComputerUseEngine.taskState.value.customInstructions)
        assertTrue(AndroidComputerUseEngine.taskState.value.blockedKeywords.contains("delete"))

        // Non-overwrite keeps existing live rules
        AndroidComputerUseEngine.setCustomInstructions("Avoid: reset")
        AndroidComputerUseEngine.syncCustomInstructionsFromPrefs(ctx, overwrite = false)
        assertEquals("Avoid: reset", AndroidComputerUseEngine.taskState.value.customInstructions)

        // Overwrite replaces from preferences
        AndroidComputerUseEngine.syncCustomInstructionsFromPrefs(ctx, overwrite = true)
        assertEquals("Block: delete, uninstall", AndroidComputerUseEngine.taskState.value.customInstructions)
    }

    @Test
    fun banglaEnglishParserSupportsSwipeScreenshotAndPhoneModes() {
        val swipeLeft = BanglaEnglishIntentParser.parse("swipe left")
        assertTrue(swipeLeft is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.SWIPE, (swipeLeft as ParsedComputerIntent.Action).request.type)
        assertEquals("left", swipeLeft.request.direction)

        val bnSwipeRight = BanglaEnglishIntentParser.parse("ডানে সোয়াইপ করো")
        assertTrue(bnSwipeRight is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.SWIPE, (bnSwipeRight as ParsedComputerIntent.Action).request.type)
        assertEquals("right", bnSwipeRight.request.direction)

        val screenshot = BanglaEnglishIntentParser.parse("স্ক্রিনশট নাও")
        assertTrue(screenshot is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.CAPTURE_SCREEN, (screenshot as ParsedComputerIntent.Action).request.type)

        val wifi = BanglaEnglishIntentParser.parse("ওয়াইফাই চালু করো")
        assertTrue(wifi is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.OPEN_SETTING, (wifi as ParsedComputerIntent.Action).request.type)
        assertEquals("wifi", wifi.request.settingKey)

        val airplane = BanglaEnglishIntentParser.parse("turn on airplane mode")
        assertTrue(airplane is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.OPEN_SETTING, (airplane as ParsedComputerIntent.Action).request.type)
        assertEquals("airplane", airplane.request.settingKey)

        val hotspot = BanglaEnglishIntentParser.parse("open hotspot")
        assertTrue(hotspot is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.OPEN_SETTING, (hotspot as ParsedComputerIntent.Action).request.type)
        assertEquals("hotspot", hotspot.request.settingKey)
    }

    @Test
    fun liveToolsDispatcherDeclaresAllRequestedPhoneControlTools() {
        val ctx = RuntimeEnvironment.getApplication()
        val db = OrbitDriveBrainMemoryDb(ctx)
        val backend = ai.orbitdrive.agent.agent.PhoneAgentBackend(ctx)
        val dispatcher = ai.orbitdrive.agent.voice.OrbitDriveLiveToolsDispatcher(
            context = ctx,
            memoryDb = db,
            backend = backend
        )
        val declaredNames = dispatcher.buildFunctionDeclarations()
            .mapNotNull { (it as? kotlinx.serialization.json.JsonObject)?.get("name") }
            .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            .toSet()

        val required = setOf(
            "scroll", "swipe", "pinch_zoom", "capture_photo", "switch_camera",
            "screen_record", "set_volume", "global_action", "call_contact_request",
            "set_flashlight", "set_dnd", "set_auto_rotate", "set_screen_timeout",
            "open_settings_page"
        )
        assertTrue("Missing tools: ${required - declaredNames}", declaredNames.containsAll(required))
        val backendToolNames = backend.listTools().map { it.name }.toSet()
        assertTrue(backendToolNames.contains("switch_camera"))
        assertTrue(backendToolNames.contains("screen_record"))
    }

    @Test
    fun freehandIndividualDeletionAndSelectiveClearSupportUndo() {
        val s1 = DrawStroke(id = "s_a", points = listOf(DrawPoint(0.1f, 0.1f), DrawPoint(0.3f, 0.3f)))
        val s2 = DrawStroke(id = "s_b", points = listOf(DrawPoint(0.2f, 0.2f), DrawPoint(0.4f, 0.4f)))
        val n1 = TextAnnotation(id = "n_a", text = "First", xNorm = 0.2f, yNorm = 0.2f)
        val n2 = TextAnnotation(id = "n_b", text = "Second", xNorm = 0.6f, yNorm = 0.6f)

        assertTrue(FreehandDrawingState.addStroke(s1))
        assertTrue(FreehandDrawingState.addStroke(s2))
        assertTrue(FreehandDrawingState.addTextAnnotation(n1))
        assertTrue(FreehandDrawingState.addTextAnnotation(n2))

        assertTrue(FreehandDrawingState.removeStroke("s_a"))
        assertEquals(listOf("s_b"), FreehandDrawingState.strokes.value.map { it.id })
        assertTrue(FreehandDrawingState.removeTextAnnotation("n_a"))
        assertEquals(listOf("n_b"), FreehandDrawingState.textAnnotations.value.map { it.id })

        // Undo restores n_a without losing s_b
        assertTrue(FreehandDrawingState.undo())
        assertEquals(listOf("n_a", "n_b"), FreehandDrawingState.textAnnotations.value.map { it.id })

        // Selective clear removes only notes while keeping drawings
        assertEquals(2, FreehandDrawingState.clearTextAnnotationsOnly())
        assertTrue(FreehandDrawingState.textAnnotations.value.isEmpty())
        assertEquals(1, FreehandDrawingState.strokes.value.size)

        // Selective clear removes only drawings
        assertEquals(1, FreehandDrawingState.clearDrawingsOnly())
        assertTrue(FreehandDrawingState.strokes.value.isEmpty())

        // Undo restores drawings cleanly
        assertTrue(FreehandDrawingState.undo())
        assertEquals(1, FreehandDrawingState.strokes.value.size)

        // Clear pointer does not throw on headless JVM
        FreehandDrawingState.clearPointer()
    }

    @Test
    fun skydiveUsageTrackerPausesAtThresholdAndPreservesDraft() {
        val ctx = RuntimeEnvironment.getApplication()
        ai.orbitdrive.agent.core.SkydiveUsageTracker.resetDailyCounters(ctx)
        ai.orbitdrive.agent.core.SkydiveUsageTracker.setThresholdMinutes(ctx, 15)

        val pausedBefore = ai.orbitdrive.agent.core.SkydiveUsageTracker.recordListeningSeconds(
            ctx, seconds = 600L, inBackground = true, currentDraft = "Open Settings"
        )
        assertFalse(pausedBefore)
        assertEquals(600L, ai.orbitdrive.agent.core.SkydiveUsageTracker.state.value.backgroundSecondsToday)

        val pausedAt = ai.orbitdrive.agent.core.SkydiveUsageTracker.recordListeningSeconds(
            ctx, seconds = 360L, inBackground = false, currentDraft = "Send report draft"
        )
        assertTrue(pausedAt)
        assertEquals("Send report draft", ai.orbitdrive.agent.core.SkydiveUsageTracker.state.value.preservedDraft)

        val restored = ai.orbitdrive.agent.core.SkydiveUsageTracker.continueAfterThreshold(ctx)
        assertEquals("Send report draft", restored)
        assertFalse(ai.orbitdrive.agent.core.SkydiveUsageTracker.state.value.pausedForThreshold)
    }

    @Test
    fun configurableAssistantShortcutKeyPersistsAndMatches() {
        val ctx = RuntimeEnvironment.getApplication()
        AgentPrefs.setAssistantShortcutKey(ctx, "k")
        assertEquals("K", AgentPrefs.getAssistantShortcutKey(ctx))

        // Invalid key safely falls back to V
        AgentPrefs.setAssistantShortcutKey(ctx, "INVALID")
        assertEquals("V", AgentPrefs.getAssistantShortcutKey(ctx))

        val matchedA = AndroidControlShortcuts.match(
            action = android.view.KeyEvent.ACTION_DOWN,
            keyCode = android.view.KeyEvent.KEYCODE_A,
            isCtrlPressed = true,
            isShiftPressed = true,
            modalityKeyName = "A"
        )
        assertEquals(ai.orbitdrive.agent.control.AndroidControlShortcut.TOGGLE_VOICE_TEXT_MODALITY, matchedA)
        assertEquals(
            "Ctrl+Shift+A",
            AndroidControlShortcuts.chordLabelFor(
                ai.orbitdrive.agent.control.AndroidControlShortcut.TOGGLE_VOICE_TEXT_MODALITY,
                "A"
            )
        )
    }
}
