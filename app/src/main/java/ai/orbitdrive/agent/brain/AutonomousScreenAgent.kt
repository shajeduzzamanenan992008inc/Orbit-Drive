package ai.orbitdrive.agent.brain

import android.content.Context
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.computeruse.AndroidComputerActionExecutor
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AndroidScreenObservationProvider
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseLatencyMetrics
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.MultiAppTaskPlanner
import ai.orbitdrive.agent.computeruse.ParsedComputerIntent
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

/**
 * LLM Planner & goal runner backed exclusively by [AndroidComputerUseEngine].
 * Does NOT own a competing direct action execution loop: every observation, safety check,
 * overlay annotation, action dispatch, and adaptive verification passes through
 * [AndroidComputerUseEngine.executeAuthorizedStep].
 */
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

    /**
     * Maps planner JSON decisions losslessly into unified [ComputerActionRequest] objects.
     */
    fun toComputerActionRequest(
        action: String,
        nodeId: String,
        xNorm: Int?,
        yNorm: Int?,
        textArg: String,
        label: String,
        reason: String
    ): ComputerActionRequest? = when (action.uppercase()) {
        "OPEN_SETTING" -> ComputerActionRequest(
            type = ComputerActionType.OPEN_SETTING,
            settingKey = textArg,
            appName = "Settings",
            humanExplanation = reason.ifBlank { "Open $textArg settings." }
        )
        "OPEN_APP" -> ComputerActionRequest(
            type = ComputerActionType.OPEN_APP,
            appName = textArg,
            humanExplanation = reason.ifBlank { "Open $textArg." }
        )
        "TAP_NODE" -> ComputerActionRequest(
            type = ComputerActionType.TAP,
            nodeId = nodeId,
            targetQuery = label,
            humanExplanation = reason.ifBlank { "Tap ${label.ifBlank { nodeId }}." }
        )
        "TAP_NORM" -> ComputerActionRequest(
            type = ComputerActionType.TAP,
            xNorm = xNorm,
            yNorm = yNorm,
            targetQuery = label,
            humanExplanation = reason.ifBlank { "Tap coordinate ($xNorm, $yNorm)." }
        )
        "TAP_TEXT" -> ComputerActionRequest(
            type = ComputerActionType.TAP,
            targetQuery = textArg,
            humanExplanation = reason.ifBlank { "Tap \"$textArg\"." }
        )
        "TYPE" -> ComputerActionRequest(
            type = ComputerActionType.TYPE_TEXT,
            text = textArg,
            submitAfterType = false,
            humanExplanation = reason.ifBlank { "Enter text." }
        )
        "SCROLL" -> ComputerActionRequest(
            type = ComputerActionType.SCROLL,
            direction = textArg.ifBlank { "down" },
            humanExplanation = reason.ifBlank { "Scroll ${textArg.ifBlank { "down" }}." }
        )
        "BACK" -> ComputerActionRequest(
            type = ComputerActionType.PRESS_BACK,
            humanExplanation = reason.ifBlank { "Navigate back." }
        )
        "HOME" -> ComputerActionRequest(
            type = ComputerActionType.PRESS_HOME,
            humanExplanation = reason.ifBlank { "Navigate home." }
        )
        else -> null
    }

    internal fun formatObservationTree(obs: ai.orbitdrive.agent.computeruse.ScreenObservation, maxNodes: Int = 65): String = buildString {
        append("APP=").append(obs.packageName)
        append(" SIZE=").append(obs.screenWidth).append('x').append(obs.screenHeight).append('\n')
        val sw = obs.screenWidth.coerceAtLeast(1).toFloat()
        val sh = obs.screenHeight.coerceAtLeast(1).toFloat()
        for (el in obs.elements.take(maxNodes)) {
            val kind = when {
                el.editable -> "in"
                el.clickable || el.hasClickAction -> "btn"
                el.scrollable -> "scr"
                else -> "txt"
            }
            val x1000 = (((el.bounds.left + el.bounds.right) / 2f) / sw * 1000f).toInt().coerceIn(0, 1000)
            val y1000 = (((el.bounds.top + el.bounds.bottom) / 2f) / sh * 1000f).toInt().coerceIn(0, 1000)
            val zone = when {
                y1000 <= 180 -> "TOP"
                y1000 >= 820 -> "BOT"
                else -> "MID"
            }
            val lbl = if (el.password) "" else el.effectiveLabel.replace('\n', ' ').take(72)
            append('[').append(zone).append("] ")
            append(el.id).append('[').append(kind).append(']')
            if (lbl.isNotEmpty()) append(' ').append('"').append(lbl).append('"')
            if (el.shortResourceId.isNotEmpty()) append(" #").append(el.shortResourceId.take(48))
            if (el.selected) append(" (selected)")
            if (el.checked) append(" (checked)")
            if (el.focused) append(" (focused)")
            append(" (").append(x1000).append(',').append(y1000).append(")\n")
        }
    }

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

        if (!AndroidComputerUseEngine.tryAcquireWorkflow()) {
            ExecutionControlGate.finishBlocked(lease, "workflow_busy")
            return@withContext AutonomousRunResult(false, 0, "Another computer-use workflow is already running.")
        }

        val observer = AndroidScreenObservationProvider(context, { OrbitDriveAccessibilityService.instance })
        val executor = AndroidComputerActionExecutor(context, backend, { OrbitDriveAccessibilityService.instance })

        var activeGoal = goal.trim()
        val runEpoch = cancelEpoch.get()
        var engineEpoch = AndroidComputerUseEngine.currentEpoch()
        val initialTakeover = OrbitDriveAccessibilityService.takeoverEpoch()
        val deviceHeader = DeviceCornerAtlas.buildDeviceKnowledgeHeader(context)
        val isLongGoal = ContinuousTaskEngine.isLongTaskRequest(activeGoal)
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
        val multiAppPlan = MultiAppTaskPlanner.decompose(activeGoal)

        AndroidComputerUseEngine.startTask(activeGoal, maxSteps = stepsLimit, plan = multiAppPlan)
        _state.value = AutonomousAgentSnapshot(
            goal = activeGoal,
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
                // Consume any live voice/text redirect before planning the next step.
                AndroidComputerUseEngine.consumePendingRedirect()?.let { redir ->
                    engineEpoch = AndroidComputerUseEngine.currentEpoch()
                    when (redir.intent) {
                        is ParsedComputerIntent.Redirect -> {
                            activeGoal = "Open ${redir.newAppOrGoal}"
                            stepLog.clear()
                            actionCounts.clear()
                            consecutiveNoChange = 0
                            updateState { it.copy(goal = activeGoal, currentAction = "Redirected to ${redir.newAppOrGoal}") }
                        }
                        ParsedComputerIntent.StopScrolling -> {
                            finishedWithLease = true
                            ExecutionControlGate.finishCompleted(lease, "user_stop_scrolling")
                            return@withContext finishRun(
                                context, AutonomousAgentPhase.COMPLETED, true, step - 1,
                                "Stopped scrolling as requested.", "Stopped scrolling"
                            )
                        }
                        ParsedComputerIntent.DontClick -> {
                            stepLog.add("USER:DONT_CLICK")
                            updateState { it.copy(currentAction = "Skipped pending tap per user guidance") }
                        }
                        ParsedComputerIntent.Pause -> {
                            finishedWithLease = true
                            ExecutionControlGate.finishBlocked(lease, "paused")
                            return@withContext finishRun(
                                context, AutonomousAgentPhase.CANCELLED, false, step - 1,
                                "Paused per user instruction.", "Paused"
                            )
                        }
                        else -> {
                            activeGoal = redir.rawUtterance
                            stepLog.clear()
                            updateState { it.copy(goal = activeGoal, currentAction = "Updated goal from user feedback") }
                        }
                    }
                }

                if (cancelEpoch.get() != runEpoch ||
                    AndroidComputerUseEngine.currentEpoch() != engineEpoch ||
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
                        "Timed out after ${timeoutMs / 1000}s for: $activeGoal", "Timeout"
                    )
                }

                updateState {
                    it.copy(phase = AutonomousAgentPhase.OBSERVING, stepNumber = step, currentAction = "Observing screen")
                }
                val obs = observer.observe()
                AndroidComputerUseEngine.recordObservation(obs)
                if (obs.isProtected) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "protected_screen")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Stopped on a protected private screen.", "Protected"
                    )
                }

                AndroidComputerUseEngine.transitionTo(ComputerUseState.PLANNING, "Planning step $step on ${obs.packageName}")
                updateState {
                    it.copy(
                        phase = AutonomousAgentPhase.PLANNING,
                        currentApp = obs.packageName,
                        currentAction = "Planning step $step"
                    )
                }

                val compactTree = formatObservationTree(obs, maxNodes = 65)
                val planContext = multiAppPlan?.steps?.joinToString(" -> ") { "${it.index + 1}:${it.description}" }.orEmpty()
                val plannerPrompt = buildString {
                    appendLine(deviceHeader)
                    appendLine("GOAL: $activeGoal")
                    if (planContext.isNotBlank()) appendLine("MULTI_APP_PLAN: $planContext")
                    appendLine("STEP $step/$stepsLimit | PAST_STEPS: ${stepLog.takeLast(4).joinToString(" -> ").ifBlank { "none" }}")
                    appendLine(SafetyFloorAndTaintGuard.sanitizeAndWrapUntrustedScreenText(compactTree, obs.packageName))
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

                // Check if user redirected or stopped mid-planner-call before acting on stale plan.
                if (cancelEpoch.get() != runEpoch ||
                    AndroidComputerUseEngine.currentEpoch() != engineEpoch ||
                    ExecutionControlGate.isUserPaused()
                ) {
                    if (AndroidComputerUseEngine.peekPendingRedirect() != null) continue
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "cancelled_during_planning")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.CANCELLED, false, step - 1,
                        "Stopped during planning — you took back control.", "Cancelled"
                    )
                }
                if (AndroidComputerUseEngine.peekPendingRedirect() != null) {
                    continue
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
                        reason.ifBlank { "Completed: $activeGoal" }, "Completed"
                    )
                }

                val validationErr = validateDecisionAction(action, nid, xNorm, yNorm, textArg)
                if (validationErr != null) {
                    val rec = AutonomousStepRecord(step, action, label.ifBlank { textArg }, obs.packageName, false, false, validationErr)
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

                // Duplicate-action loop guard on the same FNV-1a screen fingerprint.
                val sig = buildActionSignature(action, nid, xNorm, yNorm, textArg, obs.packageName, obs.fingerprintFnv1a)
                val nextCount = (actionCounts[sig] ?: 0) + 1
                actionCounts[sig] = nextCount
                if (isDuplicateActionExceeded(actionCounts, sig, MAX_DUPLICATE_ACTIONS + 1)) {
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "duplicate_loop")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.FAILED, false, step - 1,
                        "Stopped repeating $action on the same screen state.", "Loop detected"
                    )
                }

                val req = toComputerActionRequest(action, nid, xNorm, yNorm, textArg, label, reason)
                if (req == null) {
                    continue
                }

                ExecutionControlGate.markAttempt(lease, action)
                updateState {
                    it.copy(
                        phase = AutonomousAgentPhase.ACTING,
                        currentAction = "$action ${label.ifBlank { textArg }}".trim()
                    )
                }

                // Single authoritative execution pipeline (NO bypass!).
                val stepRes = AndroidComputerUseEngine.executeAuthorizedStep(
                    stepNumber = step,
                    rawReq = req,
                    observation = obs,
                    observer = observer,
                    executor = executor,
                    runEpoch = engineEpoch,
                    waitForTransition = { ms -> svc.waitForWindowChange(ms) },
                    enforceWallClockFreshness = true,
                    onAuditLog = { kind, summary, app ->
                        runCatching { ActivityJournal.record(context, kind = kind, summary = summary, app = app) }
                    }
                )

                if (stepRes.cancelled) {
                    if (AndroidComputerUseEngine.peekPendingRedirect() != null) continue
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, "cancelled_before_dispatch")
                    return@withContext finishRun(
                        context, AutonomousAgentPhase.CANCELLED, false, step - 1,
                        "Stopped — you took back control.", "Cancelled"
                    )
                }

                if (stepRes.blocked) {
                    val rec = AutonomousStepRecord(
                        step, action, label.ifBlank { textArg }, obs.packageName,
                        false, false, stepRes.outcome.detail
                    )
                    stepRecords.add(rec)
                    updateState {
                        it.copy(
                            steps = stepRecords.toList(),
                            verificationStatus = if (stepRes.awaitingConfirmation) "Awaiting confirmation" else "Blocked"
                        )
                    }
                    finishedWithLease = true
                    ExecutionControlGate.finishBlocked(lease, if (stepRes.awaitingConfirmation) "confirmation_required" else "safety_gate")
                    return@withContext finishRun(
                        context,
                        AutonomousAgentPhase.FAILED,
                        false,
                        step - 1,
                        stepRes.outcome.detail,
                        if (stepRes.awaitingConfirmation) "Confirmation required" else "Blocked"
                    )
                }

                val afterPkg = stepRes.afterObservation?.packageName.orEmpty().ifBlank { obs.packageName }
                stepRecords.add(
                    AutonomousStepRecord(
                        stepNumber = step,
                        action = action,
                        target = req.targetQuery.ifBlank { req.appName.ifBlank { req.nodeId } },
                        appPackage = afterPkg,
                        succeeded = stepRes.outcome.dispatched,
                        verified = stepRes.outcome.verified,
                        evidence = stepRes.outcome.evidence
                    )
                )
                stepLog.add("${req.type}:${if (!stepRes.outcome.dispatched) "FAIL" else if (stepRes.outcome.verified) "OK" else "NO_CHANGE"}")
                AndroidComputerUseEngine.updateMetrics(
                    ComputerUseLatencyMetrics(
                        observationToGroundingMs = stepRes.groundingMs,
                        groundingToActionMs = stepRes.groundingToActionMs,
                        actionToVerificationMs = stepRes.verifyMs,
                        endToEndMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                    )
                )
                updateState {
                    it.copy(
                        currentApp = afterPkg,
                        steps = stepRecords.toList(),
                        verificationStatus = stepRes.outcome.evidence
                    )
                }

                if (stepRes.outcome.verified) {
                    consecutiveNoChange = 0
                } else {
                    consecutiveNoChange++
                    updateState { it.copy(phase = AutonomousAgentPhase.RECOVERING) }
                    if (consecutiveNoChange >= MAX_CONSECUTIVE_NO_CHANGE) {
                        finishedWithLease = true
                        ExecutionControlGate.finishBlocked(lease, "no_change")
                        return@withContext finishRun(
                            context, AutonomousAgentPhase.FAILED, false, step,
                            "Screen stopped responding after $step steps for: $activeGoal", "No change"
                        )
                    }
                }
            }
            finishedWithLease = true
            ExecutionControlGate.finishCompleted(lease, "max_steps")
            finishRun(
                context, AutonomousAgentPhase.COMPLETED, true, stepsLimit,
                "Finished $stepsLimit steps for: $activeGoal", "Step limit reached"
            )
        } finally {
            AndroidComputerUseEngine.releaseWorkflow()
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
