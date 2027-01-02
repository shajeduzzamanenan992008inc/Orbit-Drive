package ai.orbitdrive.agent.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.R
import ai.orbitdrive.agent.ui.theme.MontserratDisplayFamily
import ai.orbitdrive.agent.ui.theme.SpaceMonoLabelFamily

/**
 * Core Orbit-Drive Aerospace Brand Tokens extracted directly from assets/banner.svg & assets/logo.svg.
 */
object OrbitDriveBrandColors {
    val DeepVoid = Color(0xFF060A1A)
    val DeepNavy = Color(0xFF0B1230)
    val NebulaGlow = Color(0xFF1B2A80)
    val OrbitSurface = Color(0xFF0F193E)
    val OrbitElevated = Color(0xFF152354)
    val OrbitBorder = Color(0xFF243772)

    val OrbitWhite = Color(0xFFF4F7FF)
    val OrbitPeriwinkle = Color(0xFF9DB2FF)
    val OrbitBright = Color(0xFF7C98FF)
    val OrbitIndigo = Color(0xFF3D5AFE)

    val DrivePeach = Color(0xFFFFC27A)
    val DriveOrange = Color(0xFFFF7A1A)
    val DriveDeepOrange = Color(0xFFFF6A10)

    val IceHairline = Color(0xFFD6E4FF)
    val VerifiedEmerald = Color(0xFF10B981)
}

/**
 * Crisp pure-vector Orbit-Drive brand mark (`ic_orbitdrive_mark.xml`) with live animated orbital sweep ring.
 * Zero PNG/JPG raster assets.
 */
@Composable
fun OrbitDriveBrandMark(
    size: Dp = 36.dp,
    animatedRing: Boolean = true,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "brand_mark_ring")
    val ringAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "brand_mark_angle"
    )
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (animatedRing) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension / 2f
                rotate(degrees = ringAngle, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.85f),
                                OrbitDriveBrandColors.OrbitBright.copy(alpha = 0.45f),
                                Color.Transparent
                            ),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
        Image(
            painter = painterResource(id = R.drawable.ic_orbitdrive_mark),
            contentDescription = "Orbit-Drive Vector Logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(if (animatedRing) size - 4.dp else size)
                .clip(CircleShape)
        )
    }
}

@Composable
fun OrbitDriveWordmark(
    fontSize: TextUnit = 19.sp,
    letterSpacing: TextUnit = 1.6.sp,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val orbitColor = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo
    val driveColor = if (isDark) OrbitDriveBrandColors.DriveOrange else OrbitDriveBrandColors.DriveDeepOrange
    Text(
        text = buildAnnotatedString {
            withStyle(
                SpanStyle(
                    color = orbitColor,
                    fontFamily = MontserratDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = letterSpacing
                )
            ) {
                append("ORBIT")
            }
            withStyle(
                SpanStyle(
                    color = if (isDark) OrbitDriveBrandColors.IceHairline.copy(alpha = 0.45f) else Color(0xFF64748B),
                    fontFamily = SpaceMonoLabelFamily,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                )
            ) {
                append("·")
            }
            withStyle(
                SpanStyle(
                    color = driveColor,
                    fontFamily = MontserratDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = letterSpacing
                )
            ) {
                append("DRIVE")
            }
        },
        fontSize = fontSize,
        maxLines = 1,
        modifier = modifier
    )
}

/**
 * Live animated SVG banner card powered directly by `assets/svg/banner.svg`.
 * Zero PNG/JPG raster assets.
 */
@Composable
fun OrbitDriveBannerCard(
    versionBadge: String = "v4.6.3",
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = OrbitDriveBrandColors.DeepVoid,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    OrbitDriveBrandColors.OrbitBright.copy(alpha = 0.55f),
                    OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.70f),
                    OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.55f)
                )
            )
        ),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1280f / 420f)
                    .background(OrbitDriveBrandColors.DeepVoid)
            ) {
                AnimatedSvgAssetView(
                    assetPath = "banner.svg",
                    contentDescription = "Orbit-Drive Animated Autonomous AI Agent Banner",
                    transparentBackground = false,
                    cropFill = true,
                    modifier = Modifier.fillMaxSize()
                )
                // Signature telemetry corner L-brackets
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val len = 12.dp.toPx()
                    val inset = 8.dp.toPx()
                    val stroke = 1.5.dp.toPx()
                    val c = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.72f)
                    drawLine(c, Offset(inset, inset), Offset(inset + len, inset), strokeWidth = stroke)
                    drawLine(c, Offset(inset, inset), Offset(inset, inset + len), strokeWidth = stroke)
                    drawLine(c, Offset(size.width - inset, inset), Offset(size.width - inset - len, inset), strokeWidth = stroke)
                    drawLine(c, Offset(size.width - inset, inset), Offset(size.width - inset, inset + len), strokeWidth = stroke)
                    drawLine(c, Offset(inset, size.height - inset), Offset(inset + len, size.height - inset), strokeWidth = stroke)
                    drawLine(c, Offset(inset, size.height - inset), Offset(inset, size.height - inset - len), strokeWidth = stroke)
                    drawLine(c, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - len, size.height - inset), strokeWidth = stroke)
                    drawLine(c, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - len), strokeWidth = stroke)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OrbitDriveBrandColors.DeepNavy)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        color = OrbitDriveBrandColors.IceHairline.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                    Surface(
                        shape = CircleShape,
                        color = OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = versionBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = SpaceMonoLabelFamily,
                            fontWeight = FontWeight.Bold,
                            color = OrbitDriveBrandColors.DrivePeach,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
