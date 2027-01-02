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
 * Immutable on-screen text annotation anchored in normalized 0..1 coordinates with rotation metadata.
 */
data class TextAnnotation(
    val id: String = "txt_" + UUID.randomUUID().toString().take(8),
    val text: String,
    val xNorm: Float,
    val yNorm: Float,
    val colorHex: String = "#70EEFF",
    val textScale: Float = 1.0f,
    val isAiGenerated: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = if (isAiGenerated) createdAtMs + 6_000L else Long.MAX_VALUE,
    val displayRotation: Int = 0
)

/**
 * Single authoritative freehand drawing and text annotation state store shared between the in-app
 * Compose [ai.orbitdrive.agent.ui.FreehandDrawingPad] (available on all builds including Play-safe)
 * and optional overlay renderers.
 */
object FreehandDrawingState {

    private const val MAX_STROKES = 128
    private const val MAX_TEXT_ANNOTATIONS = 32
    private const val MAX_ANNOTATION_TEXT_LEN = 80

    private data class CanvasSnapshot(
        val strokes: List<DrawStroke>,
        val textAnnotations: List<TextAnnotation>
    )

    private val _strokes = MutableStateFlow<List<DrawStroke>>(emptyList())
    val strokes: StateFlow<List<DrawStroke>> = _strokes.asStateFlow()

    private val _textAnnotations = MutableStateFlow<List<TextAnnotation>>(emptyList())
    val textAnnotations: StateFlow<List<TextAnnotation>> = _textAnnotations.asStateFlow()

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

    private val undoStack = ArrayDeque<CanvasSnapshot>()
    private val redoStack = ArrayDeque<CanvasSnapshot>()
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
            pushUndoLocked()
            redoStack.clear()
            _strokes.value = (_strokes.value + cleanStroke).takeLast(MAX_STROKES)
            syncFlagsLocked()
        }
        return true
    }

    fun addTextAnnotation(annotation: TextAnnotation): Boolean {
        val cleanText = annotation.text.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_ANNOTATION_TEXT_LEN)
        if (cleanText.isEmpty()) return false
        val cleanColor = annotation.colorHex.trim().uppercase().let { raw ->
            if (Regex("^#[0-9A-F]{6}([0-9A-F]{2})?$").matches(raw)) raw else "#70EEFF"
        }
        val clean = annotation.copy(
            text = cleanText,
            xNorm = annotation.xNorm.coerceIn(0.03f, 0.97f),
            yNorm = annotation.yNorm.coerceIn(0.04f, 0.96f),
            colorHex = cleanColor,
            textScale = annotation.textScale.coerceIn(0.8f, 1.5f),
            displayRotation = ((annotation.displayRotation % 4) + 4) % 4
        )
        synchronized(lock) {
            pushUndoLocked()
            redoStack.clear()
            _textAnnotations.value = (_textAnnotations.value + clean).takeLast(MAX_TEXT_ANNOTATIONS)
            syncFlagsLocked()
        }
        return true
    }

    fun undo(): Boolean = synchronized(lock) {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(CanvasSnapshot(_strokes.value, _textAnnotations.value))
        val prev = undoStack.removeLast()
        _strokes.value = prev.strokes
        _textAnnotations.value = prev.textAnnotations
        syncFlagsLocked()
        true
    }

    fun redo(): Boolean = synchronized(lock) {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(CanvasSnapshot(_strokes.value, _textAnnotations.value))
        val next = redoStack.removeLast()
        _strokes.value = next.strokes
        _textAnnotations.value = next.textAnnotations
        syncFlagsLocked()
        true
    }

    fun clearAll() = synchronized(lock) {
        if (_strokes.value.isNotEmpty() || _textAnnotations.value.isNotEmpty()) {
            pushUndoLocked()
            redoStack.clear()
            _strokes.value = emptyList()
            _textAnnotations.value = emptyList()
            syncFlagsLocked()
        }
    }

    fun removeStroke(id: String): Boolean = synchronized(lock) {
        val before = _strokes.value
        val after = before.filterNot { it.id == id }
        if (after.size == before.size) return false
        pushUndoLocked()
        redoStack.clear()
        _strokes.value = after
        syncFlagsLocked()
        true
    }

    fun removeTextAnnotation(id: String): Boolean = synchronized(lock) {
        val before = _textAnnotations.value
        val after = before.filterNot { it.id == id }
        if (after.size == before.size) return false
        pushUndoLocked()
        redoStack.clear()
        _textAnnotations.value = after
        syncFlagsLocked()
        true
    }

    fun clearDrawingsOnly(): Int = synchronized(lock) {
        val count = _strokes.value.size
        if (count == 0) return 0
        pushUndoLocked()
        redoStack.clear()
        _strokes.value = emptyList()
        syncFlagsLocked()
        count
    }

    fun clearTextAnnotationsOnly(): Int = synchronized(lock) {
        val count = _textAnnotations.value.size
        if (count == 0) return 0
        pushUndoLocked()
        redoStack.clear()
        _textAnnotations.value = emptyList()
        syncFlagsLocked()
        count
    }

    fun clearPointer() {
        OverlayAnnotationBridge.clear()
    }

    fun clearAiStrokes(): Int = synchronized(lock) {
        val beforeStrokes = _strokes.value
        val remainingStrokes = beforeStrokes.filterNot { it.isAiGenerated }
        val beforeTexts = _textAnnotations.value
        val remainingTexts = beforeTexts.filterNot { it.isAiGenerated }
        val removed = (beforeStrokes.size - remainingStrokes.size) + (beforeTexts.size - remainingTexts.size)
        if (removed > 0) {
            _strokes.value = remainingStrokes
            _textAnnotations.value = remainingTexts
            syncFlagsLocked()
        }
        removed
    }

    fun pruneExpired(nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val beforeStrokes = _strokes.value
        val remainingStrokes = beforeStrokes.filter { it.expiresAtMs > nowMs }
        val beforeTexts = _textAnnotations.value
        val remainingTexts = beforeTexts.filter { it.expiresAtMs > nowMs }
        val removed = (beforeStrokes.size - remainingStrokes.size) + (beforeTexts.size - remainingTexts.size)
        if (removed > 0) {
            _strokes.value = remainingStrokes
            _textAnnotations.value = remainingTexts
            syncFlagsLocked()
        }
        removed
    }

    private fun pushUndoLocked() {
        undoStack.addLast(CanvasSnapshot(_strokes.value, _textAnnotations.value))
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
        _textAnnotations.value = emptyList()
        _drawingModeActive.value = false
        _strokeColorHex.value = "#70EEFF"
        _strokeWidthDp.value = 4.0f
        _eraserActive.value = false
        syncFlagsLocked()
    }
}
