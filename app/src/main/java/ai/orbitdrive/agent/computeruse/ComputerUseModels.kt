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
 * User-configurable execution speed profile. Never disables permission or safety checks.
 */
enum class ExecutionProfile(
    val label: String,
    val postActionSettleMs: Long,
    val maxRetriesPerStep: Int,
    val observationMaxAgeMs: Long
) {
    SAFE("Safe", postActionSettleMs = 600L, maxRetriesPerStep = 2, observationMaxAgeMs = 3_500L),
    BALANCED("Balanced", postActionSettleMs = 360L, maxRetriesPerStep = 2, observationMaxAgeMs = 4_000L),
    FAST("Fast", postActionSettleMs = 180L, maxRetriesPerStep = 1, observationMaxAgeMs = 3_000L)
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
    TYPE_TEXT,
    CLEAR_TEXT,
    PRESS_BACK,
    PRESS_HOME,
    OPEN_APP,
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
    val screenHeight: Int = 2400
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
    val text: String = "",
    val direction: String = "down",
    val appName: String = "",
    val expectedState: String = "",
    val timeoutMs: Long = 10_000L,
    val maxRetries: Int = 2,
    val humanExplanation: String = "",
    val riskCategory: String = "standard",
    val captureAuthorized: Boolean = false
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
    LABEL
}

data class VisualAnnotationSpec(
    val kind: AnnotationKind,
    val bounds: IntRect,
    val text: String,
    val stepNumber: Int = 0,
    val observationFingerprint: Long,
    val createdAtMs: Long = System.currentTimeMillis()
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
    val goal: String = "",
    val state: ComputerUseState = ComputerUseState.IDLE,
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
    val appTrail: List<String> = emptyList(),
    val steps: List<ComputerUseStepEntry> = emptyList(),
    val feedbackLog: List<String> = emptyList(),
    val activeAnnotations: List<VisualAnnotationSpec> = emptyList(),
    val executionProfile: ExecutionProfile = ExecutionProfile.BALANCED,
    val metrics: ComputerUseLatencyMetrics = ComputerUseLatencyMetrics(),
    val startedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val isRunning: Boolean get() = state.isActive
}
