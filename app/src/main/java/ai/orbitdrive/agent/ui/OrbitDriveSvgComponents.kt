package ai.orbitdrive.agent.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.ui.theme.MontserratDisplayFamily
import ai.orbitdrive.agent.ui.theme.SpaceMonoLabelFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Jetpack Compose GPU-accelerated animated vector renderer for all Orbit-Drive SVG artwork.
 *
 * Replaces Chromium WebView instances to completely eliminate WebView renderer process crashes
 * (`aw_browser_terminator.cc`) and `variations_seed_loader.cc` errors while running at 120fps
 * with crisp resolution-independent vectors (zero PNG/JPG raster images).
 */
@Composable
fun AnimatedSvgAssetView(
    assetPath: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    transparentBackground: Boolean = true,
    cropFill: Boolean = false
) {
    val clean = assetPath.trim().lowercase()
    val containerModifier = modifier
        .semantics { this.contentDescription = contentDescription }
        .then(if (transparentBackground) Modifier else Modifier.background(OrbitDriveBrandColors.DeepVoid))

    Box(modifier = containerModifier, contentAlignment = Alignment.Center) {
        when {
            clean.contains("banner") -> AnimatedBannerVector(Modifier.fillMaxSize())
            clean.contains("orbit-map") -> AnimatedOrbitMapVector(Modifier.fillMaxSize())
            clean.contains("agent-demo") -> AnimatedAgentDemoVector(Modifier.fillMaxSize())
            clean.contains("architecture") -> AnimatedArchitectureVector(Modifier.fillMaxSize())
            clean.contains("features") -> AnimatedFeaturesVector(Modifier.fillMaxSize())
            clean.contains("divider-pulse") -> OrbitDrivePulseDividerCanvas(Modifier.fillMaxSize())
            clean.contains("typing") -> OrbitDriveTypingVectorCanvas(Modifier.fillMaxSize())
            clean.contains("badges") -> OrbitDriveBadgesVectorRow(Modifier.fillMaxSize())
            clean.contains("footer") -> OrbitDriveFooterVector(Modifier.fillMaxSize())
            else -> AnimatedBannerVector(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun AnimatedBannerVector(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "banner_vec")
    val orbitAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "banner_orbit"
    )
    val scanY by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "banner_scan"
    )
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "banner_pulse"
    )
    val stars = remember {
        listOf(
            Triple(0.08f, 0.20f, 1.3f), Triple(0.16f, 0.72f, 1.1f), Triple(0.27f, 0.14f, 1.6f),
            Triple(0.38f, 0.80f, 1.0f), Triple(0.62f, 0.18f, 1.4f), Triple(0.75f, 0.68f, 1.2f),
            Triple(0.84f, 0.24f, 1.7f), Triple(0.92f, 0.78f, 1.2f), Triple(0.49f, 0.10f, 1.1f),
            Triple(0.95f, 0.42f, 1.0f), Triple(0.04f, 0.50f, 1.2f), Triple(0.68f, 0.88f, 1.1f)
        )
    }

    Box(modifier = modifier.background(OrbitDriveBrandColors.DeepVoid)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Deep space nebula backdrop
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(OrbitDriveBrandColors.DeepVoid, OrbitDriveBrandColors.DeepNavy)
                )
            )
            // Center indigo aura
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.34f + pulse * 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = size.width * 0.48f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.5f),
                radius = size.width * 0.48f
            )
            // Bottom-right solar orange glow
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.24f + (1f - pulse) * 0.08f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.95f),
                    radius = size.width * 0.36f
                ),
                center = Offset(size.width * 0.92f, size.height * 0.95f),
                radius = size.width * 0.36f
            )
            // Twinkling stars
            stars.forEachIndexed { idx, (fx, fy, rDp) ->
                val a = if (idx % 2 == 0) 0.25f + pulse * 0.65f else 0.90f - pulse * 0.55f
                drawCircle(
                    color = OrbitDriveBrandColors.IceHairline.copy(alpha = a.coerceIn(0.18f, 0.95f)),
                    radius = rDp.dp.toPx(),
                    center = Offset(size.width * fx, size.height * fy)
                )
            }
            // Subtle telemetry scanline sweep
            val sy = size.height * scanY
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, OrbitDriveBrandColors.IceHairline.copy(alpha = 0.10f), Color.Transparent),
                    startY = sy - 18.dp.toPx(),
                    endY = sy + 18.dp.toPx()
                ),
                topLeft = Offset(0f, sy - 18.dp.toPx()),
                size = Size(size.width, 36.dp.toPx())
            )
            // Revolving mini orbital crest on the right
            val emblemCenter = Offset(size.width * 0.80f, size.height * 0.50f)
            val r = size.height * 0.32f
            rotate(degrees = orbitAngle, pivot = emblemCenter) {
                drawCircle(
                    color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.32f),
                    radius = r * 1.15f,
                    center = emblemCenter,
                    style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 11f)))
                )
                drawArc(
                    color = OrbitDriveBrandColors.DriveOrange,
                    startAngle = 0f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(emblemCenter.x - r * 1.15f, emblemCenter.y - r * 1.15f),
                    size = Size(r * 2.30f, r * 2.30f),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            drawArc(
                brush = Brush.linearGradient(listOf(OrbitDriveBrandColors.OrbitWhite, OrbitDriveBrandColors.OrbitPeriwinkle)),
                startAngle = 186f,
                sweepAngle = 168f,
                useCenter = false,
                topLeft = Offset(emblemCenter.x - r * 0.72f, emblemCenter.y - r * 0.72f),
                size = Size(r * 1.44f, r * 1.44f),
                style = Stroke(width = 7.dp.toPx())
            )
            drawArc(
                brush = Brush.linearGradient(listOf(OrbitDriveBrandColors.OrbitBright, OrbitDriveBrandColors.OrbitIndigo)),
                startAngle = 6f,
                sweepAngle = 168f,
                useCenter = false,
                topLeft = Offset(emblemCenter.x - r * 0.72f, emblemCenter.y - r * 0.72f),
                size = Size(r * 1.44f, r * 1.44f),
                style = Stroke(width = 7.dp.toPx())
            )
            val u = (r * 0.042f).coerceAtLeast(1.2f)
            val arrow = Path().apply {
                moveTo(emblemCenter.x - 4f * u, emblemCenter.y - 7f * u)
                lineTo(emblemCenter.x - 4f * u, emblemCenter.y + 11f * u)
                lineTo(emblemCenter.x + 0.8f * u, emblemCenter.y + 6.6f * u)
                lineTo(emblemCenter.x + 3.8f * u, emblemCenter.y + 13.4f * u)
                lineTo(emblemCenter.x + 6.6f * u, emblemCenter.y + 12.2f * u)
                lineTo(emblemCenter.x + 3.6f * u, emblemCenter.y + 5.6f * u)
                lineTo(emblemCenter.x + 9.6f * u, emblemCenter.y + 5.6f * u)
                close()
            }
            drawPath(arrow, Brush.linearGradient(listOf(OrbitDriveBrandColors.DrivePeach, OrbitDriveBrandColors.DriveDeepOrange)))
            drawPath(arrow, Color.White, style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round))
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp, end = 96.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            OrbitDriveWordmark(fontSize = 23.sp, letterSpacing = 2.4.sp)
            Text(
                text = "AUTONOMOUS ANDROID AI",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = SpaceMonoLabelFamily,
                fontSize = 8.5.sp,
                letterSpacing = 1.4.sp,
                color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.78f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AnimatedOrbitMapVector(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "orbit_map_vec")
    val t by inf.animateFloat(
        initialValue = 0f,
        targetValue = (PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbit_map_t"
    )
    val planets = remember {
        listOf(
            Triple("Voice", Color(0xFF38BDF8), 0.24f to 1.0f),
            Triple("Observe", Color(0xFF8B7BFF), 0.34f to 0.78f),
            Triple("Act", Color(0xFFFF7A1A), 0.44f to 0.62f),
            Triple("Safety", Color(0xFF3DDC84), 0.56f to 0.48f),
            Triple("Brain", Color(0xFF6C8CFF), 0.68f to 0.38f),
            Triple("MCP", Color(0xFFFFB347), 0.80f to 0.30f)
        )
    }

    Box(modifier = modifier.background(OrbitDriveBrandColors.DeepVoid)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.30f), Color.Transparent),
                    center = c,
                    radius = size.minDimension * 0.72f
                ),
                center = c,
                radius = size.minDimension * 0.72f
            )
            withTransform({ rotate(degrees = -10f, pivot = c) }) {
                planets.forEachIndexed { idx, (_, color, cfg) ->
                    val rx = (size.width * 0.46f) * cfg.first + size.width * 0.06f
                    val ry = rx * 0.38f
                    drawOval(
                        color = OrbitDriveBrandColors.OrbitBright.copy(alpha = 0.26f),
                        topLeft = Offset(c.x - rx, c.y - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = if (idx % 2 == 1) PathEffect.dashPathEffect(floatArrayOf(4f, 8f)) else null
                        )
                    )
                    val ang = t * cfg.second + idx * 1.15f
                    val px = c.x + rx * cos(ang)
                    val py = c.y + ry * sin(ang)
                    drawCircle(color.copy(alpha = 0.28f), 11.dp.toPx(), Offset(px, py))
                    drawCircle(color, 5.5.dp.toPx(), Offset(px, py))
                    drawCircle(Color.White, 2.dp.toPx(), Offset(px, py))
                }
            }
            // Central core ring
            val coreR = size.minDimension * 0.13f
            drawCircle(OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.35f), coreR * 1.55f, c)
            drawArc(
                OrbitDriveBrandColors.OrbitWhite,
                186f, 168f, false,
                Offset(c.x - coreR, c.y - coreR), Size(coreR * 2f, coreR * 2f),
                style = Stroke(4.5.dp.toPx())
            )
            drawArc(
                OrbitDriveBrandColors.OrbitIndigo,
                6f, 168f, false,
                Offset(c.x - coreR, c.y - coreR), Size(coreR * 2f, coreR * 2f),
                style = Stroke(4.5.dp.toPx())
            )
            drawCircle(OrbitDriveBrandColors.DriveOrange, 4.dp.toPx(), c)
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            listOf("Voice", "Observe", "Act", "Safety", "Brain", "MCP").forEachIndexed { idx, label ->
                val color = planets[idx].second
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(color))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 7.8.sp,
                        color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedAgentDemoVector(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "agent_demo_vec")
    val stage by inf.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
        label = "demo_stage"
    )
    val activeIdx = stage.toInt().coerceIn(0, 3)
    val steps = remember {
        listOf(
            Triple("OBSERVE", "Reading screen & voice", Icons.Rounded.Mic),
            Triple("PLAN", "Choosing safest action", Icons.Rounded.Memory),
            Triple("ACT", "Tapping & navigating UI", Icons.Rounded.TouchApp),
            Triple("VERIFY", "Confirming result live", Icons.Rounded.CheckCircle)
        )
    }

    Column(
        modifier = modifier
            .background(OrbitDriveBrandColors.DeepVoid)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "AUTONOMOUS EXECUTION LOOP",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = SpaceMonoLabelFamily,
            fontSize = 8.5.sp,
            letterSpacing = 1.2.sp,
            color = OrbitDriveBrandColors.OrbitPeriwinkle
        )
        steps.forEachIndexed { idx, (title, sub, icon) ->
            val active = idx == activeIdx
            val done = idx < activeIdx
            val accent = when {
                active -> OrbitDriveBrandColors.DriveOrange
                done -> OrbitDriveBrandColors.VerifiedEmerald
                else -> OrbitDriveBrandColors.OrbitBorder
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (active) accent.copy(alpha = 0.16f) else OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.85f),
                border = BorderStroke(if (active) 1.2.dp else 0.8.dp, accent.copy(alpha = if (active) 0.9f else 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = if (active || done) accent else OrbitDriveBrandColors.OrbitPeriwinkle.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (active) OrbitDriveBrandColors.DrivePeach else OrbitDriveBrandColors.OrbitWhite,
                        modifier = Modifier.width(64.dp)
                    )
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.5.sp,
                        color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                }
            }
        }
    }
}

@Composable
private fun AnimatedArchitectureVector(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "arch_vec")
    val flow by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "arch_flow"
    )
    Column(
        modifier = modifier
            .background(OrbitDriveBrandColors.DeepVoid)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Text(
            text = "HYBRID BRAIN ARCHITECTURE",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = SpaceMonoLabelFamily,
            fontSize = 8.5.sp,
            letterSpacing = 1.2.sp,
            color = OrbitDriveBrandColors.OrbitPeriwinkle
        )
        listOf(
            Triple("INPUT LAYER", "Voice · Touch · OCR · Notifications", OrbitDriveBrandColors.OrbitBright),
            Triple("ORBIT CORE", "LiteRT-LM Offline + Cloud AI Router", OrbitDriveBrandColors.DriveOrange),
            Triple("BRIDGE & SAFETY", "MCP 127.0.0.1:8789 · Approval Gate", OrbitDriveBrandColors.VerifiedEmerald)
        ).forEachIndexed { idx, (label, detail, accent) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelSmall, fontFamily = SpaceMonoLabelFamily, fontWeight = FontWeight.Bold, color = accent, fontSize = 9.sp)
                        Text(detail, style = MaterialTheme.typography.labelSmall, color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.85f), fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = if (((flow * 3).toInt() % 3) == idx) 1f else 0.32f))
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedFeaturesVector(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "feat_vec")
    val hi by inf.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "feat_hi"
    )
    val items = remember {
        listOf(
            Triple("Live Voice", "EN · HI · BN", Icons.Rounded.Mic),
            Triple("Safety Floor", "Ask before risk", Icons.Rounded.Security),
            Triple("AI Router", "Local + Cloud", Icons.Rounded.Hub),
            Triple("Routines", "1-tap offline", Icons.Rounded.AutoAwesome)
        )
    }
    Column(
        modifier = modifier
            .background(OrbitDriveBrandColors.DeepVoid)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Text(
            text = "CORE CAPABILITIES",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = SpaceMonoLabelFamily,
            fontSize = 8.5.sp,
            letterSpacing = 1.2.sp,
            color = OrbitDriveBrandColors.OrbitPeriwinkle
        )
        for (row in 0..1) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (col in 0..1) {
                    val idx = row * 2 + col
                    val (title, sub, icon) = items[idx]
                    val active = hi.toInt() % 4 == idx
                    val accent = if (idx % 2 == 0) OrbitDriveBrandColors.OrbitBright else OrbitDriveBrandColors.DriveOrange
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) accent.copy(alpha = 0.20f) else OrbitDriveBrandColors.DeepNavy,
                        border = BorderStroke(if (active) 1.3.dp else 0.8.dp, accent.copy(alpha = if (active) 0.85f else 0.42f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Column {
                                Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = OrbitDriveBrandColors.OrbitWhite, maxLines = 1)
                                Text(sub, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.72f), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrbitDrivePulseDividerCanvas(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "pulse_div")
    val p by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse_div_p"
    )
    Canvas(modifier = modifier) {
        val y = size.height / 2f
        val startX = 12.dp.toPx()
        val endX = size.width - 12.dp.toPx()
        val span = (endX - startX).coerceAtLeast(1f)

        drawLine(
            brush = Brush.horizontalGradient(
                listOf(
                    Color.Transparent,
                    OrbitDriveBrandColors.OrbitIndigo,
                    OrbitDriveBrandColors.OrbitBright,
                    OrbitDriveBrandColors.DriveOrange,
                    Color.Transparent
                )
            ),
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )

        val nodes = listOf(0.18f, 0.40f, 0.62f, 0.84f)
        nodes.forEach { frac ->
            val nx = startX + span * frac
            val dist = kotlin.math.abs(p - frac)
            val hit = dist < 0.08f
            val ringR = if (hit) (4f + (1f - dist / 0.08f) * 9f).dp.toPx() else 0f
            if (ringR > 0f) {
                drawCircle(
                    color = OrbitDriveBrandColors.VerifiedEmerald.copy(alpha = 0.55f),
                    radius = ringR,
                    center = Offset(nx, y),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            drawCircle(
                color = OrbitDriveBrandColors.VerifiedEmerald.copy(alpha = if (hit) 1f else 0.35f),
                radius = if (hit) 3.8.dp.toPx() else 2.5.dp.toPx(),
                center = Offset(nx, y)
            )
        }

        // Moving solar-orange cursor arrow dot
        val cx = startX + span * p
        drawCircle(OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.32f), 7.dp.toPx(), Offset(cx, y))
        drawCircle(OrbitDriveBrandColors.DriveOrange, 3.2.dp.toPx(), Offset(cx, y))
        drawCircle(Color.White, 1.3.dp.toPx(), Offset(cx, y))
    }
}

@Composable
private fun OrbitDriveTypingVectorCanvas(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "typing_vec")
    val progress by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing), RepeatMode.Restart),
        label = "typing_prog"
    )
    val fullText = "Observe · Plan · Act · Verify · Autonomous Android Agent"
    val shownCount = ((fullText.length * (progress * 1.2f)).toInt()).coerceIn(1, fullText.length)
    val blink = ((progress * 10f).toInt() % 2) == 0
    val shown = fullText.take(shownCount) + if (blink) "▌" else " "

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = shown,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = SpaceMonoLabelFamily,
            fontSize = 10.sp,
            color = OrbitDriveBrandColors.OrbitPeriwinkle,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun OrbitDriveBadgesVectorRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            "ZERO-TRUST" to OrbitDriveBrandColors.VerifiedEmerald,
            "OFFLINE AI" to OrbitDriveBrandColors.OrbitBright,
            "MCP BRIDGE" to OrbitDriveBrandColors.DriveOrange
        ).forEach { (label, accent) ->
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.48f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun OrbitDriveFooterVector(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                Brush.horizontalGradient(
                    listOf(OrbitDriveBrandColors.DeepVoid, OrbitDriveBrandColors.DeepNavy, OrbitDriveBrandColors.DeepVoid)
                )
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            OrbitDriveWordmark(fontSize = 14.sp, letterSpacing = 1.6.sp)
            Text(
                text = "PURE VECTOR TELEMETRY · 26 COMPANIONS ONLINE",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = SpaceMonoLabelFamily,
                fontSize = 8.sp,
                letterSpacing = 0.9.sp,
                color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.68f),
                maxLines = 1
            )
        }
    }
}

/**
 * Animated cursor-pulse telemetry divider (pure Compose GPU Canvas — zero WebView!).
 */
@Composable
fun OrbitDrivePulseDivider(
    modifier: Modifier = Modifier
) {
    OrbitDrivePulseDividerCanvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .semantics { contentDescription = "Animated Orbit-Drive telemetry pulse divider" }
    )
}

/**
 * Animated typing headline bar (pure Compose — zero WebView!).
 */
@Composable
fun OrbitDriveTypingBadge(
    modifier: Modifier = Modifier
) {
    OrbitDriveTypingVectorCanvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .semantics { contentDescription = "Orbit-Drive animated typing status" }
    )
}

/**
 * Animated capability badges strip (pure Compose — zero WebView!).
 */
@Composable
fun OrbitDriveBadgesStrip(
    modifier: Modifier = Modifier
) {
    OrbitDriveBadgesVectorRow(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .semantics { contentDescription = "Orbit-Drive capability badges" }
    )
}

/**
 * Animated aerospace footer card (pure Compose — zero WebView!).
 */
@Composable
fun OrbitDriveFooterCard(
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = OrbitDriveBrandColors.DeepVoid,
        border = BorderStroke(1.dp, OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.72f)),
        modifier = modifier.fillMaxWidth()
    ) {
        OrbitDriveFooterVector(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
        )
    }
}

private enum class SvgShowcaseItem(
    val label: String,
    val assetPath: String,
    val ratio: Float,
    val icon: ImageVector,
    val subtitle: String
) {
    ORBIT_MAP("Orbit Map", "orbit-map.svg", 1000f / 580f, Icons.Rounded.Public, "6 orbiting systems around the core"),
    AGENT_DEMO("Live Demo", "agent-demo.svg", 1000f / 580f, Icons.Rounded.PlayCircle, "Autonomous observe → act sequence"),
    ARCHITECTURE("Architecture", "architecture.svg", 1000f / 580f, Icons.Rounded.Hub, "Local LiteRT-LM, Cloud AI & MCP layers"),
    FEATURES("Features", "features.svg", 1000f / 540f, Icons.Rounded.AutoAwesome, "Voice, OCR, macros & safety floor")
}

/**
 * Interactive animated vector showcase deck — zero WebView renderer overhead!
 */
@Composable
internal fun OrbitDriveSvgShowcaseDeck(
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    var selectedName by rememberSaveable { mutableStateOf(SvgShowcaseItem.ORBIT_MAP.name) }
    val selected = runCatching { SvgShowcaseItem.valueOf(selectedName) }
        .getOrDefault(SvgShowcaseItem.ORBIT_MAP)

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            OrbitDriveBrandColors.OrbitBright.copy(alpha = 0.50f),
            OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.75f),
            OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.48f)
        )
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isDark) OrbitDriveBrandColors.DeepVoid else OrbitDriveBrandColors.DeepNavy,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("svg_showcase_deck")
    ) {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LIVE VECTOR BLUEPRINTS",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        color = OrbitDriveBrandColors.OrbitPeriwinkle
                    )
                    Text(
                        text = selected.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.16f),
                    border = BorderStroke(0.8.dp, OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = "VECTOR 120FPS",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = OrbitDriveBrandColors.DrivePeach,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
                label = "svg_showcase_switch"
            ) { item ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(OrbitDriveBrandColors.DeepVoid)
                        .aspectRatio(item.ratio)
                ) {
                    AnimatedSvgAssetView(
                        assetPath = item.assetPath,
                        contentDescription = "${item.label} animated vector diagram",
                        transparentBackground = false,
                        cropFill = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SvgShowcaseItem.entries.forEach { item ->
                    val active = item == selected
                    val chipBg by animateColorAsState(
                        targetValue = if (active) OrbitDriveBrandColors.OrbitIndigo else OrbitDriveBrandColors.OrbitSurface,
                        animationSpec = tween(180),
                        label = "svg_chip_bg_${item.name}"
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = chipBg,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (active) OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.8f)
                            else OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { selectedName = item.name }
                            .testTag("svg_showcase_tab_${item.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (active) Color.White else OrbitDriveBrandColors.OrbitPeriwinkle,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) Color.White else OrbitDriveBrandColors.IceHairline.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
