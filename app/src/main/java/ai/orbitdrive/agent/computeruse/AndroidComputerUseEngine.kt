package ai.orbitdrive.agent.computeruse

import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Port for reading the active Android screen (production: AccessibilityService / OCR / authorized capture).
 */
interface ScreenObservationProvider {
    suspend fun observe(): ScreenObservation
}

/**
 * Port for dispatching a validated Android action (production: PhoneAgentBackend / ScreenActionCoordinator).
 */
interface ComputerActionExecutor {
    suspend fun execute(request: ComputerActionRequest, observation: ScreenObservation): ActionExecutionOutcome
}

/**
 * Single authoritative Android-native Computer Use orchestrator inspired by open computer-use loops.
 *
 * Reuses existing Orbit-Drive subsystems ([ExecutionControlGate], [SafetyFloorAndTaintGuard],
 * [OrbitDriveAccessibilityService]) without duplicating them. Exposes one live [StateFlow]
 * consumed directly by [ai.orbitdrive.agent.brain.AutonomousScreenAgent] and
 * [ai.orbitdrive.agent.ui.LiveAgentActivityPanel].
 */
object AndroidComputerUseEngine {

    private val _taskState = MutableStateFlow(ComputerUseTaskState())
    val taskState: StateFlow<ComputerUseTaskState> = _taskState.asStateFlow()

    private val cancelEpoch = AtomicLong(0L)
    @Volatile private var lastObservation: ScreenObservation? = null

    fun currentEpoch(): Long = cancelEpoch.get()

    fun getLastObservation(): ScreenObservation? = lastObservation

    fun setExecutionProfile(profile: ExecutionProfile) {
        _taskState.value = _taskState.value.copy(
            executionProfile = profile,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun startTask(
        goal: String,
        profile: ExecutionProfile = _taskState.value.executionProfile,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val taskId = "cu_" + UUID.randomUUID().toString().take(8)
        lastObservation = null
        _taskState.value = ComputerUseTaskState(
            taskId = taskId,
            goal = goal.trim(),
            state = ComputerUseState.OBSERVING,
            reasoningSummary = "Starting Android task observation.",
            executionProfile = profile,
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
            updatedAtMs = nowMs
        )
        return true
    }

    fun recordObservation(obs: ScreenObservation) {
        val cur = _taskState.value
        val prevObs = lastObservation
        val change = VisualGroundingAndObservation.detectScreenChange(prevObs, obs)
        lastObservation = obs

        val nextTrail = if (obs.packageName.isNotBlank() && cur.appTrail.lastOrNull() != obs.packageName) {
            (cur.appTrail + obs.packageName).takeLast(16)
        } else cur.appTrail

        // Prune annotations whose observation fingerprint no longer matches the active screen.
        val validAnnotations = cur.activeAnnotations.filter {
            VisualGroundingAndObservation.isAnnotationFresh(it, obs)
        }

        _taskState.value = cur.copy(
            currentApp = obs.packageName.ifBlank { cur.currentApp },
            currentScreen = obs.screenTitle.ifBlank { cur.currentScreen },
            observationSummary = obs.summary,
            appTrail = nextTrail,
            activeAnnotations = validAnnotations,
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
            return false
        }
        val cur = _taskState.value
        _taskState.value = cur.copy(
            activeAnnotations = (cur.activeAnnotations + spec).takeLast(10),
            updatedAtMs = System.currentTimeMillis()
        )
        return true
    }

    /**
     * Validates preconditions, coordinates, permissions, and safety floor before execution.
     */
    fun validateActionRequest(
        request: ComputerActionRequest,
        observation: ScreenObservation,
        humanApprovalToken: String? = null,
        nowMs: Long = observation.timestampMs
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
        if (request.type == ComputerActionType.TYPE_TEXT && observation.hasPasswordFocused) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Blocked: password field is focused.",
                "credential_field"
            )
        }

        val maxAge = _taskState.value.executionProfile.observationMaxAgeMs
        if (request.target != null && !VisualGroundingAndObservation.isCoordinateFresh(request.target, observation, nowMs, maxAge)) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Target coordinates are stale after screen transition. Re-observe before acting.",
                "stale_target"
            )
        }

        val preconditionError = when (request.type) {
            ComputerActionType.TAP,
            ComputerActionType.LONG_PRESS,
            ComputerActionType.SELECT_ELEMENT,
            ComputerActionType.FOCUS_FIELD ->
                if (request.target == null && request.targetQuery.isBlank()) "Missing target for ${request.type}." else null
            ComputerActionType.TYPE_TEXT ->
                if (request.text.isBlank()) "Missing text for TYPE_TEXT." else null
            ComputerActionType.OPEN_APP ->
                if (request.appName.isBlank()) "Missing appName for OPEN_APP." else null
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

        val safetyTool = when (request.type) {
            ComputerActionType.TAP,
            ComputerActionType.LONG_PRESS,
            ComputerActionType.SELECT_ELEMENT -> "tap_text"
            ComputerActionType.TYPE_TEXT -> "type_text"
            else -> request.type.name.lowercase()
        }
        val label = request.target?.label?.ifBlank { request.targetQuery } ?: request.targetQuery
        return SafetyFloorAndTaintGuard.evaluateAction(
            toolName = safetyTool,
            targetLabel = label,
            typedText = if (request.type == ComputerActionType.TYPE_TEXT) request.text else "",
            targetIsPasswordField = observation.hasPasswordFocused && request.type == ComputerActionType.TYPE_TEXT,
            humanApprovalToken = humanApprovalToken,
            enforceStrictHumanToken = true
        )
    }

    /**
     * Live bidirectional feedback: safely updates direction/target mid-task and invalidates stale steps.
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
                    _taskState.value = cur.copy(feedbackLog = log)
                    emergencyStop("Cancelled by user instruction: $clean")
                } else {
                    _taskState.value = cur.copy(
                        feedbackLog = log,
                        plannedAction = parsed.request.type.name,
                        reasoningSummary = parsed.request.humanExplanation.ifBlank { "Updated plan from user feedback." },
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
            is ParsedComputerIntent.Redirect -> {
                cancelEpoch.incrementAndGet()
                _taskState.value = cur.copy(
                    goal = "Switch to ${parsed.newAppOrGoal} (redirected: $clean)",
                    state = if (cur.isRunning) ComputerUseState.PLANNING else cur.state,
                    plannedAction = "OPEN_APP ${parsed.newAppOrGoal}",
                    reasoningSummary = "Direction updated by user to use ${parsed.newAppOrGoal}.",
                    recoveryNote = "Previous obsolete plan cancelled.",
                    feedbackLog = log,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            ParsedComputerIntent.Resume -> {
                _taskState.value = cur.copy(feedbackLog = log, updatedAtMs = System.currentTimeMillis())
            }
            ParsedComputerIntent.Unknown -> {
                _taskState.value = cur.copy(
                    feedbackLog = log,
                    reasoningSummary = "User guidance noted: $clean",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
        }
        return parsed
    }

    fun recordStep(entry: ComputerUseStepEntry, reasoningSummary: String = "", verificationResult: String = "", executionStatus: String = "") {
        val cur = _taskState.value
        _taskState.value = cur.copy(
            steps = (cur.steps + entry).takeLast(48),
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
        val cur = _taskState.value
        if (!cur.state.isTerminal) {
            _taskState.value = cur.copy(
                state = ComputerUseState.PAUSED,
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
        OrbitDriveAccessibilityService.bumpEpoch("computer_use_emergency_stop", isUserTakeover = true)
        OrbitDriveAccessibilityService.instance?.cancelDragHold()
        ExecutionControlGate.pauseByUserTakeover(reason = "emergency_stop")
        val cur = _taskState.value
        _taskState.value = cur.copy(
            state = if (cur.isRunning || cur.state == ComputerUseState.PAUSED) ComputerUseState.CANCELLED else cur.state,
            plannedAction = "",
            executionStatus = "Cancelled",
            confirmationPrompt = "",
            activeAnnotations = emptyList(),
            reasoningSummary = reason,
            recoveryNote = reason,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun clearTaskHistory() {
        lastObservation = null
        _taskState.value = ComputerUseTaskState(executionProfile = _taskState.value.executionProfile)
    }

    /**
     * Bounded observe -> ground -> validate -> execute -> verify -> recover loop.
     * Used directly with real Android adapters in production and fake adapters in unit tests.
     */
    suspend fun runBoundedWorkflow(
        goal: String,
        plannedActions: List<ComputerActionRequest>,
        observer: ScreenObservationProvider,
        executor: ComputerActionExecutor,
        profile: ExecutionProfile = ExecutionProfile.BALANCED,
        humanApprovalToken: String? = null,
        maxTotalSteps: Int = 12
    ): ComputerUseTaskState {
        startTask(goal, profile)
        val runEpoch = cancelEpoch.get()
        val tStart = System.currentTimeMillis()
        val seenNoOpSignatures = HashSet<String>()
        var executedSteps = 0

        for ((idx, rawReq) in plannedActions.withIndex()) {
            if (executedSteps >= maxTotalSteps) {
                transitionTo(ComputerUseState.FAILED, "Reached maximum step budget ($maxTotalSteps).")
                break
            }
            if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
                transitionTo(ComputerUseState.CANCELLED, "Cancelled before step ${idx + 1}.")
                break
            }

            transitionTo(ComputerUseState.OBSERVING, "Observing Android screen before ${rawReq.type}.")
            val tObs = System.currentTimeMillis()
            val obs = observer.observe()
            recordObservation(obs)

            // Ground target when a query is specified without a pre-grounded target.
            val tGroundStart = System.currentTimeMillis()
            val req = if (rawReq.target == null && rawReq.targetQuery.isNotBlank()) {
                when (val gr = VisualGroundingAndObservation.groundTarget(obs, rawReq.targetQuery)) {
                    is GroundingResult.Grounded -> rawReq.copy(target = gr.target)
                    is GroundingResult.Ambiguous -> {
                        _taskState.value = _taskState.value.copy(
                            state = ComputerUseState.FAILED,
                            reasoningSummary = "Ambiguous target \"${rawReq.targetQuery}\" (${gr.candidates.size} matches).",
                            executionStatus = "Ambiguous target",
                            updatedAtMs = System.currentTimeMillis()
                        )
                        return _taskState.value
                    }
                    is GroundingResult.NotFound -> {
                        _taskState.value = _taskState.value.copy(
                            state = ComputerUseState.FAILED,
                            reasoningSummary = gr.reason,
                            executionStatus = "Target not found",
                            updatedAtMs = System.currentTimeMillis()
                        )
                        return _taskState.value
                    }
                }
            } else rawReq
            val groundingMs = (System.currentTimeMillis() - tGroundStart).coerceAtLeast(0L)

            val assessment = validateActionRequest(req, obs, humanApprovalToken, obs.timestampMs)
            when (assessment.decision) {
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY -> {
                    _taskState.value = _taskState.value.copy(
                        state = ComputerUseState.FAILED,
                        reasoningSummary = assessment.reason,
                        executionStatus = "Blocked (${assessment.riskCategory})",
                        updatedAtMs = System.currentTimeMillis()
                    )
                    return _taskState.value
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
                    return _taskState.value
                }
                SafetyFloorAndTaintGuard.GateDecision.ALLOW -> Unit
            }

            if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
                transitionTo(ComputerUseState.CANCELLED, "Cancelled immediately before dispatch.")
                break
            }

            val noOpSig = "${obs.packageName}|${obs.fingerprintFnv1a}|${req.type}|${req.target?.elementId.orEmpty()}|${req.text}"
            if (noOpSig in seenNoOpSignatures) {
                _taskState.value = _taskState.value.copy(
                    state = ComputerUseState.FAILED,
                    recoveryNote = "Prevented repeating a no-op action on the same screen state.",
                    executionStatus = "Loop prevented",
                    updatedAtMs = System.currentTimeMillis()
                )
                return _taskState.value
            }

            val retries = req.maxRetries.coerceAtMost(profile.maxRetriesPerStep).coerceAtLeast(0)
            var attempt = 0
            var stepVerified = false
            var lastOutcome: ActionExecutionOutcome? = null
            var groundingToActionMs = 0L
            var verifyMs = 0L

            while (attempt <= retries && !stepVerified) {
                if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
                    transitionTo(ComputerUseState.CANCELLED, "Cancelled during execution.")
                    return _taskState.value
                }
                transitionTo(ComputerUseState.EXECUTING, req.humanExplanation.ifBlank { "Executing ${req.type}." })
                val tExec = System.currentTimeMillis()
                groundingToActionMs = (tExec - tObs).coerceAtLeast(0L)
                val outcome = executor.execute(req, obs)
                lastOutcome = outcome
                executedSteps++

                transitionTo(ComputerUseState.VERIFYING, "Verifying outcome of ${req.type}.")
                val tVerStart = System.currentTimeMillis()
                val afterObs = outcome.nextObservation ?: observer.observe()
                recordObservation(afterObs)
                val change = VisualGroundingAndObservation.detectScreenChange(obs, afterObs, req.appName.takeIf(String::isNotBlank))
                verifyMs = (System.currentTimeMillis() - tVerStart).coerceAtLeast(0L)

                stepVerified = outcome.verified || (outcome.dispatched && change != ScreenChangeKind.NO_OP && change != ScreenChangeKind.UNEXPECTED_APP)
                if (!stepVerified) {
                    if (change == ScreenChangeKind.NO_OP) seenNoOpSignatures.add(noOpSig)
                    attempt++
                    if (attempt <= retries) {
                        transitionTo(ComputerUseState.RECOVERING, "Retrying ${req.type} after $change (attempt $attempt/$retries).")
                    }
                }
            }

            recordStep(
                ComputerUseStepEntry(
                    stepNumber = idx + 1,
                    actionType = req.type.name,
                    targetLabel = req.target?.label ?: req.targetQuery.ifBlank { req.appName },
                    appPackage = lastObservation?.packageName.orEmpty(),
                    explanation = req.humanExplanation.ifBlank { "${req.type}" },
                    status = if (stepVerified) "Verified" else if (lastOutcome?.dispatched == true) "Unconfirmed" else "Failed",
                    verified = stepVerified,
                    evidence = lastOutcome?.evidence?.ifBlank { lastOutcome.detail } ?: "no_outcome"
                ),
                reasoningSummary = req.humanExplanation
            )
            updateMetrics(
                ComputerUseLatencyMetrics(
                    observationToGroundingMs = groundingMs,
                    groundingToActionMs = groundingToActionMs,
                    actionToVerificationMs = verifyMs,
                    endToEndMs = (System.currentTimeMillis() - tStart).coerceAtLeast(0L)
                )
            )
            if (!stepVerified) {
                transitionTo(ComputerUseState.FAILED, "Could not verify step ${idx + 1} (${req.type}).")
                return _taskState.value
            }
        }

        if (!_taskState.value.state.isTerminal) {
            transitionTo(ComputerUseState.COMPLETED, "Completed and verified ${plannedActions.size} steps.")
        }
        return _taskState.value
    }

    internal fun resetForTest() {
        cancelEpoch.incrementAndGet()
        lastObservation = null
        _taskState.value = ComputerUseTaskState()
    }
}
