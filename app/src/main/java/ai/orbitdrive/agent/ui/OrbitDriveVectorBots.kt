package ai.orbitdrive.agent.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.service.VoiceOrbState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class RobotHeadShape {
    CAPSULE,
    DOME,
    BOX_CRT,
    HEX_MECHA,
    SPHERE,
    WIDE_OVAL,
    SHIELD_HELM,
    CROWN_POD,
    ASTRO_BUBBLE,
    TRI_VISOR
}

internal enum class RobotEarStyle {
    AERO_WINGS,
    CAT_EARS,
    TWIN_ANTENNA,
    BUNNY_EARS,
    MECHA_HORNS,
    HEADPHONES,
    SIDE_TURBINES,
    HALO_CROWN,
    RADAR_DISH,
    FIN_CREST,
    SOLAR_PANELS,
    BOLT_ANTENNAS
}

internal enum class RobotEyeStyle {
    CUTE_PILL,
    ANIME_SPARKLE,
    CYCLOPS_LENS,
    VISOR_BAR,
    HAPPY_ARCH,
    HEX_OPTICS,
    DIAMOND_EYES,
    DUAL_RING,
    STAR_EYES,
    PIXEL_SMILE
}

internal enum class RobotBodyStyle {
    TEARDROP_HOVER,
    MECHA_ARMOR,
    CAPSULE_BOT,
    ROUND_DRONE,
    SHIELD_TORSO,
    SLEEK_PILOT,
    HEAVY_TITAN,
    ASTRO_SUIT
}

internal enum class RobotChestCore {
    ORBIT_DRIVE_BRAND,
    SUN_FLARE,
    HEX_CORE,
    PRISM_TRI,
    JET_WING,
    PULSAR_STAR,
    TURBINE_RING,
    SHIELD_EMBLEM,
    CROSSHAIR,
    DIAMOND_GEM,
    COMET_ORB,
    CRESCENT_MOON,
    ARMOR_PLATE,
    BOLT_FLASH,
    HORIZON_SUN,
    GLOBE_GRID,
    EQ_BARS,
    SONAR_PING,
    ROCKET_CHEVRON,
    CHRONO_DIAL
}

internal data class OrbitDriveVectorBotSpec(
    val id: String,
    val name: String,
    val desc: String,
    val shellLight: Color,
    val shellDark: Color,
    val armorTrim: Color,
    val visorBg: Color,
    val eyeColor: Color,
    val eyeGlow: Color,
    val orbitColorA: Color,
    val orbitColorB: Color,
    val headShape: RobotHeadShape,
    val earStyle: RobotEarStyle,
    val eyeStyle: RobotEyeStyle,
    val bodyStyle: RobotBodyStyle,
    val chestCore: RobotChestCore,
    val orbitTiltDeg: Float = -18f,
    val isFlagshipBrand: Boolean = false
)

/**
 * Flagship Orbit-Drive branded robot companion (`winged_visor`).
 * Features sculpted ceramic-white & deep-indigo winged armor, the official Orbit-Drive
 * split-horizon ring + solar-orange cursor crest on its chest, forehead chevron,
 * glossy OLED glass visor with expressive animated eyes, hovering thruster,
 * and a 3D wrap-around tilted orbital halo ring with a glowing satellite beacon.
 */
internal val FLAGSHIP_ORBIT_DRIVE_BOT = OrbitDriveVectorBotSpec(
    id = "winged_visor",
    name = "Orbit-Drive",
    desc = "Official branded bot",
    shellLight = Color(0xFFF6F8FF),
    shellDark = Color(0xFF9EB4F2),
    armorTrim = Color(0xFF1A285C),
    visorBg = Color(0xFF070C20),
    eyeColor = Color(0xFF7CE8FF),
    eyeGlow = Color(0xFFFF7A1A),
    orbitColorA = Color(0xFFFF7A1A),
    orbitColorB = Color(0xFF7C98FF),
    headShape = RobotHeadShape.CAPSULE,
    earStyle = RobotEarStyle.AERO_WINGS,
    eyeStyle = RobotEyeStyle.CUTE_PILL,
    bodyStyle = RobotBodyStyle.SLEEK_PILOT,
    chestCore = RobotChestCore.ORBIT_DRIVE_BRAND,
    orbitTiltDeg = -20f,
    isFlagshipBrand = true
)

internal val ORBIT_DRIVE_VECTOR_BOTS: List<OrbitDriveVectorBotSpec> = listOf(
    OrbitDriveVectorBotSpec(
        "od_solaris", "Solaris", "Sun-crown hover bot",
        shellLight = Color(0xFFFFF4DE), shellDark = Color(0xFFFFBA6B),
        armorTrim = Color(0xFF5A2A1A), visorBg = Color(0xFF1B1028),
        eyeColor = Color(0xFFFFE082), eyeGlow = Color(0xFFFF7A1A),
        orbitColorA = Color(0xFFFFC27A), orbitColorB = Color(0xFFFF6A10),
        headShape = RobotHeadShape.DOME, earStyle = RobotEarStyle.HALO_CROWN,
        eyeStyle = RobotEyeStyle.HAPPY_ARCH, bodyStyle = RobotBodyStyle.TEARDROP_HOVER,
        chestCore = RobotChestCore.SUN_FLARE, orbitTiltDeg = -14f
    ),
    OrbitDriveVectorBotSpec(
        "od_cobalt", "Cobalt", "Hex-armor knight bot",
        shellLight = Color(0xFFE5ECFF), shellDark = Color(0xFF6B8AFF),
        armorTrim = Color(0xFF16255C), visorBg = Color(0xFF070F2B),
        eyeColor = Color(0xFF93C5FD), eyeGlow = Color(0xFF3D5AFE),
        orbitColorA = Color(0xFF7C98FF), orbitColorB = Color(0xFF3D5AFE),
        headShape = RobotHeadShape.HEX_MECHA, earStyle = RobotEarStyle.FIN_CREST,
        eyeStyle = RobotEyeStyle.HEX_OPTICS, bodyStyle = RobotBodyStyle.MECHA_ARMOR,
        chestCore = RobotChestCore.HEX_CORE, orbitTiltDeg = 16f
    ),
    OrbitDriveVectorBotSpec(
        "od_aurora", "Aurora", "Wing-ear prism bot",
        shellLight = Color(0xFFE8FAFF), shellDark = Color(0xFFA78BFA),
        armorTrim = Color(0xFF1F2258), visorBg = Color(0xFF090E29),
        eyeColor = Color(0xFF67E8F9), eyeGlow = Color(0xFFC084FC),
        orbitColorA = Color(0xFF67E8F9), orbitColorB = Color(0xFF8B5CF6),
        headShape = RobotHeadShape.CAPSULE, earStyle = RobotEarStyle.AERO_WINGS,
        eyeStyle = RobotEyeStyle.ANIME_SPARKLE, bodyStyle = RobotBodyStyle.SLEEK_PILOT,
        chestCore = RobotChestCore.PRISM_TRI, orbitTiltDeg = -22f
    ),
    OrbitDriveVectorBotSpec(
        "od_zephyr", "Zephyr", "Jet-wing scout bot",
        shellLight = Color(0xFFECF8FF), shellDark = Color(0xFF38BDF8),
        armorTrim = Color(0xFF0B3558), visorBg = Color(0xFF06162A),
        eyeColor = Color(0xFF7DD3FC), eyeGlow = Color(0xFF0EA5E9),
        orbitColorA = Color(0xFF38BDF8), orbitColorB = Color(0xFFBAE6FD),
        headShape = RobotHeadShape.TRI_VISOR, earStyle = RobotEarStyle.AERO_WINGS,
        eyeStyle = RobotEyeStyle.VISOR_BAR, bodyStyle = RobotBodyStyle.SLEEK_PILOT,
        chestCore = RobotChestCore.JET_WING, orbitTiltDeg = -18f
    ),
    OrbitDriveVectorBotSpec(
        "od_apex", "Apex", "Orange delta mecha",
        shellLight = Color(0xFFF3F6FF), shellDark = Color(0xFF64748B),
        armorTrim = Color(0xFF1E293B), visorBg = Color(0xFF0B1020),
        eyeColor = Color(0xFFFF8C3A), eyeGlow = Color(0xFFFF5500),
        orbitColorA = Color(0xFFFF7A1A), orbitColorB = Color(0xFF9DB2FF),
        headShape = RobotHeadShape.SHIELD_HELM, earStyle = RobotEarStyle.MECHA_HORNS,
        eyeStyle = RobotEyeStyle.DIAMOND_EYES, bodyStyle = RobotBodyStyle.MECHA_ARMOR,
        chestCore = RobotChestCore.ORBIT_DRIVE_BRAND, orbitTiltDeg = 18f
    ),
    OrbitDriveVectorBotSpec(
        "od_quasar", "Quasar", "Cat-ear pulsar bot",
        shellLight = Color(0xFFFDF2FF), shellDark = Color(0xFFD8B4FE),
        armorTrim = Color(0xFF4C1D95), visorBg = Color(0xFF1B0B36),
        eyeColor = Color(0xFFFF9BD2), eyeGlow = Color(0xFFC084FC),
        orbitColorA = Color(0xFFF472B6), orbitColorB = Color(0xFF8B5CF6),
        headShape = RobotHeadShape.WIDE_OVAL, earStyle = RobotEarStyle.CAT_EARS,
        eyeStyle = RobotEyeStyle.STAR_EYES, bodyStyle = RobotBodyStyle.CAPSULE_BOT,
        chestCore = RobotChestCore.PULSAR_STAR, orbitTiltDeg = -15f
    ),
    OrbitDriveVectorBotSpec(
        "od_vortex", "Vortex", "Turbine drone bot",
        shellLight = Color(0xFFE0F7FA), shellDark = Color(0xFF22D3EE),
        armorTrim = Color(0xFF123052), visorBg = Color(0xFF061529),
        eyeColor = Color(0xFF67E8F9), eyeGlow = Color(0xFF6366F1),
        orbitColorA = Color(0xFF22D3EE), orbitColorB = Color(0xFF8B5CF6),
        headShape = RobotHeadShape.SPHERE, earStyle = RobotEarStyle.SIDE_TURBINES,
        eyeStyle = RobotEyeStyle.DUAL_RING, bodyStyle = RobotBodyStyle.ROUND_DRONE,
        chestCore = RobotChestCore.TURBINE_RING, orbitTiltDeg = 20f
    ),
    OrbitDriveVectorBotSpec(
        "od_emerald", "Emerald", "Guardian shield bot",
        shellLight = Color(0xFFECFDF5), shellDark = Color(0xFF34D399),
        armorTrim = Color(0xFF064E3B), visorBg = Color(0xFF042019),
        eyeColor = Color(0xFF6EE7B7), eyeGlow = Color(0xFF10B981),
        orbitColorA = Color(0xFF3DDC84), orbitColorB = Color(0xFF059669),
        headShape = RobotHeadShape.DOME, earStyle = RobotEarStyle.RADAR_DISH,
        eyeStyle = RobotEyeStyle.CUTE_PILL, bodyStyle = RobotBodyStyle.SHIELD_TORSO,
        chestCore = RobotChestCore.SHIELD_EMBLEM, orbitTiltDeg = -16f
    ),
    OrbitDriveVectorBotSpec(
        "od_crimson", "Crimson", "Tactical visor mecha",
        shellLight = Color(0xFFFFE4E6), shellDark = Color(0xFFFB7185),
        armorTrim = Color(0xFF3B0E1D), visorBg = Color(0xFF190710),
        eyeColor = Color(0xFFFF4D6D), eyeGlow = Color(0xFFFF7A1A),
        orbitColorA = Color(0xFFFF3B6B), orbitColorB = Color(0xFFFF7A1A),
        headShape = RobotHeadShape.HEX_MECHA, earStyle = RobotEarStyle.MECHA_HORNS,
        eyeStyle = RobotEyeStyle.VISOR_BAR, bodyStyle = RobotBodyStyle.HEAVY_TITAN,
        chestCore = RobotChestCore.CROSSHAIR, orbitTiltDeg = 14f
    ),
    OrbitDriveVectorBotSpec(
        "od_prism", "Prism", "Crystal bunny bot",
        shellLight = Color(0xFFF5F3FF), shellDark = Color(0xFF93C5FD),
        armorTrim = Color(0xFF312E81), visorBg = Color(0xFF130F33),
        eyeColor = Color(0xFFF9A8D4), eyeGlow = Color(0xFF38BDF8),
        orbitColorA = Color(0xFFF472B6), orbitColorB = Color(0xFF38BDF8),
        headShape = RobotHeadShape.CROWN_POD, earStyle = RobotEarStyle.BUNNY_EARS,
        eyeStyle = RobotEyeStyle.DIAMOND_EYES, bodyStyle = RobotBodyStyle.CAPSULE_BOT,
        chestCore = RobotChestCore.DIAMOND_GEM, orbitTiltDeg = -20f
    ),
    OrbitDriveVectorBotSpec(
        "od_comet", "Comet", "Blazing astro bot",
        shellLight = Color(0xFFFFF7ED), shellDark = Color(0xFFFDBA74),
        armorTrim = Color(0xFF1E2952), visorBg = Color(0xFF0A122E),
        eyeColor = Color(0xFFFFC27A), eyeGlow = Color(0xFF3D5AFE),
        orbitColorA = Color(0xFFFFB347), orbitColorB = Color(0xFF7C98FF),
        headShape = RobotHeadShape.ASTRO_BUBBLE, earStyle = RobotEarStyle.TWIN_ANTENNA,
        eyeStyle = RobotEyeStyle.ANIME_SPARKLE, bodyStyle = RobotBodyStyle.ASTRO_SUIT,
        chestCore = RobotChestCore.COMET_ORB, orbitTiltDeg = -24f
    ),
    OrbitDriveVectorBotSpec(
        "od_nebula", "Nebula", "Starlight pod bot",
        shellLight = Color(0xFFF3E8FF), shellDark = Color(0xFFA78BFA),
        armorTrim = Color(0xFF2E1065), visorBg = Color(0xFF130930),
        eyeColor = Color(0xFFE9D5FF), eyeGlow = Color(0xFFFF78B8),
        orbitColorA = Color(0xFFC4B5FD), orbitColorB = Color(0xFFFF78B8),
        headShape = RobotHeadShape.SPHERE, earStyle = RobotEarStyle.HEADPHONES,
        eyeStyle = RobotEyeStyle.ANIME_SPARKLE, bodyStyle = RobotBodyStyle.ROUND_DRONE,
        chestCore = RobotChestCore.CRESCENT_MOON, orbitTiltDeg = 22f
    ),
    OrbitDriveVectorBotSpec(
        "od_titan", "Titan", "Heavy boxy mecha",
        shellLight = Color(0xFFE2E8F0), shellDark = Color(0xFF64748B),
        armorTrim = Color(0xFF1E293B), visorBg = Color(0xFF090E1A),
        eyeColor = Color(0xFFFF9F43), eyeGlow = Color(0xFF60A5FA),
        orbitColorA = Color(0xFFFF7A1A), orbitColorB = Color(0xFF94A3B8),
        headShape = RobotHeadShape.BOX_CRT, earStyle = RobotEarStyle.SOLAR_PANELS,
        eyeStyle = RobotEyeStyle.HEX_OPTICS, bodyStyle = RobotBodyStyle.HEAVY_TITAN,
        chestCore = RobotChestCore.ARMOR_PLATE, orbitTiltDeg = -10f
    ),
    OrbitDriveVectorBotSpec(
        "od_spark", "Spark", "Electric mini bot",
        shellLight = Color(0xFFFEF9C3), shellDark = Color(0xFFFBBF24),
        armorTrim = Color(0xFF451A03), visorBg = Color(0xFF1C162B),
        eyeColor = Color(0xFFFDE047), eyeGlow = Color(0xFFFF7A1A),
        orbitColorA = Color(0xFFFDE047), orbitColorB = Color(0xFFFF7A1A),
        headShape = RobotHeadShape.WIDE_OVAL, earStyle = RobotEarStyle.BOLT_ANTENNAS,
        eyeStyle = RobotEyeStyle.PIXEL_SMILE, bodyStyle = RobotBodyStyle.CAPSULE_BOT,
        chestCore = RobotChestCore.BOLT_FLASH, orbitTiltDeg = 16f
    ),
    OrbitDriveVectorBotSpec(
        "od_horizon", "Horizon", "Sunset pilot bot",
        shellLight = Color(0xFFEFF2FF), shellDark = Color(0xFF818CF8),
        armorTrim = Color(0xFF1E245C), visorBg = Color(0xFF0C1232),
        eyeColor = Color(0xFFFFC27A), eyeGlow = Color(0xFF7C98FF),
        orbitColorA = Color(0xFFFF7A1A), orbitColorB = Color(0xFF7C98FF),
        headShape = RobotHeadShape.DOME, earStyle = RobotEarStyle.HEADPHONES,
        eyeStyle = RobotEyeStyle.HAPPY_ARCH, bodyStyle = RobotBodyStyle.SLEEK_PILOT,
        chestCore = RobotChestCore.HORIZON_SUN, orbitTiltDeg = -12f
    ),
    OrbitDriveVectorBotSpec(
        "od_atlas", "Atlas", "Explorer globe bot",
        shellLight = Color(0xFFE0F2FE), shellDark = Color(0xFF2DD4BF),
        armorTrim = Color(0xFF134E4A), visorBg = Color(0xFF062028),
        eyeColor = Color(0xFF5EEAD4), eyeGlow = Color(0xFF38BDF8),
        orbitColorA = Color(0xFF38BDF8), orbitColorB = Color(0xFF34D399),
        headShape = RobotHeadShape.ASTRO_BUBBLE, earStyle = RobotEarStyle.RADAR_DISH,
        eyeStyle = RobotEyeStyle.CUTE_PILL, bodyStyle = RobotBodyStyle.ASTRO_SUIT,
        chestCore = RobotChestCore.GLOBE_GRID, orbitTiltDeg = 18f
    ),
    OrbitDriveVectorBotSpec(
        "od_cipher", "Cipher", "Cyber wave CRT bot",
        shellLight = Color(0xFFCCFBF1), shellDark = Color(0xFF38BDF8),
        armorTrim = Color(0xFF0F2B46), visorBg = Color(0xFF04141F),
        eyeColor = Color(0xFF2DD4BF), eyeGlow = Color(0xFF7C98FF),
        orbitColorA = Color(0xFF2DD4BF), orbitColorB = Color(0xFF3D5AFE),
        headShape = RobotHeadShape.BOX_CRT, earStyle = RobotEarStyle.TWIN_ANTENNA,
        eyeStyle = RobotEyeStyle.PIXEL_SMILE, bodyStyle = RobotBodyStyle.SHIELD_TORSO,
        chestCore = RobotChestCore.EQ_BARS, orbitTiltDeg = -16f
    ),
    OrbitDriveVectorBotSpec(
        "od_echo", "Echo", "Sonic headphone bot",
        shellLight = Color(0xFFDBEAFE), shellDark = Color(0xFF38BDF8),
        armorTrim = Color(0xFF0C2D57), visorBg = Color(0xFF051329),
        eyeColor = Color(0xFF00E5FF), eyeGlow = Color(0xFF38BDF8),
        orbitColorA = Color(0xFF00E5FF), orbitColorB = Color(0xFF9DB2FF),
        headShape = RobotHeadShape.WIDE_OVAL, earStyle = RobotEarStyle.HEADPHONES,
        eyeStyle = RobotEyeStyle.DUAL_RING, bodyStyle = RobotBodyStyle.TEARDROP_HOVER,
        chestCore = RobotChestCore.SONAR_PING, orbitTiltDeg = 15f
    ),
    OrbitDriveVectorBotSpec(
        "od_stratos", "Stratos", "Rocket-crest bot",
        shellLight = Color(0xFFF4F7FF), shellDark = Color(0xFF7C98FF),
        armorTrim = Color(0xFF17204D), visorBg = Color(0xFF080D24),
        eyeColor = Color(0xFFFFB347), eyeGlow = Color(0xFF7C98FF),
        orbitColorA = Color(0xFFFF7A1A), orbitColorB = Color(0xFFF4F7FF),
        headShape = RobotHeadShape.SHIELD_HELM, earStyle = RobotEarStyle.FIN_CREST,
        eyeStyle = RobotEyeStyle.STAR_EYES, bodyStyle = RobotBodyStyle.SLEEK_PILOT,
        chestCore = RobotChestCore.ROCKET_CHEVRON, orbitTiltDeg = -22f
    ),
    OrbitDriveVectorBotSpec(
        "od_chrono", "Chrono", "Cyclops dial bot",
        shellLight = Color(0xFFFEF3C7), shellDark = Color(0xFF818CF8),
        armorTrim = Color(0xFF28204D), visorBg = Color(0xFF0F0E26),
        eyeColor = Color(0xFFFBBF24), eyeGlow = Color(0xFF9DB2FF),
        orbitColorA = Color(0xFFFBBF24), orbitColorB = Color(0xFF3D5AFE),
        headShape = RobotHeadShape.SPHERE, earStyle = RobotEarStyle.HALO_CROWN,
        eyeStyle = RobotEyeStyle.CYCLOPS_LENS, bodyStyle = RobotBodyStyle.ROUND_DRONE,
        chestCore = RobotChestCore.CHRONO_DIAL, orbitTiltDeg = 19f
    )
)

private val VECTOR_BOT_MAP: Map<String, OrbitDriveVectorBotSpec> = ORBIT_DRIVE_VECTOR_BOTS.associateBy { it.id }

internal fun isOrbitDriveVectorBot(id: String): Boolean = VECTOR_BOT_MAP.containsKey(id.trim().lowercase())

internal fun getOrbitDriveVectorBot(id: String): OrbitDriveVectorBotSpec? = VECTOR_BOT_MAP[id.trim().lowercase()]

/**
 * Flagship Orbit-Drive branded robot companion (`winged_visor`).
 */
@Composable
fun OrbitDriveBrandedRobot(
    orbState: VoiceOrbState = VoiceOrbState.IDLE,
    audioLevel: Float = 0f,
    animate: Boolean = true,
    robotSize: Dp = 148.dp,
    modifier: Modifier = Modifier
) {
    OrbitDriveRobotCharacterCanvas(
        spec = FLAGSHIP_ORBIT_DRIVE_BOT,
        orbState = orbState,
        audioLevel = audioLevel,
        animate = animate,
        robotSize = robotSize,
        modifier = modifier
    )
}

/**
 * Pure 120fps animated vector robot companion for all 20 Orbit-Drive bots.
 */
@Composable
fun OrbitDriveVectorBotEmblem(
    characterId: String,
    orbState: VoiceOrbState = VoiceOrbState.IDLE,
    audioLevel: Float = 0f,
    animate: Boolean = true,
    emblemSize: Dp = 62.dp,
    modifier: Modifier = Modifier
) {
    val cleanId = characterId.trim().lowercase()
    val spec = if (cleanId == "winged_visor") FLAGSHIP_ORBIT_DRIVE_BOT
    else getOrbitDriveVectorBot(cleanId) ?: ORBIT_DRIVE_VECTOR_BOTS.first()

    OrbitDriveRobotCharacterCanvas(
        spec = spec,
        orbState = orbState,
        audioLevel = audioLevel,
        animate = animate,
        robotSize = emblemSize,
        modifier = modifier
    )
}

@Composable
private fun OrbitDriveRobotCharacterCanvas(
    spec: OrbitDriveVectorBotSpec,
    orbState: VoiceOrbState,
    audioLevel: Float,
    animate: Boolean,
    robotSize: Dp,
    modifier: Modifier = Modifier
) {
    val stateSpeed = when (orbState) {
        VoiceOrbState.THINKING -> 2.0f
        VoiceOrbState.SPEAKING -> 1.6f
        VoiceOrbState.LISTENING -> 1.3f
        VoiceOrbState.IDLE -> 1.0f
    }

    val hoverPhase: Float
    val orbitAngle: Float
    val blinkCycle: Float
    val wavePhase: Float
    if (animate) {
        val inf = rememberInfiniteTransition(label = "od_robot_${spec.id}")
        val rawHover by inf.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((2100f / stateSpeed).toInt().coerceAtLeast(850), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "hover_${spec.id}"
        )
        val rawOrbit by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween((6200f / stateSpeed).toInt().coerceAtLeast(2000), easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit_${spec.id}"
        )
        val rawBlink by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "blink_${spec.id}"
        )
        val rawWave by inf.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (orbState == VoiceOrbState.SPEAKING) 420 else 1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wave_${spec.id}"
        )
        hoverPhase = rawHover
        orbitAngle = rawOrbit
        blinkCycle = rawBlink
        wavePhase = rawWave
    } else {
        hoverPhase = 0f
        orbitAngle = 42f
        blinkCycle = 0.25f
        wavePhase = 0f
    }

    val isBlinking = animate && blinkCycle > 0.945f && orbState != VoiceOrbState.SPEAKING
    val liveEyeColor = when (orbState) {
        VoiceOrbState.LISTENING -> OrbitDriveBrandColors.VerifiedEmerald
        VoiceOrbState.THINKING -> Color(0xFF7CE8FF)
        VoiceOrbState.SPEAKING -> spec.eyeColor
        VoiceOrbState.IDLE -> spec.eyeColor
    }
    val liveGlowColor = when (orbState) {
        VoiceOrbState.LISTENING -> OrbitDriveBrandColors.VerifiedEmerald
        VoiceOrbState.THINKING -> OrbitDriveBrandColors.OrbitBright
        VoiceOrbState.SPEAKING -> spec.eyeGlow
        VoiceOrbState.IDLE -> spec.eyeGlow
    }
    val amp = audioLevel.coerceIn(0f, 1f)
    val phaseRad = (orbitAngle / 180f * PI).toFloat()

    Canvas(
        modifier = modifier
            .size(robotSize)
            .semantics { contentDescription = "${spec.name} robot companion" }
    ) {
        val u = size.minDimension
        val cx = size.width / 2f
        val bobY = hoverPhase * u * 0.028f
        val baseCy = size.height * 0.50f + bobY

        // Soft ambient backdrop aura strictly inside bounds
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    liveGlowColor.copy(alpha = if (spec.isFlagshipBrand) 0.28f else 0.22f + amp * 0.14f),
                    spec.orbitColorB.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(cx, baseCy - u * 0.04f),
                radius = u * 0.49f
            ),
            radius = u * 0.49f,
            center = Offset(cx, baseCy - u * 0.04f)
        )

        // Ground hover shadow (shrinks subtly as robot floats up)
        val shadowScale = (1f - hoverPhase * 0.14f).coerceIn(0.76f, 1.15f)
        drawOval(
            color = Color.Black.copy(alpha = 0.34f * shadowScale),
            topLeft = Offset(cx - u * 0.18f * shadowScale, size.height * 0.895f),
            size = Size(u * 0.36f * shadowScale, u * 0.055f * shadowScale)
        )

        // Orbit ring BACK half (gives genuine 3D wrap-around behind the robot!)
        drawOrbitalRingHalf(
            cx = cx,
            cy = baseCy - u * 0.03f,
            rx = u * 0.43f,
            ry = u * 0.125f,
            tiltDeg = spec.orbitTiltDeg,
            isFront = false,
            colorA = spec.orbitColorA,
            colorB = spec.orbitColorB,
            strokeW = (u * (if (spec.isFlagshipBrand) 0.026f else 0.020f)).coerceAtLeast(1.3f)
        )

        // Satellite dot when traveling behind the robot
        if (sin(phaseRad) < 0f) {
            drawOrbitSatellite(
                cx = cx,
                cy = baseCy - u * 0.03f,
                rx = u * 0.43f,
                ry = u * 0.125f,
                tiltDeg = spec.orbitTiltDeg,
                phaseRad = phaseRad,
                u = u,
                color = liveGlowColor
            )
        }

        // Hover plasma thruster beneath torso
        val flameH = u * (0.085f + (if (orbState == VoiceOrbState.SPEAKING) 0.04f else 0.015f) * (wavePhase * 0.5f + 0.5f) + amp * 0.04f)
        drawHoverThruster(cx = cx, topY = baseCy + u * 0.285f, width = u * 0.13f, height = flameH, color = liveGlowColor)

        // Body & articulated floating arms
        drawRobotArms(spec = spec, cx = cx, torsoCy = baseCy + u * 0.155f, u = u, wavePhase = wavePhase, orbState = orbState, accent = liveGlowColor)
        drawRobotBody(spec = spec, cx = cx, torsoCy = baseCy + u * 0.155f, u = u, glowColor = liveGlowColor, amp = amp, orbitAngle = orbitAngle)

        // Subtle neck collar + chin AO shadow
        drawOval(
            color = spec.armorTrim,
            topLeft = Offset(cx - u * 0.095f, baseCy + u * 0.005f),
            size = Size(u * 0.19f, u * 0.055f)
        )
        drawOval(
            color = liveGlowColor.copy(alpha = 0.55f),
            topLeft = Offset(cx - u * 0.068f, baseCy + u * 0.018f),
            size = Size(u * 0.136f, u * 0.022f)
        )

        // Slight head tilt during thinking or listening
        val headTilt = when (orbState) {
            VoiceOrbState.THINKING -> -5f + wavePhase * 2.5f
            VoiceOrbState.LISTENING -> 4f + wavePhase * 1.8f
            VoiceOrbState.SPEAKING -> wavePhase * 2.2f
            VoiceOrbState.IDLE -> wavePhase * 1.5f
        }
        val headCx = cx
        val headCy = baseCy - u * 0.165f
        withTransform({ rotate(degrees = headTilt, pivot = Offset(headCx, headCy + u * 0.10f)) }) {
            // Ears / wings / horns / antennas / headphones behind or beside head
            drawRobotEars(spec = spec, headCx = headCx, headCy = headCy, u = u, wavePhase = wavePhase, accent = liveGlowColor, orbitAngle = orbitAngle)
            // Sculpted 3D-shaded helmet/head shell
            drawRobotHeadShell(spec = spec, headCx = headCx, headCy = headCy, u = u, accent = liveGlowColor)
            // Curved OLED glass visor with glare reflection
            drawRobotVisor(spec = spec, headCx = headCx, headCy = headCy + u * 0.012f, u = u, accent = liveGlowColor)
            // Expressive animated eyes + mouth/audio bar
            drawRobotEyesAndMouth(
                spec = spec,
                headCx = headCx,
                faceCy = headCy + u * 0.012f,
                u = u,
                eyeColor = liveEyeColor,
                accent = liveGlowColor,
                orbState = orbState,
                audioLevel = amp,
                blinking = isBlinking,
                wavePhase = wavePhase
            )
            // Flagship Orbit-Drive forehead chevron crest
            if (spec.isFlagshipBrand) {
                drawOrbitDriveForeheadCrest(headCx = headCx, topY = headCy - u * 0.18f, u = u, accent = liveGlowColor)
            }
        }

        // Orbit ring FRONT half (sweeps across in front of torso/robot!)
        drawOrbitalRingHalf(
            cx = cx,
            cy = baseCy - u * 0.03f,
            rx = u * 0.43f,
            ry = u * 0.125f,
            tiltDeg = spec.orbitTiltDeg,
            isFront = true,
            colorA = spec.orbitColorA,
            colorB = spec.orbitColorB,
            strokeW = (u * (if (spec.isFlagshipBrand) 0.026f else 0.020f)).coerceAtLeast(1.3f)
        )

        // Satellite dot when traveling in front of the robot
        if (sin(phaseRad) >= 0f) {
            drawOrbitSatellite(
                cx = cx,
                cy = baseCy - u * 0.03f,
                rx = u * 0.43f,
                ry = u * 0.125f,
                tiltDeg = spec.orbitTiltDeg,
                phaseRad = phaseRad,
                u = u,
                color = liveGlowColor
            )
        }
    }
}

private fun DrawScope.drawOrbitalRingHalf(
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
                colors = if (isFront) listOf(colorA, colorB) else listOf(colorB.copy(alpha = 0.50f), colorA.copy(alpha = 0.35f)),
                start = Offset(cx - rx, cy),
                end = Offset(cx + rx, cy)
            ),
            startAngle = if (isFront) 8f else 188f,
            sweepAngle = 164f,
            useCenter = false,
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawOrbitSatellite(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    tiltDeg: Float,
    phaseRad: Float,
    u: Float,
    color: Color
) {
    withTransform({ rotate(degrees = tiltDeg, pivot = Offset(cx, cy)) }) {
        val sx = cx + rx * cos(phaseRad)
        val sy = cy + ry * sin(phaseRad)
        drawCircle(color.copy(alpha = 0.36f), radius = (u * 0.052f).coerceAtLeast(3f), center = Offset(sx, sy))
        drawCircle(color, radius = (u * 0.026f).coerceAtLeast(1.8f), center = Offset(sx, sy))
        drawCircle(Color.White, radius = (u * 0.011f).coerceAtLeast(0.9f), center = Offset(sx, sy))
    }
}
