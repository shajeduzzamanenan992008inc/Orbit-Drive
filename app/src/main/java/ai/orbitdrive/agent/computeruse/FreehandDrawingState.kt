package ai.orbitdrive.agent.computeruse

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Normalized point in 0..1 screen/canvas coordinates with touch/stylus metadata.
 */
data class DrawPoint(
    val xNorm: Float,
    val yNorm: Float,
    val pressure: Float = 1.0f,
    val toolType: String = "touch"
)

/**
 * Immutable freehand annotation stroke supporting user and expiring AI-generated ink.
 */
data class DrawStroke(
    val id: String = "stk_" + UUID.randomUUID().toString().take(8),
    val points: List<DrawPoint>,
    val colorHex: String = "#70EEFF",
    val widthDp: Float = 4.0f,
    val isEraser: Boolean = false,
    val isAiGenerated: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = if (isAiGenerated) createdAtMs + 6_000L else Long.MAX_VALUE,
    val displayRotation: Int = 0
)

/**
 * Single authoritative freehand drawing state store shared between the in-app Compose
 * [ai.orbitdrive.agent.ui.FreehandDrawingPad] (available on all builds including Play-safe)
 * and optional overlay renderers.
 */
object FreehandDrawingState {

    private const val MAX_STROKES = 128

    private val _strokes = MutableStateFlow<List<DrawStroke>>(emptyList())
    val strokes: StateFlow<List<DrawStroke>> = _strokes.asStateFlow()

    private val _drawingModeActive = MutableStateFlow(false)
    val drawingModeActive: StateFlow<Boolean> = _drawingModeActive.asStateFlow()

    private val _strokeColorHex = MutableStateFlow("#70EEFF")
    val strokeColorHex: StateFlow<String> = _strokeColorHex.asStateFlow()

    private val _strokeWidthDp = MutableStateFlow(4.0f)
    val strokeWidthDp: StateFlow<Float> = _strokeWidthDp.asStateFlow()

    private val _eraserActive = MutableStateFlow(false)
    val eraserActive: StateFlow<Boolean> = _eraserActive.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val undoStack = ArrayDeque<List<DrawStroke>>()
    private val redoStack = ArrayDeque<List<DrawStroke>>()
    private val lock = Any()

    /**
     * Projects a normalized point (0..1) from [fromRotation] to [toRotation] using standard
     * Android Surface rotation constants (0 = 0°, 1 = 90°, 2 = 180°, 3 = 270°).
     */
    fun projectPointForRotation(
        xNorm: Float,
        yNorm: Float,
        fromRotation: Int,
        toRotation: Int
    ): Pair<Float, Float> {
        val x = xNorm.coerceIn(0f, 1f)
        val y = yNorm.coerceIn(0f, 1f)
        val delta = ((toRotation - fromRotation) % 4 + 4) % 4
        return when (delta) {
            0 -> x to y
            1 -> y to (1f - x)
            2 -> (1f - x) to (1f - y)
            3 -> (1f - y) to x
            else -> x to y
        }
    }

    fun setDrawingMode(active: Boolean) {
        _drawingModeActive.value = active
    }

    fun setStrokeColor(hex: String) {
        val clean = hex.trim().uppercase()
        if (Regex("^#[0-9A-F]{6}([0-9A-F]{2})?$").matches(clean)) {
            _strokeColorHex.value = clean
            _eraserActive.value = false
        }
    }

    fun setStrokeWidthDp(widthDp: Float) {
        _strokeWidthDp.value = widthDp.coerceIn(1.5f, 18.0f)
    }

    fun setEraserActive(active: Boolean) {
        _eraserActive.value = active
    }

    fun addStroke(stroke: DrawStroke): Boolean {
        if (stroke.points.isEmpty()) return false
        val clampedPoints = stroke.points.map { p ->
            p.copy(
                xNorm = p.xNorm.coerceIn(0f, 1f),
                yNorm = p.yNorm.coerceIn(0f, 1f),
                pressure = p.pressure.coerceIn(0.1f, 2.0f)
            )
        }
        val cleanStroke = stroke.copy(
            points = clampedPoints,
            widthDp = stroke.widthDp.coerceIn(1.5f, 18.0f),
            displayRotation = ((stroke.displayRotation % 4) + 4) % 4
        )
        synchronized(lock) {
            pushUndoLocked(_strokes.value)
            redoStack.clear()
            _strokes.value = (_strokes.value + cleanStroke).takeLast(MAX_STROKES)
            syncFlagsLocked()
        }
        return true
    }

    fun undo(): Boolean = synchronized(lock) {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(_strokes.value)
        _strokes.value = undoStack.removeLast()
        syncFlagsLocked()
        true
    }

    fun redo(): Boolean = synchronized(lock) {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(_strokes.value)
        _strokes.value = redoStack.removeLast()
        syncFlagsLocked()
        true
    }

    fun clearAll() = synchronized(lock) {
        if (_strokes.value.isNotEmpty()) {
            pushUndoLocked(_strokes.value)
            redoStack.clear()
            _strokes.value = emptyList()
            syncFlagsLocked()
        }
    }

    fun clearAiStrokes(): Int = synchronized(lock) {
        val before = _strokes.value
        val remaining = before.filterNot { it.isAiGenerated }
        val removed = before.size - remaining.size
        if (removed > 0) {
            _strokes.value = remaining
            syncFlagsLocked()
        }
        removed
    }

    fun pruneExpired(nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val before = _strokes.value
        val remaining = before.filter { it.expiresAtMs > nowMs }
        val removed = before.size - remaining.size
        if (removed > 0) {
            _strokes.value = remaining
            syncFlagsLocked()
        }
        removed
    }

    private fun pushUndoLocked(snapshot: List<DrawStroke>) {
        undoStack.addLast(snapshot)
        while (undoStack.size > 32) {
            undoStack.removeFirst()
        }
    }

    private fun syncFlagsLocked() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    internal fun resetForTest() = synchronized(lock) {
        undoStack.clear()
        redoStack.clear()
        _strokes.value = emptyList()
        _drawingModeActive.value = false
        _strokeColorHex.value = "#70EEFF"
        _strokeWidthDp.value = 4.0f
        _eraserActive.value = false
        syncFlagsLocked()
    }
}
