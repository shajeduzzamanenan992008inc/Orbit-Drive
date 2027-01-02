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

    private val _pendingEarlyAction = MutableStateFlow<ComputerActionRequest?>(null)
    val pendingEarlyAction: StateFlow<ComputerActionRequest?> = _pendingEarlyAction.asStateFlow()

    private val _earlyActionLog = MutableStateFlow<List<String>>(emptyList())
    val earlyActionLog: StateFlow<List<String>> = _earlyActionLog.asStateFlow()

    @Volatile var earlyActionExecutor: ((ComputerActionRequest) -> Boolean)? = null
    private val lastEarlyPartialActionKey = AtomicReference<String?>(null)

    private val cancelEpoch = AtomicLong(0L)
    private val redirectSeq = AtomicLong(0L)
    private val pendingRedirect = AtomicReference<LiveRedirectInstruction?>(null)
    private val activeWorkflowRunning = AtomicBoolean(false)
    private val lastEmergencyTapMs = AtomicLong(0L)
    @Volatile private var lastObservation: ScreenObservation? = null
    @Volatile private var activeSessionId: String = "sess_" + UUID.randomUUID().toString().take(8)

    private val EARLY_ACTION_UNSAFE_KEYWORDS = listOf(
        "delete", "remove", "erase", "wipe", "uninstall", "reset", "format",
        "send", "reply", "forward", "post", "publish", "tweet", "share", "submit",
        "pay", "payment", "purchase", "buy", "checkout", "order", "transfer", "wire", "bank",
        "password", "passcode", "pin", "otp", "cvv", "secret", "token", "login", "sign in",
        "security", "permission", "admin", "accessibility", "developer", "setting", "settings",
        "install", "download", "call", "dial", "emergency",
        "মুছে", "ডিলিট", "পাঠা", "পেমেন্ট", "টাকা", "পাসওয়ার্ড", "ব্যাংক", "কল"
    )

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

    fun setInteractionSpeed(config: InteractionSpeedConfig) {
        val normalized = config.copy(
            customDurationScale = config.customDurationScale.coerceIn(0.4f, 2.5f),
            customSettleMs = config.customSettleMs.coerceIn(80L, 2_000L)
        )
        _taskState.value = _taskState.value.copy(
            interactionSpeed = normalized,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun effectivePostActionSettleMs(): Long =
        _taskState.value.interactionSpeed.effectiveSettleMs(_taskState.value.executionProfile)

    fun updateOverlaySettings(settings: OverlayVisualSettings) {
        val normalized = settings.copy(
            textScale = settings.textScale.coerceIn(0.8f, 1.5f),
            alpha = settings.alpha.coerceIn(0.25f, 1.0f),
            strokeWidthDp = settings.strokeWidthDp.coerceIn(1.0f, 16.0f),
            accentColorHex = normalizeHexColor(settings.accentColorHex, "#70EEFF"),
            textColorHex = normalizeHexColor(settings.textColorHex, "#FFFFFF"),
            backgroundColorHex = normalizeHexColor(settings.backgroundColorHex, "#0B1220"),
            strokeColorHex = normalizeHexColor(settings.strokeColorHex, settings.accentColorHex)
        )
        _overlaySettings.value = normalized
        _taskState.value = _taskState.value.copy(
            overlaySettings = normalized,
            updatedAtMs = System.currentTimeMillis()
        )
        if (!normalized.annotationsVisible) {
            OverlayAnnotationBridge.clear()
        }
    }

    private fun normalizeHexColor(raw: String, fallback: String): String {
        val clean = raw.trim().uppercase()
        return if (Regex("^#[0-9A-F]{6}([0-9A-F]{2})?$").matches(clean)) clean else fallback
    }

    /**
     * Skydive-style custom user instructions & boundaries (strictly additive to safety floor;
     * can restrict additional keywords/targets, never weaken built-in security rules).
     */
    fun setCustomInstructions(rules: String) {
        val clean = rules.trim().take(360)
        val parsedBlocked = parseBlockedKeywordsFromRules(clean)
        _taskState.value = _taskState.value.copy(
            customInstructions = clean,
            blockedKeywords = parsedBlocked,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun setBlockedKeywords(keywords: List<String>) {
        val clean = keywords.map { it.trim().lowercase() }.filter { it.length >= 2 }.distinct().take(24)
        _taskState.value = _taskState.value.copy(
            blockedKeywords = clean,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun syncCustomInstructionsFromPrefs(context: Context, overwrite: Boolean = false) {
        val prefRules = ai.orbitdrive.agent.core.AgentPrefs.getCustomInstructions(context)
        if (prefRules.isNotBlank() && (overwrite || _taskState.value.customInstructions.isBlank())) {
            setCustomInstructions(prefRules)
        }
    }

    /**
     * Returns the matched user-configured blocked keyword if [combinedText] violates an additive
     * custom boundary rule, or null if permitted.
     */
    fun checkUserCustomBoundary(combinedText: String): String? {
        val userBlocked = _taskState.value.blockedKeywords
        if (userBlocked.isEmpty() || combinedText.isBlank()) return null
        val low = combinedText.lowercase()
        return userBlocked.firstOrNull { kw -> kw.length >= 2 && low.contains(kw) }
    }

    internal fun parseBlockedKeywordsFromRules(rules: String): List<String> {
        if (rules.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        val pattern = Regex("""(?i)(?:^|[\s;,.])(?:block|deny|avoid|never\s+tap|don't\s+tap|do\s+not\s+tap|নিষেধ)\s*[:=-]\s*([^\n;]+)""")
        for (m in pattern.findAll(rules)) {
            m.groupValues[1].split(',').forEach { token ->
                val clean = token.trim().lowercase().trim('"', '\'')
                if (clean.length >= 2) found.add(clean)
            }
        }
        return found.toList().take(24)
    }

    /**
     * Double-tap / double-key Emergency Stop helper (triggers immediately when two presses occur
     * within [windowMs], modeled after instant hardware kill-switches).
     */
    fun registerEmergencyStopTap(nowMs: Long = System.currentTimeMillis(), windowMs: Long = 1_000L): Boolean {
        val prev = lastEmergencyTapMs.getAndSet(nowMs)
        return if (prev > 0L && (nowMs - prev) in 0L..windowMs) {
            lastEmergencyTapMs.set(0L)
            emergencyStop("Emergency Stop triggered by double-tap.")
            true
        } else {
            false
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
     * Publishes live screen capture/streaming health into the authoritative shared task state.
     */
    fun updateScreenStreamStatus(
        state: String,
        frames: Long = _taskState.value.screenStreamFrames,
        resolution: String = _taskState.value.screenStreamResolution,
        rotation: Int = _taskState.value.screenStreamRotation
    ) {
        _taskState.value = _taskState.value.copy(
            screenStreamState = state.ifBlank { "IDLE" },
            screenStreamFrames = frames.coerceAtLeast(0L),
            screenStreamResolution = resolution,
            screenStreamRotation = rotation,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Returns true only in Sideload builds when explicit MediaProjection user consent is active.
     */
    fun isLiveMediaProjectionActive(): Boolean =
        ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL &&
            ai.orbitdrive.agent.vision.MediaProjectionSessionController.shared.isMediaProjectionActive()

    /**
     * Unified AnyDesk-style global navigation helper (`back`, `home`, `recents`, `notifications`,
     * `quick_settings`) routed through the authoritative [executeAuthorizedStep] pipeline.
     * Strictly gated behind [ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL].
     */
    suspend fun performGlobalNavigation(
        action: String,
        observation: ScreenObservation,
        observer: ScreenObservationProvider,
        executor: ComputerActionExecutor
    ): StepExecutionResult {
        if (!ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL) {
            return StepExecutionResult(
                outcome = ActionExecutionOutcome(false, false, "Global navigation disabled in Play-Safe build", "play_safe_disabled"),
                blocked = true
            )
        }
        val normalized = AnyDeskGestureMath.normalizeGlobalAction(action)
            ?: return StepExecutionResult(
                outcome = ActionExecutionOutcome(false, false, "Unsupported global action: $action", "invalid_global_action"),
                blocked = true
            )
        val req = when (normalized) {
            "back" -> ComputerActionRequest(type = ComputerActionType.PRESS_BACK, humanExplanation = "Navigate Back")
            "home" -> ComputerActionRequest(type = ComputerActionType.PRESS_HOME, humanExplanation = "Navigate Home")
            else -> ComputerActionRequest(
                type = ComputerActionType.OPEN_SETTING,
                settingKey = normalized,
                humanExplanation = "Perform $normalized"
            )
        }
        return executeAuthorizedStep(
            stepNumber = (_taskState.value.stepNumber + 1).coerceAtLeast(1),
            rawReq = req,
            observation = observation,
            observer = observer,
            executor = executor
        )
    }

    /**
     * Transitions an active task cleanly into RECOVERING on transient audio/provider disconnects,
     * preserving completed step progress while invalidating stale bound approvals and overlays.
     */
    fun recoverFromProviderError(reason: String) {
        val clean = reason.trim().ifBlank { "Transient provider interruption." }
        cancelEpoch.incrementAndGet()
        pendingRedirect.set(null)
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        val nextState = if (cur.isRunning && cur.state.canTransitionTo(ComputerUseState.RECOVERING)) {
            ComputerUseState.RECOVERING
        } else {
            cur.state
        }
        _taskState.value = cur.copy(
            state = nextState,
            partialTranscript = "",
            activeAnnotations = emptyList(),
            recoveryNote = clean,
            reasoningSummary = if (cur.isRunning) "Recovering: $clean" else cur.reasoningSummary,
            executionStatus = if (cur.isRunning) "Recovering" else cur.executionStatus,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Evaluates whether a partial-speech action is safe and reversible for early execution
     * while the user is still speaking. Strictly allowlists ONLY safe `OPEN_APP` launches.
     */
    fun isSafeEarlyPartialAction(request: ComputerActionRequest, rawPartial: String): Boolean {
        if (request.type != ComputerActionType.OPEN_APP) return false
        val app = request.appName.trim()
        if (app.length < 2 || app.length > 36) return false
        if (ExecutionControlGate.isUserPaused()) return false
        if (_taskState.value.userTakeoverActive) return false
        if (lastObservation?.isProtected == true) return false
        val combined = "${rawPartial.lowercase()} ${app.lowercase()}"
        if (EARLY_ACTION_UNSAFE_KEYWORDS.any { kw -> combined.contains(kw) }) return false
        if (checkUserCustomBoundary(combined) != null) return false
        return true
    }

    private fun extractEarlyAppName(rawCandidate: String): String {
        val stripped = rawCandidate.trim()
            .split(Regex("""(?i)\s+(?:and|then|to|for|with|এবং|তারপর|করে|দিয়ে)\s+"""))
            .firstOrNull()
            .orEmpty()
            .trim(' ', ',', '.', '!', '?', '।')
        val words = stripped.split(Regex("\\s+")).filter { it.isNotBlank() }
        return if (words.size in 1..3) words.joinToString(" ") else ""
    }

    private fun invalidatePendingEarlyAction(reason: String) {
        val hadPending = _pendingEarlyAction.value != null
        _pendingEarlyAction.value = null
        lastEarlyPartialActionKey.set(null)
        if (hadPending) {
            cancelEpoch.incrementAndGet()
            OverlayAnnotationBridge.clear()
            val cur = _taskState.value
            _earlyActionLog.value = (_earlyActionLog.value + "INVALIDATED: $reason").takeLast(16)
            _taskState.value = cur.copy(
                earlyActionStatus = reason,
                activeAnnotations = emptyList(),
                recoveryNote = reason,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    /**
     * Safe incremental streaming speech understanding:
     * - Updates draft transcript continuously.
     * - Immediately cancels/pauses on stop/cancel/don't-click/stop-scrolling controls.
     * - Immediately invalidates obsolete pending early actions on contradictory redirects.
     * - Begins safe, reversible `OPEN_APP` actions on clear interim transcripts with deduplication
     *   while never executing destructive, payment, send, delete, security, or password actions.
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
                    invalidatePendingEarlyAction("Cancelled by partial stop command")
                    emergencyStop("Stopped on partial speech: $clean")
                } else if (parsed.request.type == ComputerActionType.OPEN_APP) {
                    val candidateApp = extractEarlyAppName(parsed.request.appName)
                    val safeReq = parsed.request.copy(
                        appName = candidateApp,
                        humanExplanation = "Early open $candidateApp while listening."
                    )
                    if (candidateApp.isNotBlank() && isSafeEarlyPartialAction(safeReq, clean)) {
                        val key = "open_app:${candidateApp.lowercase()}"
                        val prevKey = lastEarlyPartialActionKey.get()
                        if (prevKey == key) {
                            // Deduplicate repeated interim transcript updates for the same app.
                            return parsed
                        }
                        if (prevKey != null && prevKey != key) {
                            invalidatePendingEarlyAction("Switched target to $candidateApp")
                        }
                        lastEarlyPartialActionKey.set(key)
                        _pendingEarlyAction.value = safeReq
                        val dispatched = earlyActionExecutor?.invoke(safeReq) ?: false
                        val status = if (dispatched) {
                            "Early action started: Open $candidateApp"
                        } else {
                            "Early action queued: Open $candidateApp"
                        }
                        _earlyActionLog.value = (_earlyActionLog.value + status).takeLast(16)
                        _taskState.value = _taskState.value.copy(
                            earlyActionStatus = status,
                            plannedAction = "OPEN_APP $candidateApp",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    } else if (EARLY_ACTION_UNSAFE_KEYWORDS.any { clean.lowercase().contains(it) }) {
                        invalidatePendingEarlyAction("Blocked unsafe keyword in partial speech")
                        _earlyActionLog.value = (_earlyActionLog.value + "BLOCKED_PARTIAL: $clean").takeLast(16)
                        _taskState.value = _taskState.value.copy(
                            earlyActionStatus = "Awaiting full speech & confirmation (unsafe keyword detected)",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            }
            is ParsedComputerIntent.Redirect -> {
                invalidatePendingEarlyAction("Redirected during speech to ${parsed.newAppOrGoal}")
                applyLiveFeedback(clean)
            }
            ParsedComputerIntent.StopScrolling,
            ParsedComputerIntent.DontClick -> {
                invalidatePendingEarlyAction("Cancelled pending step on partial speech")
                applyLiveFeedback(clean)
            }
            ParsedComputerIntent.Pause -> {
                invalidatePendingEarlyAction("Paused on partial speech")
                pause("Paused on partial speech: $clean")
            }
            else -> {
                if (EARLY_ACTION_UNSAFE_KEYWORDS.any { clean.lowercase().contains(it) }) {
                    _earlyActionLog.value = (_earlyActionLog.value + "BLOCKED_PARTIAL: $clean").takeLast(16)
                    _taskState.value = _taskState.value.copy(
                        earlyActionStatus = "Awaiting full speech & confirmation",
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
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
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
        val prev = _taskState.value
        _taskState.value = ComputerUseTaskState(
            taskId = taskId,
            sessionId = sid,
            goal = goal.trim(),
            state = ComputerUseState.OBSERVING,
            inputModality = if (modality.equals("VOICE", ignoreCase = true)) "VOICE" else "TEXT",
            liveAudioActive = prev.liveAudioActive,
            reasoningSummary = "Starting Android task observation.",
            stepNumber = 0,
            maxSteps = maxSteps,
            activeMultiAppPlan = plan,
            executionProfile = profile,
            interactionSpeed = prev.interactionSpeed,
            overlaySettings = _overlaySettings.value,
            customInstructions = prev.customInstructions,
            blockedKeywords = prev.blockedKeywords,
            screenStreamState = prev.screenStreamState,
            screenStreamFrames = prev.screenStreamFrames,
            screenStreamResolution = prev.screenStreamResolution,
            screenStreamRotation = prev.screenStreamRotation,
            startedAtMs = nowMs,
            updatedAtMs = nowMs
        )
        syncCursorForState(ComputerUseState.OBSERVING, nowMs)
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
        syncCursorForState(next, nowMs)
        return true
    }

    /**
     * Synchronizes the Prismatic cursor role with the real engine state. Terminal states return
     * to the configured default role (Working In Background by default) and clear stale feedback.
     */
    private fun syncCursorForState(state: ComputerUseState, nowMs: Long = System.currentTimeMillis()) {
        val router = ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter
        val role = if (state.isTerminal) {
            router.currentDefaultRole()
        } else {
            router.resolveForEngineState(
                state = state,
                isProtectedScreen = lastObservation?.isProtected == true
            )
        }
        router.setEngineStateRole(role, nowMs = nowMs, forceImmediate = true)
        if (state.isTerminal || state == ComputerUseState.IDLE) {
            router.setFeedback(ai.orbitdrive.agent.overlay.CursorActionFeedback.NONE)
        }
    }

    fun recordObservation(obs: ScreenObservation) {
        val cur = _taskState.value
        val prevObs = lastObservation
        // Reject out-of-order observations older than the latest accepted screen state.
        if (prevObs != null && obs.timestampMs < prevObs.timestampMs) return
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
            recoveryNote = when {
                obs.isProtected -> "Protected screen detected — automation is blocked."
                change == ScreenChangeKind.PERMISSION_PROMPT -> "System permission dialog detected — awaiting user action."
                change == ScreenChangeKind.DIALOG_APPEARED -> "Unexpected dialog detected — re-observe before continuing."
                change == ScreenChangeKind.LOADING -> "Screen is loading; waiting before acting."
                else -> cur.recoveryNote
            },
            updatedAtMs = obs.timestampMs
        )
    }

    fun tryAcquireWorkflow(): Boolean = activeWorkflowRunning.compareAndSet(false, true)

    fun releaseWorkflow() {
        activeWorkflowRunning.set(false)
    }

    fun isWorkflowActive(): Boolean = activeWorkflowRunning.get()

    fun recordAnnotation(spec: VisualAnnotationSpec, currentObs: ScreenObservation): Boolean {
        if (ExecutionControlGate.isUserPaused() || !_overlaySettings.value.annotationsVisible || !spec.bounds.isValid) {
            OverlayAnnotationBridge.clear()
            return false
        }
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
        if (observation.source == ObservationSource.NONE) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "No usable screen observation is available. Re-observe the screen before acting.",
                "no_observation"
            )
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
        val matchedNode = if (request.nodeId.isNotBlank()) {
            observation.elements.firstOrNull { it.id == request.nodeId }
        } else null
        val focusedPasswordElement = observation.elements.any { it.focused && it.password }
        val targetsPasswordElement = matchedNode?.password == true
        if (request.type == ComputerActionType.TYPE_TEXT &&
            (observation.hasPasswordFocused || focusedPasswordElement || targetsPasswordElement)
        ) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Blocked: password field is focused.",
                "credential_field"
            )
        }

        // Enforce observation freshness when caller provides a clock distinct from observation.timestampMs.
        if (nowMs != observation.timestampMs) {
            val obsAge = nowMs - observation.timestampMs
            if (obsAge !in 0L..maxAgeMs) {
                return SafetyFloorAndTaintGuard.GateAssessment(
                    SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                    "Observation is stale (${obsAge}ms old, max ${maxAgeMs}ms). Re-observe before acting.",
                    "stale_observation"
                )
            }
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
        val baseLabel = request.target?.label?.ifBlank { request.targetQuery }
            ?: request.targetQuery.ifBlank { matchedNode?.effectiveLabel.orEmpty() }
        val label = if (request.type == ComputerActionType.TYPE_TEXT) {
            val focusedHints = observation.elements
                .filter { it.focused || it.id == request.nodeId || (it.editable && baseLabel.isBlank()) }
                .joinToString(" ") { "${it.text} ${it.contentDescription} ${it.hint} ${it.shortResourceId}" }
            "$baseLabel $focusedHints".trim()
        } else if (isSensitiveSetting) {
            request.settingKey.ifBlank { request.appName }
        } else {
            baseLabel
        }
        // Enforce additive user-configured blocked keywords (never weakens built-in safety floor).
        val boundaryHit = checkUserCustomBoundary("$label ${request.appName} ${request.settingKey} ${request.text}")
        if (boundaryHit != null) {
            return SafetyFloorAndTaintGuard.GateAssessment(
                SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
                "Blocked by your custom rule boundary ('$boundaryHit').",
                "user_custom_boundary"
            )
        }
        val needsConfirm = SafetyFloorAndTaintGuard.requiresHumanConfirmation(safetyTool, label)
        // Consume a bound token strictly when confirmation is actually required; never leak an unbound hum_ token.
        if (SafetyFloorAndTaintGuard.isBoundToken(humanApprovalToken)) {
            if (!needsConfirm) {
                return SafetyFloorAndTaintGuard.evaluateAction(
                    toolName = safetyTool,
                    targetLabel = label,
                    typedText = if (request.type == ComputerActionType.TYPE_TEXT) request.text else "",
                    targetIsPasswordField = (observation.hasPasswordFocused || focusedPasswordElement || targetsPasswordElement) &&
                        request.type == ComputerActionType.TYPE_TEXT,
                    humanApprovalToken = null,
                    enforceStrictHumanToken = true
                )
            }
            val preCheck = SafetyFloorAndTaintGuard.evaluateAction(
                toolName = safetyTool,
                targetLabel = label,
                typedText = if (request.type == ComputerActionType.TYPE_TEXT) request.text else "",
                targetIsPasswordField = (observation.hasPasswordFocused || focusedPasswordElement || targetsPasswordElement) &&
                    request.type == ComputerActionType.TYPE_TEXT,
                humanApprovalToken = null,
                enforceStrictHumanToken = true
            )
            if (preCheck.decision == SafetyFloorAndTaintGuard.GateDecision.HARD_DENY) return preCheck
            val actionKey = "$safetyTool:${baseLabel.lowercase()}"
            val okBound = SafetyFloorAndTaintGuard.consumeBoundApprovalToken(
                token = humanApprovalToken,
                actionKey = actionKey,
                packageName = observation.packageName,
                fingerprintFnv1a = observation.fingerprintFnv1a
            )
            return if (okBound) {
                SafetyFloorAndTaintGuard.GateAssessment(SafetyFloorAndTaintGuard.GateDecision.ALLOW, "Approved by context-bound user token")
            } else {
                SafetyFloorAndTaintGuard.GateAssessment(
                    SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
                    "1-tap confirmation required before '${label.ifBlank { safetyTool }}'.",
                    if (safetyTool == "delete_file") "delete" else "outbound_send"
                )
            }
        }
        val baseAssessment = SafetyFloorAndTaintGuard.evaluateAction(
            toolName = safetyTool,
            targetLabel = label,
            typedText = if (request.type == ComputerActionType.TYPE_TEXT) request.text else "",
            targetIsPasswordField = (observation.hasPasswordFocused || focusedPasswordElement || targetsPasswordElement) &&
                request.type == ComputerActionType.TYPE_TEXT,
            humanApprovalToken = humanApprovalToken,
            enforceStrictHumanToken = true
        )
        if (baseAssessment.decision == SafetyFloorAndTaintGuard.GateDecision.ALLOW &&
            request.type == ComputerActionType.TYPE_TEXT
        ) {
            val takeoverReason = AppNavigationAdapters.detectTakeoverReason(observation)
            if (takeoverReason != null) {
                return SafetyFloorAndTaintGuard.GateAssessment(
                    SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
                    takeoverReason,
                    "takeover_required"
                )
            }
        }
        return baseAssessment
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
                        activeAnnotations = emptyList(),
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
                    activeAnnotations = emptyList(),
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
                OverlayAnnotationBridge.clear()
                _taskState.value = cur.copy(
                    redirectRevision = rev,
                    partialTranscript = "",
                    activeAnnotations = emptyList(),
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
        syncCursorForState(ComputerUseState.PAUSED)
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
        syncCursorForState(ComputerUseState.OBSERVING)
        return true
    }

    fun emergencyStop(reason: String = "Stopped by user.") {
        cancelEpoch.incrementAndGet()
        pendingRedirect.set(null)
        _pendingEarlyAction.value = null
        lastEarlyPartialActionKey.set(null)
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
        OrbitDriveAccessibilityService.bumpEpoch("computer_use_emergency_stop", isUserTakeover = true)
        OrbitDriveAccessibilityService.instance?.cancelDragHold()
        ExecutionControlGate.pauseByUserTakeover(reason = "emergency_stop")
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        _taskState.value = cur.copy(
            state = if (cur.isRunning || cur.state == ComputerUseState.PAUSED) ComputerUseState.CANCELLED else cur.state,
            plannedAction = "",
            partialTranscript = "",
            earlyActionStatus = "",
            executionStatus = "Cancelled",
            confirmationPrompt = "",
            userTakeoverActive = true,
            activeAnnotations = emptyList(),
            reasoningSummary = reason,
            recoveryNote = reason,
            updatedAtMs = System.currentTimeMillis()
        )
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionInterrupted(null, null, reason)
        syncCursorForState(_taskState.value.state)
    }

    /**
     * Coordinated cleanup when the live audio/screen session ends, permission is revoked,
     * foreground app becomes disallowed, or the service is destroyed.
     */
    fun onSessionTerminated(reason: String) {
        setLiveAudioActive(false)
        pendingRedirect.set(null)
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        if (cur.isRunning) {
            emergencyStop(reason)
            _taskState.value = _taskState.value.copy(
                screenStreamState = "STOPPED",
                screenStreamFrames = 0L,
                screenStreamResolution = "",
                screenStreamRotation = 0,
                updatedAtMs = System.currentTimeMillis()
            )
        } else {
            _taskState.value = cur.copy(
                partialTranscript = "",
                activeAnnotations = emptyList(),
                screenStreamState = "STOPPED",
                screenStreamFrames = 0L,
                screenStreamResolution = "",
                screenStreamRotation = 0,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    /**
     * Dynamically redirects an active multi-app plan: preserves completed steps, invalidates
     * superseded pending steps, appends new pending steps, bumps epoch/revision, and clears stale overlays.
     */
    fun redirectMultiAppPlan(newGoal: String): MultiAppPlan? {
        val replacement = MultiAppTaskPlanner.decompose(newGoal) ?: return null
        return replacePendingSteps(replacement.steps, newGoal)
    }

    fun replacePendingSteps(newPendingSteps: List<MultiAppStep>, newGoalLabel: String = ""): MultiAppPlan {
        val cur = _taskState.value
        val existingPlan = cur.activeMultiAppPlan
        val keptCompleted = if (existingPlan != null) {
            existingPlan.steps.filter { it.index in cur.completedStepIndices }
        } else emptyList()
        val invalidated = if (existingPlan != null) {
            cur.invalidatedStepIndices + existingPlan.steps
                .filter { it.index !in cur.completedStepIndices }
                .map { it.index }
        } else cur.invalidatedStepIndices

        val baseIndex = maxOf(
            keptCompleted.maxOfOrNull { it.index } ?: -1,
            invalidated.maxOfOrNull { it } ?: -1
        ) + 1
        val reindexedNew = newPendingSteps.mapIndexed { offset, step ->
            val nextIdx = baseIndex + offset
            step.copy(
                index = nextIdx,
                dependsOnStepIndex = if (offset == 0) keptCompleted.lastOrNull()?.index else nextIdx - 1
            )
        }
        val updatedPlan = MultiAppPlan(
            goal = newGoalLabel.ifBlank { cur.goal },
            steps = keptCompleted + reindexedNew
        )
        val rev = redirectSeq.incrementAndGet()
        cancelEpoch.incrementAndGet()
        OverlayAnnotationBridge.clear()
        _taskState.value = cur.copy(
            goal = updatedPlan.goal,
            activeMultiAppPlan = updatedPlan,
            invalidatedStepIndices = invalidated,
            redirectRevision = rev,
            activeAnnotations = emptyList(),
            recoveryNote = "Plan redirected: kept ${keptCompleted.size} completed step(s), queued ${reindexedNew.size} new step(s).",
            updatedAtMs = System.currentTimeMillis()
        )
        return updatedPlan
    }

    /**
     * Explicit Skydive-style "User-Input-Wins" takeover: immediately yields control,
     * cancels in-flight drag holds and annotations, and requires confirmation to hand back.
     */
    fun triggerUserTakeover(reason: String = "User took manual control.") {
        cancelEpoch.incrementAndGet()
        pendingRedirect.set(null)
        OrbitDriveAccessibilityService.bumpEpoch("computer_use_user_takeover", isUserTakeover = true)
        OrbitDriveAccessibilityService.instance?.cancelDragHold()
        ExecutionControlGate.pauseByUserTakeover(reason = "user_takeover")
        OverlayAnnotationBridge.clear()
        val cur = _taskState.value
        if (!cur.state.isTerminal) {
            _taskState.value = cur.copy(
                state = ComputerUseState.USER_TAKEOVER,
                userTakeoverActive = true,
                activeAnnotations = emptyList(),
                reasoningSummary = reason,
                executionStatus = "User takeover",
                updatedAtMs = System.currentTimeMillis()
            )
        }
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onUserTakeover(reason)
    }

    /**
     * Non-recursive callback invoked by [OrbitDriveAccessibilityService] when manual window switching
     * or user interaction occurs during an active task.
     */
    fun onUserInteractionDetected(reason: String) {
        val cur = _taskState.value
        if (!cur.isRunning) return
        cancelEpoch.incrementAndGet()
        pendingRedirect.set(null)
        SafetyFloorAndTaintGuard.notifyExternalHumanTouch()
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
        ExecutionControlGate.pauseByUserTakeover(reason = "user_interaction:$reason")
        OverlayAnnotationBridge.clear()
        _taskState.value = cur.copy(
            state = ComputerUseState.USER_TAKEOVER,
            userTakeoverActive = true,
            activeAnnotations = emptyList(),
            reasoningSummary = "Manual interaction detected ($reason) — paused for your control.",
            executionStatus = "User takeover",
            updatedAtMs = System.currentTimeMillis()
        )
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onUserTakeover(reason)
    }

    fun handBackToAgent(userConfirmed: Boolean, freshObservation: ScreenObservation? = null): Boolean =
        resume(userConfirmed = userConfirmed, freshObservation = freshObservation)

    fun clearTaskHistory() {
        val prev = _taskState.value
        lastObservation = null
        pendingRedirect.set(null)
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
        activeSessionId = "sess_" + UUID.randomUUID().toString().take(8)
        OverlayAnnotationBridge.clear()
        _taskState.value = ComputerUseTaskState(
            sessionId = activeSessionId,
            executionProfile = prev.executionProfile,
            interactionSpeed = prev.interactionSpeed,
            overlaySettings = _overlaySettings.value,
            customInstructions = prev.customInstructions,
            blockedKeywords = prev.blockedKeywords,
            liveAudioActive = prev.liveAudioActive,
            inputModality = prev.inputModality,
            screenStreamState = prev.screenStreamState,
            screenStreamFrames = prev.screenStreamFrames,
            screenStreamResolution = prev.screenStreamResolution,
            screenStreamRotation = prev.screenStreamRotation
        )
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onIdle()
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
        enforceWallClockFreshness: Boolean = false,
        onAuditLog: ((kind: String, summary: String, app: String) -> Unit)? = null
    ): StepExecutionResult {
        val profile = _taskState.value.executionProfile
        val tObs = System.currentTimeMillis()

        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionInterrupted(rawReq, observation, "Cancelled")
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
                    ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionBlocked(rawReq, observation, msg)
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
                    ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionBlocked(rawReq, observation, gr.reason)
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
            nowMs = if (enforceWallClockFreshness) System.currentTimeMillis() else observation.timestampMs,
            maxAgeMs = profile.observationMaxAgeMs
        )
        when (assessment.decision) {
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY -> {
                ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionBlocked(req, observation, assessment.reason)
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
                ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onConfirmationRequired(req, observation, assessment.reason)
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

        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused() || pendingRedirect.get() != null) {
            ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionInterrupted(req, observation, "Cancelled")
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
        val effectiveReq = if (req.type in setOf(ComputerActionType.SWIPE, ComputerActionType.DRAG_DROP, ComputerActionType.LONG_PRESS)) {
            req.copy(durationMs = _taskState.value.interactionSpeed.effectiveGestureDurationMs(req.durationMs))
        } else req
        ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.updateRole(
            ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.resolveForAction(
                effectiveReq.type, effectiveReq.direction
            ),
            nowMs = tExec,
            forceImmediate = true
        )
        ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.setFeedback(
            ai.orbitdrive.agent.overlay.CursorActionFeedback.DISPATCHING
        )
        // Move the visual cursor to the real action coordinates before execution starts.
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionStarted(effectiveReq, observation)
        val outcome = executor.execute(effectiveReq, observation)

        // Never overwrite CANCELLED/PAUSED or flash a Verified overlay if stopped during execute().
        if (cancelEpoch.get() != runEpoch || ExecutionControlGate.isUserPaused()) {
            ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionInterrupted(effectiveReq, observation, "Cancelled")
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
                (latest.fingerprintFnv1a == observation.fingerprintFnv1a || latest.loadingDetected) &&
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
            ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionInterrupted(effectiveReq, observation, "Cancelled")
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
        // App names are usually user-facing labels (e.g. "Chrome"), not package IDs.
        // Only treat dotted package-like values as an expected foreground package.
        val expectedPackage = req.appName.trim().takeIf { it.contains('.') && !it.contains(' ') }
        val change = VisualGroundingAndObservation.detectScreenChange(
            observation,
            afterObs,
            expectedPackage
        )

        val verifiedByScreenTransition =
            change == ScreenChangeKind.CONTENT_CHANGED || change == ScreenChangeKind.NAVIGATION
        val stepVerified = change != ScreenChangeKind.PERMISSION_PROMPT &&
            change != ScreenChangeKind.UNEXPECTED_APP &&
            change != ScreenChangeKind.DIALOG_APPEARED &&
            (outcome.verified || (outcome.dispatched && verifiedByScreenTransition))

        val evidence = outcome.evidence.ifBlank {
            when {
                !outcome.dispatched -> outcome.detail
                stepVerified -> "verified:$change"
                else -> "no_observable_change"
            }
        }
        ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.reportActionOutcome(
            dispatched = outcome.dispatched,
            verified = stepVerified
        )
        // Honest cursor outcome: success color/ripple only after confirmed verification.
        ai.orbitdrive.agent.overlay.PrismaticCursorActionBridge.onActionFinished(
            request = effectiveReq,
            observation = observation,
            outcome = outcome,
            verified = stepVerified
        )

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
        StepTraceBuffer.record(
            stepNumber = stepNumber,
            actionType = req.type,
            packageName = afterObs.packageName,
            targetLabel = req.target?.label ?: req.targetQuery.ifBlank { req.appName },
            outcome = if (stepVerified) "verified" else if (outcome.dispatched) "unconfirmed" else "failed",
            latencyMs = groundingToActionMs + verifyMs,
            typedTextLength = if (req.type == ComputerActionType.TYPE_TEXT) req.text.length else 0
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
            var lastFingerprint = 0L
            var stuckCount = 0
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

                val noOpSig = "${obs.packageName}|${obs.fingerprintFnv1a}|${rawReq.type}|${rawReq.targetQuery}|${rawReq.nodeId}|${rawReq.xNorm}:${rawReq.yNorm}|${rawReq.appName}|${rawReq.settingKey}|${rawReq.text.length}"
                if (noOpSig in seenNoOpSignatures) {
                    _taskState.value = _taskState.value.copy(
                        state = ComputerUseState.FAILED,
                        recoveryNote = "Prevented repeating a no-op action on the same screen state.",
                        executionStatus = "Loop prevented",
                        updatedAtMs = System.currentTimeMillis()
                    )
                    return _taskState.value
                }
                if (obs.fingerprintFnv1a != 0L && obs.fingerprintFnv1a == lastFingerprint) {
                    stuckCount++
                    if (stuckCount >= 3) {
                        transitionTo(
                            ComputerUseState.USER_TAKEOVER,
                            "Screen stayed unchanged across $stuckCount consecutive steps — tap Take Over or Resume after checking."
                        )
                        _taskState.value = _taskState.value.copy(
                            executionStatus = "Stuck screen — Take Over",
                            updatedAtMs = System.currentTimeMillis()
                        )
                        return _taskState.value
                    }
                } else {
                    lastFingerprint = obs.fingerprintFnv1a
                    stuckCount = 0
                }

                val retries = rawReq.maxRetries.coerceAtMost(profile.maxRetriesPerStep).coerceAtLeast(0)
                var attempt = 0
                var stepVerified = false
                var lastRes: StepExecutionResult? = null
                var curObs = obs

                while (attempt <= retries && !stepVerified) {
                    if (pendingRedirect.get() != null) {
                        val redir = consumePendingRedirect()
                        transitionTo(ComputerUseState.CANCELLED, "Redirected to: ${redir?.newAppOrGoal}")
                        return _taskState.value
                    }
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
                        when (stepRes.screenChange) {
                            ScreenChangeKind.PERMISSION_PROMPT -> {
                                _taskState.value = _taskState.value.copy(
                                    state = ComputerUseState.WAITING_CONFIRMATION,
                                    confirmationPrompt = "A system permission dialog appeared. Review it on your phone, then confirm to continue.",
                                    recoveryNote = "System permission dialog paused the workflow for user review.",
                                    executionStatus = "Awaiting user review",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                                return _taskState.value
                            }
                            ScreenChangeKind.UNEXPECTED_APP -> {
                                val wrongApp = stepRes.afterObservation?.packageName.orEmpty().ifBlank { "another app" }
                                val reason = "Stopped: unexpected foreground app ($wrongApp) after ${rawReq.type}."
                                transitionTo(ComputerUseState.FAILED, reason)
                                _taskState.value = _taskState.value.copy(executionStatus = reason, updatedAtMs = System.currentTimeMillis())
                                return _taskState.value
                            }
                            ScreenChangeKind.DIALOG_APPEARED -> {
                                val reason = "Stopped: unexpected dialog appeared after ${rawReq.type}."
                                transitionTo(ComputerUseState.FAILED, reason)
                                _taskState.value = _taskState.value.copy(executionStatus = reason, updatedAtMs = System.currentTimeMillis())
                                return _taskState.value
                            }
                            ScreenChangeKind.LOADING -> {
                                val reason = "Could not verify ${rawReq.type}: the screen is still loading."
                                transitionTo(ComputerUseState.FAILED, reason)
                                _taskState.value = _taskState.value.copy(executionStatus = reason, updatedAtMs = System.currentTimeMillis())
                                return _taskState.value
                            }
                            else -> Unit
                        }
                        // Never blindly retry when a dispatched action may already have taken effect.
                        val retrySafe = !stepRes.outcome.dispatched || stepRes.screenChange == ScreenChangeKind.NO_OP
                        if (!retrySafe) {
                            transitionTo(
                                ComputerUseState.FAILED,
                                "Not retrying ${rawReq.type}: execution outcome is unconfirmed (${stepRes.screenChange})."
                            )
                            return _taskState.value
                        }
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
                val curState = _taskState.value
                _taskState.value = curState.copy(
                    completedStepIndices = curState.completedStepIndices + idx,
                    updatedAtMs = System.currentTimeMillis()
                )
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
        val speedMode = runCatching { InteractionSpeed.valueOf(saved.interactionSpeedMode) }.getOrDefault(InteractionSpeed.NORMAL)
        val restoredSpeed = InteractionSpeedConfig(
            mode = speedMode,
            customDurationScale = saved.customDurationScale.coerceIn(0.4f, 2.5f),
            customSettleMs = saved.customSettleMs.coerceIn(80L, 2_000L)
        )
        val restoredOverlay = OverlayVisualSettings(
            accentColorHex = normalizeHexColor(saved.accentColorHex, "#70EEFF"),
            textColorHex = normalizeHexColor(saved.textColorHex, "#FFFFFF"),
            backgroundColorHex = normalizeHexColor(saved.backgroundColorHex, "#0B1220"),
            alpha = saved.alpha.coerceIn(0.25f, 1.0f),
            strokeColorHex = normalizeHexColor(saved.strokeColorHex, saved.accentColorHex),
            strokeWidthDp = saved.strokeWidthDp.coerceIn(1.0f, 16.0f),
            highlightStyle = saved.highlightStyle.ifBlank { "spotlight" },
            annotationsVisible = saved.annotationsVisible,
            textScale = saved.textScale.coerceIn(0.8f, 1.5f),
            animationsEnabled = saved.animationsEnabled
        )
        activeSessionId = saved.sessionId.ifBlank { "sess_" + UUID.randomUUID().toString().take(8) }
        _overlaySettings.value = restoredOverlay
        SafetyFloorAndTaintGuard.invalidateAllBoundTokens()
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
            interactionSpeed = restoredSpeed,
            overlaySettings = restoredOverlay,
            customInstructions = saved.customInstructions,
            blockedKeywords = saved.blockedKeywords,
            userTakeoverActive = true,
            reasoningSummary = "Restored previous session (${saved.completedStepSummaries.size} verified step(s)). Tap Resume after reviewing screen.",
            recoveryNote = saved.completedStepSummaries.lastOrNull()?.let { "Last verified: $it" }.orEmpty(),
            updatedAtMs = saved.updatedAtMs
        )
        syncCursorForState(ComputerUseState.PAUSED)
        return true
    }

    fun clearPersistedSession(context: Context) {
        ComputerUseSessionStore.clear(context)
    }

    internal fun resetForTest() {
        cancelEpoch.incrementAndGet()
        lastEmergencyTapMs.set(0L)
        activeWorkflowRunning.set(false)
        pendingRedirect.set(null)
        _pendingEarlyAction.value = null
        _earlyActionLog.value = emptyList()
        lastEarlyPartialActionKey.set(null)
        earlyActionExecutor = null
        lastObservation = null
        activeSessionId = "sess_" + UUID.randomUUID().toString().take(8)
        SafetyFloorAndTaintGuard.clearAllTokensForTest()
        OverlayAnnotationBridge.clear()
        _overlaySettings.value = OverlayVisualSettings()
        _taskState.value = ComputerUseTaskState(sessionId = activeSessionId)
        ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.resetForTest()
    }
}
