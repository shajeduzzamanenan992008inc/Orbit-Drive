package ai.orbitdrive.agent.computeruse

import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement

/**
 * Validated lifecycle states for Orbit-Drive's unified Android Computer Use engine.
 */
enum class ComputerUseState {
    IDLE,
    LISTENING,
    PLANNING,
    OBSERVING,
    EXECUTING,
    VERIFYING,
    PAUSED,
    USER_TAKEOVER,
    RECOVERING,
    WAITING_CONFIRMATION,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this in setOf(LISTENING, PLANNING, OBSERVING, EXECUTING, VERIFYING, RECOVERING, WAITING_CONFIRMATION)

    val isTerminal: Boolean
        get() = this in setOf(COMPLETED, FAILED, CANCELLED)

    fun canTransitionTo(next: ComputerUseState): Boolean {
        if (this == next) return true
        if (next == CANCELLED || next == USER_TAKEOVER || next == PAUSED) {
            return !isTerminal || this == IDLE
        }
        return when (this) {
            IDLE -> next in setOf(LISTENING, PLANNING, OBSERVING, EXECUTING)
            LISTENING -> next in setOf(PLANNING, OBSERVING, IDLE, FAILED)
            PLANNING -> next in setOf(OBSERVING, EXECUTING, WAITING_CONFIRMATION, FAILED, COMPLETED)
            OBSERVING -> next in setOf(PLANNING, EXECUTING, VERIFYING, RECOVERING, WAITING_CONFIRMATION, FAILED, COMPLETED)
            EXECUTING -> next in setOf(VERIFYING, OBSERVING, RECOVERING, WAITING_CONFIRMATION, FAILED, COMPLETED)
            VERIFYING -> next in setOf(OBSERVING, PLANNING, RECOVERING, COMPLETED, FAILED, WAITING_CONFIRMATION)
            RECOVERING -> next in setOf(OBSERVING, PLANNING, EXECUTING, WAITING_CONFIRMATION, FAILED, COMPLETED)
            WAITING_CONFIRMATION -> next in setOf(EXECUTING, OBSERVING, PLANNING, FAILED)
            PAUSED, USER_TAKEOVER -> next in setOf(OBSERVING, PLANNING, IDLE)
            COMPLETED, FAILED, CANCELLED -> next in setOf(IDLE, LISTENING, PLANNING, OBSERVING)
        }
    }
}

/**
 * User-configurable execution profile that tunes real observation, verification,
 * grounding confidence, and retry timing. Never disables permission or safety checks.
 */
enum class ExecutionProfile(
    val label: String,
    val postActionSettleMs: Long,
    val maxRetriesPerStep: Int,
    val observationMaxAgeMs: Long,
    val minGroundingConfidence: Float,
    val verificationTimeoutMs: Long,
    val waitPollIntervalMs: Long,
    val reuseObservationWindowMs: Long,
    val requireStrictAmbiguityCheck: Boolean
) {
    SAFE(
        label = "Safe",
        postActionSettleMs = 600L,
        maxRetriesPerStep = 2,
        observationMaxAgeMs = 3_000L,
        minGroundingConfidence = 0.72f,
        verificationTimeoutMs = 1_600L,
        waitPollIntervalMs = 80L,
        reuseObservationWindowMs = 0L,
        requireStrictAmbiguityCheck = true
    ),
    BALANCED(
        label = "Balanced",
        postActionSettleMs = 320L,
        maxRetriesPerStep = 2,
        observationMaxAgeMs = 4_000L,
        minGroundingConfidence = 0.55f,
        verificationTimeoutMs = 1_100L,
        waitPollIntervalMs = 60L,
        reuseObservationWindowMs = 160L,
        requireStrictAmbiguityCheck = true
    ),
    FAST(
        label = "Fast",
        postActionSettleMs = 140L,
        maxRetriesPerStep = 1,
        observationMaxAgeMs = 3_000L,
        minGroundingConfidence = 0.55f,
        verificationTimeoutMs = 700L,
        waitPollIntervalMs = 40L,
        reuseObservationWindowMs = 350L,
        requireStrictAmbiguityCheck = true
    )
}

/**
 * User-configurable interaction timing speed (Slow / Normal / Fast / Custom).
 * Adjusts actual gesture duration and post-action settle delays without ever sacrificing
 * grounding accuracy, preconditions, confirmation gates, or safety floor enforcement.
 */
enum class InteractionSpeed(val label: String, val defaultDurationScale: Float) {
    SLOW("Slow", 1.55f),
    NORMAL("Normal", 1.0f),
    FAST("Fast", 0.65f),
    CUSTOM("Custom", 1.0f)
}

data class InteractionSpeedConfig(
    val mode: InteractionSpeed = InteractionSpeed.NORMAL,
    val customDurationScale: Float = 1.0f,
    val customSettleMs: Long = 320L
) {
    fun effectiveDurationScale(): Float = when (mode) {
        InteractionSpeed.SLOW -> InteractionSpeed.SLOW.defaultDurationScale
        InteractionSpeed.NORMAL -> InteractionSpeed.NORMAL.defaultDurationScale
        InteractionSpeed.FAST -> InteractionSpeed.FAST.defaultDurationScale
        InteractionSpeed.CUSTOM -> customDurationScale.coerceIn(0.4f, 2.5f)
    }

    fun effectiveGestureDurationMs(baseDurationMs: Long): Long {
        val safeBase = baseDurationMs.coerceIn(80L, 2_500L)
        return (safeBase * effectiveDurationScale()).toLong().coerceIn(80L, 2_500L)
    }

    fun effectiveSettleMs(profile: ExecutionProfile): Long = when (mode) {
        InteractionSpeed.SLOW -> maxOf(profile.postActionSettleMs, 650L)
        InteractionSpeed.NORMAL -> profile.postActionSettleMs
        InteractionSpeed.FAST -> (profile.postActionSettleMs * 0.55f).toLong().coerceAtLeast(100L)
        InteractionSpeed.CUSTOM -> customSettleMs.coerceIn(80L, 2_000L)
    }
}

enum class ObservationSource {
    ACCESSIBILITY_TREE,
    ACCESSIBILITY_EVENT,
    OCR,
    MEDIA_PROJECTION,
    NONE
}

enum class ScreenChangeKind {
    NONE,
    CONTENT_CHANGED,
    LOADING,
    NAVIGATION,
    DIALOG_APPEARED,
    PERMISSION_PROMPT,
    UNEXPECTED_APP,
    NO_OP
}

enum class ComputerActionType {
    TAP,
    LONG_PRESS,
    SWIPE,
    SCROLL,
    DRAG_DROP,
    TYPE_TEXT,
    CLEAR_TEXT,
    PRESS_ENTER,
    PRESS_BACK,
    PRESS_HOME,
    OPEN_APP,
    OPEN_SETTING,
    SELECT_ELEMENT,
    FOCUS_FIELD,
    WAIT_FOR_STATE,
    READ_SCREEN,
    CAPTURE_SCREEN,
    CANCEL_ACTION
}

data class ScreenObservation(
    val packageName: String,
    val screenTitle: String,
    val windowId: Int,
    val timestampMs: Long,
    val epochId: Long,
    val source: ObservationSource,
    val elements: List<ScreenElement>,
    val visibleTexts: List<String>,
    val interactiveCount: Int,
    val loadingDetected: Boolean,
    val dialogDetected: Boolean,
    val permissionDialogDetected: Boolean,
    val fingerprintFnv1a: Long,
    val confidence: Float,
    val isProtected: Boolean = false,
    val hasPasswordFocused: Boolean = false,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val displayRotation: Int = 0,
    val screenshotBytes: ByteArray? = null
) {
    val summary: String
        get() = buildString {
            append(if (packageName.isBlank()) "unknown_app" else packageName)
            if (screenTitle.isNotBlank()) append(" • ").append(screenTitle)
            append(" (").append(interactiveCount).append(" interactive")
            if (loadingDetected) append(", loading")
            if (dialogDetected) append(", dialog")
            if (permissionDialogDetected) append(", permission prompt")
            if (isProtected) append(", protected")
            if (screenshotBytes != null) append(", img")
            append(")")
        }
}

data class GroundedTarget(
    val elementId: String,
    val label: String,
    val resourceId: String,
    val bounds: IntRect,
    val centerXNorm: Int,
    val centerYNorm: Int,
    val confidence: Float,
    val source: ObservationSource,
    val observationTimestampMs: Long,
    val observationFingerprint: Long,
    val viaClickableParent: Boolean = false
)

sealed class GroundingResult {
    data class Grounded(val target: GroundedTarget) : GroundingResult()
    data class Ambiguous(val query: String, val candidates: List<GroundedTarget>) : GroundingResult()
    data class NotFound(val query: String, val reason: String) : GroundingResult()
}

data class ComputerActionRequest(
    val type: ComputerActionType,
    val targetQuery: String = "",
    val target: GroundedTarget? = null,
    val nodeId: String = "",
    val xNorm: Int? = null,
    val yNorm: Int? = null,
    val endXNorm: Int? = null,
    val endYNorm: Int? = null,
    val text: String = "",
    val direction: String = "down",
    val appName: String = "",
    val settingKey: String = "",
    val expectedState: String = "",
    val timeoutMs: Long = 10_000L,
    val maxRetries: Int = 2,
    val humanExplanation: String = "",
    val riskCategory: String = "standard",
    val captureAuthorized: Boolean = false,
    val submitAfterType: Boolean = false,
    val durationMs: Long = 260L,
    val tapCount: Int = 1,
    val replaceExisting: Boolean = false,
    val rotationAware: Boolean = true,
    val multiStepWaypoints: List<Pair<Int, Int>> = emptyList()
)

data class ActionExecutionOutcome(
    val dispatched: Boolean,
    val verified: Boolean,
    val detail: String,
    val evidence: String = "",
    val nextObservation: ScreenObservation? = null
)

data class ComputerUseLatencyMetrics(
    val audioToIntentMs: Long = 0L,
    val observationToGroundingMs: Long = 0L,
    val groundingToActionMs: Long = 0L,
    val actionToVerificationMs: Long = 0L,
    val endToEndMs: Long = 0L
)

enum class AnnotationKind {
    ARROW,
    CIRCLE,
    RECT,
    HIGHLIGHT,
    STEP_MARKER,
    LABEL,
    POINTER,
    PROGRESS,
    VERIFIED
}

data class VisualAnnotationSpec(
    val kind: AnnotationKind,
    val bounds: IntRect,
    val text: String,
    val stepNumber: Int = 0,
    val observationFingerprint: Long,
    val createdAtMs: Long = System.currentTimeMillis(),
    val displayRotation: Int = 0,
    val autoExpireMs: Long = 4_000L
)

/**
 * User-configurable visual collaboration overlay settings.
 */
data class OverlayVisualSettings(
    val accentColorHex: String = "#70EEFF",
    val textColorHex: String = "#FFFFFF",
    val backgroundColorHex: String = "#0B1220",
    val alpha: Float = 0.90f,
    val strokeColorHex: String = "#70EEFF",
    val strokeWidthDp: Float = 3.0f,
    val highlightStyle: String = "spotlight",
    val annotationsVisible: Boolean = true,
    val textScale: Float = 1.0f,
    val animationsEnabled: Boolean = true
)

data class MultiAppStep(
    val index: Int,
    val description: String,
    val targetApp: String,
    val actionHint: ComputerActionRequest,
    val dependsOnStepIndex: Int? = null,
    val verificationGoal: String = "",
    val condition: String = "",
    val riskCategory: String = "standard",
    val fallbackHint: String = "",
    val requiresConfirmation: Boolean = false
)

data class MultiAppPlan(
    val goal: String,
    val steps: List<MultiAppStep>,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class LiveRedirectInstruction(
    val revision: Long,
    val rawUtterance: String,
    val newAppOrGoal: String,
    val intent: ParsedComputerIntent,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ComputerUseStepEntry(
    val stepNumber: Int,
    val actionType: String,
    val targetLabel: String,
    val appPackage: String,
    val explanation: String,
    val status: String,
    val verified: Boolean,
    val evidence: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ComputerUseTaskState(
    val taskId: String = "",
    val sessionId: String = "",
    val goal: String = "",
    val state: ComputerUseState = ComputerUseState.IDLE,
    val inputModality: String = "TEXT",
    val partialTranscript: String = "",
    val earlyActionStatus: String = "",
    val liveAudioActive: Boolean = false,
    val currentApp: String = "",
    val currentScreen: String = "",
    val observationSummary: String = "",
    val reasoningSummary: String = "",
    val plannedAction: String = "",
    val groundedTargetLabel: String = "",
    val executionStatus: String = "",
    val verificationResult: String = "",
    val recoveryNote: String = "",
    val confirmationPrompt: String = "",
    val stepNumber: Int = 0,
    val maxSteps: Int = 0,
    val redirectRevision: Long = 0L,
    val userTakeoverActive: Boolean = false,
    val appTrail: List<String> = emptyList(),
    val steps: List<ComputerUseStepEntry> = emptyList(),
    val feedbackLog: List<String> = emptyList(),
    val activeAnnotations: List<VisualAnnotationSpec> = emptyList(),
    val activeMultiAppPlan: MultiAppPlan? = null,
    val executionProfile: ExecutionProfile = ExecutionProfile.BALANCED,
    val interactionSpeed: InteractionSpeedConfig = InteractionSpeedConfig(),
    val overlaySettings: OverlayVisualSettings = OverlayVisualSettings(),
    val customInstructions: String = "",
    val blockedKeywords: List<String> = emptyList(),
    val completedStepIndices: Set<Int> = emptySet(),
    val invalidatedStepIndices: Set<Int> = emptySet(),
    val screenStreamState: String = "IDLE",
    val screenStreamFrames: Long = 0L,
    val screenStreamResolution: String = "",
    val screenStreamRotation: Int = 0,
    val metrics: ComputerUseLatencyMetrics = ComputerUseLatencyMetrics(),
    val startedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val isRunning: Boolean get() = state.isActive
}

/**
 * Truthful runtime capability report for Android phones and tablets.
 */
data class AndroidCapabilitySnapshot(
    val apiLevel: Int,
    val screenControlBuildEnabled: Boolean,
    val accessibilityConnected: Boolean,
    val overlayPermissionGranted: Boolean,
    val micPermissionGranted: Boolean,
    val isDeviceLocked: Boolean,
    val isBatterySaver: Boolean,
    val isLowRamDevice: Boolean,
    val displayRotation: Int
) {
    val summary: String
        get() = buildString {
            append("API ").append(apiLevel)
            append(" • ScreenCtrl:").append(if (screenControlBuildEnabled && accessibilityConnected) "ON" else if (screenControlBuildEnabled) "OFF" else "Play-safe")
            append(" • Overlay:").append(if (overlayPermissionGranted) "ON" else "OFF")
            append(" • Mic:").append(if (micPermissionGranted) "ON" else "OFF")
            if (isBatterySaver) append(" • Saver")
            if (isLowRamDevice) append(" • LowRAM")
        }
}
