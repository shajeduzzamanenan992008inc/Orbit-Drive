package ai.orbitdrive.agent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.ui.theme.SpaceMonoLabelFamily
import ai.orbitdrive.agent.ui.theme.pressBounce

/**
 * Primary 4-tab Aerospace Command Deck navigation architecture.
 * Replaces the old 2-row header + hidden Macros tab + buried Settings modal sheet.
 */
internal enum class OrbitDriveCommandTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    COMMAND(
        label = "Command",
        selectedIcon = Icons.Rounded.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_tab_command"
    ),
    CHAT(
        label = "Chat",
        selectedIcon = Icons.Rounded.Forum,
        unselectedIcon = Icons.Outlined.Forum,
        testTag = "nav_tab_chat"
    ),
    STUDIO(
        label = "Studio",
        selectedIcon = Icons.Rounded.AutoAwesomeMosaic,
        unselectedIcon = Icons.Outlined.AutoAwesomeMosaic,
        testTag = "nav_tab_studio"
    ),
    CONTROL(
        label = "Control",
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_tab_control"
    )
}

/**
 * Clean single-row aerospace top bar shared across the primary Command Deck shell.
 */
@Composable
internal fun OrbitDriveTopBarShell(
    isLive: Boolean,
    isDark: Boolean,
    versionName: String,
    onOpenAiCenter: () -> Unit,
    onOpenQuickTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = if (isLive) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.DriveOrange
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            OrbitDriveBrandMark(size = 34.dp)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OrbitDriveWordmark(fontSize = 16.5.sp, letterSpacing = 1.3.sp)
                    Surface(
                        shape = CircleShape,
                        color = OrbitDriveBrandColors.DriveOrange.copy(alpha = if (isDark) 0.14f else 0.10f),
                        border = BorderStroke(0.8.dp, OrbitDriveBrandColors.DriveOrange.copy(alpha = 0.50f))
                    ) {
                        Text(
                            text = "v$versionName",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = SpaceMonoLabelFamily,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) OrbitDriveBrandColors.DrivePeach else OrbitDriveBrandColors.DriveDeepOrange,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = if (isLive) "AUTONOMOUS · LIVE" else "READY · STANDBY",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    darkMode = isDark,
                    modifier = Modifier
                        .size(48.dp)
                        .pressBounce(onClick = onOpenAiCenter)
                        .testTag("open_ai_provider_center_button")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = "AI Provider Center",
                            tint = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isDark) OrbitDriveBrandColors.DeepVoid else Color.White)
                        .padding(1.2.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }
            LiquidGlassSurface(
                shape = CircleShape,
                shadowElevation = 4.dp,
                darkMode = isDark,
                modifier = Modifier
                    .size(48.dp)
                    .pressBounce(onClick = onOpenQuickTools)
                    .testTag("open_quick_tools_button")
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Quick Tools",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact 4-action telemetry deck placed on the Command tab for 1-tap access to flagship workflows.
 */
@Composable
internal fun OrbitDriveQuickDeck(
    macroCount: Int,
    onStartLiveCall: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenAiCenter: () -> Unit,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val borderColor = if (isDark) OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.85f) else Color(0xFFD6E0F5)
    val surfaceColor = if (isDark) OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.94f)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            QuickDeckTile(
                icon = Icons.Rounded.Call,
                label = "Live Call",
                accent = OrbitDriveBrandColors.DriveOrange,
                isDark = isDark,
                testTag = "quick_deck_live_call",
                onClick = onStartLiveCall,
                modifier = Modifier.weight(1f)
            )
            QuickDeckTile(
                icon = Icons.Rounded.AutoAwesomeMosaic,
                label = if (macroCount > 0) "Studio ($macroCount)" else "Studio",
                accent = OrbitDriveBrandColors.OrbitBright,
                isDark = isDark,
                testTag = "quick_deck_studio",
                onClick = onOpenStudio,
                modifier = Modifier.weight(1f)
            )
            QuickDeckTile(
                icon = Icons.Rounded.Memory,
                label = "AI Hub",
                accent = OrbitDriveBrandColors.OrbitIndigo,
                isDark = isDark,
                testTag = "quick_deck_ai_hub",
                onClick = onOpenAiCenter,
                modifier = Modifier.weight(1f)
            )
            QuickDeckTile(
                icon = Icons.Rounded.GridView,
                label = "Tools",
                accent = OrbitDriveBrandColors.VerifiedEmerald,
                isDark = isDark,
                testTag = "quick_deck_tools",
                onClick = onOpenTools,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickDeckTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    isDark: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (isDark) 0.18f else 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Floating Aerospace Command Navigation Bar with animated pill indicator and strict 48dp+ touch targets.
 */
@Composable
internal fun OrbitDriveCommandNavBar(
    selectedTab: OrbitDriveCommandTab,
    isLive: Boolean,
    onSelectTab: (OrbitDriveCommandTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val barColor = if (isDark) {
        OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.96f)
    } else {
        Color.White.copy(alpha = 0.96f)
    }
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            OrbitDriveBrandColors.OrbitBright.copy(alpha = if (isDark) 0.42f else 0.25f),
            OrbitDriveBrandColors.OrbitBorder.copy(alpha = if (isDark) 0.68f else 0.30f),
            OrbitDriveBrandColors.DriveOrange.copy(alpha = if (isDark) 0.38f else 0.22f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = barColor,
            border = BorderStroke(1.dp, borderBrush),
            shadowElevation = if (isDark) 14.dp else 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                OrbitDriveCommandTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint by animateColorAsState(
                        targetValue = when {
                            isSelected && isDark -> OrbitDriveBrandColors.OrbitWhite
                            isSelected -> OrbitDriveBrandColors.OrbitIndigo
                            isDark -> OrbitDriveBrandColors.IceHairline.copy(alpha = 0.56f)
                            else -> Color(0xFF52607D)
                        },
                        animationSpec = tween(180),
                        label = "nav_tint_${tab.name}"
                    )
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (isSelected) 22.dp else 0.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "nav_indicator_${tab.name}"
                    )
                    val pillColor by animateColorAsState(
                        targetValue = when {
                            isSelected && isDark -> OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.30f)
                            isSelected -> OrbitDriveBrandColors.OrbitIndigo.copy(alpha = 0.12f)
                            else -> Color.Transparent
                        },
                        animationSpec = tween(180),
                        label = "nav_pill_${tab.name}"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            )
                            .testTag(tab.testTag),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                    tint = tint,
                                    modifier = Modifier.size(21.dp)
                                )
                                if (tab == OrbitDriveCommandTab.CONTROL && !isLive) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(OrbitDriveBrandColors.DriveOrange)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = tint,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(indicatorWidth)
                                    .height(2.dp)
                                    .clip(CircleShape)
                                    .background(OrbitDriveBrandColors.DriveOrange)
                            )
                        }
                    }
                }
            }
        }
    }
}
