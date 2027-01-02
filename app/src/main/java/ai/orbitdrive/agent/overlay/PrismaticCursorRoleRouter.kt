package ai.orbitdrive.agent.overlay

import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.ComputerUseState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Context-aware router mapping live Orbit-Drive AI / UI / gesture states cleanly to
 * the 17 Prismatic cursor roles with hysteresis/debounce to avoid visual flicker.
 */
object PrismaticCursorRoleRouter {

    private const val DEFAULT_MIN_HOLD_MS = 180L

    private val _currentRole = MutableStateFlow(PrismaticCursorRole.DEFAULT)
    val currentRole: StateFlow<PrismaticCursorRole> = _currentRole.asStateFlow()

    private val _actionFeedback = MutableStateFlow(CursorActionFeedback.NONE)
    val actionFeedback: StateFlow<CursorActionFeedback> = _actionFeedback.asStateFlow()

    @Volatile
    private var baseRole: PrismaticCursorRole = PrismaticCursorRole.DEFAULT

    @Volatile
    private var defaultRole: PrismaticCursorRole = PrismaticCursorRole.DEFAULT

    @Volatile
    private var lastRoleChangeMs: Long = 0L

    @Volatile
    private var manualPreviewRole: PrismaticCursorRole? = null

    fun resolveForEngineState(
        state: ComputerUseState,
        activeAction: ComputerActionType? = null,
        direction: String = "down",
        isDrawingMode: Boolean = false,
        isProtectedScreen: Boolean = false,
        targetHint: String = ""
    ): PrismaticCursorRole {
        if (isProtectedScreen) return PrismaticCursorRole.UNAVAILABLE
        if (isDrawingMode) return PrismaticCursorRole.HANDWRITING

        val hint = targetHint.lowercase()
        if (hint.contains("call") || hint.contains("contact") || hint.contains("person")) {
            return PrismaticCursorRole.PERSON_SELECT
        }
        if (hint.contains("zoom") || hint.contains("pinch")) {
            return if (hint.contains("out")) PrismaticCursorRole.DIAGONAL_RESIZE_2
            else PrismaticCursorRole.DIAGONAL_RESIZE_1
        }
        if (hint.contains("crosshair") || hint.contains("precision") || hint.contains("exact")) {
            return PrismaticCursorRole.PRECISION_SELECT
        }

        if (activeAction != null && state in setOf(ComputerUseState.EXECUTING, ComputerUseState.VERIFYING, ComputerUseState.PLANNING)) {
            return resolveForAction(activeAction, direction)
        }

        return when (state) {
            ComputerUseState.IDLE -> defaultRole
            ComputerUseState.LISTENING -> PrismaticCursorRole.HELP_SELECT
            ComputerUseState.WAITING_CONFIRMATION -> PrismaticCursorRole.HELP_SELECT
            ComputerUseState.PLANNING,
            ComputerUseState.OBSERVING,
            ComputerUseState.RECOVERING -> PrismaticCursorRole.WORKING_IN_BACKGROUND
            ComputerUseState.EXECUTING,
            ComputerUseState.VERIFYING -> PrismaticCursorRole.BUSY
            ComputerUseState.PAUSED,
            ComputerUseState.USER_TAKEOVER,
            ComputerUseState.FAILED,
            ComputerUseState.CANCELLED -> PrismaticCursorRole.UNAVAILABLE
            ComputerUseState.COMPLETED -> defaultRole
        }
    }

    fun resolveForAction(action: ComputerActionType, direction: String = "down"): PrismaticCursorRole {
        val dir = direction.trim().lowercase()
        return when (action) {
            ComputerActionType.TAP,
            ComputerActionType.SELECT_ELEMENT -> PrismaticCursorRole.LINK_SELECT
            ComputerActionType.LONG_PRESS -> PrismaticCursorRole.ALTERNATE_SELECT
            ComputerActionType.TYPE_TEXT,
            ComputerActionType.CLEAR_TEXT,
            ComputerActionType.FOCUS_FIELD,
            ComputerActionType.PRESS_ENTER -> PrismaticCursorRole.TEXT_SELECT
            ComputerActionType.DRAG_DROP -> PrismaticCursorRole.MOVE
            ComputerActionType.SWIPE,
            ComputerActionType.SCROLL -> when (dir) {
                "left", "right", "horizontal" -> PrismaticCursorRole.HORIZONTAL_RESIZE
                "nw", "se", "diag1", "diagonal_1" -> PrismaticCursorRole.DIAGONAL_RESIZE_1
                "ne", "sw", "diag2", "diagonal_2" -> PrismaticCursorRole.DIAGONAL_RESIZE_2
                else -> PrismaticCursorRole.VERTICAL_RESIZE
            }
            ComputerActionType.OPEN_APP,
            ComputerActionType.OPEN_SETTING -> PrismaticCursorRole.LOCATION_SELECT
            ComputerActionType.PRESS_BACK,
            ComputerActionType.PRESS_HOME -> PrismaticCursorRole.DEFAULT
            ComputerActionType.WAIT_FOR_STATE -> PrismaticCursorRole.WORKING_IN_BACKGROUND
            ComputerActionType.READ_SCREEN,
            ComputerActionType.CAPTURE_SCREEN -> PrismaticCursorRole.PRECISION_SELECT
            ComputerActionType.CANCEL_ACTION -> PrismaticCursorRole.UNAVAILABLE
        }
    }

    /**
     * Infers a cursor role from legacy `CursorEvent` labels & flags (e.g. `Swiping`, `Dragging`,
     * `Holding`, `Typing message`, `Camera`, `Mark`).
     */
    fun inferFromCursorEvent(label: String, longPress: Boolean, press: Boolean): PrismaticCursorRole? {
        val l = label.trim().lowercase()
        return when {
            l.contains("drag") || l.contains("move") -> PrismaticCursorRole.MOVE
            l.contains("typing") || l.contains("message box") || l.contains("input") -> PrismaticCursorRole.TEXT_SELECT
            l.contains("mark") || l.contains("draw") -> PrismaticCursorRole.HANDWRITING
            l.contains("reel") || l.contains("scroll") || l.contains("swiping") -> PrismaticCursorRole.VERTICAL_RESIZE
            l.contains("swipe left") || l.contains("swipe right") -> PrismaticCursorRole.HORIZONTAL_RESIZE
            l.contains("zoom in") -> PrismaticCursorRole.DIAGONAL_RESIZE_1
            l.contains("zoom out") -> PrismaticCursorRole.DIAGONAL_RESIZE_2
            l.contains("call") || l.contains("contact") -> PrismaticCursorRole.PERSON_SELECT
            l.contains("camera") || l.contains("precision") -> PrismaticCursorRole.PRECISION_SELECT
            longPress -> PrismaticCursorRole.ALTERNATE_SELECT
            press && l.isNotEmpty() -> PrismaticCursorRole.LINK_SELECT
            else -> null
        }
    }

    fun updateRole(
        next: PrismaticCursorRole,
        nowMs: Long = System.currentTimeMillis(),
        forceImmediate: Boolean = false,
        minHoldMs: Long = DEFAULT_MIN_HOLD_MS
    ): Boolean {
        if (manualPreviewRole != null && !forceImmediate) return false
        val current = _currentRole.value
        if (current == next) return false
        val isHighPriority = next == PrismaticCursorRole.UNAVAILABLE || next == PrismaticCursorRole.BUSY
        if (!forceImmediate && !isHighPriority && nowMs - lastRoleChangeMs < minHoldMs) {
            return false
        }
        _currentRole.value = next
        lastRoleChangeMs = nowMs
        return true
    }

    /** Configured resting role used whenever the engine is idle/completed. Defaults to Working In Background. */
    fun currentDefaultRole(): PrismaticCursorRole = defaultRole

    /**
     * Persists the user-selected default role in the router. Never overrides an active
     * temporary/manual preview, and never replaces the built-in Working In Background default
     * unless the user actually selected another role in settings.
     */
    fun setDefaultRole(role: PrismaticCursorRole) {
        val old = defaultRole
        defaultRole = role
        if (manualPreviewRole == null && baseRole == old) {
            baseRole = role
            if (_currentRole.value == old) _currentRole.value = role
        }
    }

    /**
     * Applies a real interaction/action role immediately as a temporary override while keeping
     * [baseRole] intact, so [endTemporaryRole] returns to the resting role.
     */
    fun beginTemporaryRole(
        role: PrismaticCursorRole,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (manualPreviewRole != null) return false
        if (_currentRole.value == role) return false
        _currentRole.value = role
        lastRoleChangeMs = nowMs
        return true
    }

    fun setFeedback(feedback: CursorActionFeedback) {
        _actionFeedback.value = feedback
    }

    /** Records an action result honestly: never emits [CursorActionFeedback.VERIFIED_SUCCESS] on failure. */
    fun reportActionOutcome(dispatched: Boolean, verified: Boolean) {
        _actionFeedback.value = when {
            dispatched && verified -> CursorActionFeedback.VERIFIED_SUCCESS
            !dispatched -> CursorActionFeedback.FAILED
            else -> CursorActionFeedback.NONE
        }
    }

    /**
     * Updates the resting engine-state role and applies it immediately or with debounce.
     * When temporary action/event overrides finish, [endTemporaryRole] restores this role
     * (which is [PrismaticCursorRole.WORKING_IN_BACKGROUND] when idle/observing/completed).
     */
    fun setEngineStateRole(
        next: PrismaticCursorRole,
        nowMs: Long = System.currentTimeMillis(),
        forceImmediate: Boolean = false,
        minHoldMs: Long = DEFAULT_MIN_HOLD_MS
    ): Boolean {
        baseRole = next
        return updateRole(next, nowMs = nowMs, forceImmediate = forceImmediate, minHoldMs = minHoldMs)
    }

    /**
     * Ends a temporary interaction/event override and returns to the active base role
     * ([PrismaticCursorRole.WORKING_IN_BACKGROUND] by default).
     */
    fun endTemporaryRole(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (manualPreviewRole != null) return false
        val target = baseRole
        if (_currentRole.value == target) return false
        _currentRole.value = target
        lastRoleChangeMs = nowMs
        return true
    }

    /** Resets router state and active cursor role to the configured default role (Working In Background by default). */
    fun resetToDefault() {
        manualPreviewRole = null
        baseRole = defaultRole
        lastRoleChangeMs = 0L
        _currentRole.value = defaultRole
        _actionFeedback.value = CursorActionFeedback.NONE
    }

    fun setManualPreviewRole(role: PrismaticCursorRole?) {
        manualPreviewRole = role
        _currentRole.value = role ?: baseRole
        lastRoleChangeMs = System.currentTimeMillis()
    }

    fun resetForTest() {
        defaultRole = PrismaticCursorRole.DEFAULT
        resetToDefault()
    }
}
