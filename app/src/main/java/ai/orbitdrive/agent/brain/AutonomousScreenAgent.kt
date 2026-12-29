package ai.orbitdrive.agent.brain

import android.content.Context
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ComputerUseStepEntry
import ai.orbitdrive.agent.computeruse.ObservationSource
import ai.orbitdrive.agent.computeruse.VisualGroundingAndObservation
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.control.ExecutionOwner
import ai.orbitdrive.agent.control.ExecutionRoute
import ai.orbitdrive.agent.core.ActivityJournal
import ai.orbitdrive.agent.core.AgentMode
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.mcp.AntiGemSuperBridge
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import ai.orbitdrive.agent.service.McpState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

enum class AutonomousAgentPhase {
    IDLE,
    OBSERVING,
    PLANNING,
    ACTING,
    VERIFYING,
    RECOVERING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class AutonomousStepRecord(
    val stepNumber: Int,
    val action: String,
    val target: String,
    val appPackage: String,
    val succeeded: Boolean,
    val verified: Boolean,
    val evidence: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class AutonomousAgentSnapshot(
    val goal: String = "",
    val phase: AutonomousAgentPhase = AutonomousAgentPhase.IDLE,
    val currentApp: String = "",
    val currentAction: String = "",
    val stepNumber: Int = 0,
    val maxSteps: Int = 0,
    val steps: List<AutonomousStepRecord> = emptyList(),
    val verificationStatus: String = "",
    val lastError: String = "",
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long? = null
) {
    val isRunning: Boolean
        get() = phase in setOf(
            AutonomousAgentPhase.OBSERVING,
            AutonomousAgentPhase.PLANNING,
            AutonomousAgentPhase.ACTING,
            AutonomousAgentPhase.VERIFYING,
            AutonomousAgentPhase.RECOVERING
        )
}

data class AutonomousRunResult(
    val ok: Boolean,
    val stepsExecuted: Int,
    val summary: String
)

object AutonomousScreenAgent {

    const val DEFAULT_TIMEOUT_MS = 120_000L
    private const val MAX_STEPS = 12
    private const val MAX_CONTINUOUS_STEPS = 48
    private const val MAX_CONSECUTIVE_NO_CHANGE = 4
    private const val MAX_DUPLICATE_ACTIONS = 2
    private val json = Json { ignoreUnknownKeys = true }

    private val cancelEpoch = AtomicLong(0L)
    private val _state = MutableStateFlow(AutonomousAgentSnapshot())
    val state: StateFlow<AutonomousAgentSnapshot> = _state.asStateFlow()

    /**
     * Immediately interrupts any active autonomous task and engages the user-takeover interlock.
     */
    fun emergencyStop(reason: String = "Stopped by user.") {
        cancelEpoch.incrementAndGet()
        AndroidComputerUseEngine.emergencyStop(reason)
        val cur = _state.value
        if (cur.isRunning) {
            _state.value = cur.copy(
                phase = AutonomousAgentPhase.CANCELLED,
                currentAction = "",
                verificationStatus = "Cancelled",
                lastError = reason,
                finishedAtMs = System.currentTimeMillis()
            )
        }
    }

    internal fun resetStateForTest() {
        cancelEpoch.incrementAndGet()
        AndroidComputerUseEngine.resetForTest()
        _state.value = AutonomousAgentSnapshot()
    }

    // --- Pure-JVM helpers (unit-testable without an Android device) ---

    fun validateDecisionAction(
        action: String,
        nodeId: String = "",
        x: Int? = null,
        y: Int? = null,
        text: String = ""
    ): String? = when (action.uppercase()) {
        "DONE", "BACK", "HOME", "SCROLL" -> null
        "TAP_NODE" -> if (nodeId.isBlank()) "Missing target node_id." else null
        "TAP_NORM" -> when {
            x == null || y == null -> "Missing tap coordinate."
            x !in 0..1000 || y !in 0..1000 -> "Normalized tap coordinate out of 0..1000 range."
            else -> null
        }
        "TAP_TEXT", "TYPE", "OPEN_APP", "OPEN_SETTING" ->
            if (text.isBlank()) "Missing required text parameter for $action." else null
        else -> "Unsupported action: $action"
    }

    fun buildActionSignature(
        action: String,
        nodeId: String,
        x: Int?,
        y: Int?,
        text: String,
        packageName: String,
        uiFingerprint: Long
    ): String = "$packageName|$uiFingerprint|${action.uppercase()}|$nodeId|${x ?: ""}:${y ?: ""}|${text.trim().lowercase()}"

    fun isDuplicateActionExceeded(
        signatureCounts: Map<String, Int>,
        signature: String,
        maxRepeats: Int = MAX_DUPLICATE_ACTIONS
    ): Boolean = (signatureCounts[signature] ?: 0) >= maxRepeats

    fun isTimedOut(startedAtMs: Long, nowMs: Long, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean =
        timeoutMs > 0L && (nowMs - startedAtMs) >= timeoutMs

    private fun updateState(transform: (AutonomousAgentSnapshot) -> AutonomousAgentSnapshot) {
        _state.value = transform(_state.value)
    }

    private fun finishRun(
        context: Context,
        phase: AutonomousAgentPhase,
        ok: Boolean,
        stepsExecuted: Int,
        summary: String,
        verificationStatus: String = if (ok) "Verified" else "Stopped"
    ): AutonomousRunResult {
        updateState {
            it.copy(
                phase = phase,
                currentAction = "",
                verificationStatus = verificationStatus,
                lastError = if (ok) "" else summary,
                finishedAtMs = System.currentTimeMillis()
            )
        }
        val mapped = when (phase) {
            AutonomousAgentPhase.COMPLETED -> ComputerUseState.COMPLETED
            AutonomousAgentPhase.CANCELLED -> ComputerUseState.CANCELLED
            AutonomousAgentPhase.FAILED -> ComputerUseState.FAILED
            else -> ComputerUseState.IDLE
        }
        AndroidComputerUseEngine.transitionTo(mapped, summary)
        runCatching {
            ActivityJournal.record(
                context,
                kind = if (ok) "autonomous_done" else "autonomous_${phase.name.lowercase()}",
                summary = "$summary ($stepsExecuted steps)",
                app = _state.value.currentApp
            )
        }
        return AutonomousRunResult(ok, stepsExecuted, summary)
    }

    suspend fun executeGoal(
        context: Context,
        backend: PhoneAgentBackend,
        goal: String,
        maxSteps: Int = MAX_STEPS
    ): AutonomousRunResult = executeGoal(
        context = context,
        backend = backend,
        goal = goal,
        maxSteps = maxSteps,
        timeoutMs = DEFAULT_TIMEOUT_MS
    )

    suspend fun executeGoal(
        context: Context,
        backend: PhoneAgentBackend,
        goal: String,
        maxSteps: Int = MAX_STEPS,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): AutonomousRunResult = withContext(Dispatchers.IO) {
        val svc = OrbitDriveAccessibilityService.instance
            ?: return@withContext AutonomousRunResult(false, 0, "Turn on Screen Control in Permissions first.")

        if (ExecutionControlGate.isUserPaused()) {
            return@withContext AutonomousRunResult(false, 0, "Paused by you — tap Resume before running tasks.")
        }

        val lease = ExecutionControlGate.beginRun(
            owner = ExecutionOwner.VOICE_TASK,
            route = ExecutionRoute.MULTI_REFLEX,
            preemptPrevious = false
        ) ?: return@withContext AutonomousRunResult(false, 0, "Another task is already running.")

        val runEpoch = cancelEpoch.get()
        val initialTakeover = OrbitDriveAccessibilityService.takeoverEpoch()
        val deviceHeader = DeviceCornerAtlas.buildDeviceKnowledgeHeader(context)
        val isLongGoal = ContinuousTaskEngine.isLongTaskRequest(goal)
        val stepsLimit = if (isLongGoal) {
            maxOf(maxSteps, MAX_CONTINUOUS_STEPS).coerceIn(1, MAX_CONTINUOUS_STEPS)
        } else {
            maxSteps.coerceIn(1, MAX_STEPS)
        }
        val startedAtMs = System.currentTimeMillis()
        val stepLog = ArrayList<String>(stepsLimit)
        val stepRecords = ArrayList<AutonomousStepRecord>(stepsLimit)
        val actionCounts = HashMap<String, Int>()
        var consecutiveNoChange = 0
        var finishedWithLease = false

        AndroidComputerUseEngine.startTask(goal)
        _state.value = AutonomousAgentSnapshot(
            goal = goal.trim(),
            phase = AutonomousAgentPhase.OBSERVING,
            currentApp = "",
            currentAction = "Reading screen",
            stepNumber = 0,
            maxSteps = stepsLimit,
            steps = emptyList(),
            verificationStatus = "Starting",
            startedAtMs = startedAtMs
        )

        try {
            for (step in 1..stepsLimit) {
                if (cancelEpoch.get() != runEpoch ||
                    ai.orbitdrive.agent.core.OrbitDrivePolicy.sleeping ||
                    McpState.mode.value == AgentMode.PAUSE ||
                    ExecutionControlGate.isUserPaused() ||
                    OrbitDriveAccessibilityService.takeoverEpoch() != initialTakeover
                ) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "cancelled")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.CANCELLED, false, step - 1,
                        "Stopped — you took back control.", "Cancelled"
                    )
                }

                if (isTimedOut(startedAtMs, System.currentTimeMillis(), timeoutMs)) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "timeout")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Timed out after ${timeoutMs / 1000}s for: $goal", "Timeout"
                    )
                }

                updateState {
                    it.copy(phase = AutonomousAgentPhase.OBSERVING, stepNumber = step, currentAction = "Observing screen")
                }
                val tree = svc.captureUiTree(maxNodes = 65)
                if (ai.orbitdrive.agent.core.OrbitDrivePolicy.protected(context, tree.foregroundPackage)) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "protected_screen")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Stopped on a protected private screen.", "Protected"
                    )
                }

                val beforeFp = SafetyFloorAndTaintGuard.computeUiFingerprint(
                    tree.foregroundPackage,
                    tree.epochId.hashCode(),
                    tree.nodes.map { it.label }
                )
                val structuredObs = VisualGroundingAndObservation.buildObservation(
                    packageName = tree.foregroundPackage,
                    windowId = tree.epochId.hashCode(),
                    elements = tree.nodes.mapIndexed { idx, n -> ai.orbitdrive.agent.screen.ScreenElement.fromUiNodeSnapshot(n, idx) },
                    epochId = tree.epochId,
                    source = ObservationSource.ACCESSIBILITY_TREE
                )
                AndroidComputerUseEngine.recordObservation(structuredObs)
                AndroidComputerUseEngine.transitionTo(ComputerUseState.PLANNING, "Planning step $step on ${tree.foregroundPackage}")
                updateState {
                    it.copy(
                        phase = AutonomousAgentPhase.PLANNING,
                        currentApp = tree.foregroundPackage,
                        currentAction = "Planning step $step"
                    )
                }

                val compactTree = svc.buildCompactTreeString(tree)
                val plannerPrompt = buildString {
                    appendLine(deviceHeader)
                    appendLine("GOAL: $goal")
                    appendLine("STEP $step/$stepsLimit | PAST_STEPS: ${stepLog.takeLast(4).joinToString(" -> ").ifBlank { "none" }}")
                    appendLine(SafetyFloorAndTaintGuard.sanitizeAndWrapUntrustedScreenText(compactTree, tree.foregroundPackage))
                    appendLine(
                        """
Return STRICT JSON ONLY (no markdown):
{"action":"TAP_NODE|TAP_NORM|TAP_TEXT|TYPE|SCROLL|OPEN_APP|OPEN_SETTING|BACK|HOME|DONE","node_id":"#P1","x":500,"y":500,"text":"","label":"","reason":"short 4-word note"}
Rules:
- Prefer OPEN_SETTING (accessibility/wifi/hotspot/battery/display/etc.) or OPEN_APP over tapping through menus.
- Prefer TAP_NODE using the exact #P ID and accessible label from the current tree, or TAP_NORM (0..1000) for icon buttons.
- If the previous step had NO_CHANGE, try a different node, TAP_NORM, or SCROLL down.
- Do not repeat an identical action on the same screen state.
- Emit DONE as soon as the goal is achieved.
                        """.trimIndent()
                    )
                }

                val decisionJson = decideNextAction(context, plannerPrompt)
                if (decisionJson == null) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "planner_unavailable")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Planner unavailable right now.", "No planner"
                    )
                }

                val action = decisionJson["action"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "DONE"
                val nid = decisionJson["node_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val xNorm = decisionJson["x"]?.jsonPrimitive?.intOrNull
                val yNorm = decisionJson["y"]?.jsonPrimitive?.intOrNull
                val textArg = decisionJson["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val label = decisionJson["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val reason = decisionJson["reason"]?.jsonPrimitive?.contentOrNull.orEmpty()

                if (action == "DONE") {
                    finishedWithLease = true
                    ExecutionControlGate.finishCompleted(lease, "goal_done")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.COMPLETED, true, step - 1,
                        reason.ifBlank { "Completed: $goal" }, "Completed"
                    )
                }

                val validationErr = validateDecisionAction(action, nid, xNorm, yNorm, textArg)
                if (validationErr != null) {
                    val rec = AutonomousStepRecord(step, action, label.ifBlank { textArg }, tree.foregroundPackage, false, false, validationErr)
                    stepRecords.add(rec)
                    stepLog.add("$action:INVALID")
                    updateState { it.copy(phase = AutonomousAgentPhase.RECOVERING, steps = stepRecords.toList(), lastError = validationErr) }
                    consecutiveNoChange++
                    if (consecutiveNoChange >= MAX_CONSECUTIVE_NO_CHANGE) {
                        finishedWithLease = true
                        ExecutionControlGate.finishBlocked(lease, "invalid_action")
                        return@withContext finishRun(context, AutonomousAgentPhase.FAILED, false, step, validationErr, "Invalid action")
                    }
                    continue
                }

                // Duplicate-action loop guard on the same FNV-1a screen fingerprint
                val sig = buildActionSignature(action, nid, xNorm, yNorm, textArg, tree.foregroundPackage, beforeFp)
                val nextCount = (actionCounts[sig] ?: 0) + 1
                actionCounts[sig] = nextCount
                if (nextCount > MAX_DUPLICATE_ACTIONS) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "duplicate_loop")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Stopped repeating $action on the same screen state.", "Loop detected"
                    )
                }

                // Local safety floor before executing any consequential action
                val gateTargetLabel = when (action) {
                    "TAP_NODE" -> label.ifBlank { tree.nodes.firstOrNull { it.id == nid }?.label.orEmpty() }
                    "TAP_TEXT" -> textArg
                    else -> label
                }
                val safetyTool = when (action) {
                    "TAP_NODE", "TAP_NORM" -> "tap"
                    "TAP_TEXT" -> "tap_text"
                    "TYPE" -> "type_text"
                    else -> action.lowercase()
                }
                val assessment = SafetyFloorAndTaintGuard.evaluateAction(
                    toolName = safetyTool,
                    targetLabel = gateTargetLabel,
                    typedText = if (action == "TYPE") textArg else "",
                    enforceStrictHumanToken = true
                )
                if (assessment.decision != SafetyFloorAndTaintGuard.GateDecision.ALLOW) {
                    val rec = AutonomousStepRecord(step, action, gateTargetLabel, tree.foregroundPackage, false, false, assessment.reason)
                    stepRecords.add(rec)
                    updateState { it.copy(steps = stepRecords.toList(), verificationStatus = "Awaiting confirmation") }
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "safety_gate")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        assessment.reason, "Confirmation required"
                    )
                }

                // Re-check stop/takeover/timeout AFTER the planner call so queued decisions never fire post-stop.
                if (cancelEpoch.get() != runEpoch ||
                    ai.orbitdrive.agent.core.OrbitDrivePolicy.sleeping ||
                    McpState.mode.value == AgentMode.PAUSE ||
                    ExecutionControlGate.isUserPaused() ||
                    OrbitDriveAccessibilityService.takeoverEpoch() != initialTakeover
                ) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "cancelled_before_dispatch")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.CANCELLED, false, step - 1,
                        "Stopped — you took back control.", "Cancelled"
                    )
                }
                if (isTimedOut(startedAtMs, System.currentTimeMillis(), timeoutMs)) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "timeout_before_dispatch")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Timed out after ${timeoutMs / 1000}s for: $goal", "Timeout"
                    )
                }

                ExecutionControlGate.markAttempt(lease, action)
                updateState {
                    it.copy(
                        phase = AutonomousAgentPhase.ACTING,
                        currentAction = "$action ${gateTargetLabel.ifBlank { textArg }}".trim()
                    )
                }

                val res = when (action) {
                    "OPEN_SETTING" -> {
                        val (ok, msg) = DeviceCornerAtlas.openSettingsCorner(context, textArg)
                        ok to msg
                    }
                    "OPEN_APP" -> {
                        val r = backend.call("open_app", buildJsonObject { put("app", textArg) })
                        !r.isError to (r.payload["app"]?.jsonPrimitive?.contentOrNull ?: "Opened app")
                    }
                    "TAP_NODE" -> {
                        val snap = tree.nodes.singleOrNull { it.id == nid }
                        if (snap == null || svc.resolveCachedNode(nid) != snap) {
                            finishedWithLease = true
                            ExecutionControlGate.finishBlocked(lease, "target_changed")
                            return@withContext finishRun(
                                context, AutonomousAgentPhase.FAILED, false, step - 1,
                                "Target changed. Read the screen again.", "Target stale"
                            )
                        }
                        val r = backend.call("tap", buildJsonObject {
                            put("node_id", nid)
                            put("epoch_id", tree.epochId)
                            put("label", label.ifBlank { snap.label })
                        })
                        if (!r.isError) {
                            DeviceCornerAtlas.recordVerifiedLandmark(
                                context,
                                tree.foregroundPackage,
                                snap.label,
                                snap.viewIdResourceName,
                                (snap.normCenterX * 1000f).toInt(),
                                (snap.normCenterY * 1000f).toInt()
                            )
                        }
                        !r.isError to "tap($nid)"
                    }
                    "TAP_NORM" -> {
                        val r = backend.call("tap_normalized", buildJsonObject {
                            put("epoch_id", tree.epochId)
                            put("x_norm", xNorm ?: 500)
                            put("y_norm", yNorm ?: 500)
                            put("label", label)
                        })
                        !r.isError to "tap_norm($xNorm,$yNorm)"
                    }
                    "TAP_TEXT" -> {
                        val r = backend.call("tap_text", buildJsonObject { put("text", textArg); put("epoch_id", tree.epochId) })
                        !r.isError to "tap_text($textArg)"
                    }
                    "TYPE" -> {
                        val r = backend.call("type_text", buildJsonObject {
                            put("text", textArg)
                            put("submit", false)
                        })
                        !r.isError to "type($textArg)"
                    }
                    "SCROLL" -> {
                        val dir = textArg.ifBlank { "down" }
                        val r = backend.call("scroll", buildJsonObject { put("direction", dir) })
                        !r.isError to "scroll($dir)"
                    }
                    "BACK" -> !backend.call("global_action", buildJsonObject { put("action", "back") }).isError to "back"
                    "HOME" -> !backend.call("global_action", buildJsonObject { put("action", "home") }).isError to "home"
                    else -> false to "unknown"
                }

                updateState { it.copy(phase = AutonomousAgentPhase.VERIFYING, currentAction = "Verifying ${res.second}") }
                delay(360L)
                val afterTree = svc.captureUiTree(maxNodes = 65)
                val afterFp = SafetyFloorAndTaintGuard.computeUiFingerprint(
                    afterTree.foregroundPackage,
                    afterTree.epochId.hashCode(),
                    afterTree.nodes.map { it.label }
                )
                val changed = afterFp != beforeFp || afterTree.foregroundPackage != tree.foregroundPackage
                val verified = res.first && changed
                val evidence = when {
                    !res.first -> "action_failed"
                    afterTree.foregroundPackage != tree.foregroundPackage -> "app_changed:${afterTree.foregroundPackage}"
                    changed -> "screen_fingerprint_changed"
                    else -> "no_observable_change"
                }
                stepRecords.add(
                    AutonomousStepRecord(
                        stepNumber = step,
                        action = action,
                        target = res.second,
                        appPackage = afterTree.foregroundPackage,
                        succeeded = res.first,
                        verified = verified,
                        evidence = evidence
                    )
                )
                AndroidComputerUseEngine.recordStep(
                    ComputerUseStepEntry(
                        stepNumber = step,
                        actionType = action,
                        targetLabel = res.second,
                        appPackage = afterTree.foregroundPackage,
                        explanation = reason.ifBlank { "$action ${res.second}".trim() },
                        status = if (verified) "Verified" else if (res.first) "Unconfirmed" else "Failed",
                        verified = verified,
                        evidence = evidence
                    ),
                    reasoningSummary = reason
                )
                stepLog.add("${res.second}:${if (!res.first) "FAIL" else if (changed) "OK" else "NO_CHANGE"}")
                updateState {
                    it.copy(
                        currentApp = afterTree.foregroundPackage,
                        steps = stepRecords.toList(),
                        verificationStatus = evidence
                    )
                }

                if (verified) {
                    consecutiveNoChange = 0
                } else {
                    consecutiveNoChange++
                    updateState { it.copy(phase = AutonomousAgentPhase.RECOVERING) }
                    if (consecutiveNoChange >= MAX_CONSECUTIVE_NO_CHANGE) {
                        finishedWithLease = true
                        ExecutionControlGate.finishBlocked(lease, "no_change")
                        return@withContext finishRun(
                            context, AutonomousAgentPhase.FAILED, false, step,
                            "Screen stopped responding after $step steps for: $goal", "No change"
                        )
                    }
                }
            }
            finishedWithLease = true
            ExecutionControlGate.finishCompleted(lease, "max_steps")
            finishRun(
                context, AutonomousAgentPhase.COMPLETED, true, stepsLimit,
                "Finished $stepsLimit steps for: $goal", "Step limit reached"
            )
        } finally {
            if (!finishedWithLease) {
                ExecutionControlGate.finishBlocked(lease, "aborted")
                val cur = _state.value
                if (cur.isRunning) {
                    _state.value = cur.copy(
                        phase = AutonomousAgentPhase.CANCELLED,
                        finishedAtMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    private suspend fun decideNextAction(context: Context, prompt: String): JsonObject? {
        // 1. Prefer live AntiGem SuperBridge if connected
        AntiGemSuperBridge.askAntiGem(
            context,
            "You are an expert Android UI navigator. Output strict JSON only.",
            prompt,
            timeoutMs = 8_000L
        )?.let { raw -> parseJsonObj(raw)?.let { return it } }

        // 2. Fallback to built-in Gemini planner when configured
        val apiKey = AgentPrefs.getEffectiveGeminiApiKey(context)
        if (apiKey.isEmpty()) return null
        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.15)
                put("maxOutputTokens", 180)
                put("responseMimeType", "application/json")
            })
        }.toString()

        for (model in GeminiModelDiscovery.searchModels(apiKey)) {
            val res = runCatching {
                val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3_500
                    readTimeout = 9_000
                    setRequestProperty("x-goog-api-key", apiKey)
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                try {
                    conn.outputStream.use { it.write(payload.toByteArray(StandardCharsets.UTF_8)) }
                    if (conn.responseCode !in 200..299) {
                        GeminiModelDiscovery.httpError(conn.responseCode, model)
                        return@runCatching null
                    }
                    val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                    val txt = json.parseToJsonElement(body).jsonObject["candidates"]?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
                    parseJsonObj(txt)
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    private fun parseJsonObj(raw: String): JsonObject? {
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return runCatching { json.parseToJsonElement(raw.substring(s, e + 1)).jsonObject }.getOrNull()
    }
}
