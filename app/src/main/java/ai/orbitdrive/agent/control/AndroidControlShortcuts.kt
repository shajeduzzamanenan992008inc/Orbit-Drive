package ai.orbitdrive.agent.control

import android.view.KeyEvent

/**
 * Android hardware-keyboard control shortcuts mapped strictly to `Ctrl+Shift+<key>` chords so
 * ordinary typing in text fields, search boxes, and third-party apps is never intercepted.
 *
 * These are best-effort hardware keyboard accelerators for tablets, foldables, ChromeOS, and
 * phones with Bluetooth keyboards — touch and voice controls remain primary on all Android devices.
 */
enum class AndroidControlShortcut(val chordLabel: String, val description: String) {
    EMERGENCY_STOP("Ctrl+Shift+X", "Trigger Emergency Stop immediately"),
    PAUSE("Ctrl+Shift+P", "Pause active automation and require explicit Resume"),
    TOGGLE_MUTE("Ctrl+Shift+M", "Mute or unmute live voice call microphone"),
    TOGGLE_VOICE_TEXT_MODALITY("Ctrl+Shift+V", "Switch active session between Voice and Text mode"),
    TOGGLE_SCREEN_SHARE("Ctrl+Shift+S", "Start or stop opt-in MediaProjection screen sharing"),
    TOGGLE_OVERLAY_ANNOTATIONS("Ctrl+Shift+O", "Show or hide visual overlay annotations"),
    DOUBLE_ESCAPE("Esc Esc", "Double-press Escape within 700ms to trigger Emergency Stop (while focused)")
}

object AndroidControlShortcuts {

    const val DOUBLE_ESCAPE_WINDOW_MS = 700L
    private val lastEscapePressMs = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * Tracks rapid Escape presses for Emergency Stop inside focused Android activities.
     * Note: Android restricts arbitrary global hardware key interception across third-party apps;
     * Quick Settings tile, floating controls, and notification Stop cover cross-app Emergency Stop.
     */
    fun registerEscapePress(
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = DOUBLE_ESCAPE_WINDOW_MS
    ): Boolean {
        val prev = lastEscapePressMs.getAndSet(nowMs)
        return if (prev > 0L && (nowMs - prev) in 0L..windowMs) {
            lastEscapePressMs.set(0L)
            true
        } else {
            false
        }
    }

    internal fun resetEscapeTrackerForTest() {
        lastEscapePressMs.set(0L)
    }

    val SUPPORTED_MODALITY_KEYS = listOf("V", "A", "K", "SPACE")

    fun modalityKeyCode(keyName: String): Int = when (keyName.trim().uppercase()) {
        "A" -> KeyEvent.KEYCODE_A
        "K" -> KeyEvent.KEYCODE_K
        "SPACE" -> KeyEvent.KEYCODE_SPACE
        else -> KeyEvent.KEYCODE_V
    }

    fun chordLabelFor(shortcut: AndroidControlShortcut, modalityKeyName: String): String =
        if (shortcut == AndroidControlShortcut.TOGGLE_VOICE_TEXT_MODALITY) {
            "Ctrl+Shift+${modalityKeyName.trim().uppercase().ifBlank { "V" }}"
        } else {
            shortcut.chordLabel
        }

    fun match(
        action: Int,
        keyCode: Int,
        isCtrlPressed: Boolean,
        isShiftPressed: Boolean,
        isAltPressed: Boolean = false,
        repeatCount: Int = 0,
        screenControlEnabled: Boolean = false,
        modalityKeyName: String = "V"
    ): AndroidControlShortcut? {
        if (action != KeyEvent.ACTION_DOWN || repeatCount > 0) return null
        if (!isCtrlPressed || !isShiftPressed || isAltPressed) return null

        val targetModalityCode = modalityKeyCode(modalityKeyName)
        return when (keyCode) {
            KeyEvent.KEYCODE_X -> AndroidControlShortcut.EMERGENCY_STOP
            KeyEvent.KEYCODE_P -> AndroidControlShortcut.PAUSE
            KeyEvent.KEYCODE_M -> AndroidControlShortcut.TOGGLE_MUTE
            targetModalityCode -> AndroidControlShortcut.TOGGLE_VOICE_TEXT_MODALITY
            KeyEvent.KEYCODE_S -> if (screenControlEnabled) AndroidControlShortcut.TOGGLE_SCREEN_SHARE else null
            KeyEvent.KEYCODE_O -> if (screenControlEnabled) AndroidControlShortcut.TOGGLE_OVERLAY_ANNOTATIONS else null
            else -> null
        }
    }

    fun match(event: KeyEvent, screenControlEnabled: Boolean, modalityKeyName: String = "V"): AndroidControlShortcut? = match(
        action = event.action,
        keyCode = event.keyCode,
        isCtrlPressed = event.isCtrlPressed,
        isShiftPressed = event.isShiftPressed,
        isAltPressed = event.isAltPressed,
        repeatCount = event.repeatCount,
        screenControlEnabled = screenControlEnabled,
        modalityKeyName = modalityKeyName
    )
}
