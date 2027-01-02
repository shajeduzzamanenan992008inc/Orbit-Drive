package ai.orbitdrive.agent.overlay

import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.computeruse.ActionExecutionOutcome
import ai.orbitdrive.agent.computeruse.ComputerActionRequest
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ScreenObservation
import ai.orbitdrive.agent.service.McpState

/**
 * One-way visual bridge from real computer-use action lifecycle to the Prismatic cursor.
 *
 * Safety invariants:
 *  - This bridge ONLY emits visual cursor events (`McpState.notifyCursorPoint`) and role/feedback
 *    state. It has no reference to the action executor and can never execute, retry, or invent
 *    a computer-use action.
 *  - `press = true` and `VERIFIED_SUCCESS` are emitted only after the underlying action was
 *    actually dispatched (and verified). Rejected, blocked, or cancelled operations never claim
 *    success.
 *  - Pure JVM (no Android imports) so every transition is unit-testable.
 */
object PrismaticCursorActionBridge {

    data class CursorPoint(val xPx: Float, val yPx: Float)

    fun resolveTargetPoint(request: ComputerActionRequest, observation: ScreenObservation): CursorPoint? {
        request.target?.bounds?.takeIf { it.isValid }?.let { bounds ->
            val clamped = CursorCoordinateSystem.clampToDisplay(
                bounds.centerX,
                bounds.centerY,
                observation.screenWidth,
                observation.screenHeight
            )
            return CursorPoint(clamped.x, clamped.y)
        }
        val rot = if (request.rotationAware) observation.displayRotation else 0
        if (request.xNorm != null && request.yNorm != null) {
            val point = CursorCoordinateSystem.normalizedToDisplay(
                xNorm = request.xNorm,
                yNorm = request.yNorm,
                displayWidthPx = observation.screenWidth,
                displayHeightPx = observation.screenHeight,
                rotation = rot
            )
            return CursorPoint(point.x, point.y)
        }
        return null
    }

    fun resolveEndPoint(request: ComputerActionRequest, observation: ScreenObservation): CursorPoint? {
        if (request.type != ComputerActionType.SWIPE && request.type != ComputerActionType.DRAG_DROP) return null
        val rot = if (request.rotationAware) observation.displayRotation else 0
        val ex = request.endXNorm ?: return null
        val ey = request.endYNorm ?: return null
        val point = CursorCoordinateSystem.normalizedToDisplay(
            xNorm = ex,
            yNorm = ey,
            displayWidthPx = observation.screenWidth,
            displayHeightPx = observation.screenHeight,
            rotation = rot
        )
        return CursorPoint(point.x, point.y)
    }

    fun roleFor(request: ComputerActionRequest): PrismaticCursorRole =
        PrismaticCursorRoleRouter.resolveForAction(request.type, request.direction)

    fun labelFor(request: ComputerActionRequest, observation: ScreenObservation): String {
        val explicit = request.target?.label?.takeIf { it.isNotBlank() }
            ?: request.targetQuery.takeIf { it.isNotBlank() }
            ?: request.appName.takeIf { it.isNotBlank() }
            ?: request.direction.takeIf { request.type == ComputerActionType.SCROLL || request.type == ComputerActionType.SWIPE }
            ?: request.type.name
        return explicit.trim().take(24).ifBlank { observation.packageName.take(24) }
    }

    /** Cursor moves to the real action coordinates before execution starts. Never presses. */
    fun onActionStarted(
        request: ComputerActionRequest,
        observation: ScreenObservation,
        press: Boolean = false
    ): CursorPoint? {
        val role = roleFor(request)
        val point = resolveTargetPoint(request, observation)
        val label = labelFor(request, observation)
        if (point != null) {
            McpState.notifyCursorPoint(
                xPx = point.xPx,
                yPx = point.yPx,
                press = press,
                travelMs = 52L,
                label = label,
                longPress = request.type == ComputerActionType.LONG_PRESS,
                role = role,
                feedback = CursorActionFeedback.DISPATCHING
            )
        } else if (BuildConfig.ENABLE_SCREEN_CONTROL &&
            (request.type == ComputerActionType.OPEN_APP || request.type == ComputerActionType.OPEN_SETTING)
        ) {
            // Sideload-ONLY ultra SkyDive pointer glide on app/setting launch using the default Working pointer.
            val cx = (observation.screenWidth.coerceAtLeast(100) * 0.5f)
            val cy = (observation.screenHeight.coerceAtLeast(100) * 0.46f)
            McpState.notifyCursorPoint(
                xPx = cx,
                yPx = cy,
                press = false,
                travelMs = 68L,
                label = "Opening $label".take(24),
                role = PrismaticCursorRole.DEFAULT,
                feedback = CursorActionFeedback.DISPATCHING
            )
            return CursorPoint(cx, cy)
        } else {
            PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.DISPATCHING)
        }
        return point
    }

    /**
     * Emits the honest terminal visual state:
     *  - verified success -> green + press ripple at target
     *  - dispatched but not yet verified -> no success color, no ripple claim
     *  - not dispatched -> red failure, no press ripple
     */
    fun onActionFinished(
        request: ComputerActionRequest,
        observation: ScreenObservation,
        outcome: ActionExecutionOutcome,
        verified: Boolean
    ) {
        val feedback = when {
            outcome.dispatched && verified -> CursorActionFeedback.VERIFIED_SUCCESS
            !outcome.dispatched -> CursorActionFeedback.FAILED
            else -> CursorActionFeedback.NONE
        }
        PrismaticCursorRoleRouter.setFeedback(feedback)

        val endPoint = if (outcome.dispatched) resolveEndPoint(request, observation) else null
        val point = endPoint ?: resolveTargetPoint(request, observation) ?: return
        val label = outcome.detail.takeIf { it.isNotBlank() }?.take(24) ?: labelFor(request, observation)
        McpState.notifyCursorPoint(
            xPx = point.xPx,
            yPx = point.yPx,
            press = outcome.dispatched && verified,
            travelMs = 46L,
            label = label,
            longPress = request.type == ComputerActionType.LONG_PRESS,
            role = roleFor(request),
            feedback = feedback
        )
    }

    /** Human confirmation required: help role at the target, never a press or success color. */
    fun onConfirmationRequired(
        request: ComputerActionRequest,
        observation: ScreenObservation,
        reason: String
    ) {
        PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.NONE)
        val point = resolveTargetPoint(request, observation)
        val label = reason.trim().take(24).ifBlank { "Confirm" }
        if (point != null) {
            McpState.notifyCursorPoint(
                xPx = point.xPx,
                yPx = point.yPx,
                press = false,
                travelMs = 52L,
                label = label,
                role = PrismaticCursorRole.HELP_SELECT,
                feedback = CursorActionFeedback.NONE
            )
        } else {
            PrismaticCursorRoleRouter.setEngineStateRole(PrismaticCursorRole.HELP_SELECT, forceImmediate = true)
        }
    }

    /** Safety-blocked / precondition-denied action: unavailable role + failed feedback, no press. */
    fun onActionBlocked(
        request: ComputerActionRequest?,
        observation: ScreenObservation?,
        reason: String
    ) {
        PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.FAILED)
        val point = if (request != null && observation != null) resolveTargetPoint(request, observation) else null
        val label = reason.trim().take(24).ifBlank { "Blocked" }
        if (point != null) {
            McpState.notifyCursorPoint(
                xPx = point.xPx,
                yPx = point.yPx,
                press = false,
                travelMs = 46L,
                label = label,
                role = PrismaticCursorRole.UNAVAILABLE,
                feedback = CursorActionFeedback.FAILED
            )
        } else {
            PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.FAILED)
        }
    }

    /** Cancelled, interrupted, or user-taken-over operation: unavailable state, never success. */
    fun onActionInterrupted(
        request: ComputerActionRequest?,
        observation: ScreenObservation?,
        reason: String = "Cancelled"
    ) {
        PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.NONE)
        val point = if (request != null && observation != null) resolveTargetPoint(request, observation) else null
        if (point != null) {
            McpState.notifyCursorPoint(
                xPx = point.xPx,
                yPx = point.yPx,
                press = false,
                travelMs = 46L,
                label = reason.trim().take(24).ifBlank { "Cancelled" },
                role = PrismaticCursorRole.UNAVAILABLE,
                feedback = CursorActionFeedback.NONE
            )
        }
    }

    /** User takeover / emergency stop: clear the visual cursor immediately. */
    fun onUserTakeover(reason: String = "User takeover") {
        PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.NONE)
        PrismaticCursorRoleRouter.setEngineStateRole(
            PrismaticCursorRole.UNAVAILABLE,
            forceImmediate = true
        )
        McpState.clearCursor()
    }

    /** Idle / completed: return to the configured default role (Working In Background by default). */
    fun onIdle() {
        PrismaticCursorRoleRouter.setFeedback(CursorActionFeedback.NONE)
        PrismaticCursorRoleRouter.setEngineStateRole(
            PrismaticCursorRoleRouter.currentDefaultRole(),
            forceImmediate = true
        )
    }
}
