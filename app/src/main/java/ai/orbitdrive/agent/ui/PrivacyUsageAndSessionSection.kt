package ai.orbitdrive.agent.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.brain.AutonomousScreenAgent
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.FreehandDrawingState
import ai.orbitdrive.agent.control.AndroidControlShortcuts
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.SkydiveUsageTracker
import ai.orbitdrive.agent.service.McpState
import java.util.Locale

/**
 * Surfaces Skydive-aligned privacy retention notes, usage threshold progress & pause/resume
 * (preserving draft input), configurable Ctrl+Shift shortcut key, distinct Stop Task vs
 * Quit Session controls, and a sanitized Feedback/Report Problem draft.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivacyUsageAndSessionSection(
    context: Context,
    currentDraft: String,
    onRestoreDraft: (String) -> Unit,
    onStatusNote: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val usage by SkydiveUsageTracker.state.collectAsState()
    val cuState by AndroidComputerUseEngine.taskState.collectAsState()
    var shortcutKey by remember { mutableStateOf(AgentPrefs.getAssistantShortcutKey(context)) }

    LaunchedEffect(Unit) {
        SkydiveUsageTracker.load(context)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("privacy_usage_session_panel"),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Session Lifecycle: Stop Task vs Hide Overlay vs Quit Whole Session
            Text(
                text = "Session & overlay lifecycle",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        AutonomousScreenAgent.emergencyStop("Task stopped by user (session stays open).")
                        AndroidComputerUseEngine.emergencyStop("Task stopped by user (session stays open).")
                        onStatusNote("Current task stopped. Your assistant session remains open.")
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lifecycle_stop_task_only_button")
                ) {
                    Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Stop task only")
                }
                OutlinedButton(
                    onClick = {
                        val curOv = cuState.overlaySettings
                        AndroidComputerUseEngine.updateOverlaySettings(curOv.copy(annotationsVisible = !curOv.annotationsVisible))
                        if (curOv.annotationsVisible) FreehandDrawingState.clearPointer()
                        onStatusNote(if (curOv.annotationsVisible) "Overlay annotations hidden." else "Overlay annotations visible.")
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lifecycle_toggle_overlay_button")
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text(if (cuState.overlaySettings.annotationsVisible) "Hide overlay" else "Show overlay")
                }
                FilledTonalButton(
                    onClick = {
                        AutonomousScreenAgent.emergencyStop("Session closed by user.")
                        AndroidComputerUseEngine.emergencyStop("Session closed by user.")
                        FreehandDrawingState.clearPointer()
                        McpState.setLiveCall(false)
                        McpState.setLiveModeLabel("")
                        ai.orbitdrive.agent.vision.MediaProjectionSessionController.shared.stopAndRelease("Session closed.")
                        onStatusNote("Session closed; screen capture, pointer, and live session stopped.")
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.errorContainer,
                        contentColor = colors.onErrorContainer
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lifecycle_quit_session_button")
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Quit session")
                }
            }

            // 2. Configurable Ctrl+Shift assistant shortcut key
            Text(
                text = "Assistant toggle shortcut (hardware keyboard)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AndroidControlShortcuts.SUPPORTED_MODALITY_KEYS.forEach { key ->
                    FilterChip(
                        selected = shortcutKey == key,
                        onClick = {
                            shortcutKey = key
                            AgentPrefs.setAssistantShortcutKey(context, key)
                            onStatusNote("Mode toggle shortcut set to Ctrl+Shift+$key")
                        },
                        label = { Text("Ctrl+Shift+$key") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("shortcut_key_${key.lowercase(Locale.US)}")
                    )
                }
            }

            // 3. Usage, Background Listening Notice & Threshold Pause
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Usage & listening threshold (today)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                TextButton(
                    onClick = {
                        SkydiveUsageTracker.resetDailyCounters(context)
                        onStatusNote("Daily usage counters reset.")
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("usage_reset_counters_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("Reset")
                }
            }
            Text(
                text = String.format(
                    Locale.US,
                    "Listening: %.1f min (background %.1f min) • Tasks: %d",
                    usage.totalMinutesToday,
                    usage.backgroundMinutesToday,
                    usage.taskTurnsToday
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                modifier = Modifier.testTag("usage_summary_text")
            )
            if (usage.thresholdMinutes > 0) {
                LinearProgressIndicator(
                    progress = { usage.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usage_threshold_progress")
                )
            }
            Text(
                text = "Background listening and active tasks may count toward your AI provider's usage/billing. Choose a pause limit below:",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SkydiveUsageTracker.THRESHOLD_OPTIONS_MINUTES.forEach { mins ->
                    FilterChip(
                        selected = usage.thresholdMinutes == mins,
                        onClick = {
                            SkydiveUsageTracker.setThresholdMinutes(context, mins)
                            if (mins > 0 && currentDraft.isNotBlank()) {
                                SkydiveUsageTracker.preserveDraft(currentDraft)
                            }
                        },
                        label = { Text(if (mins == 0) "Off" else "${mins}m pause") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("usage_threshold_$mins")
                    )
                }
            }
            if (usage.pausedForThreshold) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usage_pause_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.PauseCircle,
                                contentDescription = null,
                                tint = colors.onTertiaryContainer
                            )
                            Text(
                                text = usage.lastNotice.ifBlank { "Paused at your listening threshold. Draft saved." },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onTertiaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    val draft = SkydiveUsageTracker.continueAfterThreshold(context)
                                    if (draft.isNotBlank()) onRestoreDraft(draft)
                                    onStatusNote("Resumed past usage threshold; draft restored.")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("usage_pause_continue_button")
                            ) {
                                Text("Continue")
                            }
                            OutlinedButton(
                                onClick = {
                                    SkydiveUsageTracker.stopAtThreshold(context)
                                    AndroidComputerUseEngine.emergencyStop("Stopped at usage threshold.")
                                    onStatusNote("Stopped at usage threshold.")
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("usage_pause_stop_button")
                            ) {
                                Text("Stop")
                            }
                        }
                    }
                }
            }

            // 4. Privacy & Data Retention Transparency
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_policy_summary_card")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.PrivacyTip,
                            contentDescription = "Privacy notice",
                            tint = colors.primary
                        )
                        Text(
                            text = "Privacy & data handling",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "• Live screen video and microphone audio are processed transiently in memory during active sessions — raw video/audio is never saved to disk by Orbit-Drive.\n" +
                            "• Live media stops immediately when you quit or revoke permission.\n" +
                            "• Only text task summaries, redacted audit logs, and memories you approve are stored locally. Reset Memory never deletes unrelated app files or external accounts.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // 5. Report Problem / Feedback (sanitized diagnostics — zero secrets/raw media)
            OutlinedButton(
                onClick = {
                    val report = buildString {
                        appendLine("Orbit-Drive Feedback / Issue Report")
                        appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                        appendLine("Build mode: ${if (BuildConfig.ENABLE_SCREEN_CONTROL) "screen-control" else "play-safe"}")
                        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                        appendLine("Active state: ${cuState.state.name}")
                        appendLine("Modality: ${cuState.inputModality}")
                        appendLine("Screen stream: ${cuState.screenStreamState}")
                        appendLine("(No API keys, tokens, screen images, or audio included.)")
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Orbit-Drive Feedback (${BuildConfig.VERSION_NAME})")
                        putExtra(Intent.EXTRA_TEXT, report)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val ok = runCatching {
                        context.startActivity(
                            Intent.createChooser(shareIntent, "Send sanitized feedback").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    }.getOrDefault(false)
                    onStatusNote(if (ok) "Opened sanitized feedback draft (no secrets or media attached)." else "No email or share app found for feedback.")
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("report_problem_feedback_button")
            ) {
                Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("Report problem / feedback")
            }
        }
    }
}
