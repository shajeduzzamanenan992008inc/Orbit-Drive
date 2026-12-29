package ai.orbitdrive.agent.computeruse

import android.content.Context
import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Port for reading the active Android screen (production: [AndroidScreenObservationProvider]).
 */
interface ScreenObservationProvider {
    suspend fun observe(): ScreenObservation
}

/**
 * Port for dispatching a validated Android action (production: [AndroidComputerActionExecutor]).
 */
interface ComputerActionExecutor {
    suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome
}

/**
 * Single authoritative Android-native Computer Use orchestrator.
 *
 * All execution — voice, text, live redirect, multi-app planner, and [ai.orbitdrive.agent.brain.AutonomousScreenAgent] —
 * routes through [executeAuthorizedStep] / [runBoundedWorkflow] so no action can bypass
 * observation freshness, target grounding, [SafetyFloorAndTaintGuard], [ExecutionControlGate],
 * Emergency Stop, verification, or overlay synchronization.
 */
object AndroidComputerUseEngine {

    private val _taskState = MutableStateFlow(ComputerUseTaskState())
    val taskState: StateFlow<ComputerUseTaskState> = _taskState.asStateFlow()

    private val _overlaySettings = MutableStateFlow(OverlayVisualSettings())
    val overlaySettings: StateFlow<OverlayVisualSettings> = _overlaySettings.asStateFlow()

    private val cancelEpoch = AtomicLong(0L)
    private val redirectSeq = AtomicLong(0L)
    private val pendingRedirect = AtomicReference<LiveRedirectInstruction?>(null)
    private val activeWorkflowRunning = AtomicBoolean(false)
    @Volatile private var lastObservation: ScreenObservation? = null
    @Volatile private var activeSessionId: String = "sess_" + UUID.randomUUID().toString().take(8)

    private val SENSITIVE_SETTING_KEYS = listOf(
        "security", "device_admin", "accessibility", "developer", "privacy",
        "permissions", "biometric", "lock", "pin", "password", "admin", "unknown_sources"
    )

    fun currentSessionId(): String = activeSessionId

    fun isSessionCurrent(sessionId: String): Boolean = sessionId.isNotBlank() && sessionId == activeSessionId

    fun rotateSessionId(): String {
        val next = "sess_" + UUID.randomUUID().toString().take(8)
        activeSessionId = next
        _taskState.value = _taskState.value.copy(sessionId = next, updatedAtMs = System.currentTimeMillis())
        return next
    }

    fun currentEpoch(): Long = cancelEpoch.get()

    fun getLastObservation(): ScreenObservation? = lastObservation

    fun peekPendingRedirect(): LiveRedirectInstruction? = pendingRedirect.get()

    fun consumePendingRedirect(): LiveRedirectInstruction? = pendingRedirect.getAndSet(null)

    fun setExecutionProfile(profile: ExecutionProfile) {
        _taskState.value = _taskState.value.copy(
            executionProfile = profile,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun updateOverlaySettings(settings: OverlayVisualSettings) {
        val normalized = settings.copy(textScale = settings.textScale.coerceIn(0.8f, 1.5f))
        _overlaySettings.value = normalized
        _taskState.value = _taskState.value.copy(
            overlaySettings = normalized,
            updatedAtMs = System.currentTimeMillis()
        )
        if (!normalized.annotationsVisible) {
            OverlayAnnotationBridge.clear()
        }
    }

    fun switchModality(modality: String) {
        val clean = if (modality.equals("VOICE", ignoreCase = true)) "VOICE" else "TEXT"
        _taskState.value = _taskState.value.copy(
            inputModality = clean,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun setLiveAudioActive(active: Boolean) {
        _taskState.value = _taskState.value.copy(
            liveAudioActive = active,
            inputModality = if (active) "VOICE" else _taskState.value.inputModality,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Safe incremental speech understanding: updates draft transcript, immediately triggers
     * stop/cancel or don't-click/stop-scrolling controls, and prepares candidate observations
     * WITHOUT ever executing consequential actions from partial speech.
     */
    fun handlePartialSpeech(partial: String): ParsedComputerIntent {
        val clean = partial.trim()
        val cur = _taskState.value
        if (clean.isEmpty()) {
            _taskState.value = cur.copy(partialTranscript = "", updatedAtMs = System.currentTimeMillis())
            return ParsedComputerIntent.Unknown
        }
        val parsed = BanglaEnglishIntentParser.parse(clean)
        _taskState.value = cur.copy(
            partialTranscript = clean.take(180),
            inputModality = "VOICE",
            updatedAtMs = System.currentTimeMillis()
        )
        when (parsed) {
            is ParsedComputerIntent.Action -> {
                if (parsed.request.type == ComputerActionType.CANCEL_ACTION) {
                    emergencyStop("Stopped on partial speech: $clean")
                }
            }
            ParsedComputerIntent.StopScrolling,
            ParsedComputerIntent.DontClick -> {
                // Immediately cancel pending/queued steps without waiting for end-of-speech.
                applyLiveFeedback(clean)
            }
            ParsedComputerIntent.Pause -> {
                pause("Paused on partial speech: $clean")
            }
            else -> Unit
        }
        return parsed
    }

    fun startTask(
        goal: String,
        profile: ExecutionProfile = _taskState.value.executionProfile,
        modality: String = _taskState.value.inputModality,
        maxSteps: Int = 12,
        plan: MultiAppPlan? = MultiAppTaskPlanner.decompose(goal),
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val taskId = "cu_" + UUID.randomUUID().toString().take(8)
        val sid = rotateSessionId()
        lastObservation = null
        pendingRedirect.set(null)
        _taskState.value = ComputerUseTaskState(
            taskId = taskId,
            sessionId = sid,
            goal = goal.trim(),
            state = ComputerUseState.OBSERVING,
            inputModality = if (modality.equals("VOICE", ignoreCase = true)) "VOICE" else "TEXT",
            liveAudioActive = _taskState.value.liveAudioActive,
            reasoningSummary = "Starting Android task observation.",
            stepNumber = 0,
            maxSteps = maxSteps,
            activeMultiAppPlan = plan,
            executionProfile = profile,
            overlaySettings = _overlaySettings.value,
            startedAtMs = nowMs,
            updatedAtMs = nowMs
        )
        return taskId
    }

    fun transitionTo(next: ComputerUseState, note: String = "", nowMs: Long = System.currentTimeMillis()): Boolean {
        val cur = _taskState.value
        if (!cur.state.canTransitionTo(next)) return false
        _taskState.value = cur.copy(
            state = next,
            reasoningSummary = note.ifBlank { cur.reasoningSummary },
            userTakeoverActive = next == ComputerUseState.USER_TAKEOVER || next == ComputerUseState.PAUSED,
            updatedAtMs = nowMs
        )
        if (next.isTerminal) {
            OverlayAnnotationBridge.clear()
        }
        return true
    }

    fun recordObservation(obs: ScreenObservation) {
        val cur = _taskState.value
        val prevObs = lastObservation
        val change = VisualGroundingAndObservation.detectScreenChange(prevObs, obs)
        lastObservation = obs
        // Invalidate context-bound human approval tokens whenever foreground package or UI fingerprint changes.
        if (prevObs != null && (prevObs.packageName != obs.packageName || prevObs.fingerprintFnv1a != obs.fingerprintFnv1a)) {
            SafetyFloorAndTaintGuard.invalidateBoundTokensForContextChange(obs.packageName, obs.fingerprintFnv1a)
        }

        val nextTrail = if (obs.packageName.isNotBlank() &&
            !obs.isProtected &&
            obs.source != ObservationSource.NONE &&
            cur.appTrail.lastOrNull() != obs.packageName
        ) {
            (cur.appTrail + obs.packageName).takeLast(16)
        } else cur.appTrail

        // Prune annotations whose observation fingerprint or rotation no longer matches the screen.
        val validAnnotations = cur.activeAnnotations.filter {
            VisualGroundingAndObservation.isAnnotationFresh(it, obs)
        }
        if (validAnnotations.size < cur.activeAnnotations.size || obs.isProtected) {
            OverlayAnnotationBridge.clear()
        }

        _taskState.value = cur.copy(
            currentApp = if (obs.source != ObservationSource.NONE) obs.packageName.ifBlank { cur.currentApp } else cur.currentApp,
            currentScreen = obs.screenTitle.ifBlank { cur.currentScreen },
            observationSummary = obs.summary,
            appTrail = nextTrail,
            activeAnnotations = if (obs.isProtected) emptyList() else validAnnotations,
            recoveryNote = when (change) {
                ScreenChangeKind.PERMISSION_PROMPT -> "System permission dialog detected — awaiting user action."
                ScreenChangeKind.LOADING -> "Screen is loading; waiting before acting."
                else -> cur.recoveryNote
            },
            updatedAtMs = obs.timestampMs
        )
    }

    fun recordAnnotation(spec: VisualAnnotationSpec, currentObs: ScreenObservation): Boolean {
        if (!VisualGroundingAndObservation.isAnnotationFresh(spec, currentObs)) {
            OverlayAnnotationBridge.clear()
            return false
        }
        val cur = _taskState.value
        _taskState.value = cur.copy(
            activeAnnotations = (cur.activeAnnotations + spec).takeLast(10),
            updatedAtMs = System.currentTimeMillis()
        )
        OverlayAnnotationBridge.publish(spec, currentObs, _overlaySettings.value)
        return true
    }

    /**
     * Validates preconditions, coordinates, permissions, and safety floor before execution.
     */
    fun validateActionRequest(
        request: ComputerActionRequest,
        observation: ScreenObservation,
        humanApprovalToken: String? = null,
        nowMs: Long = observation.timestampMs,
        maxAgeMs: Long = _taskState.value.executionProfile.observationMaxAgeMs
    ): SafetyFloorAndTaintGuard.GateAssessment {
        if (request.type == ComputerActionType.CANCEL_ACTION) {
            return SafetyFloorAndTaintGuard.GateAssessment(SafetyFloorAndTaintGuard.GateDecision.ALLOW, "Cancellation always permitted.")
        }
        if (ExecutionControlGate.isUserPaused()) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Paused by user — tap Resume before executing actions.",
                "user_paused"
            )
        }
        if (observation.isProtected) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Blocked on a protected private Android screen.",
                "protected_screen"
            )
        }
        val focusedPasswordElement = observation.elements.any { it.focused && it.password }
        if (request.type == ComputerActionType.TYPE_TEXT && (observation.hasPasswordFocused || focusedPasswordElement)) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Blocked: password field is focused.",
                "credential_field"
            )
        }

        if (request.target != null && !VisualGroundingAndObservation.isCoordinateFresh(request.target, observation, nowMs, maxAgeMs)) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Target coordinates are stale after screen transition. Re-observe before acting.",
                "stale_target"
            )
        }

        val coordOutOfRange = listOfNotNull(
            request.xNorm?.let { "xNorm" to it },
            request.yNorm?.let { "yNorm" to it },
            request.endXNorm?.let { "endXNorm" to it },
            request.endYNorm?.let { "endYNorm" to it }
        ).firstOrNull { (_, v) -> v !in 0..1000 }
        if (coordOutOfRange != null) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Invalid coordinate ${coordOutOfRange.first}=${coordOutOfRange.second} (expected 0..1000).",
                "invalid_coordinate"
            )
        }

        if (request.type in setOf(ComputerActionType.SWIPE, ComputerActionType.DRAG_DROP) &&
            request.durationMs !in 1L..5_000L
        ) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Invalid gesture durationMs=${request.durationMs} (expected 1..5000).",
                "invalid_duration"
            )
        }
        if (request.tapCount !in 1..3) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Invalid tapCount=${request.tapCount} (expected 1..3).",
                "invalid_tap_count"
            )
        }
        if (request.multiStepWaypoints.any { (wx, wy) -> wx !in 0..1000 || wy !in 0..1000 }) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Invalid multi-step waypoint coordinate (expected 0..1000).",
                "invalid_coordinate"
            )
        }

        val preconditionError = when (request.type) {
            ComputerActionType.TAP,
            ComputerActionType.LONG_PRESS,
            ComputerActionType.SELECT_ELEMENT,
            ComputerActionType.FOCUS_FIELD ->
                if (request.target == null && request.targetQuery.isBlank() && request.nodeId.isBlank() &&
                    (request.xNorm == null || request.yNorm == null)
                ) "Missing target for ${request.type}." else null
            ComputerActionType.TYPE_TEXT ->
                if (request.text.isBlank()) "Missing text for TYPE_TEXT." else null
            ComputerActionType.OPEN_APP ->
                if (request.appName.isBlank()) "Missing appName for OPEN_APP." else null
            ComputerActionType.OPEN_SETTING ->
                if (request.settingKey.isBlank() && request.appName.isBlank()) "Missing settingKey for OPEN_SETTING." else null
            ComputerActionType.CAPTURE_SCREEN ->
                if (!request.captureAuthorized) "Screen capture requires explicit Android user authorization." else null
            else -> null
        }
        if (preconditionError != null) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                preconditionError,
                "invalid_precondition"
            )
        }

        val settingCombined = "${request.settingKey} ${request.appName}".lowercase()
        val isSensitiveSetting = request.type == ComputerActionType.OPEN_SETTING &&
            SENSITIVE_SETTING_KEYS.any { settingCombined.contains(it) }
        val safetyTool = when {
            isSensitiveSetting -> "change_security_setting"
            request.type in setOf(ComputerActionType.TAP, ComputerActionType.LONG_PRESS, ComputerActionType.SELECT_ELEMENT) -> "tap_text"
            request.type == ComputerActionType.TYPE_TEXT -> "type_text"
            else -> request.type.name.lowercase()
        }
        val baseLabel = request.target?.label?.ifBlank { request.targetQuery } ?: request.targetQuery
        val label = if (request.type == ComputerActionType.TYPE_TEXT) {
            val focusedHints = observation.elements
                .filter { it.focused || (it.editable && baseLabel.isBlank()) }
                .joinToString(" ") { "${it.text} ${it.contentDescription} ${it.hint} ${it.shortResourceId}" }
            "$baseLabel $focusedHints".trim()
        } else if (isSensitiveSetting) {
            request.settingKey.ifBlank { request.appName }
        } else {
            baseLabel
        }
        val effectiveToken = if (SafetyFloorAndTaintGuard.isBoundToken(humanApprovalToken)) {
            val actionKey = "$safetyTool:${baseLabel.lowercase()}"
            val okBound = SafetyFloorAndTaintGuard.consumeBoundApprovalToken(
                token = humanApprovalToken,
                actionKey = actionKey,
                packageName = observation.packageName,
                fingerprintFnv1a = observation.fingerprintFnv1a
            )
            if (okBound) SafetyFloorAndTaintGuard.mintHumanApprovalToken() else null
        } else {
            humanApprovalToken
        }
        return SafetyFloorAndTaintGuard.evaluateAction(
            toolName = safetyTool,
            targetLabel = label,
            typedText = if (request.type == ComputerActionType.TYPE_TEXT) request.text else "",
            targetIsPasswordField = (observation.hasPasswordFocused || focusedPasswordElement) && request.type == ComputerActionType.TYPE_TEXT,
            humanApprovalToken = effectiveToken,
            enforceStrictHumanToken = true
        )
    }

    /**
     * Live bidirectional feedback: genuinely interrupts active plans by incrementing [cancelEpoch],
     * enqueuing a [LiveRedirectInstruction] consumed by the running loop, clearing stale annotations,
     * and preserving task history/context.
     */
    fun applyLiveFeedback(userInstruction: String): ParsedComputerIntent {
        val clean = userInstruction.trim()
        if (clean.isEmpty()) return ParsedComputerIntent.Unknown
        val cur = _taskState.value
        val log = (cur.feedbackLog + clean).takeLast(12)
        val parsed = BanglaEnglishIntentParser.parse(clean)

        when (parsed) {
            is ParsedComputerIntent.Action -> {
                if (parsed.request.type == ComputerActionType.CANCEL_ACTION) {
                    _taskState.value = cur.copy(feedbackLog = log, partialTranscript = "")
                    emergencyStop("Cancelled by user instruction: $clean")
                } else {
                    val rev = redirectSeq.incrementAndGet()
                    pendingRedirect.set(LiveRedirectInstruction(rev, clean, parsed.request.appName.ifBlank { clean }, parsed))
                    cancelEpoch.incrementAndGet()
                    OverlayAnnotationBridge.clear()
                    _taskState.value = cur.copy(
                        feedbackLog = log,
                        partialTranscript = "",
                        redirectRevision = rev,
                        plannedAction = parsed.request.type.name,
                        reasoningSummary = parsed.request.humanExplanation.ifBlank { "Updated plan from user feedback." },
                        recoveryNote = "Previous pending action invalidated by live feedback.",
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
            is ParsedComputerIntent.Redirect -> {
                val rev = redirectSeq.incrementAndGet()
                pendingRedirect.set(LiveRedirectInstruction(rev, clean, parsed.newAppOrGoal, parsed))
                cancelEpoch.incrementAndGet()
                OverlayAnnotationBridge.clear()
                _taskState.value = cur.copy(
                    goal = "Switch to ${parsed.newAppOrGoal} (redirected: $clean)",
                    state = if (cur.isRunning) ComputerUseState.PLANNING else cur.state,
                    redirectRevision = rev,
                    partialTranscript = "",
                    plannedAction = "OPEN_APP ${parsed.newAppOrGoal}",
                    reasoningSummary = "Direction updated by user to use ${parsed.newAppOrGoal}.",
                    recoveryNote = "Previous obsolete plan cancelled.",
                    feedbackLog = log,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            ParsedComputerIntent.StopScrolling -> {
                val rev = redirectSeq.incrementAndGet()
                pendingRedirect.set(LiveRedirectInstruction(rev, clean, "stop_scrolling", parsed))
                cancelEpoch.incrementAndGet()
                _taskState.value = cur.copy(
                    redirectRevision = rev,
                    partialTranscript = "",
                    feedbackLog = log,
                    recoveryNote = "Stopped scrolling per user instruction.",
                    reasoningSummary = "Scrolling halted; awaiting next instruction.",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            ParsedComputerIntent.DontClick -> {
                val rev = redirectSeq.incrementAndGet()
                pendingRedirect.set(LiveRedirectInstruction(rev, clean, "dont_click", parsed))
                cancelEpoch.incrementAndGet()
                OverlayAnnotationBridge.clear()
                _taskState.value = cur.copy(
                    redirectRevision = rev,
                    partialTranscript = "",
                    feedbackLog = log,
                    activeAnnotations = emptyList(),
                    recoveryNote = "Pending tap cancelled by user.",
                    reasoningSummary = "Did not click that element. Waiting for new guidance.",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            is ParsedComputerIntent.SelectOrdinal -> {
                val rev = redirectSeq.incrementAndGet()
                pendingRedirect.set(LiveRedirectInstruction(rev, clean, "result #${parsed.ordinal}", parsed))
                cancelEpoch.incrementAndGet()
                _taskState.value = cur.copy(
                    redirectRevision = rev,
                    partialTranscript = "",
                    feedbackLog = log,
                    plannedAction = "SELECT_ORDINAL #${parsed.ordinal}",
                    reasoningSummary = "User requested item #${parsed.ordinal}.",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            ParsedComputerIntent.Resume -> {
                _taskState.value = cur.copy(feedbackLog = log, partialTranscript = "", updatedAtMs = System.currentTimeMillis())
            }
            ParsedComputerIntent.Pause -> {
                _taskState.value = cur.copy(feedbackLog = log, partialTranscript = "", updatedAtMs = System.currentTimeMillis())
                pause("Paused by user instruction: $clean")
            }
            is ParsedComputerIntent.NeedsClarification -> {
                cancelEpoch.incrementAndGet()
                _taskState.value = cur.copy(
                    state = if (cur.isRunning) ComputerUseState.WAITING_CONFIRMATION else cur.state,
                    feedbackLog = log,
                    partialTranscript = "",
                    confirmationPrompt = parsed.question,
                    reasoningSummary = parsed.question,
                    executionStatus = "Clarification needed",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            ParsedComputerIntent.Unknown -> {
                _taskState.value = cur.copy(
                    feedbackLog = log,
                    partialTranscript = "",
                    reasoningSummary = "User guidance noted: $clean",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
        }
        return parsed
    }

    fun recordStep(
        entry: ComputerUseStepEntry,
        reasoningSummary: String = "",
        verificationResult: String = "",
        executionStatus: String = ""
    ) {
        val cur = _taskState.value
        val updatedSteps = if (cur.steps.any { it.stepNumber == entry.stepNumber }) {
            cur.steps.map { if (it.stepNumber == entry.stepNumber) entry else it }
        } else {
            (cur.steps + entry).takeLast(48)
        }
        _taskState.value = cur.copy(
            stepNumber = entry.stepNumber,
            steps = updatedSteps,
            currentApp = entry.appPackage.ifBlank { cur.currentApp },
            plannedAction = "${entry.actionType} ${entry.targetLabel}".trim(),
            groundedTargetLabel = entry.targetLabel,
            reasoningSummary = reasoningSummary.ifBlank { entry.explanation.ifBlank { cur.reasoningSummary } },
            verificationResult = verificationResult.ifBlank { entry.evidence },
            executionStatus = executionStatus.ifBlank { entry.status },
            updatedAtMs = entry.timestampMs
        )
    }

    fun updateMetrics(metrics: ComputerUseLatencyMetrics) {
        _taskState.value = _taskState.value.copy(
            metrics = metrics,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun pause(reason: String = "Paused by user.") {
        cancelEpoch.incrementAndGet()
        ExecutionControlGate.pauseByUserTakeover(reason = "computer_use_pause")
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        if (!cur.state.isTerminal) {
            _taskState.value = cur.copy(
                state = ComputerUseState.PAUSED,
                userTakeoverActive = true,
                activeAnnotations = emptyList(),
                reasoningSummary = reason,
                executionStatus = "Paused",
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun resume(userConfirmed: Boolean, freshObservation: ScreenObservation? = null): Boolean {
        if (!ExecutionControlGate.resumeAfterUserConfirmation(userConfirmed = userConfirmed)) return false
        freshObservation?.let { recordObservation(it) }
        val cur = _taskState.value
        if (cur.state == ComputerUseState.PAUSED || cur.state == ComputerUseState.USER_TAKEOVER) {
            _taskState.value = cur.copy(
                state = ComputerUseState.OBSERVING,
                userTakeoverActive = false,
                reasoningSummary = "Resumed after user confirmation — revalidating current screen.",
                executionStatus = "Resumed",
                confirmationPrompt = "",
                updatedAtMs = System.currentTimeMillis()
            )
        }
        return true
    }

    fun emergencyStop(reason: String = "Stopped by user.") {
        cancelEpoch.incrementAndGet()
        pendingRedirect.set(null)
        OrbitDriveAccessibilityService.bumpEpoch("computer_use_emergency_stop", isUserTakeover = true)
        OrbitDriveAccessibilityService.instance?.cancelDragHold()
        ExecutionControlGate.pauseByUserTakeover(reason = "emergency_stop")
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        _taskState.value = cur.copy(
            state = if (cur.isRunning || cur.state == ComputerUseState.PAUSED) ComputerUseState.CANCELLED else cur.state,
            plannedAction = "",
            partialTranscript = "",
            executionStatus = "Cancelled",
            confirmationPrompt = "",
            userTakeoverActive = true,
            activeAnnotations = emptyList(),
            reasoningSummary = reason,
            recoveryNote = reason,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Coordinated cleanup when the live audio/screen session ends, permission is revoked,
     * foreground app becomes disallowed, or the service is destroyed.
     */
    fun onSessionTerminated(reason: String) {
        setLiveAudioActive(false)
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        if (cur.isRunning) {
            emergencyStop(reason)
        } else {
            _taskState.value = cur.copy(
                partialTranscript = "",
                activeAnnotations = emptyList(),
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun clearTaskHistory() {
        lastObservation = null
        pendingRedirect.set(null)
        OverlayAnnotationBridge.clear()
        _taskState.value = ComputerUseTaskState(
            executionProfile = _taskState.value.executionProfile,
            overlaySettings = _overlaySettings.value,
            liveAudioActive = _taskState.value.liveAudioActive,
            inputModality = _taskState.value.inputModality
        )
    }

    /**
     * Result of executing one step through the authoritative pipeline.
     */
    data class StepExecutionResult(
        val outcome: ActionExecutionOutcome,
        val blocked: Boolean = false,
        val awaitingConfirmation: Boolean = false,
        val cancelled: Boolean = false,
        val afterObservation: ScreenObservation? = null,
        val screenChange: ScreenChangeKind = ScreenChangeKind.NONE,
        val groundingMs: Long = 0L,
        val groundingToActionMs: Long = 0L,
        val verifyMs: Long = 0L
    )

    /**
     * Executes ONE step through the full authoritative 10-stage pipeline:
     * observe freshness -> ground -> validate -> safety gate -> epoch re-check ->
     * overlay annotation -> execute -> adaptive wait/verify -> journal/state update.
     */
    suspend fun executeAuthorizedStep(
        stepNumber: Int,
        rawReq: ComputerActionRequest,
        observation: ScreenObservation,
        observer: ScreenObservationProvider,
        executor: ComputerActionExecutor,
        runEpoch: Long = cancelEpoch.get(),
        humanApprovalToken: String? = null,
        waitForTransition: ((Long) -> Boolean)? = null,
        onAuditLog: ((kind: String, summary: String, app: String) -> Unit)? = null
    ): StepExecutionResult {
        val profile = _taskState.value.executionProfile
        val tObs = System.currentTimeMillis()

        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            onAuditLog?.invoke("cu_cancelled", "Cancelled before grounding: ${rawReq.type}", observation.packageName)
            return StepExecutionResult(
                outcome = ActionExecutionOutcome(false, false, "Cancelled before grounding", "cancelled"),
                cancelled = true
            )
        }

        val tGroundStart = System.currentTimeMillis()
        val req = if (rawReq.target == null && rawReq.targetQuery.isNotBlank() &&
            !rawReq.nodeId.startsWith("#P") &&
            rawReq.type in setOf(ComputerActionType.TAP, ComputerActionType.LONG_PRESS, ComputerActionType.SELECT_ELEMENT, ComputerActionType.FOCUS_FIELD)
        ) {
            when (val gr = VisualGroundingAndObservation.groundTarget(
                observation = observation,
                query = rawReq.targetQuery,
                minConfidence = profile.minGroundingConfidence
            )) {
                is GroundingResult.Grounded -> rawReq.copy(target = gr.target)
                is GroundingResult.Ambiguous -> {
                    val msg = "Ambiguous target \"${rawReq.targetQuery}\" (${gr.candidates.size} matches)."
                    _taskState.value = _taskState.value.copy(
                        state = ComputerUseState.FAILED,
                        reasoningSummary = msg,
                        executionStatus = "Ambiguous target",
                        updatedAtMs = System.currentTimeMillis()
                    )
                    onAuditLog?.invoke("cu_blocked", msg, observation.packageName)
                    return StepExecutionResult(ActionExecutionOutcome(false, false, msg, "ambiguous"), blocked = true)
                }
                is GroundingResult.NotFound -> {
                    _taskState.value = _taskState.value.copy(
                        state = ComputerUseState.FAILED,
                        reasoningSummary = gr.reason,
                        executionStatus = "Target not found",
                        updatedAtMs = System.currentTimeMillis()
                    )
                    onAuditLog?.invoke("cu_blocked", gr.reason, observation.packageName)
                    return StepExecutionResult(ActionExecutionOutcome(false, false, gr.reason, "not_found"), blocked = true)
                }
            }
        } else rawReq
        val groundingMs = (System.currentTimeMillis() - tGroundStart).coerceAtLeast(0L)

        val assessment = validateActionRequest(
            request = req,
            observation = observation,
            humanApprovalToken = humanApprovalToken,
            nowMs = observation.timestampMs,
            maxAgeMs = profile.observationMaxAgeMs
        )
        when (assessment.decision) {
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY -> {
                _taskState.value = _taskState.value.copy(
                    state = ComputerUseState.FAILED,
                    reasoningSummary = assessment.reason,
                    executionStatus = "Blocked (${assessment.riskCategory})",
                    updatedAtMs = System.currentTimeMillis()
                )
                onAuditLog?.invoke("cu_denied", "${req.type}: ${assessment.reason}", observation.packageName)
                return StepExecutionResult(ActionExecutionOutcome(false, false, assessment.reason, assessment.riskCategory), blocked = true)
            }
            SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION -> {
                _taskState.value = _taskState.value.copy(
                    state = ComputerUseState.WAITING_CONFIRMATION,
                    plannedAction = "${req.type} ${req.target?.label ?: req.targetQuery}".trim(),
                    groundedTargetLabel = req.target?.label.orEmpty(),
                    confirmationPrompt = assessment.reason,
                    executionStatus = "Awaiting user confirmation",
                    updatedAtMs = System.currentTimeMillis()
                )
                onAuditLog?.invoke("cu_confirm", "${req.type}: ${assessment.reason}", observation.packageName)
                return StepExecutionResult(
                    ActionExecutionOutcome(false, false, assessment.reason, "confirmation_required"),
                    blocked = true,
                    awaitingConfirmation = true
                )
            }
            SafetyFloorAndTaintGuard.GateDecision.ALLOW -> Unit
        }

        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            onAuditLog?.invoke("cu_cancelled", "Cancelled before dispatch: ${req.type}", observation.packageName)
            return StepExecutionResult(
                outcome = ActionExecutionOutcome(false, false, "Cancelled immediately before dispatch", "cancelled"),
                cancelled = true
            )
        }

        // Publish fresh visual overlay annotation for the grounded target when available.
        req.target?.let { t ->
            recordAnnotation(
                VisualAnnotationSpec(
                    kind = AnnotationKind.HIGHLIGHT,
                    bounds = t.bounds,
                    text = req.humanExplanation.ifBlank { t.label }.take(40),
                    stepNumber = stepNumber,
                    observationFingerprint = observation.fingerprintFnv1a,
                    displayRotation = observation.displayRotation,
                    autoExpireMs = (profile.verificationTimeoutMs + 1_500L).coerceAtLeast(2_000L)
                ),
                observation
            )
        }

        transitionTo(ComputerUseState.EXECUTING, req.humanExplanation.ifBlank { "Executing ${req.type}." })
        val tExec = System.currentTimeMillis()
        val groundingToActionMs = (tExec - tObs).coerceAtLeast(0L)
        val outcome = executor.execute(req, observation)

        // Never overwrite CANCELLED/PAUSED or flash a Verified overlay if stopped during execute().
        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            OverlayAnnotationBridge.clear()
            onAuditLog?.invoke("cu_cancelled", "Cancelled after dispatch: ${req.type}", observation.packageName)
            return StepExecutionResult(
                outcome = outcome.copy(verified = false, evidence = "cancelled_after_dispatch"),
                cancelled = true,
                groundingMs = groundingMs,
                groundingToActionMs = groundingToActionMs
            )
        }

        transitionTo(ComputerUseState.VERIFYING, "Verifying outcome of ${req.type}.")
        val tVerStart = System.currentTimeMillis()
        val afterObs: ScreenObservation = if (outcome.nextObservation != null) {
            outcome.nextObservation
        } else {
            val deadline = System.currentTimeMillis() + profile.verificationTimeoutMs
            var latest = observer.observe()
            while (outcome.dispatched &&
                latest.fingerprintFnv1a == observation.fingerprintFnv1a &&
                latest.packageName == observation.packageName &&
                System.currentTimeMillis() < deadline &&
                cancelEpoch.get() == runEpoch &&
                !ExecutionControlGate.isUserPaused()
            ) {
                val signaled = waitForTransition?.invoke(profile.waitPollIntervalMs) ?: false
                if (!signaled) delay(profile.waitPollIntervalMs)
                latest = observer.observe()
            }
            latest
        }
        val verifyMs = (System.currentTimeMillis() - tVerStart).coerceAtLeast(0L)

        // Re-check cancellation after verification wait so Emergency Stop stays authoritative.
        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            OverlayAnnotationBridge.clear()
            onAuditLog?.invoke("cu_cancelled", "Cancelled during verification: ${req.type}", afterObs.packageName)
            return StepExecutionResult(
                outcome = outcome.copy(verified = false, evidence = "cancelled_during_verify"),
                cancelled = true,
                afterObservation = afterObs,
                groundingMs = groundingMs,
                groundingToActionMs = groundingToActionMs,
                verifyMs = verifyMs
            )
        }

        recordObservation(afterObs)
        val change = VisualGroundingAndObservation.detectScreenChange(
            observation,
            afterObs,
            req.appName.takeIf(String::isNotBlank)
        )

        val stepVerified = outcome.verified ||
            (outcome.dispatched && change != ScreenChangeKind.NO_OP && change != ScreenChangeKind.UNEXPECTED_APP)

        val evidence = outcome.evidence.ifBlank {
            when {
                !outcome.dispatched -> outcome.detail
                stepVerified -> "verified:$change"
                else -> "no_observable_change"
            }
        }

        if (stepVerified && req.target != null) {
            recordAnnotation(
                VisualAnnotationSpec(
                    kind = AnnotationKind.VERIFIED,
                    bounds = req.target.bounds,
                    text = "Done",
                    stepNumber = stepNumber,
                    observationFingerprint = afterObs.fingerprintFnv1a,
                    displayRotation = afterObs.displayRotation,
                    autoExpireMs = 1_200L
                ),
                afterObs
            )
        } else if (change == ScreenChangeKind.NAVIGATION || change == ScreenChangeKind.UNEXPECTED_APP) {
            OverlayAnnotationBridge.clear()
        }

        recordStep(
            ComputerUseStepEntry(
                stepNumber = stepNumber,
                actionType = req.type.name,
                targetLabel = req.target?.label ?: req.targetQuery.ifBlank { req.appName },
                appPackage = afterObs.packageName,
                explanation = req.humanExplanation.ifBlank { "${req.type}" },
                status = if (stepVerified) "Verified" else if (outcome.dispatched) "Unconfirmed" else "Failed",
                verified = stepVerified,
                evidence = evidence
            ),
            reasoningSummary = req.humanExplanation
        )
        onAuditLog?.invoke(
            if (stepVerified) "cu_verified" else "cu_step",
            "${req.type} ${req.target?.label ?: req.targetQuery.ifBlank { req.appName }} -> $evidence",
            afterObs.packageName
        )

        return StepExecutionResult(
            outcome = outcome.copy(verified = stepVerified, evidence = evidence),
            afterObservation = afterObs,
            screenChange = change,
            groundingMs = groundingMs,
            groundingToActionMs = groundingToActionMs,
            verifyMs = verifyMs
        )
    }

    /**
     * Bounded observe -> ground -> validate -> execute -> verify -> recover loop.
     * Used directly by multi-app plans in production and fake adapters in JVM unit tests.
     */
    suspend fun runBoundedWorkflow(
        goal: String,
        plannedActions: List<ComputerActionRequest>,
        observer: ScreenObservationProvider,
        executor: ComputerActionExecutor,
        profile: ExecutionProfile = ExecutionProfile.BALANCED,
        humanApprovalToken: String? = null,
        maxTotalSteps: Int = 12,
        onAuditLog: ((kind: String, summary: String, app: String) -> Unit)? = null
    ): ComputerUseTaskState {
        if (!activeWorkflowRunning.compareAndSet(false, true)) {
            onAuditLog?.invoke("cu_busy", "Rejected concurrent workflow: $goal", _taskState.value.currentApp)
            return _taskState.value
        }
        try {
            startTask(goal, profile, maxSteps = plannedActions.size.coerceAtMost(maxTotalSteps))
            val runEpoch = cancelEpoch.get()
            val tStart = System.currentTimeMillis()
            val seenNoOpSignatures = HashSet<String>()
            var executedSteps = 0

            for ((idx, rawReq) in plannedActions.withIndex()) {
                if (executedSteps >= maxTotalSteps) {
                    transitionTo(ComputerUseState.FAILED, "Reached maximum step budget ($maxTotalSteps).")
                    break
                }
                if (pendingRedirect.get() != null) {
                    val redir = consumePendingRedirect()
                    transitionTo(ComputerUseState.CANCELLED, "Redirected to: ${redir?.newAppOrGoal}")
                    break
                }
                if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
                    transitionTo(ComputerUseState.CANCELLED, "Cancelled before step ${idx + 1}.")
                    break
                }

                transitionTo(ComputerUseState.OBSERVING, "Observing Android screen before ${rawReq.type}.")
                val prev = lastObservation
                val obs = if (prev != null &&
                    profile.reuseObservationWindowMs > 0L &&
                    !prev.isProtected &&
                    (System.currentTimeMillis() - prev.timestampMs) in 0L..profile.reuseObservationWindowMs
                ) {
                    prev
                } else {
                    observer.observe().also { recordObservation(it) }
                }

                val noOpSig = "${obs.packageName}|${obs.fingerprintFnv1a}|${rawReq.type}|${rawReq.targetQuery}|${rawReq.text}"
                if (noOpSig in seenNoOpSignatures) {
                    _taskState.value = _taskState.value.copy(
                        state = ComputerUseState.FAILED,
                        recoveryNote = "Prevented repeating a no-op action on the same screen state.",
                        executionStatus = "Loop prevented",
                        updatedAtMs = System.currentTimeMillis()
                    )
                    return _taskState.value
                }

                val retries = rawReq.maxRetries.coerceAtMost(profile.maxRetriesPerStep).coerceAtLeast(0)
                var attempt = 0
                var stepVerified = false
                var lastRes: StepExecutionResult? = null
                var curObs = obs

                while (attempt <= retries && !stepVerified) {
                    if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
                        transitionTo(ComputerUseState.CANCELLED, "Cancelled during execution.")
                        return _taskState.value
                    }
                    val stepRes = executeAuthorizedStep(
                        stepNumber = idx + 1,
                        rawReq = rawReq,
                        observation = curObs,
                        observer = observer,
                        executor = executor,
                        runEpoch = runEpoch,
                        humanApprovalToken = humanApprovalToken,
                        onAuditLog = onAuditLog
                    )
                    lastRes = stepRes
                    executedSteps++
                    if (stepRes.cancelled) {
                        transitionTo(ComputerUseState.CANCELLED, "Cancelled during execution.")
                        return _taskState.value
                    }
                    if (stepRes.blocked) {
                        return _taskState.value
                    }
                    stepVerified = stepRes.outcome.verified
                    if (!stepVerified) {
                        if (stepRes.screenChange == ScreenChangeKind.NO_OP) seenNoOpSignatures.add(noOpSig)
                        attempt++
                        if (attempt <= retries) {
                            transitionTo(
                                ComputerUseState.RECOVERING,
                                "Retrying ${rawReq.type} after ${stepRes.screenChange} (attempt $attempt/$retries)."
                            )
                            curObs = stepRes.afterObservation ?: observer.observe().also { recordObservation(it) }
                        }
                    }
                }

                updateMetrics(
                    ComputerUseLatencyMetrics(
                        observationToGroundingMs = lastRes?.groundingMs ?: 0L,
                        groundingToActionMs = lastRes?.groundingToActionMs ?: 0L,
                        actionToVerificationMs = lastRes?.verifyMs ?: 0L,
                        endToEndMs = (System.currentTimeMillis() - tStart).coerceAtLeast(0L)
                    )
                )
                if (!stepVerified) {
                    transitionTo(ComputerUseState.FAILED, "Could not verify step ${idx + 1} (${rawReq.type}).")
                    return _taskState.value
                }
            }

            if (!_taskState.value.state.isTerminal) {
                transitionTo(ComputerUseState.COMPLETED, "Completed and verified ${plannedActions.size} steps.")
            }
            return _taskState.value
        } finally {
            activeWorkflowRunning.set(false)
        }
    }

    fun persistSession(context: Context) {
        ComputerUseSessionStore.save(context, _taskState.value)
    }

    /**
     * Restores a recoverable persisted task into PAUSED state requiring explicit user confirmation
     * before resuming execution. Never auto-restarts cancelled tasks.
     */
    fun restoreRecoverableSession(context: Context, expectedSessionId: String? = null): Boolean {
        val saved = ComputerUseSessionStore.load(context) ?: return false
        if (expectedSessionId != null && saved.sessionId != expectedSessionId) return false
        val savedState = runCatching { ComputerUseState.valueOf(saved.stateName) }.getOrDefault(ComputerUseState.IDLE)
        if (savedState == ComputerUseState.CANCELLED || savedState == ComputerUseState.IDLE) return false
        val profile = runCatching { ExecutionProfile.valueOf(saved.executionProfileName) }.getOrDefault(ExecutionProfile.BALANCED)
        val restoredOverlay = OverlayVisualSettings(
            accentColorHex = saved.accentColorHex,
            annotationsVisible = saved.annotationsVisible,
            animationsEnabled = saved.animationsEnabled
        )
        activeSessionId = saved.sessionId.ifBlank { "sess_" + UUID.randomUUID().toString().take(8) }
        _overlaySettings.value = restoredOverlay
        ExecutionControlGate.pauseByUserTakeover(reason = "session_restored")
        _taskState.value = ComputerUseTaskState(
            taskId = saved.taskId,
            sessionId = activeSessionId,
            goal = saved.goal,
            state = ComputerUseState.PAUSED,
            currentApp = saved.currentApp,
            appTrail = saved.appTrail,
            stepNumber = saved.stepNumber,
            maxSteps = saved.maxSteps,
            executionProfile = profile,
            overlaySettings = restoredOverlay,
            userTakeoverActive = true,
            reasoningSummary = "Restored previous session (${saved.completedStepSummaries.size} verified step(s)). Tap Resume after reviewing screen.",
            recoveryNote = saved.completedStepSummaries.lastOrNull()?.let { "Last verified: $it" }.orEmpty(),
            updatedAtMs = saved.updatedAtMs
        )
        return true
    }

    fun clearPersistedSession(context: Context) {
        ComputerUseSessionStore.clear(context)
    }

    internal fun resetForTest() {
        cancelEpoch.incrementAndGet()
        activeWorkflowRunning.set(false)
        pendingRedirect.set(null)
        lastObservation = null
        activeSessionId = "sess_" + UUID.randomUUID().toString().take(8)
        SafetyFloorAndTaintGuard.clearAllTokensForTest()
        OverlayAnnotationBridge.clear()
        _overlaySettings.value = OverlayVisualSettings()
        _taskState.value = ComputerUseTaskState(sessionId = activeSessionId)
    }
}
