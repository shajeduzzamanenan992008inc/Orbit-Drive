package ai.orbitdrive.agent.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import ai.orbitdrive.agent.service.VoiceOrbState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal fun DrawScope.drawHoverThruster(
    cx: Float,
    topY: Float,
    width: Float,
    height: Float,
    color: Color
) {
    val plume = Path().apply {
        moveTo(cx - width * 0.5f, topY)
        quadraticTo(cx, topY + height * 1.45f, cx + width * 0.5f, topY)
        close()
    }
    drawPath(
        path = plume,
        brush = Brush.verticalGradient(
            colors = listOf(Color.White, color.copy(alpha = 0.85f), Color.Transparent),
            startY = topY,
            endY = topY + height * 1.25f
        )
    )
    drawOval(
        color = color.copy(alpha = 0.45f),
        topLeft = Offset(cx - width * 0.65f, topY - height * 0.14f),
        size = Size(width * 1.3f, height * 0.30f)
    )
}

internal fun DrawScope.drawRobotArms(
    spec: OrbitDriveVectorBotSpec,
    cx: Float,
    torsoCy: Float,
    u: Float,
    wavePhase: Float,
    orbState: VoiceOrbState,
    accent: Color
) {
    val isHeavy = spec.bodyStyle == RobotBodyStyle.HEAVY_TITAN || spec.bodyStyle == RobotBodyStyle.MECHA_ARMOR
    val armW = u * (if (isHeavy) 0.088f else 0.068f)
    val armH = u * (if (isHeavy) 0.175f else 0.145f)
    val spreadX = u * (if (isHeavy) 0.215f else 0.185f)
    val armLift = when (orbState) {
        VoiceOrbState.SPEAKING -> -u * 0.032f
        VoiceOrbState.LISTENING -> -u * 0.018f
        else -> 0f
    }

    for (side in listOf(-1f, 1f)) {
        val ax = cx + side * spreadX
        val ay = torsoCy + armLift + (if (side > 0f && orbState == VoiceOrbState.SPEAKING) wavePhase * u * 0.028f else -wavePhase * u * 0.012f)
        val rotDeg = side * (if (orbState == VoiceOrbState.SPEAKING && side > 0f) -26f + wavePhase * 18f else -14f + wavePhase * 5f)
        withTransform({ rotate(degrees = rotDeg, pivot = Offset(ax, ay - armH * 0.35f)) }) {
            // Shoulder joint glow dot
            drawCircle(color = accent.copy(alpha = 0.85f), radius = armW * 0.30f, center = Offset(ax, ay - armH * 0.36f))
            // Sculpted floating arm capsule
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(spec.shellLight, spec.shellDark),
                    start = Offset(ax - armW / 2f, ay - armH * 0.35f),
                    end = Offset(ax + armW / 2f, ay + armH * 0.65f)
                ),
                topLeft = Offset(ax - armW / 2f, ay - armH * 0.35f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
            )
            // Arm trim stripe
            drawLine(
                color = spec.armorTrim,
                start = Offset(ax - armW * 0.38f, ay + armH * 0.28f),
                end = Offset(ax + armW * 0.38f, ay + armH * 0.28f),
                strokeWidth = (u * 0.012f).coerceAtLeast(1f)
            )
            // Rim stroke
            drawRoundRect(
                color = spec.armorTrim.copy(alpha = 0.65f),
                topLeft = Offset(ax - armW / 2f, ay - armH * 0.35f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f),
                style = Stroke(width = (u * 0.010f).coerceAtLeast(0.8f))
            )
        }
    }
}

internal fun DrawScope.drawRobotBody(
    spec: OrbitDriveVectorBotSpec,
    cx: Float,
    torsoCy: Float,
    u: Float,
    glowColor: Color,
    amp: Float,
    orbitAngle: Float
) {
    val bodyBrush = Brush.linearGradient(
        colors = listOf(spec.shellLight, spec.shellLight.copy(alpha = 0.94f), spec.shellDark),
        start = Offset(cx - u * 0.16f, torsoCy - u * 0.14f),
        end = Offset(cx + u * 0.18f, torsoCy + u * 0.16f)
    )
    val rimColor = spec.armorTrim.copy(alpha = 0.72f)
    val rimStroke = Stroke(width = (u * 0.013f).coerceAtLeast(1f), join = StrokeJoin.Round)

    val path = Path().apply {
        when (spec.bodyStyle) {
            RobotBodyStyle.TEARDROP_HOVER -> {
                moveTo(cx - u * 0.14f, torsoCy - u * 0.11f)
                quadraticTo(cx, torsoCy - u * 0.14f, cx + u * 0.14f, torsoCy - u * 0.11f)
                quadraticTo(cx + u * 0.18f, torsoCy + u * 0.04f, cx + u * 0.06f, torsoCy + u * 0.135f)
                quadraticTo(cx, torsoCy + u * 0.16f, cx - u * 0.06f, torsoCy + u * 0.135f)
                quadraticTo(cx - u * 0.18f, torsoCy + u * 0.04f, cx - u * 0.14f, torsoCy - u * 0.11f)
                close()
            }
            RobotBodyStyle.MECHA_ARMOR, RobotBodyStyle.HEAVY_TITAN -> {
                val hw = if (spec.bodyStyle == RobotBodyStyle.HEAVY_TITAN) 0.18f else 0.16f
                moveTo(cx - u * hw, torsoCy - u * 0.115f)
                lineTo(cx + u * hw, torsoCy - u * 0.115f)
                lineTo(cx + u * (hw * 0.84f), torsoCy + u * 0.09f)
                lineTo(cx + u * 0.07f, torsoCy + u * 0.14f)
                lineTo(cx - u * 0.07f, torsoCy + u * 0.14f)
                lineTo(cx - u * (hw * 0.84f), torsoCy + u * 0.09f)
                close()
            }
            RobotBodyStyle.ROUND_DRONE -> {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        cx - u * 0.145f, torsoCy - u * 0.125f,
                        cx + u * 0.145f, torsoCy + u * 0.135f
                    )
                )
            }
            RobotBodyStyle.SHIELD_TORSO -> {
                moveTo(cx - u * 0.16f, torsoCy - u * 0.115f)
                lineTo(cx + u * 0.16f, torsoCy - u * 0.115f)
                lineTo(cx + u * 0.13f, torsoCy + u * 0.055f)
                lineTo(cx, torsoCy + u * 0.15f)
                lineTo(cx - u * 0.13f, torsoCy + u * 0.055f)
                close()
            }
            RobotBodyStyle.SLEEK_PILOT, RobotBodyStyle.CAPSULE_BOT, RobotBodyStyle.ASTRO_SUIT -> {
                val hw = if (spec.bodyStyle == RobotBodyStyle.ASTRO_SUIT) 0.165f else 0.148f
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = cx - u * hw,
                        top = torsoCy - u * 0.12f,
                        right = cx + u * hw,
                        bottom = torsoCy + u * 0.14f,
                        cornerRadius = CornerRadius(u * 0.11f, u * 0.11f)
                    )
                )
            }
        }
    }

    drawPath(path, bodyBrush)
    drawPath(path, rimColor, style = rimStroke)

    // Armored collar / chest panel accent for flagship & pilot/mecha bots
    if (spec.isFlagshipBrand || spec.bodyStyle == RobotBodyStyle.SLEEK_PILOT || spec.bodyStyle == RobotBodyStyle.MECHA_ARMOR) {
        drawArc(
            color = spec.armorTrim,
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(cx - u * 0.13f, torsoCy - u * 0.135f),
            size = Size(u * 0.26f, u * 0.095f),
            style = Stroke(width = (u * 0.022f).coerceAtLeast(1.4f), cap = StrokeCap.Round)
        )
    }

    // Specular highlight curve on upper-left torso
    drawArc(
        color = Color.White.copy(alpha = 0.55f),
        startAngle = 195f,
        sweepAngle = 60f,
        useCenter = false,
        topLeft = Offset(cx - u * 0.13f, torsoCy - u * 0.10f),
        size = Size(u * 0.16f, u * 0.16f),
        style = Stroke(width = (u * 0.015f).coerceAtLeast(1f), cap = StrokeCap.Round)
    )

    // Dark recessed chest emblem housing
    val coreR = u * (if (spec.isFlagshipBrand) 0.072f else 0.056f) * (1f + amp * 0.08f)
    val coreCy = torsoCy + u * 0.012f
    drawCircle(color = spec.visorBg, radius = coreR * 1.18f, center = Offset(cx, coreCy))
    drawCircle(color = glowColor.copy(alpha = 0.72f), radius = coreR * 1.18f, center = Offset(cx, coreCy), style = Stroke(width = (u * 0.010f).coerceAtLeast(0.8f)))

    // Chest emblem (hero Orbit-Drive brand mark on flagship & Apex, themed core on others!)
    drawChestCoreGlyph(spec.chestCore, cx, coreCy, coreR, glowColor, spec.orbitColorA, spec.orbitColorB, orbitAngle)
}

internal fun DrawScope.drawChestCoreGlyph(
    core: RobotChestCore,
    cx: Float,
    cy: Float,
    r: Float,
    accent: Color,
    colA: Color,
    colB: Color,
    orbitAngle: Float
) {
    val sw = (r * 0.24f).coerceAtLeast(1.1f)
    when (core) {
        RobotChestCore.ORBIT_DRIVE_BRAND -> {
            // Iconic Orbit-Drive split-horizon ring + white-outlined solar-orange cursor arrow!
            val ringR = r * 0.76f
            drawArc(
                color = Color.White,
                startAngle = 188f, sweepAngle = 164f, useCenter = false,
                topLeft = Offset(cx - ringR, cy - ringR),
                size = Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = r * 0.26f, cap = StrokeCap.Butt)
            )
            drawArc(
                color = OrbitDriveBrandColors.OrbitIndigo,
                startAngle = 8f, sweepAngle = 164f, useCenter = false,
                topLeft = Offset(cx - ringR, cy - ringR),
                size = Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = r * 0.26f, cap = StrokeCap.Butt)
            )
            val arrow = Path().apply {
                moveTo(cx - r * 0.28f, cy - r * 0.44f)
                lineTo(cx - r * 0.28f, cy + r * 0.36f)
                lineTo(cx - r * 0.05f, cy + r * 0.16f)
                lineTo(cx + r * 0.12f, cy + r * 0.48f)
                lineTo(cx + r * 0.28f, cy + r * 0.40f)
                lineTo(cx + r * 0.12f, cy + r * 0.10f)
                lineTo(cx + r * 0.40f, cy + r * 0.10f)
                close()
            }
            drawPath(arrow, OrbitDriveBrandColors.DriveOrange)
            drawPath(arrow, Color.White, style = Stroke(width = (r * 0.11f).coerceAtLeast(0.7f), join = StrokeJoin.Round))
        }
        RobotChestCore.SUN_FLARE -> {
            drawCircle(accent, r * 0.44f, Offset(cx, cy))
            drawCircle(Color.White, r * 0.20f, Offset(cx, cy))
        }
        RobotChestCore.HEX_CORE -> {
            val p = Path().apply {
                for (i in 0 until 6) {
                    val a = (i * 60f - 30f) * PI.toFloat() / 180f
                    val px = cx + r * 0.68f * cos(a)
                    val py = cy + r * 0.68f * sin(a)
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(p, accent.copy(alpha = 0.85f))
            drawPath(p, Color.White, style = Stroke(width = sw * 0.6f))
        }
        RobotChestCore.PRISM_TRI, RobotChestCore.ROCKET_CHEVRON -> {
            val p = Path().apply {
                moveTo(cx, cy - r * 0.66f)
                lineTo(cx + r * 0.60f, cy + r * 0.48f)
                lineTo(cx, cy + r * 0.20f)
                lineTo(cx - r * 0.60f, cy + r * 0.48f)
                close()
            }
            drawPath(p, Brush.linearGradient(listOf(Color.White, accent)))
        }
        RobotChestCore.BOLT_FLASH -> {
            val b = Path().apply {
                moveTo(cx + r * 0.16f, cy - r * 0.72f)
                lineTo(cx - r * 0.42f, cy + r * 0.08f)
                lineTo(cx + r * 0.05f, cy + r * 0.08f)
                lineTo(cx - r * 0.16f, cy + r * 0.72f)
                lineTo(cx + r * 0.44f, cy - r * 0.10f)
                lineTo(cx - r * 0.04f, cy - r * 0.10f)
                close()
            }
            drawPath(b, accent)
        }
        RobotChestCore.DIAMOND_GEM -> {
            val d = Path().apply {
                moveTo(cx, cy - r * 0.72f)
                lineTo(cx + r * 0.56f, cy)
                lineTo(cx, cy + r * 0.72f)
                lineTo(cx - r * 0.56f, cy)
                close()
            }
            drawPath(d, Brush.linearGradient(listOf(colA, colB)))
        }
        RobotChestCore.SHIELD_EMBLEM -> {
            val s = Path().apply {
                moveTo(cx, cy - r * 0.66f)
                lineTo(cx + r * 0.58f, cy - r * 0.30f)
                lineTo(cx + r * 0.42f, cy + r * 0.34f)
                lineTo(cx, cy + r * 0.70f)
                lineTo(cx - r * 0.42f, cy + r * 0.34f)
                lineTo(cx - r * 0.58f, cy - r * 0.30f)
                close()
            }
            drawPath(s, accent)
        }
        RobotChestCore.EQ_BARS -> {
            for (i in -1..1) {
                val h = r * (0.55f + 0.45f * abs(sin((orbitAngle / 30f) + i * 1.1f)))
                drawLine(accent, Offset(cx + i * r * 0.38f, cy - h * 0.5f), Offset(cx + i * r * 0.38f, cy + h * 0.5f), r * 0.22f, StrokeCap.Round)
            }
        }
        RobotChestCore.CHRONO_DIAL -> {
            drawCircle(accent, r * 0.66f, Offset(cx, cy), style = Stroke(width = sw * 0.6f))
            rotate(orbitAngle, Offset(cx, cy)) {
                drawLine(Color.White, Offset(cx, cy), Offset(cx, cy - r * 0.50f), sw * 0.7f, StrokeCap.Round)
            }
        }
        else -> {
            // Crisp glowing orbital reactor dot for remaining cores
            drawCircle(colB, r * 0.64f, Offset(cx, cy), style = Stroke(width = sw * 0.65f))
            drawCircle(accent, r * 0.36f, Offset(cx, cy))
            drawCircle(Color.White, r * 0.16f, Offset(cx, cy))
        }
    }
}

internal fun DrawScope.drawRobotEars(
    spec: OrbitDriveVectorBotSpec,
    headCx: Float,
    headCy: Float,
    u: Float,
    wavePhase: Float,
    accent: Color,
    orbitAngle: Float
) {
    when (spec.earStyle) {
        RobotEarStyle.AERO_WINGS -> {
            for (side in listOf(-1f, 1f)) {
                val wing = Path().apply {
                    moveTo(headCx + side * u * 0.18f, headCy - u * 0.03f)
                    lineTo(headCx + side * u * 0.34f, headCy - u * 0.16f)
                    lineTo(headCx + side * u * 0.29f, headCy + u * 0.04f)
                    lineTo(headCx + side * u * 0.19f, headCy + u * 0.06f)
                    close()
                }
                drawPath(wing, Brush.linearGradient(listOf(spec.armorTrim, spec.orbitColorB)))
                drawPath(wing, accent, style = Stroke(width = (u * 0.012f).coerceAtLeast(1f), join = StrokeJoin.Round))
                drawCircle(accent, radius = (u * 0.018f).coerceAtLeast(1.4f), center = Offset(headCx + side * u * 0.32f, headCy - u * 0.145f))
            }
        }
        RobotEarStyle.CAT_EARS -> {
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply {
                    moveTo(headCx + side * u * 0.07f, headCy - u * 0.14f)
                    lineTo(headCx + side * u * 0.19f, headCy - u * 0.295f)
                    lineTo(headCx + side * u * 0.21f, headCy - u * 0.08f)
                    close()
                }
                drawPath(ear, Brush.linearGradient(listOf(spec.shellLight, spec.shellDark)))
                drawPath(ear, spec.armorTrim, style = Stroke(width = (u * 0.011f).coerceAtLeast(0.9f), join = StrokeJoin.Round))
                val inner = Path().apply {
                    moveTo(headCx + side * u * 0.10f, headCy - u * 0.14f)
                    lineTo(headCx + side * u * 0.175f, headCy - u * 0.245f)
                    lineTo(headCx + side * u * 0.185f, headCy - u * 0.105f)
                    close()
                }
                drawPath(inner, accent.copy(alpha = 0.85f))
            }
        }
        RobotEarStyle.BUNNY_EARS -> {
            for (side in listOf(-1f, 1f)) {
                val ex = headCx + side * u * 0.115f
                withTransform({ rotate(degrees = side * (12f + wavePhase * 4f), pivot = Offset(ex, headCy - u * 0.14f)) }) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(spec.shellLight, spec.shellDark)),
                        topLeft = Offset(ex - u * 0.042f, headCy - u * 0.34f),
                        size = Size(u * 0.084f, u * 0.22f),
                        cornerRadius = CornerRadius(u * 0.042f, u * 0.042f)
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = 0.78f),
                        topLeft = Offset(ex - u * 0.020f, headCy - u * 0.30f),
                        size = Size(u * 0.040f, u * 0.14f),
                        cornerRadius = CornerRadius(u * 0.02f, u * 0.02f)
                    )
                }
            }
        }
        RobotEarStyle.MECHA_HORNS -> {
            for (side in listOf(-1f, 1f)) {
                val horn = Path().apply {
                    moveTo(headCx + side * u * 0.10f, headCy - u * 0.13f)
                    lineTo(headCx + side * u * 0.29f, headCy - u * 0.27f)
                    lineTo(headCx + side * u * 0.18f, headCy - u * 0.07f)
                    close()
                }
                drawPath(horn, Brush.linearGradient(listOf(accent, spec.orbitColorB)))
                drawPath(horn, Color.White.copy(alpha = 0.75f), style = Stroke(width = (u * 0.010f).coerceAtLeast(0.8f), join = StrokeJoin.Round))
            }
        }
        RobotEarStyle.HEADPHONES -> {
            // Top arch band
            drawArc(
                color = spec.armorTrim,
                startAngle = 190f, sweepAngle = 160f, useCenter = false,
                topLeft = Offset(headCx - u * 0.245f, headCy - u * 0.205f),
                size = Size(u * 0.49f, u * 0.34f),
                style = Stroke(width = (u * 0.032f).coerceAtLeast(2f), cap = StrokeCap.Round)
            )
            for (side in listOf(-1f, 1f)) {
                drawRoundRect(
                    color = spec.armorTrim,
                    topLeft = Offset(headCx + side * u * 0.21f - u * 0.042f, headCy - u * 0.075f),
                    size = Size(u * 0.084f, u * 0.155f),
                    cornerRadius = CornerRadius(u * 0.03f, u * 0.03f)
                )
                drawCircle(accent, radius = u * 0.025f, center = Offset(headCx + side * u * 0.228f, headCy))
            }
        }
        RobotEarStyle.SIDE_TURBINES -> {
            for (side in listOf(-1f, 1f)) {
                val tx = headCx + side * u * 0.23f
                drawCircle(spec.armorTrim, radius = u * 0.075f, center = Offset(tx, headCy))
                drawCircle(accent, radius = u * 0.052f, center = Offset(tx, headCy), style = Stroke(width = (u * 0.014f).coerceAtLeast(1f)))
                rotate(orbitAngle * 2f * side, Offset(tx, headCy)) {
                    drawLine(Color.White, Offset(tx - u * 0.04f, headCy), Offset(tx + u * 0.04f, headCy), (u * 0.012f).coerceAtLeast(1f), StrokeCap.Round)
                }
            }
        }
        RobotEarStyle.HALO_CROWN -> {
            val haloY = headCy - u * 0.24f + wavePhase * u * 0.008f
            drawOval(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(headCx - u * 0.18f, haloY - u * 0.042f),
                size = Size(u * 0.36f, u * 0.084f),
                style = Stroke(width = (u * 0.032f).coerceAtLeast(2f))
            )
            drawOval(
                brush = Brush.linearGradient(listOf(Color.White, accent, spec.orbitColorB)),
                topLeft = Offset(headCx - u * 0.17f, haloY - u * 0.036f),
                size = Size(u * 0.34f, u * 0.072f),
                style = Stroke(width = (u * 0.018f).coerceAtLeast(1.3f))
            )
        }
        RobotEarStyle.FIN_CREST -> {
            val crest = Path().apply {
                moveTo(headCx - u * 0.03f, headCy - u * 0.14f)
                lineTo(headCx, headCy - u * 0.31f)
                lineTo(headCx + u * 0.05f, headCy - u * 0.13f)
                close()
            }
            drawPath(crest, Brush.verticalGradient(listOf(accent, spec.orbitColorB)))
            for (side in listOf(-1f, 1f)) {
                drawRoundRect(
                    color = spec.armorTrim,
                    topLeft = Offset(headCx + side * u * 0.205f - u * 0.028f, headCy - u * 0.06f),
                    size = Size(u * 0.056f, u * 0.12f),
                    cornerRadius = CornerRadius(u * 0.02f, u * 0.02f)
                )
            }
        }
        RobotEarStyle.RADAR_DISH -> {
            drawLine(spec.armorTrim, Offset(headCx + u * 0.09f, headCy - u * 0.14f), Offset(headCx + u * 0.16f, headCy - u * 0.26f), (u * 0.018f).coerceAtLeast(1.2f), StrokeCap.Round)
            drawCircle(spec.shellLight, radius = u * 0.052f, center = Offset(headCx + u * 0.17f, headCy - u * 0.265f))
            drawCircle(accent, radius = u * 0.024f, center = Offset(headCx + u * 0.17f, headCy - u * 0.265f))
            for (side in listOf(-1f, 1f)) {
                drawCircle(spec.armorTrim, radius = u * 0.052f, center = Offset(headCx + side * u * 0.21f, headCy))
                drawCircle(accent, radius = u * 0.022f, center = Offset(headCx + side * u * 0.21f, headCy))
            }
        }
        RobotEarStyle.SOLAR_PANELS -> {
            for (side in listOf(-1f, 1f)) {
                drawRoundRect(
                    color = spec.armorTrim,
                    topLeft = Offset(headCx + side * u * 0.23f - u * 0.032f, headCy - u * 0.11f),
                    size = Size(u * 0.064f, u * 0.19f),
                    cornerRadius = CornerRadius(u * 0.014f, u * 0.014f)
                )
                drawLine(accent, Offset(headCx + side * u * 0.23f, headCy - u * 0.08f), Offset(headCx + side * u * 0.23f, headCy + u * 0.05f), (u * 0.014f).coerceAtLeast(1f))
            }
        }
        RobotEarStyle.TWIN_ANTENNA, RobotEarStyle.BOLT_ANTENNAS -> {
            for (side in listOf(-1f, 1f)) {
                val baseX = headCx + side * u * 0.09f
                val tipX = headCx + side * u * (if (spec.earStyle == RobotEarStyle.BOLT_ANTENNAS) 0.17f else 0.14f)
                val tipY = headCy - u * (0.285f + wavePhase * 0.008f)
                drawLine(spec.armorTrim, Offset(baseX, headCy - u * 0.135f), Offset(tipX, tipY), (u * 0.018f).coerceAtLeast(1.3f), StrokeCap.Round)
                drawCircle(accent.copy(alpha = 0.40f), radius = (u * 0.036f).coerceAtLeast(2.2f), center = Offset(tipX, tipY))
                drawCircle(accent, radius = (u * 0.022f).coerceAtLeast(1.5f), center = Offset(tipX, tipY))
            }
        }
    }
}

internal fun DrawScope.drawRobotHeadShell(
    spec: OrbitDriveVectorBotSpec,
    headCx: Float,
    headCy: Float,
    u: Float,
    accent: Color
) {
    val hw = when (spec.headShape) {
        RobotHeadShape.WIDE_OVAL, RobotHeadShape.BOX_CRT -> u * 0.235f
        RobotHeadShape.SPHERE, RobotHeadShape.ASTRO_BUBBLE -> u * 0.195f
        else -> u * 0.215f
    }
    val hh = when (spec.headShape) {
        RobotHeadShape.SPHERE, RobotHeadShape.ASTRO_BUBBLE -> u * 0.185f
        RobotHeadShape.BOX_CRT -> u * 0.165f
        else -> u * 0.175f
    }
    val headBrush = Brush.linearGradient(
        colors = listOf(Color.White, spec.shellLight, spec.shellDark),
        start = Offset(headCx - hw * 0.8f, headCy - hh),
        end = Offset(headCx + hw * 0.8f, headCy + hh)
    )
    val strokeW = (u * 0.014f).coerceAtLeast(1.1f)

    when (spec.headShape) {
        RobotHeadShape.BOX_CRT -> {
            drawRoundRect(headBrush, Offset(headCx - hw, headCy - hh), Size(hw * 2f, hh * 2f), CornerRadius(u * 0.055f, u * 0.055f))
            drawRoundRect(spec.armorTrim.copy(alpha = 0.78f), Offset(headCx - hw, headCy - hh), Size(hw * 2f, hh * 2f), CornerRadius(u * 0.055f, u * 0.055f), style = Stroke(strokeW))
        }
        RobotHeadShape.HEX_MECHA, RobotHeadShape.SHIELD_HELM, RobotHeadShape.TRI_VISOR -> {
            val hex = Path().apply {
                moveTo(headCx - hw * 0.72f, headCy - hh)
                lineTo(headCx + hw * 0.72f, headCy - hh)
                lineTo(headCx + hw, headCy - hh * 0.18f)
                lineTo(headCx + hw * 0.86f, headCy + hh * 0.76f)
                lineTo(headCx, headCy + hh * 1.04f)
                lineTo(headCx - hw * 0.86f, headCy + hh * 0.76f)
                lineTo(headCx - hw, headCy - hh * 0.18f)
                close()
            }
            drawPath(hex, headBrush)
            drawPath(hex, spec.armorTrim.copy(alpha = 0.8f), style = Stroke(strokeW, join = StrokeJoin.Round))
        }
        RobotHeadShape.SPHERE, RobotHeadShape.ASTRO_BUBBLE -> {
            drawCircle(headBrush, radius = hw, center = Offset(headCx, headCy))
            drawCircle(spec.armorTrim.copy(alpha = 0.75f), radius = hw, center = Offset(headCx, headCy), style = Stroke(strokeW))
            if (spec.headShape == RobotHeadShape.ASTRO_BUBBLE) {
                drawCircle(accent.copy(alpha = 0.25f), radius = hw * 1.04f, center = Offset(headCx, headCy), style = Stroke(width = (u * 0.010f).coerceAtLeast(0.8f)))
            }
        }
        else -> {
            // CAPSULE, DOME, WIDE_OVAL, CROWN_POD
            drawRoundRect(
                brush = headBrush,
                topLeft = Offset(headCx - hw, headCy - hh),
                size = Size(hw * 2f, hh * 2f),
                cornerRadius = CornerRadius(hh * 0.88f, hh * 0.88f)
            )
            drawRoundRect(
                color = spec.armorTrim.copy(alpha = 0.75f),
                topLeft = Offset(headCx - hw, headCy - hh),
                size = Size(hw * 2f, hh * 2f),
                cornerRadius = CornerRadius(hh * 0.88f, hh * 0.88f),
                style = Stroke(strokeW)
            )
        }
    }

    // Top-left ceramic specular shine
    drawOval(
        color = Color.White.copy(alpha = 0.65f),
        topLeft = Offset(headCx - hw * 0.62f, headCy - hh * 0.82f),
        size = Size(hw * 0.56f, hh * 0.22f)
    )
}

internal fun DrawScope.drawRobotVisor(
    spec: OrbitDriveVectorBotSpec,
    headCx: Float,
    headCy: Float,
    u: Float,
    accent: Color
) {
    val vw = when (spec.headShape) {
        RobotHeadShape.WIDE_OVAL, RobotHeadShape.BOX_CRT -> u * 0.19f
        RobotHeadShape.SPHERE -> u * 0.155f
        else -> u * 0.172f
    }
    val vh = when (spec.headShape) {
        RobotHeadShape.BOX_CRT -> u * 0.118f
        else -> u * 0.122f
    }
    val corner = if (spec.headShape == RobotHeadShape.BOX_CRT) u * 0.032f else vh * 0.62f
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(spec.visorBg, Color(0xFF0E1630))),
        topLeft = Offset(headCx - vw, headCy - vh),
        size = Size(vw * 2f, vh * 2f),
        cornerRadius = CornerRadius(corner, corner)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.55f),
        topLeft = Offset(headCx - vw, headCy - vh),
        size = Size(vw * 2f, vh * 2f),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = (u * 0.011f).coerceAtLeast(0.8f))
    )
    // Glossy diagonal glass reflection strip
    drawLine(
        color = Color.White.copy(alpha = 0.16f),
        start = Offset(headCx - vw * 0.68f, headCy - vh * 0.65f),
        end = Offset(headCx - vw * 0.16f, headCy - vh * 0.12f),
        strokeWidth = (u * 0.024f).coerceAtLeast(1.5f),
        cap = StrokeCap.Round
    )
}

internal fun DrawScope.drawRobotEyesAndMouth(
    spec: OrbitDriveVectorBotSpec,
    headCx: Float,
    faceCy: Float,
    u: Float,
    eyeColor: Color,
    accent: Color,
    orbState: VoiceOrbState,
    audioLevel: Float,
    blinking: Boolean,
    wavePhase: Float
) {
    val eyeOffX = u * 0.072f
    val eyeY = faceCy - u * 0.012f

    if (blinking) {
        for (side in listOf(-1f, 1f)) {
            val ex = headCx + side * eyeOffX
            drawLine(eyeColor, Offset(ex - u * 0.032f, eyeY), Offset(ex + u * 0.032f, eyeY), (u * 0.018f).coerceAtLeast(1.4f), StrokeCap.Round)
        }
    } else {
        when (spec.eyeStyle) {
            RobotEyeStyle.CYCLOPS_LENS -> {
                val r = u * 0.068f
                drawCircle(eyeColor.copy(alpha = 0.28f), radius = r * 1.25f, center = Offset(headCx, eyeY))
                drawCircle(spec.armorTrim, radius = r, center = Offset(headCx, eyeY))
                drawCircle(eyeColor, radius = r * 0.72f, center = Offset(headCx, eyeY))
                drawCircle(Color.White, radius = r * 0.28f, center = Offset(headCx - r * 0.18f, eyeY - r * 0.18f))
            }
            RobotEyeStyle.VISOR_BAR -> {
                val barW = u * 0.24f
                val barH = u * (0.034f + audioLevel * 0.012f)
                drawRoundRect(eyeColor.copy(alpha = 0.30f), Offset(headCx - barW * 0.56f, eyeY - barH * 0.9f), Size(barW * 1.12f, barH * 1.8f), CornerRadius(barH, barH))
                drawRoundRect(eyeColor, Offset(headCx - barW / 2f, eyeY - barH / 2f), Size(barW, barH), CornerRadius(barH / 2f, barH / 2f))
                val scanX = headCx + wavePhase * barW * 0.34f
                drawCircle(Color.White, radius = barH * 0.58f, center = Offset(scanX, eyeY))
            }
            RobotEyeStyle.HAPPY_ARCH -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    drawArc(
                        color = eyeColor,
                        startAngle = 195f, sweepAngle = 150f, useCenter = false,
                        topLeft = Offset(ex - u * 0.036f, eyeY - u * 0.025f),
                        size = Size(u * 0.072f, u * 0.064f),
                        style = Stroke(width = (u * 0.024f).coerceAtLeast(1.8f), cap = StrokeCap.Round)
                    )
                }
            }
            RobotEyeStyle.DUAL_RING -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    drawCircle(eyeColor, radius = u * 0.038f, center = Offset(ex, eyeY), style = Stroke(width = (u * 0.018f).coerceAtLeast(1.4f)))
                    drawCircle(Color.White, radius = u * 0.014f, center = Offset(ex, eyeY))
                }
            }
            RobotEyeStyle.DIAMOND_EYES, RobotEyeStyle.STAR_EYES -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    val r = u * 0.042f
                    val d = Path().apply {
                        moveTo(ex, eyeY - r)
                        lineTo(ex + r * 0.85f, eyeY)
                        lineTo(ex, eyeY + r)
                        lineTo(ex - r * 0.85f, eyeY)
                        close()
                    }
                    drawPath(d, eyeColor)
                    drawCircle(Color.White, radius = r * 0.28f, center = Offset(ex, eyeY))
                }
            }
            RobotEyeStyle.HEX_OPTICS -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    val r = u * 0.040f
                    val h = Path().apply {
                        for (i in 0 until 6) {
                            val a = i * 60f * PI.toFloat() / 180f
                            val px = ex + r * cos(a)
                            val py = eyeY + r * sin(a)
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    drawPath(h, eyeColor)
                    drawCircle(Color.White, radius = r * 0.30f, center = Offset(ex - r * 0.15f, eyeY - r * 0.15f))
                }
            }
            RobotEyeStyle.ANIME_SPARKLE -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    drawOval(eyeColor, Offset(ex - u * 0.036f, eyeY - u * 0.044f), Size(u * 0.072f, u * 0.088f))
                    drawCircle(Color.White, radius = u * 0.017f, center = Offset(ex - u * 0.012f, eyeY - u * 0.018f))
                    drawCircle(Color.White, radius = u * 0.009f, center = Offset(ex + u * 0.014f, eyeY + u * 0.018f))
                }
            }
            RobotEyeStyle.PIXEL_SMILE -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    drawRoundRect(eyeColor, Offset(ex - u * 0.028f, eyeY - u * 0.030f), Size(u * 0.056f, u * 0.060f), CornerRadius(u * 0.012f, u * 0.012f))
                }
            }
            RobotEyeStyle.CUTE_PILL -> {
                for (side in listOf(-1f, 1f)) {
                    val ex = headCx + side * eyeOffX
                    val ew = u * 0.058f
                    val eh = u * (if (orbState == VoiceOrbState.LISTENING) 0.086f else 0.074f)
                    drawRoundRect(eyeColor.copy(alpha = 0.28f), Offset(ex - ew * 0.68f, eyeY - eh * 0.62f), Size(ew * 1.36f, eh * 1.24f), CornerRadius(ew, ew))
                    drawRoundRect(eyeColor, Offset(ex - ew / 2f, eyeY - eh / 2f), Size(ew, eh), CornerRadius(ew * 0.5f, ew * 0.5f))
                    drawCircle(Color.White.copy(alpha = 0.90f), radius = ew * 0.22f, center = Offset(ex - ew * 0.14f, eyeY - eh * 0.20f))
                }
            }
        }
    }

    // Subtle cheek blush or audio mouth bar
    val mouthY = faceCy + u * 0.058f
    if (orbState == VoiceOrbState.SPEAKING || audioLevel > 0.08f) {
        val bars = 5
        val barSpacing = u * 0.026f
        for (i in 0 until bars) {
            val bx = headCx + (i - 2) * barSpacing
            val bh = u * (0.012f + (0.030f + audioLevel * 0.025f) * abs(sin((wavePhase + 1f) * 2.5f + i * 0.9f)))
            drawLine(accent, Offset(bx, mouthY - bh / 2f), Offset(bx, mouthY + bh / 2f), (u * 0.013f).coerceAtLeast(1f), StrokeCap.Round)
        }
    } else {
        drawArc(
            color = eyeColor.copy(alpha = 0.85f),
            startAngle = 18f, sweepAngle = 144f, useCenter = false,
            topLeft = Offset(headCx - u * 0.044f, mouthY - u * 0.032f),
            size = Size(u * 0.088f, u * 0.046f),
            style = Stroke(width = (u * 0.014f).coerceAtLeast(1f), cap = StrokeCap.Round)
        )
    }
}

internal fun DrawScope.drawOrbitDriveForeheadCrest(
    headCx: Float,
    topY: Float,
    u: Float,
    accent: Color
) {
    // Sleek Orbit-Drive orange chevron emblem on forehead
    val crest = Path().apply {
        moveTo(headCx, topY + u * 0.010f)
        lineTo(headCx + u * 0.036f, topY + u * 0.052f)
        lineTo(headCx, topY + u * 0.038f)
        lineTo(headCx - u * 0.036f, topY + u * 0.052f)
        close()
    }
    drawPath(crest, Brush.linearGradient(listOf(Color.White, accent)))
}
