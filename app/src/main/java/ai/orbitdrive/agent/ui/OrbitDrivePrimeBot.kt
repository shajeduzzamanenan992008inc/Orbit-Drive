package ai.orbitdrive.agent.ui

import ai.orbitdrive.agent.R
import ai.orbitdrive.agent.service.VoiceOrbState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val ORBIT_DRIVE_PRIME_ID = "orbit_drive_prime"

internal fun isOrbitDrivePrime(id: String): Boolean =
    id.trim().lowercase() == ORBIT_DRIVE_PRIME_ID

/**
 * Ultra-premium, fully high-animated Orbit-Drive flagship robot ("Orbit drive").
 *
 * Combines pure GPU Jetpack Compose Canvas choreography with the bundled pure-vector
 * `R.drawable.ic_orbitdrive_mark` brand asset mounted on the robot's live chest reactor
 * and (on larger hero views) a floating orbital medallion crest.
 */
@Composable
fun OrbitDriveUltraPrimeRobot(
    orbState: VoiceOrbState = VoiceOrbState.IDLE,
    audioLevel: Float = 0f,
    animate: Boolean = true,
    bounceTrigger: Int = 0,
    robotSize: Dp = 220.dp,
    modifier: Modifier = Modifier
) {
    val stateSpeed = when (orbState) {
        VoiceOrbState.THINKING -> 2.15f
        VoiceOrbState.SPEAKING -> 1.75f
        VoiceOrbState.LISTENING -> 1.35f
        VoiceOrbState.IDLE -> 1.0f
    }

    val tapBounce = remember { Animatable(0f) }
    LaunchedEffect(bounceTrigger) {
        if (bounceTrigger > 0) {
            tapBounce.snapTo(1f)
            tapBounce.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val hoverY: Float
    val hoverX: Float
    val primaryOrbitDeg: Float
    val secondaryOrbitDeg: Float
    val haloSpinDeg: Float
    val wingFlap: Float
    val wavePhase: Float
    val blinkCycle: Float
    val sheenPhase: Float
    val particlePhase: Float

    if (animate) {
        val inf = rememberInfiniteTransition(label = "orbit_drive_ultra_prime")
        val rawHoverY by inf.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((2000f / stateSpeed).toInt().coerceAtLeast(850), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "prime_hover_y"
        )
        val rawHoverX by inf.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((3400f / stateSpeed).toInt().coerceAtLeast(1300), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "prime_hover_x"
        )
        val rawPrimaryOrbit by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween((4400f / stateSpeed).toInt().coerceAtLeast(1600), easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_orbit_a"
        )
        val rawSecondaryOrbit by inf.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween((6800f / stateSpeed).toInt().coerceAtLeast(2400), easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_orbit_b"
        )
        val rawHaloSpin by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween((14000f / stateSpeed).toInt().coerceAtLeast(5000), easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_halo_spin"
        )
        val rawWingFlap by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((1500f / stateSpeed).toInt().coerceAtLeast(620), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "prime_wing_flap"
        )
        val rawWave by inf.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (orbState == VoiceOrbState.SPEAKING) 380 else 1550, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "prime_wave"
        )
        val rawBlink by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_blink"
        )
        val rawSheen by inf.animateFloat(
            initialValue = -1.2f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(3200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_sheen"
        )
        val rawParticles by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prime_particles"
        )
        hoverY = rawHoverY
        hoverX = rawHoverX
        primaryOrbitDeg = rawPrimaryOrbit
        secondaryOrbitDeg = rawSecondaryOrbit
        haloSpinDeg = rawHaloSpin
        wingFlap = rawWingFlap
        wavePhase = rawWave
        blinkCycle = rawBlink
        sheenPhase = rawSheen
        particlePhase = rawParticles
    } else {
        hoverY = 0f
        hoverX = 0f
        primaryOrbitDeg = 38f
        secondaryOrbitDeg = 212f
        haloSpinDeg = 0f
        wingFlap = 0.5f
        wavePhase = 0f
        blinkCycle = 0.2f
        sheenPhase = -0.25f
        particlePhase = 0.35f
    }

    val amp = audioLevel.coerceIn(0f, 1f)
    val bounceVal = tapBounce.value
    val isBlinking = animate && blinkCycle > 0.94f && orbState != VoiceOrbState.SPEAKING

    val primaryAccent = when (orbState) {
        VoiceOrbState.LISTENING -> OrbitDriveBrandColors.VerifiedEmerald
        VoiceOrbState.THINKING -> Color(0xFF00E5FF)
        VoiceOrbState.SPEAKING -> OrbitDriveBrandColors.DriveOrange
        VoiceOrbState.IDLE -> OrbitDriveBrandColors.DriveOrange
    }
    val secondaryAccent = when (orbState) {
        VoiceOrbState.LISTENING -> Color(0xFF6EE7B7)
        VoiceOrbState.THINKING -> OrbitDriveBrandColors.OrbitBright
        VoiceOrbState.SPEAKING -> Color(0xFF00E5FF)
        VoiceOrbState.IDLE -> OrbitDriveBrandColors.OrbitBright
    }

    val showFloatingCrest = robotSize >= 110.dp
    val brandMarkPainter = painterResource(id = R.drawable.ic_orbitdrive_mark)

    Box(
        modifier = modifier
            .size(robotSize)
            .semantics { contentDescription = "Orbit drive ultra-premium branded robot" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val u = size.minDimension
            val cx = size.width * 0.5f + hoverX * u * 0.012f
            val bobY = hoverY * u * 0.026f - bounceVal * u * 0.065f
            val baseCy = size.height * 0.50f + bobY
            val radA = (primaryOrbitDeg / 180f * PI).toFloat()
            val radB = (secondaryOrbitDeg / 180f * PI).toFloat()

            // 1. Multi-stop ambient nebula aura strictly bounded inside 0.495u
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.28f + amp * 0.16f + bounceVal * 0.22f),
                        secondaryAccent.copy(alpha = 0.18f),
                        Color(0xFF1B2A80).copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(cx, baseCy - u * 0.02f),
                    radius = u * 0.495f
                ),
                radius = u * 0.495f,
                center = Offset(cx, baseCy - u * 0.02f)
            )

            // 2. Tap shockwave pulse ring
            if (bounceVal > 0.02f) {
                val shockR = u * (0.20f + (1f - bounceVal) * 0.28f)
                drawCircle(
                    color = primaryAccent.copy(alpha = bounceVal * 0.72f),
                    radius = shockR,
                    center = Offset(cx, baseCy),
                    style = Stroke(width = (u * 0.018f * bounceVal).coerceAtLeast(1.2f))
                )
            }

            // 3. Rotating aerospace telemetry halo ring & tick dial behind the robot
            drawPrimeRearTelemetryHalo(
                cx = cx,
                cy = baseCy - u * 0.05f,
                radius = u * 0.375f,
                spinDeg = haloSpinDeg,
                u = u,
                accentA = primaryAccent,
                accentB = secondaryAccent,
                pulse = wingFlap
            )

            // 4. Floor shadow + expanding concentric hover shockwave ripples
            val shadowScale = (1f - hoverY * 0.14f + bounceVal * 0.10f).coerceIn(0.75f, 1.18f)
            val floorY = size.height * 0.89f
            drawOval(
                color = Color.Black.copy(alpha = 0.40f * shadowScale),
                topLeft = Offset(cx - u * 0.20f * shadowScale, floorY),
                size = Size(u * 0.40f * shadowScale, u * 0.056f * shadowScale)
            )
            for (i in 0..1) {
                val ripple = (particlePhase + i * 0.5f) % 1f
                val rw = u * (0.14f + ripple * 0.26f)
                val rh = u * (0.024f + ripple * 0.036f)
                drawOval(
                    color = (if (i == 0) primaryAccent else secondaryAccent).copy(alpha = (1f - ripple) * 0.52f),
                    topLeft = Offset(cx - rw / 2f, floorY + u * 0.018f - rh / 2f),
                    size = Size(rw, rh),
                    style = Stroke(width = (u * 0.008f).coerceAtLeast(0.8f))
                )
            }

            // 5. Dual counter-rotating 3D orbital rings — BACK HALVES
            drawPrimeOrbitArc(cx, baseCy - u * 0.02f, u * 0.455f, u * 0.125f, -20f, false, primaryAccent, Color(0xFFFFE0B2), (u * 0.024f).coerceAtLeast(1.4f))
            drawPrimeOrbitArc(cx, baseCy - u * 0.03f, u * 0.41f, u * 0.135f, 24f, false, secondaryAccent, OrbitDriveBrandColors.OrbitIndigo, (u * 0.016f).coerceAtLeast(1.1f))
            if (sin(radA) < 0f) {
                drawPrimeSatelliteWithTrail(cx, baseCy - u * 0.02f, u * 0.455f, u * 0.125f, -20f, radA, u, primaryAccent, true)
            }
            if (sin(radB) < 0f) {
                drawPrimeSatelliteWithTrail(cx, baseCy - u * 0.03f, u * 0.41f, u * 0.135f, 24f, radB, u, secondaryAccent, false)
            }

            // 6. Floating rising holographic energy particles
            drawRisingParticles(cx, baseCy, u, particlePhase, primaryAccent, secondaryAccent)

            // 7. Layered articulated sweeping mecha wings behind torso
            val wingSpread = if (orbState == VoiceOrbState.SPEAKING || orbState == VoiceOrbState.LISTENING) 1.0f else 0.72f
            drawPrimeAeroWings(cx, baseCy + u * 0.055f, u, wingFlap, wingSpread, primaryAccent, secondaryAccent)

            // 8. Multi-layer plasma hover thruster flame
            val flameH = u * (0.105f + wingFlap * 0.032f + amp * 0.05f + bounceVal * 0.045f)
            drawPrimePlasmaThruster(cx, baseCy + u * 0.275f, u * 0.15f, flameH, primaryAccent, secondaryAccent)

            // 9. Articulated armored arms with glowing palm emitters
            drawPrimeArmoredArms(cx, baseCy + u * 0.145f, u, wavePhase, orbState, primaryAccent, secondaryAccent)

            // 10. Sculpted pearlescent Orbit-Drive torso armor & recessed chest bezel
            val torsoCy = baseCy + u * 0.145f
            drawPrimeTorsoChassis(cx, torsoCy, u, primaryAccent, secondaryAccent, amp)

            // 11. Segmented neck collar & ambient glow
            drawOval(color = Color(0xFF121D4A), topLeft = Offset(cx - u * 0.10f, baseCy - u * 0.002f), size = Size(u * 0.20f, u * 0.058f))
            drawOval(color = secondaryAccent.copy(alpha = 0.70f), topLeft = Offset(cx - u * 0.072f, baseCy + u * 0.012f), size = Size(u * 0.144f, u * 0.022f))

            // 12. Head + winged ears + holographic crown + glossy OLED visor + expressive eyes
            val headTilt = when (orbState) {
                VoiceOrbState.THINKING -> -5.5f + wavePhase * 2.5f
                VoiceOrbState.LISTENING -> 4.2f + wavePhase * 1.8f
                VoiceOrbState.SPEAKING -> wavePhase * 2.4f
                VoiceOrbState.IDLE -> wavePhase * 1.8f
            }
            val headCx = cx
            val headCy = baseCy - u * 0.165f
            withTransform({ rotate(degrees = headTilt, pivot = Offset(headCx, headCy + u * 0.105f)) }) {
                drawPrimeWingEars(headCx, headCy, u, wingFlap, primaryAccent, secondaryAccent)
                drawPrimeCrownHalo(headCx, headCy - u * 0.215f, u, haloSpinDeg, wingFlap, primaryAccent, secondaryAccent)
                drawPrimeHelmet(headCx, headCy, u, primaryAccent, secondaryAccent)
                drawPrimeVisorWithSheen(headCx, headCy + u * 0.012f, u, secondaryAccent, sheenPhase)
                drawPrimeEyesAndMouth(
                    headCx = headCx,
                    faceCy = headCy + u * 0.012f,
                    u = u,
                    primaryAccent = primaryAccent,
                    secondaryAccent = secondaryAccent,
                    orbState = orbState,
                    audioLevel = amp,
                    blinking = isBlinking,
                    glanceX = if (orbState == VoiceOrbState.THINKING) wavePhase * 0.8f else hoverX * 0.45f,
                    wavePhase = wavePhase
                )
            }

            // 13. Dual counter-rotating 3D orbital rings — FRONT HALVES
            drawPrimeOrbitArc(cx, baseCy - u * 0.02f, u * 0.455f, u * 0.125f, -20f, true, primaryAccent, Color(0xFFFFE0B2), (u * 0.024f).coerceAtLeast(1.4f))
            drawPrimeOrbitArc(cx, baseCy - u * 0.03f, u * 0.41f, u * 0.135f, 24f, true, secondaryAccent, OrbitDriveBrandColors.OrbitIndigo, (u * 0.016f).coerceAtLeast(1.1f))
            if (sin(radA) >= 0f) {
                drawPrimeSatelliteWithTrail(cx, baseCy - u * 0.02f, u * 0.455f, u * 0.125f, -20f, radA, u, primaryAccent, true)
            }
            if (sin(radB) >= 0f) {
                drawPrimeSatelliteWithTrail(cx, baseCy - u * 0.03f, u * 0.41f, u * 0.135f, 24f, radB, u, secondaryAccent, false)
            }
        }

        // Bundled pure-vector brand asset (`ic_orbitdrive_mark.xml`) mounted RIGHT on the robot's chest reactor!
        val chestAssetSize = robotSize * 0.132f
        val chestOffsetY = robotSize * (0.158f + hoverY * 0.026f - bounceVal * 0.065f)
        val chestOffsetX = robotSize * (hoverX * 0.012f)
        Image(
            painter = brandMarkPainter,
            contentDescription = null,
            modifier = Modifier
                .size(chestAssetSize)
                .offset {
                    IntOffset(
                        x = chestOffsetX.roundToPx(),
                        y = chestOffsetY.roundToPx()
                    )
                }
                .clip(CircleShape)
                .graphicsLayer {
                    val s = 1f + wingFlap * 0.06f + amp * 0.10f + bounceVal * 0.12f
                    scaleX = s
                    scaleY = s
                    rotationZ = if (orbState == VoiceOrbState.THINKING) haloSpinDeg * 0.5f else 0f
                }
        )

        // Floating miniature Orbit-Drive orbital medallion crest on large hero displays
        if (showFloatingCrest) {
            val crestSize = robotSize * 0.11f
            val crestAngle = (haloSpinDeg * 0.6f + 318f) * PI.toFloat() / 180f
            val crestX = robotSize * (0.37f * cos(crestAngle) + hoverX * 0.012f)
            val crestY = robotSize * (0.34f * sin(crestAngle) - 0.06f + hoverY * 0.02f)
            Image(
                painter = brandMarkPainter,
                contentDescription = null,
                modifier = Modifier
                    .size(crestSize)
                    .offset {
                        IntOffset(x = crestX.roundToPx(), y = crestY.roundToPx())
                    }
                    .clip(CircleShape)
                    .graphicsLayer {
                        alpha = 0.86f
                        val s = 0.94f + wingFlap * 0.08f
                        scaleX = s
                        scaleY = s
                        rotationZ = -haloSpinDeg * 0.35f
                    }
            )
        }
    }
}

private fun DrawScope.drawPrimeRearTelemetryHalo(
    cx: Float,
    cy: Float,
    radius: Float,
    spinDeg: Float,
    u: Float,
    accentA: Color,
    accentB: Color,
    pulse: Float
) {
    // Soft rotating dashed compass track
    rotate(spinDeg * 0.45f, Offset(cx, cy)) {
        drawCircle(
            color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.24f),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(
                width = (u * 0.008f).coerceAtLeast(0.8f),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(u * 0.018f, u * 0.026f))
            )
        )
    }
    // Counter-rotating sweeping gradient arc segments
    rotate(-spinDeg * 0.85f, Offset(cx, cy)) {
        drawArc(
            color = accentA.copy(alpha = 0.42f + pulse * 0.22f),
            startAngle = -30f, sweepAngle = 62f, useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = (u * 0.014f).coerceAtLeast(1f), cap = StrokeCap.Round)
        )
        drawArc(
            color = accentB.copy(alpha = 0.42f + pulse * 0.20f),
            startAngle = 150f, sweepAngle = 54f, useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = (u * 0.014f).coerceAtLeast(1f), cap = StrokeCap.Round)
        )
    }
    // Crisp 12-tick orbital reticle
    for (i in 0 until 12) {
        val deg = spinDeg * 0.2f + i * 30f
        val rad = deg * PI.toFloat() / 180f
        val isMajor = i % 3 == 0
        val rIn = radius + u * 0.012f
        val rOut = rIn + u * (if (isMajor) 0.032f else 0.016f)
        drawLine(
            color = if (isMajor) accentA.copy(alpha = 0.72f) else OrbitDriveBrandColors.IceHairline.copy(alpha = 0.26f),
            start = Offset(cx + cos(rad) * rIn, cy + sin(rad) * rIn),
            end = Offset(cx + cos(rad) * rOut, cy + sin(rad) * rOut),
            strokeWidth = (u * (if (isMajor) 0.011f else 0.006f)).coerceAtLeast(0.8f),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawPrimeAeroWings(
    cx: Float,
    cy: Float,
    u: Float,
    flap: Float,
    spread: Float,
    accentA: Color,
    accentB: Color
) {
    for (side in listOf(-1f, 1f)) {
        val flapDeg = side * (8f + flap * 10f * spread)
        withTransform({ rotate(degrees = flapDeg, pivot = Offset(cx + side * u * 0.14f, cy + u * 0.06f)) }) {
            // Outer energy feather blade
            val energyWing = Path().apply {
                moveTo(cx + side * u * 0.15f, cy + u * 0.04f)
                lineTo(cx + side * u * 0.37f, cy - u * 0.09f)
                lineTo(cx + side * u * 0.33f, cy + u * 0.06f)
                lineTo(cx + side * u * 0.20f, cy + u * 0.13f)
                close()
            }
            drawPath(
                path = energyWing,
                brush = Brush.linearGradient(
                    colors = listOf(accentB.copy(alpha = 0.88f), accentA.copy(alpha = 0.82f))
                )
            )
            // Inner dark-armored primary wing
            val armorWing = Path().apply {
                moveTo(cx + side * u * 0.14f, cy + u * 0.06f)
                lineTo(cx + side * u * 0.31f, cy - u * 0.02f)
                lineTo(cx + side * u * 0.28f, cy + u * 0.10f)
                lineTo(cx + side * u * 0.16f, cy + u * 0.16f)
                close()
            }
            drawPath(
                path = armorWing,
                brush = Brush.linearGradient(colors = listOf(Color(0xFF1A2963), Color(0xFF0A1230)))
            )
            drawPath(
                path = armorWing,
                color = Color.White.copy(alpha = 0.55f),
                style = Stroke(width = (u * 0.009f).coerceAtLeast(0.8f), join = StrokeJoin.Round)
            )
            drawCircle(
                color = accentA,
                radius = (u * 0.015f).coerceAtLeast(1.2f),
                center = Offset(cx + side * u * 0.355f, cy - u * 0.078f)
            )
        }
    }
}

private fun DrawScope.drawPrimePlasmaThruster(
    cx: Float,
    topY: Float,
    width: Float,
    height: Float,
    accentA: Color,
    accentB: Color
) {
    // Outer indigo-orange plasma cone
    val outer = Path().apply {
        moveTo(cx - width * 0.55f, topY)
        quadraticTo(cx, topY + height * 1.65f, cx + width * 0.55f, topY)
        close()
    }
    drawPath(
        outer,
        Brush.verticalGradient(
            colors = listOf(accentA.copy(alpha = 0.90f), accentB.copy(alpha = 0.55f), Color.Transparent),
            startY = topY,
            endY = topY + height * 1.45f
        )
    )
    // Inner white-hot jet core
    val inner = Path().apply {
        moveTo(cx - width * 0.26f, topY)
        quadraticTo(cx, topY + height * 1.05f, cx + width * 0.26f, topY)
        close()
    }
    drawPath(
        inner,
        Brush.verticalGradient(
            colors = listOf(Color.White, accentA.copy(alpha = 0.85f), Color.Transparent),
            startY = topY,
            endY = topY + height * 0.95f
        )
    )
    drawOval(
        color = accentA.copy(alpha = 0.55f),
        topLeft = Offset(cx - width * 0.72f, topY - height * 0.14f),
        size = Size(width * 1.44f, height * 0.28f)
    )
}

private fun DrawScope.drawPrimeArmoredArms(
    cx: Float,
    torsoCy: Float,
    u: Float,
    wavePhase: Float,
    orbState: VoiceOrbState,
    accentA: Color,
    accentB: Color
) {
    val armW = u * 0.072f
    val armH = u * 0.155f
    val spreadX = u * 0.195f
    val lift = when (orbState) {
        VoiceOrbState.SPEAKING -> -u * 0.036f
        VoiceOrbState.LISTENING -> -u * 0.022f
        else -> 0f
    }

    for (side in listOf(-1f, 1f)) {
        val ax = cx + side * spreadX
        val isWavingArm = side > 0f && orbState == VoiceOrbState.SPEAKING
        val ay = torsoCy + lift + (if (isWavingArm) wavePhase * u * 0.026f else -wavePhase * u * 0.012f)
        val rotDeg = side * (if (isWavingArm) -30f + wavePhase * 20f else -14f + wavePhase * 6f)

        withTransform({ rotate(degrees = rotDeg, pivot = Offset(ax, ay - armH * 0.35f)) }) {
            // Glowing shoulder pauldron node
            drawCircle(accentB.copy(alpha = 0.40f), radius = armW * 0.56f, center = Offset(ax, ay - armH * 0.36f))
            drawCircle(accentA, radius = armW * 0.30f, center = Offset(ax, ay - armH * 0.36f))
            // Ceramic-titanium forearm gauntlet
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White, Color(0xFFD5E1FF), Color(0xFF8AA2EC))),
                topLeft = Offset(ax - armW / 2f, ay - armH * 0.35f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
            )
            // Dark armor cuff + solar-orange ring
            drawLine(
                color = Color(0xFF152354),
                start = Offset(ax - armW * 0.42f, ay + armH * 0.24f),
                end = Offset(ax + armW * 0.42f, ay + armH * 0.24f),
                strokeWidth = (u * 0.018f).coerceAtLeast(1.3f)
            )
            drawLine(
                color = accentA,
                start = Offset(ax - armW * 0.36f, ay + armH * 0.34f),
                end = Offset(ax + armW * 0.36f, ay + armH * 0.34f),
                strokeWidth = (u * 0.010f).coerceAtLeast(0.8f)
            )
            drawRoundRect(
                color = Color(0xFF17255C).copy(alpha = 0.78f),
                topLeft = Offset(ax - armW / 2f, ay - armH * 0.35f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f),
                style = Stroke(width = (u * 0.010f).coerceAtLeast(0.8f))
            )
        }
    }
}

private fun DrawScope.drawPrimeTorsoChassis(
    cx: Float,
    torsoCy: Float,
    u: Float,
    accentA: Color,
    accentB: Color,
    amp: Float
) {
    val hw = u * 0.156f
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                left = cx - hw,
                top = torsoCy - u * 0.122f,
                right = cx + hw,
                bottom = torsoCy + u * 0.138f,
                topLeftCornerRadius = CornerRadius(u * 0.095f, u * 0.095f),
                topRightCornerRadius = CornerRadius(u * 0.095f, u * 0.095f),
                bottomLeftCornerRadius = CornerRadius(u * 0.125f, u * 0.125f),
                bottomRightCornerRadius = CornerRadius(u * 0.125f, u * 0.125f)
            )
        )
    }
    drawPath(
        path,
        Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFE7EEFF), Color(0xFF93ABF0)),
            start = Offset(cx - hw, torsoCy - u * 0.12f),
            end = Offset(cx + hw, torsoCy + u * 0.14f)
        )
    )
    drawPath(
        path,
        Color(0xFF162458).copy(alpha = 0.85f),
        style = Stroke(width = (u * 0.014f).coerceAtLeast(1.1f), join = StrokeJoin.Round)
    )

    // Deep-indigo armored collar yoke + orange trim lines
    drawArc(
        color = Color(0xFF162458),
        startAngle = 14f, sweepAngle = 152f, useCenter = false,
        topLeft = Offset(cx - u * 0.136f, torsoCy - u * 0.14f),
        size = Size(u * 0.272f, u * 0.10f),
        style = Stroke(width = (u * 0.028f).coerceAtLeast(1.8f), cap = StrokeCap.Round)
    )
    drawArc(
        color = accentA,
        startAngle = 24f, sweepAngle = 132f, useCenter = false,
        topLeft = Offset(cx - u * 0.128f, torsoCy - u * 0.132f),
        size = Size(u * 0.256f, u * 0.090f),
        style = Stroke(width = (u * 0.008f).coerceAtLeast(0.7f), cap = StrokeCap.Round)
    )

    // Specular armor shine
    drawArc(
        color = Color.White.copy(alpha = 0.65f),
        startAngle = 195f, sweepAngle = 62f, useCenter = false,
        topLeft = Offset(cx - u * 0.132f, torsoCy - u * 0.10f),
        size = Size(u * 0.16f, u * 0.16f),
        style = Stroke(width = (u * 0.015f).coerceAtLeast(1f), cap = StrokeCap.Round)
    )

    // Glowing recessed reactor socket where `R.drawable.ic_orbitdrive_mark` mounts!
    val coreCy = torsoCy + u * 0.013f
    val bezelR = u * (0.084f + amp * 0.008f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accentA.copy(alpha = 0.45f), accentB.copy(alpha = 0.18f), Color.Transparent),
            center = Offset(cx, coreCy),
            radius = bezelR * 1.45f
        ),
        radius = bezelR * 1.45f,
        center = Offset(cx, coreCy)
    )
    drawCircle(color = Color(0xFF060A1A), radius = bezelR, center = Offset(cx, coreCy))
    drawCircle(
        brush = Brush.linearGradient(colors = listOf(accentA, accentB)),
        radius = bezelR,
        center = Offset(cx, coreCy),
        style = Stroke(width = (u * 0.012f).coerceAtLeast(0.9f))
    )
}

private fun DrawScope.drawPrimeWingEars(
    headCx: Float,
    headCy: Float,
    u: Float,
    flap: Float,
    accentA: Color,
    accentB: Color
) {
    for (side in listOf(-1f, 1f)) {
        val rot = side * (flap * 4.5f)
        withTransform({ rotate(degrees = rot, pivot = Offset(headCx + side * u * 0.19f, headCy)) }) {
            // Swept-back titanium wing ear fin
            val fin = Path().apply {
                moveTo(headCx + side * u * 0.185f, headCy - u * 0.045f)
                lineTo(headCx + side * u * 0.355f, headCy - u * 0.195f)
                lineTo(headCx + side * u * 0.31f, headCy + u * 0.045f)
                lineTo(headCx + side * u * 0.195f, headCy + u * 0.075f)
                close()
            }
            drawPath(
                fin,
                Brush.linearGradient(colors = listOf(Color(0xFF1A2A66), accentB.copy(alpha = 0.85f)))
            )
            drawPath(
                fin,
                accentA,
                style = Stroke(width = (u * 0.012f).coerceAtLeast(1f), join = StrokeJoin.Round)
            )
            // Glowing ear tip beacon
            drawCircle(accentA.copy(alpha = 0.42f), radius = (u * 0.030f).coerceAtLeast(2f), center = Offset(headCx + side * u * 0.34f, headCy - u * 0.175f))
            drawCircle(Color.White, radius = (u * 0.012f).coerceAtLeast(0.9f), center = Offset(headCx + side * u * 0.34f, headCy - u * 0.175f))
        }
    }
}

private fun DrawScope.drawPrimeCrownHalo(
    headCx: Float,
    haloY: Float,
    u: Float,
    spinDeg: Float,
    pulse: Float,
    accentA: Color,
    accentB: Color
) {
    // Floating tilted holographic halo ring above helmet
    val y = haloY - u * 0.032f + pulse * u * 0.010f
    drawOval(
        brush = Brush.linearGradient(listOf(accentA, Color.White, accentB)),
        topLeft = Offset(headCx - u * 0.165f, y - u * 0.032f),
        size = Size(u * 0.33f, u * 0.064f),
        style = Stroke(width = (u * 0.014f).coerceAtLeast(1f))
    )
    // Orbiting mini jewel on halo
    val rad = (spinDeg * 1.4f / 180f * PI).toFloat()
    val jx = headCx + u * 0.165f * cos(rad)
    val jy = y + u * 0.032f * sin(rad)
    drawCircle(accentA, radius = (u * 0.018f).coerceAtLeast(1.3f), center = Offset(jx, jy))
    drawCircle(Color.White, radius = (u * 0.008f).coerceAtLeast(0.7f), center = Offset(jx, jy))
}

private fun DrawScope.drawPrimeHelmet(
    headCx: Float,
    headCy: Float,
    u: Float,
    accentA: Color,
    accentB: Color
) {
    val hw = u * 0.222f
    val hh = u * 0.180f
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFEDF2FF), Color(0xFF9DB2FF)),
            start = Offset(headCx - hw * 0.8f, headCy - hh),
            end = Offset(headCx + hw * 0.8f, headCy + hh)
        ),
        topLeft = Offset(headCx - hw, headCy - hh),
        size = Size(hw * 2f, hh * 2f),
        cornerRadius = CornerRadius(hh * 0.88f, hh * 0.88f)
    )
    // Dual-tone rim border (orange -> indigo)
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(accentA.copy(alpha = 0.85f), Color(0xFF1A285C), accentB.copy(alpha = 0.85f))
        ),
        topLeft = Offset(headCx - hw, headCy - hh),
        size = Size(hw * 2f, hh * 2f),
        cornerRadius = CornerRadius(hh * 0.88f, hh * 0.88f),
        style = Stroke(width = (u * 0.016f).coerceAtLeast(1.2f))
    )
    // Top-left ceramic shine
    drawOval(
        color = Color.White.copy(alpha = 0.72f),
        topLeft = Offset(headCx - hw * 0.64f, headCy - hh * 0.84f),
        size = Size(hw * 0.60f, hh * 0.22f)
    )
    // Forehead Orbit-Drive diamond chevron crest
    val topY = headCy - hh * 0.94f
    val crest = Path().apply {
        moveTo(headCx, topY + u * 0.004f)
        lineTo(headCx + u * 0.044f, topY + u * 0.048f)
        lineTo(headCx, topY + u * 0.032f)
        lineTo(headCx - u * 0.044f, topY + u * 0.048f)
        close()
    }
    drawPath(crest, Brush.linearGradient(listOf(Color.White, accentA)))
}

private fun DrawScope.drawPrimeVisorWithSheen(
    headCx: Float,
    headCy: Float,
    u: Float,
    accent: Color,
    sheenPhase: Float
) {
    val vw = u * 0.178f
    val vh = u * 0.126f
    val rr = RoundRect(
        left = headCx - vw,
        top = headCy - vh,
        right = headCx + vw,
        bottom = headCy + vh,
        cornerRadius = CornerRadius(vh * 0.62f, vh * 0.62f)
    )
    val visorPath = Path().apply { addRoundRect(rr) }
    drawPath(visorPath, Brush.verticalGradient(listOf(Color(0xFF050817), Color(0xFF0E1738))))

    // Animated diagonal glass sheen sweeping smoothly across the visor
    clipPath(visorPath) {
        val sx = headCx + sheenPhase * vw * 1.45f
        val sheen = Path().apply {
            moveTo(sx - vw * 0.28f, headCy - vh * 1.2f)
            lineTo(sx - vw * 0.02f, headCy - vh * 1.2f)
            lineTo(sx - vw * 0.36f, headCy + vh * 1.2f)
            lineTo(sx - vw * 0.62f, headCy + vh * 1.2f)
            close()
        }
        drawPath(sheen, Color.White.copy(alpha = 0.17f))
    }

    drawPath(
        visorPath,
        accent.copy(alpha = 0.68f),
        style = Stroke(width = (u * 0.012f).coerceAtLeast(0.9f))
    )
}

private fun DrawScope.drawPrimeEyesAndMouth(
    headCx: Float,
    faceCy: Float,
    u: Float,
    primaryAccent: Color,
    secondaryAccent: Color,
    orbState: VoiceOrbState,
    audioLevel: Float,
    blinking: Boolean,
    glanceX: Float,
    wavePhase: Float
) {
    val eyeOffX = u * 0.074f
    val eyeY = faceCy - u * 0.012f
    val shiftX = glanceX * u * 0.018f
    val eyeColor = when (orbState) {
        VoiceOrbState.LISTENING -> OrbitDriveBrandColors.VerifiedEmerald
        VoiceOrbState.THINKING -> Color(0xFF00E5FF)
        VoiceOrbState.SPEAKING -> Color(0xFF8BE9FD)
        VoiceOrbState.IDLE -> Color(0xFF7CE8FF)
    }

    if (blinking) {
        for (side in listOf(-1f, 1f)) {
            val ex = headCx + side * eyeOffX + shiftX
            drawLine(eyeColor, Offset(ex - u * 0.036f, eyeY), Offset(ex + u * 0.036f, eyeY), (u * 0.020f).coerceAtLeast(1.5f), StrokeCap.Round)
        }
    } else {
        for (side in listOf(-1f, 1f)) {
            val ex = headCx + side * eyeOffX + shiftX
            val ew = u * 0.062f
            val eh = u * (if (orbState == VoiceOrbState.LISTENING) 0.092f else 0.078f)
            // Outer glow
            drawRoundRect(
                color = eyeColor.copy(alpha = 0.32f),
                topLeft = Offset(ex - ew * 0.72f, eyeY - eh * 0.66f),
                size = Size(ew * 1.44f, eh * 1.32f),
                cornerRadius = CornerRadius(ew, ew)
            )
            // Main glowing eye pill
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White, eyeColor, secondaryAccent)),
                topLeft = Offset(ex - ew / 2f, eyeY - eh / 2f),
                size = Size(ew, eh),
                cornerRadius = CornerRadius(ew * 0.5f, ew * 0.5f)
            )
            // Dual sparkling highlights
            drawCircle(Color.White, radius = ew * 0.24f, center = Offset(ex - ew * 0.14f, eyeY - eh * 0.20f))
            drawCircle(Color.White.copy(alpha = 0.75f), radius = ew * 0.11f, center = Offset(ex + ew * 0.16f, eyeY + eh * 0.20f))
        }
    }

    // Cheek blush LEDs
    for (side in listOf(-1f, 1f)) {
        drawOval(
            color = primaryAccent.copy(alpha = 0.34f),
            topLeft = Offset(headCx + side * u * 0.115f - u * 0.020f + shiftX * 0.5f, faceCy + u * 0.036f),
            size = Size(u * 0.040f, u * 0.018f)
        )
    }

    // Expressive mouth / live audio equalizer bars
    val mouthY = faceCy + u * 0.060f
    if (orbState == VoiceOrbState.SPEAKING || audioLevel > 0.08f) {
        val barSpacing = u * 0.024f
        for (i in 0 until 7) {
            val bx = headCx + (i - 3) * barSpacing
            val bh = u * (0.010f + (0.034f + audioLevel * 0.028f) * abs(sin((wavePhase + 1f) * 2.8f + i * 0.75f)))
            drawLine(
                color = if (i % 2 == 0) primaryAccent else eyeColor,
                start = Offset(bx, mouthY - bh / 2f),
                end = Offset(bx, mouthY + bh / 2f),
                strokeWidth = (u * 0.012f).coerceAtLeast(1f),
                cap = StrokeCap.Round
            )
        }
    } else {
        drawArc(
            color = eyeColor.copy(alpha = 0.90f),
            startAngle = 16f, sweepAngle = 148f, useCenter = false,
            topLeft = Offset(headCx - u * 0.048f + shiftX * 0.4f, mouthY - u * 0.034f),
            size = Size(u * 0.096f, u * 0.048f),
            style = Stroke(width = (u * 0.015f).coerceAtLeast(1.1f), cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawPrimeOrbitArc(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    tiltDeg: Float,
    isFront: Boolean,
    colorA: Color,
    colorB: Color,
    strokeW: Float
) {
    withTransform({ rotate(degrees = tiltDeg, pivot = Offset(cx, cy)) }) {
        drawArc(
            brush = Brush.linearGradient(
                colors = if (isFront) listOf(colorA, Color.White.copy(alpha = 0.9f), colorB)
                else listOf(colorB.copy(alpha = 0.44f), colorA.copy(alpha = 0.30f)),
                start = Offset(cx - rx, cy),
                end = Offset(cx + rx, cy)
            ),
            startAngle = if (isFront) 6f else 186f,
            sweepAngle = 168f,
            useCenter = false,
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawPrimeSatelliteWithTrail(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    tiltDeg: Float,
    phaseRad: Float,
    u: Float,
    color: Color,
    large: Boolean
) {
    withTransform({ rotate(degrees = tiltDeg, pivot = Offset(cx, cy)) }) {
        // Comet trail dots
        for (i in 1..4) {
            val t = phaseRad - i * 0.14f
            val tx = cx + rx * cos(t)
            val ty = cy + ry * sin(t)
            val alpha = (0.55f - i * 0.12f).coerceAtLeast(0.08f)
            val r = (u * (if (large) 0.022f else 0.015f) * (1f - i * 0.16f)).coerceAtLeast(1f)
            drawCircle(color.copy(alpha = alpha), radius = r, center = Offset(tx, ty))
        }
        val sx = cx + rx * cos(phaseRad)
        val sy = cy + ry * sin(phaseRad)
        drawCircle(color.copy(alpha = 0.40f), radius = (u * (if (large) 0.055f else 0.042f)).coerceAtLeast(3f), center = Offset(sx, sy))
        drawCircle(color, radius = (u * (if (large) 0.026f else 0.020f)).coerceAtLeast(1.8f), center = Offset(sx, sy))
        drawCircle(Color.White, radius = (u * 0.011f).coerceAtLeast(0.9f), center = Offset(sx, sy))
    }
}

private fun DrawScope.drawRisingParticles(
    cx: Float,
    baseCy: Float,
    u: Float,
    phase: Float,
    accentA: Color,
    accentB: Color
) {
    val seeds = listOf(-0.34f, -0.22f, -0.10f, 0.08f, 0.19f, 0.30f, -0.28f, 0.25f)
    seeds.forEachIndexed { idx, xSeed ->
        val p = (phase + idx * 0.137f) % 1f
        val px = cx + xSeed * u + sin((p * 2f * PI + idx).toDouble()).toFloat() * u * 0.022f
        val py = baseCy + u * 0.32f - p * u * 0.66f
        val alpha = sin(p * PI).toFloat() * 0.78f
        val r = (u * (if (idx % 3 == 0) 0.013f else 0.009f)).coerceAtLeast(0.8f)
        drawCircle(
            color = if (idx % 2 == 0) accentA.copy(alpha = alpha) else accentB.copy(alpha = alpha),
            radius = r,
            center = Offset(px, py)
        )
    }
}
