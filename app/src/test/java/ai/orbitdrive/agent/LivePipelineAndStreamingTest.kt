package ai.orbitdrive.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.BanglaEnglishIntentParser
import ai.orbitdrive.agent.computeruse.ComputerActionExecutor
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.computeruse.ScreenObservationProvider
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.core.OrbitDriveBrainMemoryDb
import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.vision.ScreenVisionStreamer
import ai.orbitdrive.agent.voice.OrbitDriveLiveToolsDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression suite verifying:
 *  - OrbitDriveLiveToolsDispatcher routes all Android UI actions through AndroidComputerUseEngine
 *  - ScreenVisionStreamer health states, protected-screen capture guard, reconfigure, and release
 *  - Mixed Bangla-English command parsing in BanglaEnglishIntentParser
 *  - Live modality switching, provider error recovery, and stream status sync in AndroidComputerUseEngine
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LivePipelineAndStreamingTest {

    private lateinit var context: Context
    private lateinit var memoryDb: OrbitDriveBrainMemoryDb

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        memoryDb = OrbitDriveBrainMemoryDb(context)
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
    }

    @After
    fun tearDown() {
        AndroidComputerUseEngine.resetForTest()
        ExecutionControlGate.resetForTest()
    }

    private fun element(
        index: Int,
        text: String,
        left: Int = 40,
        top: Int = 200,
        right: Int = 400,
        bottom: Int = 320,
        editable: Boolean = false,
        focused: Boolean = false,
        password: Boolean = false
    ) = ScreenElement(
        index = index,
        id = "#E${index + 1}",
        text = text,
        contentDescription = "",
        hint = "",
        resourceId = "ai.test:id/el_$index",
        className = if (editable) "EditText" else "Button",
        bounds = IntRect(left, top, right, bottom),
        parentClickableIndex = -1,
        clickable = true,
        hasClickAction = true,
        editable = editable,
        enabled = true,
        selected = false,
        checked = false,
        focused = focused,
        scrollable = false,
        password = password,
        visible = true
    )

    private fun obs(
        pkg: String = "com.example.app",
        elements: List<ScreenElement> = listOf(element(0, "Search")),
        hasPasswordFocused: Boolean = false,
        ts: Long = System.currentTimeMillis()
    ): ScreenObservation = VisualGroundingAndObservation.buildObservation(
        packageName = pkg,
        windowId = 1,
        elements = elements,
        epochId = 1L,
        source = ObservationSource.ACCESSIBILITY_TREE,
        timestampMs = ts,
        isProtected = false,
        hasPasswordFocused = hasPasswordFocused,
        screenWidth = 1080,
        screenHeight = 2400
    )

    private class RecordingExecutor(
        private val nextObsProvider: () -> ScreenObservation
    ) : ComputerActionExecutor {
        val requests = mutableListOf<ComputerActionRequest>()
        override suspend fun execute(
            request: ComputerActionRequest,
            observation: ScreenObservation
        ): ActionExecutionOutcome {
            requests.add(request)
            return ActionExecutionOutcome(
                dispatched = true,
                verified = true,
                detail = "Executed ${request.type}",
                evidence = "fake_exec:${request.type.name.lowercase()}",
                nextObservation = nextObsProvider()
            )
        }
    }

    @Test
    fun dispatcherRoutesAllUiActionsThroughEngine() = runBlocking {
        val afterObs = obs(pkg = "com.example.next", elements = listOf(element(0, "Done")))
        val executor = RecordingExecutor { afterObs }
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs()
        }
        val dispatcher = OrbitDriveLiveToolsDispatcher(
            context = context,
            memoryDb = memoryDb,
            backend = PhoneAgentBackend(context),
            observationProvider = observer,
            actionExecutor = executor
        )

        val tapRes = dispatcher.execute("tap_text", buildJsonObject { put("text", "Search") })
        assertTrue(tapRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.TAP, executor.requests.last().type)

        val normRes = dispatcher.execute("tap_normalized", buildJsonObject {
            put("x_norm", 220)
            put("y_norm", 260)
            put("label", "Search")
        })
        assertTrue(normRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.TAP, executor.requests.last().type)

        val typeRes = dispatcher.execute("type_text", buildJsonObject { put("text", "hello orbit") })
        assertTrue(typeRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.TYPE_TEXT, executor.requests.last().type)

        val scrollRes = dispatcher.execute("scroll", buildJsonObject { put("direction", "down") })
        assertTrue(scrollRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.SCROLL, executor.requests.last().type)

        val backRes = dispatcher.execute("global_action", buildJsonObject { put("action", "back") })
        assertTrue(backRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.PRESS_BACK, executor.requests.last().type)

        val homeRes = dispatcher.execute("global_action", buildJsonObject { put("action", "home") })
        assertTrue(homeRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(ComputerActionType.PRESS_HOME, executor.requests.last().type)

        assertEquals(6, executor.requests.size)
        assertTrue(AndroidComputerUseEngine.taskState.value.steps.size >= 6)
    }

    @Test
    fun dispatcherBlocksCustomBoundaryAndPasswordTypingViaEngine() = runBlocking {
        AndroidComputerUseEngine.setCustomInstructions("block: checkout")
        val executor = RecordingExecutor { obs() }
        val pwObserver = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs(
                elements = listOf(
                    element(0, "Checkout"),
                    element(1, "Password", top = 400, bottom = 500, editable = true, focused = true, password = true)
                ),
                hasPasswordFocused = true
            )
        }
        val dispatcher = OrbitDriveLiveToolsDispatcher(
            context = context,
            memoryDb = memoryDb,
            backend = PhoneAgentBackend(context),
            observationProvider = pwObserver,
            actionExecutor = executor
        )

        val boundaryRes = dispatcher.execute("tap_text", buildJsonObject { put("text", "Checkout") })
        assertFalse(boundaryRes["ok"]?.jsonPrimitive?.booleanOrNull == true)

        val scrollOpenRes = dispatcher.execute("scroll_and_open_item", buildJsonObject { put("query", "Checkout") })
        assertFalse(scrollOpenRes["ok"]?.jsonPrimitive?.booleanOrNull == true)

        val pwRes = dispatcher.execute("type_text", buildJsonObject { put("text", "super-secret") })
        assertFalse(pwRes["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals("credential_field", pwRes["status"]?.jsonPrimitive?.contentOrNull)

        assertEquals("No action may reach executor when blocked", 0, executor.requests.size)
    }

    @Test
    fun screenVisionStreamerRespectsProtectionReconfigureAndRelease() = runBlocking {
        val states = mutableListOf<ScreenVisionStreamer.StreamHealthState>()
        var captureAllowed = false
        val streamer = ScreenVisionStreamer(
            mediaProjection = null,
            screenWidth = 1080,
            screenHeight = 1920,
            densityDpi = 420,
            displayRotation = 0,
            canCapture = { captureAllowed },
            onStateChanged = { state, _, _ -> states.add(state) },
            onFrameCaptured = {}
        )

        assertEquals(ScreenVisionStreamer.StreamHealthState.IDLE, streamer.currentState())
        assertEquals("1080x1920", streamer.resolutionLabel())

        // Protected/disallowed capture must fail closed even when forced.
        assertNull(streamer.captureNow(force = true))
        assertEquals(ScreenVisionStreamer.StreamHealthState.PAUSED_PROTECTED, streamer.currentState())

        // Dynamic rotation/resize reconfiguration updates metadata cleanly.
        streamer.reconfigure(width = 1920, height = 1080, densityDpi = 420, rotation = 1)
        assertEquals("1920x1080", streamer.resolutionLabel())
        assertEquals(1, streamer.displayRotation())

        streamer.stopStreaming()
        assertEquals(ScreenVisionStreamer.StreamHealthState.STOPPED, streamer.currentState())

        captureAllowed = true
        streamer.release()
        assertTrue(streamer.isReleased())
        assertNull(streamer.captureNow(force = true))
        streamer.startStreaming()
        assertFalse(streamer.isRunning())
        assertTrue(states.contains(ScreenVisionStreamer.StreamHealthState.PAUSED_PROTECTED))
        assertTrue(states.contains(ScreenVisionStreamer.StreamHealthState.STOPPED))
    }

    @Test
    fun screenVisionStreamer_clearsRetainedFrameOnStopAndProtectedBlock() {
        var captureAllowed = true
        val streamer = ScreenVisionStreamer(
            mediaProjection = null,
            canCapture = { captureAllowed },
            onFrameCaptured = {}
        )
        val field = ScreenVisionStreamer::class.java.getDeclaredField("latestFrameBytes")
        field.isAccessible = true
        field.set(streamer, byteArrayOf(1, 2, 3))
        assertTrue(streamer.latestFrame() != null)

        streamer.stopStreaming()
        assertNull(streamer.latestFrame())

        field.set(streamer, byteArrayOf(4, 5, 6))
        captureAllowed = false
        assertNull(streamer.captureNow(force = true))
        assertNull(streamer.latestFrame())
        streamer.release()
    }

    @Test
    fun dispatcherRejectsUiActionWhileWorkflowLockHeld() = runBlocking {
        val executor = RecordingExecutor { obs() }
        val observer = object : ScreenObservationProvider {
            override suspend fun observe(): ScreenObservation = obs()
        }
        val dispatcher = OrbitDriveLiveToolsDispatcher(
            context = context,
            memoryDb = memoryDb,
            backend = PhoneAgentBackend(context),
            observationProvider = observer,
            actionExecutor = executor
        )
        assertTrue(AndroidComputerUseEngine.tryAcquireWorkflow())
        try {
            val busy = dispatcher.execute("tap_text", buildJsonObject { put("text", "Search") })
            assertEquals("busy", busy["status"]?.jsonPrimitive?.contentOrNull)
            assertFalse(busy["ok"]?.jsonPrimitive?.booleanOrNull == true)
            assertTrue(executor.requests.isEmpty())
        } finally {
            AndroidComputerUseEngine.releaseWorkflow()
        }
        val ok = dispatcher.execute("tap_text", buildJsonObject { put("text", "Search") })
        assertTrue(ok["ok"]?.jsonPrimitive?.booleanOrNull == true)
        assertEquals(1, executor.requests.size)
    }

    @Test
    fun parserHandlesMixedBanglaEnglishCommands() {
        val openChrome = BanglaEnglishIntentParser.parse("Chrome open করো")
        assertTrue(openChrome is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.OPEN_APP, (openChrome as ParsedComputerIntent.Action).request.type)
        assertEquals("Chrome", openChrome.request.appName)

        val searchYt = BanglaEnglishIntentParser.parse("YouTube-এ গান search করো")
        assertTrue(searchYt is ParsedComputerIntent.Action)
        val req = (searchYt as ParsedComputerIntent.Action).request
        assertEquals(ComputerActionType.OPEN_APP, req.type)
        assertEquals("YouTube", req.appName)
        assertEquals("গান", req.text)

        val stopBn = BanglaEnglishIntentParser.parse("stop করো")
        assertTrue(stopBn is ParsedComputerIntent.Action)
        assertEquals(ComputerActionType.CANCEL_ACTION, (stopBn as ParsedComputerIntent.Action).request.type)

        assertEquals(ParsedComputerIntent.Pause, BanglaEnglishIntentParser.parse("pause করো"))
        assertEquals(ParsedComputerIntent.StopScrolling, BanglaEnglishIntentParser.parse("scroll বন্ধ করো"))
        assertEquals(ParsedComputerIntent.Resume, BanglaEnglishIntentParser.parse("resume করো"))
    }

    @Test
    fun engineRecoveryModalitySwitchAndStreamTelemetryPreserveTaskState() = runBlocking {
        val taskId = AndroidComputerUseEngine.startTask(
            goal = "Open Notes and write hello",
            modality = "VOICE"
        )
        AndroidComputerUseEngine.switchModality("TEXT")
        assertEquals("TEXT", AndroidComputerUseEngine.taskState.value.inputModality)
        assertEquals(taskId, AndroidComputerUseEngine.taskState.value.taskId)

        AndroidComputerUseEngine.switchModality("VOICE")
        assertEquals("VOICE", AndroidComputerUseEngine.taskState.value.inputModality)
        assertEquals(taskId, AndroidComputerUseEngine.taskState.value.taskId)

        AndroidComputerUseEngine.updateScreenStreamStatus(
            state = "STREAMING_MEDIA_PROJECTION",
            frames = 14L,
            resolution = "1080x2400",
            rotation = 0
        )
        assertEquals("STREAMING_MEDIA_PROJECTION", AndroidComputerUseEngine.taskState.value.screenStreamState)
        assertEquals(14L, AndroidComputerUseEngine.taskState.value.screenStreamFrames)
        assertEquals("1080x2400", AndroidComputerUseEngine.taskState.value.screenStreamResolution)

        AndroidComputerUseEngine.handlePartialSpeech("draft transcript")
        AndroidComputerUseEngine.recoverFromProviderError("Live socket dropped: timeout")
        val recovering = AndroidComputerUseEngine.taskState.value
        assertEquals(ComputerUseState.RECOVERING, recovering.state)
        assertEquals(taskId, recovering.taskId)
        assertEquals("", recovering.partialTranscript)
        assertTrue(recovering.recoveryNote.contains("timeout"))

        AndroidComputerUseEngine.onSessionTerminated("Session ended")
        val stopped = AndroidComputerUseEngine.taskState.value
        assertEquals("STOPPED", stopped.screenStreamState)
        assertEquals(0L, stopped.screenStreamFrames)
    }
}
