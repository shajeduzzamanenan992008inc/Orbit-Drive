package ai.orbitdrive.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun CreatorChannelRow(youtube: Boolean, original: Boolean, open: () -> Unit) {
    val platform = if (youtube) "YouTube" else "WhatsApp"
    val title = if (!original) "$platform channel" else if (youtube) "Dipeshkyd" else "Deep X"
    val action = if (youtube) "Subscribe" else "Follow"
    val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
    val badgeColor = if (youtube) OrbitDriveBrandColors.DriveOrange else OrbitDriveBrandColors.VerifiedEmerald
    val buttonContainer = if (youtube) {
        if (dark) OrbitDriveBrandColors.OrbitIndigo else OrbitDriveBrandColors.DeepNavy
    } else {
        if (dark) OrbitDriveBrandColors.VerifiedEmerald else Color(0xFF006C43)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 268.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val cta: @Composable () -> Unit = {
            Button(
                onClick = open,
                shape = CircleShape,
                modifier = if (stacked) Modifier.fillMaxWidth() else Modifier,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonContainer,
                    contentColor = Color.White
                )
            ) {
                Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(
                            onClickLabel = "Open $platform channel",
                            onClick = open
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(badgeColor.copy(alpha = if (dark) 0.22f else 0.14f))
                    ) {
                        Icon(
                            imageVector = if (youtube) Icons.Rounded.PlayArrow else Icons.Rounded.NotificationsActive,
                            contentDescription = platform,
                            tint = badgeColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (original) {
                            Text(
                                platform,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (!stacked) cta()
            }
            if (stacked) cta()
        }
    }
}
