package ai.orbitdrive.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.view.Surface as AndroidSurface
import ai.orbitdrive.agent.computeruse.DrawPoint
import ai.orbitdrive.agent.computeruse.DrawStroke
import ai.orbitdrive.agent.computeruse.FreehandDrawingState
import ai.orbitdrive.agent.computeruse.TextAnnotation
import java.util.Locale

private val INK_SWATCHES = listOf(
    "#70EEFF" to "Cyan",
    "#34D399" to "Jade",
    "#FBBF24" to "Amber",
    "#F87171" to "Coral",
    "#A78BFA" to "Violet",
    "#FFFFFF" to "White"
)

internal fun parseHexColorOr(hex: String, fallback: Color): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

/**
 * In-app freehand drawing and annotation pad backed by [FreehandDrawingState].
 * Works on all builds including Play-safe without requiring `SYSTEM_ALERT_WINDOW`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FreehandDrawingPadDialog(
    onDismiss: () -> Unit
) {
    val strokes by FreehandDrawingState.strokes.collectAsState()
    val textAnnotations by FreehandDrawingState.textAnnotations.collectAsState()
    val strokeColorHex by FreehandDrawingState.strokeColorHex.collectAsState()
    val strokeWidthDp by FreehandDrawingState.strokeWidthDp.collectAsState()
    val eraserActive by FreehandDrawingState.eraserActive.collectAsState()
    val canUndo by FreehandDrawingState.canUndo.collectAsState()
    val canRedo by FreehandDrawingState.canRedo.collectAsState()
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val currentRotation = view.display?.rotation ?: AndroidSurface.ROTATION_0
    val activeDraftPoints = remember { mutableStateListOf<DrawPoint>() }
    var textModeActive by remember { mutableStateOf(false) }
    var pendingTextDraft by remember { mutableStateOf("") }
    val hasAnyContent = strokes.isNotEmpty() || textAnnotations.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("freehand_drawing_pad_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Annotation Pad",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${strokes.size} stroke(s) • ${textAnnotations.size} note(s) • Overlay sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { FreehandDrawingState.undo() },
                            enabled = canUndo,
                            modifier = Modifier.testTag("draw_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo last annotation")
                        }
                        IconButton(
                            onClick = { FreehandDrawingState.redo() },
                            enabled = canRedo,
                            modifier = Modifier.testTag("draw_redo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo annotation")
                        }
                        IconButton(
                            onClick = { FreehandDrawingState.clearAll() },
                            enabled = hasAnyContent,
                            modifier = Modifier.testTag("draw_clear_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear all strokes and notes")
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("draw_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close annotation pad")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !textModeActive && !eraserActive,
                        onClick = {
                            textModeActive = false
                            FreehandDrawingState.setEraserActive(false)
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Draw") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_mode_brush_chip")
                    )
                    FilterChip(
                        selected = textModeActive,
                        onClick = {
                            textModeActive = true
                            FreehandDrawingState.setEraserActive(false)
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Text") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_mode_text_chip")
                    )
                    FilterChip(
                        selected = !textModeActive && eraserActive,
                        onClick = {
                            textModeActive = false
                            FreehandDrawingState.setEraserActive(!eraserActive)
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.AutoFixOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Eraser") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_eraser_chip")
                    )
                }

                if (textModeActive) {
                    OutlinedTextField(
                        value = pendingTextDraft,
                        onValueChange = { pendingTextDraft = it.take(80) },
                        label = { Text("Annotation text (then tap canvas to place)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("draw_text_input")
                    )
                }

                val canvasBg = colors.surfaceContainerLowest
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (textModeActive) 280.dp else 320.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(canvasBg)
                        .border(1.dp, colors.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .testTag("freehand_drawing_canvas")
                        .pointerInput(strokeColorHex, strokeWidthDp, eraserActive, textModeActive, pendingTextDraft, currentRotation) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                if (textModeActive) {
                                    val label = pendingTextDraft.trim()
                                    if (label.isNotEmpty()) {
                                        down.consume()
                                        FreehandDrawingState.addTextAnnotation(
                                            TextAnnotation(
                                                text = label,
                                                xNorm = (down.position.x / w).coerceIn(0.03f, 0.97f),
                                                yNorm = (down.position.y / h).coerceIn(0.04f, 0.96f),
                                                colorHex = strokeColorHex,
                                                isAiGenerated = false,
                                                displayRotation = currentRotation
                                            )
                                        )
                                        pendingTextDraft = ""
                                    }
                                    return@awaitEachGesture
                                }
                                val toolLabel = if (down.type == PointerType.Stylus) "stylus" else "touch"
                                activeDraftPoints.clear()
                                activeDraftPoints.add(
                                    DrawPoint(
                                        xNorm = (down.position.x / w).coerceIn(0f, 1f),
                                        yNorm = (down.position.y / h).coerceAtLeast(0f).coerceAtMost(1f),
                                        pressure = down.pressure.coerceIn(0.2f, 2.0f),
                                        toolType = toolLabel
                                    )
                                )
                                var pointerUp = false
                                while (!pointerUp) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) {
                                        pointerUp = true
                                    } else {
                                        change.consume()
                                        activeDraftPoints.add(
                                            DrawPoint(
                                                xNorm = (change.position.x / w).coerceIn(0f, 1f),
                                                yNorm = (change.position.y / h).coerceIn(0f, 1f),
                                                pressure = change.pressure.coerceIn(0.2f, 2.0f),
                                                toolType = if (change.type == PointerType.Stylus) "stylus" else "touch"
                                            )
                                        )
                                    }
                                }
                                if (activeDraftPoints.isNotEmpty()) {
                                    FreehandDrawingState.addStroke(
                                        DrawStroke(
                                            points = activeDraftPoints.toList(),
                                            colorHex = strokeColorHex,
                                            widthDp = strokeWidthDp,
                                            isEraser = eraserActive,
                                            isAiGenerated = false,
                                            displayRotation = currentRotation
                                        )
                                    )
                                }
                                activeDraftPoints.clear()
                            }
                        }
                ) {
                    val pillBgArgb = Color(0xEB0B1220).toArgb()
                    val textWhiteArgb = Color.White.toArgb()
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val drawList: (List<DrawPoint>, Color, Float) -> Unit = { pts, inkColor, wDp ->
                            if (pts.size == 1) {
                                val p = pts[0]
                                drawCircle(
                                    color = inkColor,
                                    radius = (wDp.dp.toPx() * 0.5f).coerceAtLeast(2f),
                                    center = Offset(p.xNorm * size.width, p.yNorm * size.height)
                                )
                            } else if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts[0].xNorm * size.width, pts[0].yNorm * size.height)
                                    for (i in 1 until pts.size) {
                                        lineTo(pts[i].xNorm * size.width, pts[i].yNorm * size.height)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = inkColor,
                                    style = Stroke(
                                        width = wDp.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        strokes.forEach { st ->
                            val projected = st.points.map { p ->
                                val (px, py) = FreehandDrawingState.projectPointForRotation(
                                    p.xNorm, p.yNorm, st.displayRotation, currentRotation
                                )
                                p.copy(xNorm = px, yNorm = py)
                            }
                            val ink = if (st.isEraser) canvasBg else parseHexColorOr(st.colorHex, colors.primary)
                            drawList(projected, ink, if (st.isEraser) st.widthDp * 2.2f else st.widthDp)
                        }

                        if (activeDraftPoints.isNotEmpty()) {
                            val draftInk = if (eraserActive) canvasBg else parseHexColorOr(strokeColorHex, colors.primary)
                            drawList(activeDraftPoints.toList(), draftInk, if (eraserActive) strokeWidthDp * 2.2f else strokeWidthDp)
                        }

                        if (textAnnotations.isNotEmpty()) {
                            val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                style = android.graphics.Paint.Style.FILL
                                color = pillBgArgb
                            }
                            val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                style = android.graphics.Paint.Style.STROKE
                                strokeWidth = 1.5.dp.toPx()
                            }
                            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                color = textWhiteArgb
                                isFakeBoldText = true
                            }
                            val padH = 9.dp.toPx()
                            val padV = 5.dp.toPx()
                            val corner = 9.dp.toPx()
                            val margin = 6.dp.toPx()
                            textAnnotations.forEach { ann ->
                                val (px, py) = FreehandDrawingState.projectPointForRotation(
                                    ann.xNorm, ann.yNorm, ann.displayRotation, currentRotation
                                )
                                borderPaint.color = parseHexColorOr(ann.colorHex, colors.primary).toArgb()
                                labelPaint.textSize = (12.dp.toPx() * ann.textScale.coerceIn(0.8f, 1.5f))
                                val txt = ann.text.take(80)
                                val tw = labelPaint.measureText(txt)
                                val fm = labelPaint.fontMetrics
                                val pillW = tw + padH * 2f
                                val pillH = (fm.descent - fm.ascent) + padV * 2f
                                val left = (px * size.width - pillW * 0.5f).coerceIn(margin, (size.width - pillW - margin).coerceAtLeast(margin))
                                val top = (py * size.height - pillH * 0.5f).coerceIn(margin, (size.height - pillH - margin).coerceAtLeast(margin))
                                val rect = android.graphics.RectF(left, top, left + pillW, top + pillH)
                                drawContext.canvas.nativeCanvas.drawRoundRect(rect, corner, corner, bgPaint)
                                drawContext.canvas.nativeCanvas.drawRoundRect(rect, corner, corner, borderPaint)
                                val ty = rect.centerY() - (fm.descent + fm.ascent) * 0.5f
                                drawContext.canvas.nativeCanvas.drawText(txt, left + padH, ty, labelPaint)
                            }
                        }
                    }

                    if (!hasAnyContent && activeDraftPoints.isEmpty()) {
                        Text(
                            text = if (textModeActive) {
                                "Type a note above, then tap anywhere to place it"
                            } else {
                                "Draw highlights, circles, or arrows with finger or stylus"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        INK_SWATCHES.forEach { (hex, label) ->
                            val swatchColor = parseHexColorOr(hex, colors.primary)
                            val selected = !eraserActive && strokeColorHex.equals(hex, ignoreCase = true)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) colors.primary else colors.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .semantics { contentDescription = "Ink color $label" }
                                    .clickable { FreehandDrawingState.setStrokeColor(hex) }
                                    .testTag("draw_color_${label.lowercase(Locale.US)}")
                            ) {}
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(Locale.US, "Width %.0fdp", strokeWidthDp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                    Slider(
                        value = strokeWidthDp,
                        onValueChange = { FreehandDrawingState.setStrokeWidthDp(it) },
                        valueRange = 2f..14f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("draw_width_slider")
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = false,
                        enabled = strokes.isNotEmpty(),
                        onClick = { FreehandDrawingState.clearDrawingsOnly() },
                        label = { Text("Clear ink (${strokes.size})") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_clear_ink_chip")
                    )
                    FilterChip(
                        selected = false,
                        enabled = textAnnotations.isNotEmpty(),
                        onClick = { FreehandDrawingState.clearTextAnnotationsOnly() },
                        label = { Text("Clear notes (${textAnnotations.size})") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_clear_notes_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = { FreehandDrawingState.clearPointer() },
                        label = { Text("Clear pointer") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("draw_clear_pointer_chip")
                    )
                }

                if (textAnnotations.isNotEmpty() || strokes.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("draw_individual_items_row"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        textAnnotations.takeLast(6).forEach { ann ->
                            FilterChip(
                                selected = false,
                                onClick = { FreehandDrawingState.removeTextAnnotation(ann.id) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove note ${ann.text}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Note: ${ann.text.take(14)}") },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("draw_remove_note_${ann.id}")
                            )
                        }
                        strokes.takeLast(4).forEachIndexed { idx, s ->
                            FilterChip(
                                selected = false,
                                onClick = { FreehandDrawingState.removeStroke(s.id) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove stroke ${idx + 1}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(if (s.isEraser) "Eraser" else "Stroke ${idx + 1}") },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("draw_remove_stroke_${s.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}
