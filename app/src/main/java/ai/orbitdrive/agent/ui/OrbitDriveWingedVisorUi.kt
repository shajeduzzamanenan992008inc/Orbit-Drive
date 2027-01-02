package ai.orbitdrive.agent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.ui.theme.OrbitDrivePaletteSpec
import ai.orbitdrive.agent.voice.OrbitDriveSessionState

// ============================================================================
// 1. ORBIT-DRIVE AEROSPACE PALETTE TOKENS (synced with assets/logo & banner)
//    Note: Kept WingedVisor* symbol names for prefs & test compatibility.
// ============================================================================

object WingedVisorTokens {
    val MidnightSapphire = Color(0xFF0B1230)
    val DeepCockpit = Color(0xFF060A1A)
    val RoyalCobalt = Color(0xFF3D5AFE)
    val ElectricCobalt = Color(0xFF7C98FF)
    val FrostedSkyCyan = Color(0xFF9DB2FF)
    val SpecularIceRim = Color(0xFFD6E4FF)
    val ObsidianVisor = Color(0xFF060A1A)
    val PearlRibbon = Color(0xFFF4F7FF)

    val SolarPeach = Color(0xFFFFC27A)
    val SolarOrange = Color(0xFFFF7A1A)
    val SolarDeepOrange = Color(0xFFFF6A10)

    val LightCanvas = Color(0xFFF3F6FF)
    val LightCard = Color(0xFFFFFFFF)
    val LightElevatedChip = Color(0xFFE9EEFF)
    val LightSubtleBorder = Color(0xFFD5DEF5)
    val LightPrimaryInk = Color(0xFF09102A)
    val LightSecondaryInk = Color(0xFF425075)
    val LightMutedInk = Color(0xFF647499)

    val DarkCanvas = Color(0xFF060A1A)
    val DarkCard = Color(0xFF0D1636)
    val DarkElevatedChip = Color(0xFF152354)
    val DarkSubtleBorder = Color(0xFF243772)
    val DarkPrimaryInk = Color(0xFFF4F7FF)
    val DarkSecondaryInk = Color(0xFF9DB2FF)

    val ListeningEmerald = Color(0xFF10B981)
    val ListeningAqua = Color(0xFF34D399)
    val SpeakingSkyCyan = Color(0xFF7C98FF)
    val ThinkingIris = Color(0xFF9DB2FF)
    val ExecutingCobalt = Color(0xFF3D5AFE)
    val HumanGateAmber = Color(0xFFFF7A1A)
    val AlertCoral = Color(0xFFEF4444)
}

val WingedVisorPaletteSpec = OrbitDrivePaletteSpec(
    id = "winged_visor",
    label = "Orbit-Drive",
    swatchHex = 0xFF3D5AFE,
    glassTopRgb = Triple(15, 25, 62),
    glassMidRgb = Triple(11, 18, 48),
    glassBotRgb = Triple(6, 10, 26),
    glassRimAccentRgb = Triple(214, 228, 255),
    light = lightColorScheme(
        primary = WingedVisorTokens.RoyalCobalt,
        onPrimary = WingedVisorTokens.PearlRibbon,
        primaryContainer = Color(0xFFDFE6FF),
        onPrimaryContainer = WingedVisorTokens.MidnightSapphire,
        secondary = WingedVisorTokens.SolarDeepOrange,
        onSecondary = Color.White,
        tertiary = WingedVisorTokens.ListeningEmerald,
        background = WingedVisorTokens.LightCanvas,
        onBackground = WingedVisorTokens.LightPrimaryInk,
        surface = WingedVisorTokens.LightCard,
        onSurface = WingedVisorTokens.LightPrimaryInk,
        surfaceVariant = WingedVisorTokens.LightElevatedChip,
        onSurfaceVariant = WingedVisorTokens.LightSecondaryInk,
        outline = WingedVisorTokens.LightSubtleBorder,
        error = Color(0xFFDC2626)
    ),
    dark = darkColorScheme(
        primary = WingedVisorTokens.ElectricCobalt,
        onPrimary = WingedVisorTokens.DeepCockpit,
        primaryContainer = Color(0xFF1B2A80),
        onPrimaryContainer = WingedVisorTokens.PearlRibbon,
        secondary = WingedVisorTokens.SolarOrange,
        onSecondary = WingedVisorTokens.DeepCockpit,
        tertiary = WingedVisorTokens.ListeningAqua,
        background = WingedVisorTokens.DarkCanvas,
        onBackground = WingedVisorTokens.DarkPrimaryInk,
        surface = WingedVisorTokens.DarkCard,
        onSurface = WingedVisorTokens.DarkPrimaryInk,
        surfaceVariant = WingedVisorTokens.DarkElevatedChip,
        onSurfaceVariant = WingedVisorTokens.DarkSecondaryInk,
        outline = WingedVisorTokens.DarkSubtleBorder,
        error = Color(0xFFF87171)
    )
)

@Immutable
data class HumanApprovalUiModel(
    val toolName: String,
    val title: String,
    val recipientOrTarget: String,
    val payloadPreview: String,
    val confirmLabel: String = "Allow & Execute",
    val isDestructive: Boolean = false
)

// ============================================================================
// 2. GPU-ACCELERATED ORBIT-DRIVE SPLIT-RING & CURSOR EMBLEM
// ============================================================================

@Composable
fun WingedVisorEmblem(
    sessionState: OrbitDriveSessionState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    emblemSize: Dp = 148.dp
) {
    val infinite = rememberInfiniteTransition(label = "orbit_drive_emblem")

    val driftPhase by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_drift"
    )

    val ringPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_pulse"
    )

    val tickAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tick_rot"
    )

    val smoothAudio by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "orbit_audio"
    )

    val opticColor by animateColorAsState(
        targetValue = resolveStateAccentColor(sessionState),
        animationSpec = tween(320),
        label = "orbit_optic"
    )

    val isActiveSession = sessionState != OrbitDriveSessionState.IDLE &&
        sessionState != OrbitDriveSessionState.STOPPED

    Spacer(modifier = modifier.size(emblemSize).drawWithCache {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.46f

        val bgBrush = Brush.radialGradient(
            colors = listOf(Color(0xFF1B2A80), Color(0xFF0B1230), Color(0xFF060A1A)),
            center = Offset(cx, cy),
            radius = r
        )
        val bezelBrush = Brush.linearGradient(
            colors = listOf(OrbitDriveBrandColors.DriveOrange, OrbitDriveBrandColors.OrbitBright, OrbitDriveBrandColors.OrbitIndigo),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        )
        val topRingBrush = Brush.linearGradient(
            colors = listOf(OrbitDriveBrandColors.OrbitWhite, OrbitDriveBrandColors.OrbitPeriwinkle),
            start = Offset(cx - r * 0.5f, cy - r * 0.5f),
            end = Offset(cx + r * 0.5f, cy)
        )
        val bottomRingBrush = Brush.linearGradient(
            colors = listOf(OrbitDriveBrandColors.OrbitBright, OrbitDriveBrandColors.OrbitIndigo),
            start = Offset(cx - r * 0.5f, cy),
            end = Offset(cx + r * 0.5f, cy + r * 0.5f)
        )
        val pointerBrush = Brush.linearGradient(
            colors = listOf(OrbitDriveBrandColors.DrivePeach, OrbitDriveBrandColors.DriveDeepOrange),
            start = Offset(cx - r * 0.14f, cy - r * 0.2f),
            end = Offset(cx + r * 0.18f, cy + r * 0.22f)
        )

        val ringStrokeWidth = r * 0.19f
        val ringRadius = r * 0.48f
        val ringArcSize = Size(ringRadius * 2f, ringRadius * 2f)
        val bezelStroke = Stroke(width = (r * 0.032f).coerceAtLeast(1.5.dp.toPx()))
        val pointerStroke = Stroke(width = (r * 0.036f).coerceAtLeast(1.4.dp.toPx()), cap = StrokeCap.Round)
        val haloStroke = Stroke(width = 1.6.dp.toPx())
        val tickStroke = Stroke(width = (r * 0.042f).coerceAtLeast(1.5.dp.toPx()))

        onDrawBehind {
            drawCircle(brush = bgBrush, radius = r, center = Offset(cx, cy))
            drawCircle(brush = bezelBrush, radius = r, center = Offset(cx, cy), style = bezelStroke)

            val tickRadius = r * 0.87f
            for (i in 0 until 24) {
                val deg = tickAngle + i * 15f
                val rad = Math.toRadians(deg.toDouble())
                val cosA = kotlin.math.cos(rad).toFloat()
                val sinA = kotlin.math.sin(rad).toFloat()
                val isMajor = i % 6 == 0
                val innerR = tickRadius - (if (isMajor) r * 0.08f else r * 0.045f)
                drawLine(
                    color = if (isMajor) OrbitDriveBrandColors.DriveOrange else OrbitDriveBrandColors.IceHairline.copy(alpha = 0.34f),
                    start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                    end = Offset(cx + cosA * tickRadius, cy + sinA * tickRadius),
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            if (isActiveSession) {
                val pulseR = r * (0.48f + ringPulse * (0.34f + smoothAudio * 0.14f))
                drawCircle(
                    color = opticColor.copy(alpha = (1f - ringPulse) * 0.45f),
                    radius = pulseR,
                    center = Offset(cx, cy),
                    style = haloStroke
                )
            }

            val driftPx = driftPhase * (r * 0.04f)
            val gapPx = r * 0.035f
            drawArc(
                brush = topRingBrush,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - ringRadius - driftPx, cy - ringRadius - gapPx),
                size = ringArcSize,
                style = Stroke(width = ringStrokeWidth, cap = StrokeCap.Butt)
            )
            drawArc(
                brush = bottomRingBrush,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - ringRadius + driftPx, cy - ringRadius + gapPx),
                size = ringArcSize,
                style = Stroke(width = ringStrokeWidth, cap = StrokeCap.Butt)
            )

            val scale = r / 52f * (1f + if (isActiveSession) smoothAudio * 0.08f else 0f)
            val px = cx - 9.5f * scale
            val py = cy - 13.5f * scale
            val cursor = Path().apply {
                moveTo(px, py)
                lineTo(px, py + 24f * scale)
                lineTo(px + 6.4f * scale, py + 18.2f * scale)
                lineTo(px + 10.4f * scale, py + 27.2f * scale)
                lineTo(px + 14.2f * scale, py + 25.6f * scale)
                lineTo(px + 10.2f * scale, py + 16.8f * scale)
                lineTo(px + 18.2f * scale, py + 16.8f * scale)
                close()
            }
            drawPath(cursor, brush = pointerBrush)
            drawPath(cursor, color = Color.White, style = pointerStroke)

            val satRad = Math.toRadians((tickAngle * 3.0))
            val sx = cx + kotlin.math.cos(satRad).toFloat() * (r * 0.72f)
            val sy = cy + kotlin.math.sin(satRad).toFloat() * (r * 0.24f)
            drawCircle(
                color = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.28f),
                radius = r * 0.07f,
                center = Offset(sx, sy),
                style = tickStroke
            )
            drawCircle(
                color = OrbitDriveBrandColors.DriveOrange,
                radius = r * 0.042f,
                center = Offset(sx, sy)
            )
            drawCircle(
                color = Color.White,
                radius = r * 0.018f,
                center = Offset(sx, sy)
            )
        }
    })
}

// ============================================================================
// 3. HUMAN APPROVAL GATE CARD
// ============================================================================

@Composable
fun HumanApprovalBottomSheetContent(
    model: HumanApprovalUiModel,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = WingedVisorTokens.HumanGateAmber.copy(alpha = 0.15f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = WingedVisorTokens.HumanGateAmber,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Review action",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = WingedVisorTokens.HumanGateAmber
                        )
                    }
                }

                if (model.toolName.isNotBlank()) {
                    Text(
                        text = model.toolName,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = model.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = model.recipientOrTarget,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (model.payloadPreview.isNotBlank()) {
                        Text(
                            text = model.payloadPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = when (model.toolName) {
                    "whatsapp_message", "send_sms" -> "Say “Yes, send it” or tap below. Say “Cancel” to stop."
                    "call_contact" -> "Say “Yes, call now” or tap below. Say “Cancel” to stop."
                    else -> "Review the action, then choose below."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (model.isDestructive) WingedVisorTokens.AlertCoral else WingedVisorTokens.RoyalCobalt,
                        contentColor = Color.White
                    )
                ) {
                    Text(model.confirmLabel.ifBlank { "Allow & Execute" }, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun resolveStateAccentColor(state: OrbitDriveSessionState): Color = when (state) {
    OrbitDriveSessionState.LISTENING,
    OrbitDriveSessionState.RECOGNIZING_SPEECH -> WingedVisorTokens.ListeningAqua
    OrbitDriveSessionState.SPEAKING -> WingedVisorTokens.SpeakingSkyCyan
    OrbitDriveSessionState.PROCESSING,
    OrbitDriveSessionState.CONNECTING -> WingedVisorTokens.ThinkingIris
    OrbitDriveSessionState.EXECUTING_TASK -> WingedVisorTokens.ExecutingCobalt
    OrbitDriveSessionState.INTERRUPTED,
    OrbitDriveSessionState.PAUSED,
    OrbitDriveSessionState.RECONNECTING -> WingedVisorTokens.HumanGateAmber
    OrbitDriveSessionState.IDLE,
    OrbitDriveSessionState.STOPPED -> WingedVisorTokens.FrostedSkyCyan
}
