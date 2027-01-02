package ai.orbitdrive.agent.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.ui.theme.MontserratDisplayFamily
import ai.orbitdrive.agent.ui.theme.SpaceMonoLabelFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen Orbit-Drive Aerospace startup launch sequence rendered with pure vector animations.
 * Mirrors the exact split-horizon orbital emblem, cursor click ripple, and telemetry sweep from `assets/logo.svg`.
 */
@Composable
fun OrbitDriveStartupOverlay(
    versionName: String,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var exiting by remember { mutableStateOf(false) }

    val splitProgress = remember { Animatable(0f) }      // 0 = split apart, 1 = locked orbit
    val cursorEntry = remember { Animatable(0f) }        // 0 = offset, 1 = landed
    val clickRipple = remember { Animatable(0f) }        // 0..1 expanding shockwave
    val wordmarkAlpha = remember { Animatable(0f) }
    val bootProgress = remember { Animatable(0f) }

    val statusText = when {
        bootProgress.value < 0.34f -> "INITIALIZING ORBITAL CORE"
        bootProgress.value < 0.68f -> "LOADING VECTOR TELEMETRY"
        bootProgress.value < 0.96f -> "CALIBRATING VOICE & MCP"
        else -> "SYSTEMS ONLINE"
    }

    LaunchedEffect(Unit) {
        launch {
            splitProgress.animateTo(1f, animationSpec = tween(720, easing = FastOutSlowInEasing))
        }
        launch {
            delay(220)
            cursorEntry.animateTo(1f, animationSpec = tween(520, easing = FastOutSlowInEasing))
            clickRipple.animateTo(1f, animationSpec = tween(680, easing = FastOutSlowInEasing))
        }
        launch {
            delay(380)
            wordmarkAlpha.animateTo(1f, animationSpec = tween(520, easing = FastOutSlowInEasing))
        }
        launch {
            bootProgress.animateTo(1f, animationSpec = tween(1900, easing = FastOutSlowInEasing))
        }
        delay(2250)
        exiting = true
        delay(420)
        onFinished()
    }

    val inf = rememberInfiniteTransition(label = "startup_orbit")
    val outerAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "outer_angle"
    )
    val accentAngle by inf.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(7200, easing = LinearEasing), RepeatMode.Restart),
        label = "accent_angle"
    )
    val beaconPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "beacon_phase"
    )
    val twinkle by inf.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "twinkle"
    )

    // Fixed deterministic starfield positions
    val stars = remember {
        listOf(
            Triple(0.12f, 0.14f, 1.5f), Triple(0.84f, 0.11f, 2.0f), Triple(0.28f, 0.22f, 1.2f),
            Triple(0.72f, 0.19f, 1.7f), Triple(0.08f, 0.42f, 1.1f), Triple(0.91f, 0.36f, 1.8f),
            Triple(0.18f, 0.68f, 1.6f), Triple(0.81f, 0.64f, 1.3f), Triple(0.35f, 0.82f, 1.9f),
            Triple(0.68f, 0.86f, 1.2f), Triple(0.51f, 0.08f, 1.5f), Triple(0.46f, 0.91f, 1.4f),
            Triple(0.24f, 0.37f, 1.0f), Triple(0.77f, 0.48f, 1.1f), Triple(0.62f, 0.28f, 1.3f),
            Triple(0.15f, 0.84f, 1.2f), Triple(0.89f, 0.79f, 1.6f), Triple(0.39f, 0.15f, 1.1f)
        )
    }

    AnimatedVisibility(
        visible = !exiting,
        exit = fadeOut(tween(380)) + scaleOut(targetScale = 1.06f, animationSpec = tween(380)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            OrbitDriveBrandColors.DeepVoid,
                            OrbitDriveBrandColors.DeepNavy,
                            OrbitDriveBrandColors.DeepVoid
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    exiting = true
                    onFinished()
                }
                .semantics { contentDescription = "Orbit-Drive launching. Tap to skip." }
                .testTag("startup_animation_overlay")
        ) {
            // Starfield + subtle nebula glow + corner telemetry grid
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Radial indigo nebula behind emblem
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.30f),
                            OrbitDriveBrandColors.NebulaGlow.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.44f),
                        radius = size.minDimension * 0.78f
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.44f),
                    radius = size.minDimension * 0.78f
                )
                // Solar orange corner aura
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.88f),
                        radius = size.minDimension * 0.65f
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.88f),
                    radius = size.minDimension * 0.65f
                )
                // Twinkling stars
                stars.forEachIndexed { idx, (fx, fy, radiusDp) ->
                    val alpha = if (idx % 2 == 0) twinkle * 0.78f else (1.25f - twinkle).coerceIn(0.18f, 0.82f)
                    drawCircle(
                        color = OrbitDriveBrandColors.IceHairline.copy(alpha = alpha),
                        radius = radiusDp.dp.toPx(),
                        center = Offset(size.width * fx, size.height * fy)
                    )
                }
                // Faint corner L-brackets
                val inset = 22.dp.toPx()
                val len = 18.dp.toPx()
                val st = 1.5.dp.toPx()
                val bc = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.45f)
                drawLine(bc, Offset(inset, inset), Offset(inset + len, inset), st)
                drawLine(bc, Offset(inset, inset), Offset(inset, inset + len), st)
                drawLine(bc, Offset(size.width - inset, inset), Offset(size.width - inset - len, inset), st)
                drawLine(bc, Offset(size.width - inset, inset), Offset(size.width - inset, inset + len), st)
                drawLine(bc, Offset(inset, size.height - inset), Offset(inset + len, size.height - inset), st)
                drawLine(bc, Offset(inset, size.height - inset), Offset(inset, size.height - inset - len), st)
                drawLine(bc, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - len, size.height - inset), st)
                drawLine(bc, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - len), st)
            }

            // Skip pill
            Surface(
                shape = CircleShape,
                color = OrbitDriveBrandColors.OrbitSurface.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(18.dp)
            ) {
                Text(
                    text = "SKIP",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = SpaceMonoLabelFamily,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.sp,
                    color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.78f),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Central Animated Split-Horizon Emblem + Wordmark + Telemetry Boot Bar
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(210.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerR = size.minDimension * 0.46f
                        val innerR = size.minDimension * 0.30f

                        // Solid deep-space disk
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    OrbitDriveBrandColors.NebulaGlow,
                                    OrbitDriveBrandColors.DeepNavy,
                                    OrbitDriveBrandColors.DeepVoid
                                ),
                                center = center,
                                radius = outerR
                            ),
                            radius = outerR,
                            center = center
                        )

                        // Gradient rim border
                        drawCircle(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    OrbitDriveBrandColors.DriveOrange,
                                    OrbitDriveBrandColors.OrbitBright,
                                    OrbitDriveBrandColors.OrbitIndigo
                                )
                            ),
                            radius = outerR,
                            center = center,
                            style = Stroke(width = 2.6.dp.toPx())
                        )

                        // Slowly rotating dashed periwinkle ring
                        rotate(degrees = outerAngle, pivot = center) {
                            drawCircle(
                                color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.38f),
                                radius = outerR * 0.90f,
                                center = center,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 16f))
                                )
                            )
                        }

                        // Counter-rotating solar orange arc dashes
                        rotate(degrees = accentAngle, pivot = center) {
                            drawArc(
                                color = OrbitDriveBrandColors.DriveOrange,
                                startAngle = 0f,
                                sweepAngle = 36f,
                                useCenter = false,
                                topLeft = Offset(center.x - outerR * 0.90f, center.y - outerR * 0.90f),
                                size = Size(outerR * 1.80f, outerR * 1.80f),
                                style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = OrbitDriveBrandColors.DrivePeach.copy(alpha = 0.72f),
                                startAngle = 180f,
                                sweepAngle = 24f,
                                useCenter = false,
                                topLeft = Offset(center.x - outerR * 0.90f, center.y - outerR * 0.90f),
                                size = Size(outerR * 1.80f, outerR * 1.80f),
                                style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }

                        // Split-horizon ring arcs sliding in from opposite sides
                        val slideOffset = (1f - splitProgress.value) * 30.dp.toPx()
                        val strokeArc = 16.dp.toPx()

                        // Top half (white -> periwinkle)
                        drawArc(
                            brush = Brush.linearGradient(
                                colors = listOf(OrbitDriveBrandColors.OrbitWhite, OrbitDriveBrandColors.OrbitPeriwinkle)
                            ),
                            startAngle = 184f,
                            sweepAngle = 172f,
                            useCenter = false,
                            topLeft = Offset(center.x - innerR - slideOffset, center.y - innerR),
                            size = Size(innerR * 2f, innerR * 2f),
                            style = Stroke(width = strokeArc, cap = StrokeCap.Butt)
                        )
                        // Bottom half (bright blue -> electric indigo)
                        drawArc(
                            brush = Brush.linearGradient(
                                colors = listOf(OrbitDriveBrandColors.OrbitBright, OrbitDriveBrandColors.OrbitIndigo)
                            ),
                            startAngle = 4f,
                            sweepAngle = 172f,
                            useCenter = false,
                            topLeft = Offset(center.x - innerR + slideOffset, center.y - innerR),
                            size = Size(innerR * 2f, innerR * 2f),
                            style = Stroke(width = strokeArc, cap = StrokeCap.Butt)
                        )

                        // Tilted elliptical beacon track + revolving glowing satellite
                        val rx = innerR * 1.38f
                        val ry = innerR * 0.42f
                        withTransform({ rotate(degrees = -22f, pivot = center) }) {
                            drawOval(
                                color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.28f),
                                topLeft = Offset(center.x - rx, center.y - ry),
                                size = Size(rx * 2f, ry * 2f),
                                style = Stroke(
                                    width = 1.4.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f))
                                )
                            )
                            val bx = center.x + rx * cos(beaconPhase)
                            val by = center.y + ry * sin(beaconPhase)
                            drawCircle(
                                color = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.30f),
                                radius = 10.dp.toPx(),
                                center = Offset(bx, by)
                            )
                            drawCircle(
                                color = OrbitDriveBrandColors.DriveOrange,
                                radius = 4.6.dp.toPx(),
                                center = Offset(bx, by)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 1.9.dp.toPx(),
                                center = Offset(bx, by)
                            )
                        }

                        // Expanding orange shockwave ripple when cursor locks in
                        if (clickRipple.value in 0.01f..0.99f) {
                            val rAlpha = (1f - clickRipple.value) * 0.85f
                            val rRadius = (12f + clickRipple.value * 58f).dp.toPx()
                            drawCircle(
                                color = OrbitDriveBrandColors.DriveOrange.copy(alpha = rAlpha),
                                radius = rRadius,
                                center = Offset(center.x - 6.dp.toPx(), center.y - 8.dp.toPx()),
                                style = Stroke(width = 2.4.dp.toPx())
                            )
                        }

                        // Solar-orange cursor arrow sweeping in
                        val cursorShift = (1f - cursorEntry.value) * 34.dp.toPx()
                        val cursorScale = (0.72f + cursorEntry.value * 0.28f)
                        val cursorLeft = center.x - 16.dp.toPx() + cursorShift
                        val cursorTop = center.y - 24.dp.toPx() + cursorShift * 0.6f
                        withTransform({
                            translate(left = cursorLeft, top = cursorTop)
                            scale(cursorScale, cursorScale, pivot = Offset.Zero)
                        }) {
                            val u = 2.6.dp.toPx()
                            val arrow = Path().apply {
                                moveTo(0f, 0f)
                                lineTo(0f, 18f * u)
                                lineTo(4.8f * u, 13.6f * u)
                                lineTo(7.8f * u, 20.4f * u)
                                lineTo(10.6f * u, 19.2f * u)
                                lineTo(7.6f * u, 12.6f * u)
                                lineTo(13.6f * u, 12.6f * u)
                                close()
                            }
                            drawPath(
                                path = arrow,
                                brush = Brush.linearGradient(
                                    colors = listOf(OrbitDriveBrandColors.DrivePeach, OrbitDriveBrandColors.DriveDeepOrange)
                                )
                            )
                            drawPath(
                                path = arrow,
                                color = Color.White,
                                style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = wordmarkAlpha.value
                        translationY = (1f - wordmarkAlpha.value) * 18f
                    }
                ) {
                    OrbitDriveWordmark(fontSize = 30.sp, letterSpacing = 3.2.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "AUTONOMOUS AI AGENT · v$versionName",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp,
                        color = OrbitDriveBrandColors.OrbitPeriwinkle.copy(alpha = 0.85f)
                    )
                }

                Spacer(modifier = Modifier.height(34.dp))

                // Boot progress rail
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .width(230.dp)
                        .alpha(0.35f + wordmarkAlpha.value * 0.65f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(bootProgress.value.coerceIn(0.04f, 1f))
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            OrbitDriveBrandColors.OrbitIndigo,
                                            OrbitDriveBrandColors.OrbitBright,
                                            OrbitDriveBrandColors.DriveOrange
                                        )
                                    )
                                )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = SpaceMonoLabelFamily,
                            fontSize = 8.5.sp,
                            letterSpacing = 0.8.sp,
                            color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.72f)
                        )
                        Text(
                            text = "${(bootProgress.value * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MontserratDisplayFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = OrbitDriveBrandColors.DrivePeach
                        )
                    }
                }
            }
        }
    }
}
