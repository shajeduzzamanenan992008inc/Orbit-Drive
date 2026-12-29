package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import ai.orbitdrive.agent.brain.AutonomousAgentPhase
import ai.orbitdrive.agent.brain.AutonomousScreenAgent
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.computeruse.AndroidScreenObservationProvider
import ai.orbitdrive.agent.computeruse.ComputerUseSessionStore
import ai.orbitdrive.agent.computeruse.ComputerUseState
import ai.orbitdrive.agent.computeruse.ExecutionProfile
import ai.orbitdrive.agent.core.ActivityJournal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real-time Live Agent Activity, Step Verification Timeline, Human Takeover, Emergency Stop,
 * live bidirectional redirect bar, overlay styling, custom boundary rules, and 7-day ActivityJournal view.
 * Reflects strictly actual runtime state from [AndroidComputerUseEngine.taskState] & [AutonomousScreenAgent.state].
 */
@Composable
internal fun LiveAgentActivityPanel(context: Context) {
    val snapshot by AutonomousScreenAgent.state.collectAsState()
    val cuState by AndroidComputerUseEngine.taskState.collectAsState()
    val colors = MaterialTheme.colorScheme
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    var liveDirectionDraft by remember { mutableStateOf("") }
    var showCustomRules by remember { mutableStateOf(false) }
    var rulesDraft by remember(cuState.customInstructions) { mutableStateOf(cuState.customInstructions) }

    val recentAudit = remember(snapshot.steps.size, snapshot.phase, cuState.steps.size) {
        ActivityJournal.recent(context, limit = 8)
    }
    val capabilities = remember(cuState.state, cuState.executionProfile) {
        AndroidScreenObservationProvider.inspectCapabilities(context)
    }
    val recoverableSession = remember(cuState.state, cuState.taskId) {
        if (cuState.state == ComputerUseState.IDLE) ComputerUseSessionStore.load(context) else null
    }

    val isRunning = snapshot.isRunning || cuState.isRunning
    val activePhaseLabel = if (cuState.state != ComputerUseState.IDLE) {
        cuState.state.name
    } else snapshot.phase.name

    val phaseColor = when {
        cuState.state == ComputerUseState.COMPLETED ||
            snapshot.phase == AutonomousAgentPhase.COMPLETED -> colors.primary
        cuState.state in setOf(ComputerUseState.FAILED, ComputerUseState.CANCELLED) ||
            snapshot.phase in setOf(AutonomousAgentPhase.FAILED, AutonomousAgentPhase.CANCELLED) -> colors.error
        activePhaseLabel == "IDLE" -> colors.onSurfaceVariant
        else -> colors.tertiary
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceVariant.copy(alpha = 0.50f),
        border = BorderStroke(1.dp, phaseColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_agent_activity_panel")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Agent Activity",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "State: $activePhaseLabel • ${cuState.inputModality}" +
                            (if (cuState.liveAudioActive) " Live" else "") +
                            " • Profile: ${cuState.executionProfile.label}" +
                            (if (cuState.screenStreamState != "IDLE") " • Stream: ${cuState.screenStreamState} (${cuState.screenStreamFrames}f)" else "") +
                            if (snapshot.verificationStatus.isNotBlank()) " • ${snapshot.verificationStatus}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = phaseColor
                    )
                }
                if (isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { AndroidComputerUseEngine.triggerUserTakeover("Manual takeover from Live Agent Activity.") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_agent_takeover_button")
                        ) {
                            Text("Take over")
                        }
                        TextButton(
                            onClick = { AndroidComputerUseEngine.pause("Paused by user from Live Agent Activity.") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_agent_pause_button")
                        ) {
                            Text("Pause")
                        }
                        FilledTonalButton(
                            onClick = { AutonomousScreenAgent.emergencyStop("Stopped by user from Live Agent Activity.") },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.errorContainer,
                                contentColor = colors.onErrorContainer
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_agent_emergency_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = "Emergency stop autonomous agent",
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text("Stop")
                        }
                    }
                } else if (cuState.state == ComputerUseState.PAUSED || cuState.state == ComputerUseState.USER_TAKEOVER) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = { AndroidComputerUseEngine.handBackToAgent(userConfirmed = true) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_agent_resume_button")
                        ) {
                            Text("Resume")
                        }
                        TextButton(
                            onClick = {
                                AndroidComputerUseEngine.clearPersistedSession(context)
                                AndroidComputerUseEngine.clearTaskHistory()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_agent_clear_history_button")
                        ) {
                            Text("Clear")
                        }
                    }
                } else if (recoverableSession != null) {
                    TextButton(
                        onClick = { AndroidComputerUseEngine.restoreRecoverableSession(context) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_agent_restore_session_button")
                    ) {
                        Text("Restore")
                    }
                } else if (cuState.goal.isNotBlank() || cuState.steps.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            AndroidComputerUseEngine.clearPersistedSession(context)
                            AndroidComputerUseEngine.clearTaskHistory()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_agent_clear_history_button")
                    ) {
                        Text("Clear")
                    }
                }
            }

            Text(
                text = capabilities.summary,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("live_agent_capabilities_text")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExecutionProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = cuState.executionProfile == profile,
                        onClick = { AndroidComputerUseEngine.setExecutionProfile(profile) },
                        label = { Text(profile.label) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("execution_profile_${profile.name.lowercase(Locale.US)}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ov = cuState.overlaySettings
                FilterChip(
                    selected = ov.annotationsVisible,
                    onClick = {
                        AndroidComputerUseEngine.updateOverlaySettings(ov.copy(annotationsVisible = !ov.annotationsVisible))
                    },
                    label = { Text(if (ov.annotationsVisible) "Overlay On" else "Overlay Off") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("overlay_annotations_toggle_chip")
                )
                FilterChip(
                    selected = ov.animationsEnabled,
                    onClick = {
                        AndroidComputerUseEngine.updateOverlaySettings(ov.copy(animationsEnabled = !ov.animationsEnabled))
                    },
                    label = { Text(if (ov.animationsEnabled) "Motion On" else "Motion Off") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("overlay_motion_toggle_chip")
                )
                FilterChip(
                    selected = ov.accentColorHex.equals("#34D399", ignoreCase = true),
                    onClick = {
                        val nextColor = if (ov.accentColorHex.equals("#34D399", ignoreCase = true)) "#70EEFF" else "#34D399"
                        AndroidComputerUseEngine.updateOverlaySettings(ov.copy(accentColorHex = nextColor))
                    },
                    label = { Text(if (ov.accentColorHex.equals("#34D399", ignoreCase = true)) "Jade" else "Cyan") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("overlay_color_cycle_chip")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ov = cuState.overlaySettings
                FilterChip(
                    selected = ov.highlightStyle != "spotlight",
                    onClick = {
                        val nextStyle = when (ov.highlightStyle) {
                            "spotlight" -> "ring"
                            "ring" -> "corners"
                            else -> "spotlight"
                        }
                        AndroidComputerUseEngine.updateOverlaySettings(ov.copy(highlightStyle = nextStyle))
                    },
                    label = { Text("Style: ${ov.highlightStyle.replaceFirstChar { it.uppercase() }}") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("overlay_style_cycle_chip")
                )
                FilterChip(
                    selected = ov.textScale > 1.01f || ov.textScale < 0.99f,
                    onClick = {
                        val nextScale = when {
                            ov.textScale < 0.95f -> 1.0f
                            ov.textScale < 1.15f -> 1.2f
                            ov.textScale < 1.3f -> 1.35f
                            else -> 0.9f
                        }
                        AndroidComputerUseEngine.updateOverlaySettings(ov.copy(textScale = nextScale))
                    },
                    label = { Text(String.format(Locale.US, "Text %.1fx", ov.textScale)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("overlay_text_scale_chip")
                )
                FilterChip(
                    selected = showCustomRules || cuState.customInstructions.isNotBlank(),
                    onClick = { showCustomRules = !showCustomRules },
                    label = { Text(if (cuState.blockedKeywords.isNotEmpty()) "Rules (${cuState.blockedKeywords.size})" else "Rules") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("custom_rules_toggle_chip")
                )
            }

            if (showCustomRules) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = rulesDraft,
                        onValueChange = { rulesDraft = it.take(360) },
                        label = { Text("Custom rules (e.g. block: checkout, uninstall)") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_rules_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (cuState.blockedKeywords.isEmpty()) {
                                "Built-in safety floor always active."
                            } else {
                                "Active boundaries: ${cuState.blockedKeywords.joinToString(", ")}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                AndroidComputerUseEngine.setCustomInstructions(rulesDraft)
                                AndroidComputerUseEngine.persistSession(context)
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("custom_rules_save_button")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = liveDirectionDraft,
                    onValueChange = { liveDirectionDraft = it.take(200) },
                    label = { Text(if (isRunning) "Redirect or guide agent…" else "Enter instruction or Bangla/English command…") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("live_direction_input")
                )
                IconButton(
                    onClick = {
                        val text = liveDirectionDraft.trim()
                        if (text.isNotEmpty()) {
                            AndroidComputerUseEngine.switchModality("TEXT")
                            AndroidComputerUseEngine.applyLiveFeedback(text)
                            liveDirectionDraft = ""
                        }
                    },
                    modifier = Modifier.testTag("live_direction_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send live instruction to agent"
                    )
                }
            }

            if (cuState.partialTranscript.isNotBlank()) {
                Text(
                    text = "Listening: \"${cuState.partialTranscript}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary
                )
            }

            val goalText = cuState.goal.ifBlank { snapshot.goal }
            if (goalText.isNotBlank()) {
                Text(
                    text = "Goal: $goalText",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    text = "No autonomous screen task has run in this session yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }

            cuState.activeMultiAppPlan?.let { plan ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surface.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("multi_app_plan_card")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Multi-app plan (${plan.steps.size} steps, rev ${cuState.redirectRevision})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        plan.steps.forEach { st ->
                            val statusPrefix = when {
                                st.index in cuState.completedStepIndices -> "✓"
                                st.index in cuState.invalidatedStepIndices -> "✕"
                                else -> "○"
                            }
                            val condSuffix = if (st.condition.isNotBlank()) " [if ${st.condition}]" else ""
                            val riskSuffix = if (st.requiresConfirmation) " [confirm]" else ""
                            Text(
                                text = "$statusPrefix #${st.index + 1} ${st.description}$condSuffix$riskSuffix",
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    st.index in cuState.completedStepIndices -> colors.primary
                                    st.index in cuState.invalidatedStepIndices -> colors.onSurfaceVariant
                                    st.requiresConfirmation -> colors.tertiary
                                    else -> colors.onSurface
                                }
                            )
                        }
                    }
                }
            }

            val appText = cuState.currentApp.ifBlank { snapshot.currentApp }
            if (appText.isNotBlank()) {
                Text(
                    text = "App: $appText" + if (cuState.currentScreen.isNotBlank()) " • Screen: ${cuState.currentScreen}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (cuState.observationSummary.isNotBlank()) {
                Text(
                    text = "Observation: ${cuState.observationSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (cuState.reasoningSummary.isNotBlank()) {
                Text(
                    text = "Action note: ${cuState.reasoningSummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface
                )
            }
            val plannedText = cuState.plannedAction.ifBlank { snapshot.currentAction }
            if (plannedText.isNotBlank()) {
                Text(
                    text = "Planned action: $plannedText" +
                        if (cuState.groundedTargetLabel.isNotBlank()) " → ${cuState.groundedTargetLabel}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface
                )
            }
            if (cuState.appTrail.size > 1) {
                Text(
                    text = "App flow: ${cuState.appTrail.joinToString(" → ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (cuState.confirmationPrompt.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Confirmation required: ${cuState.confirmationPrompt}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onTertiaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            if (cuState.recoveryNote.isNotBlank()) {
                Text(
                    text = "Recovery: ${cuState.recoveryNote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.error
                )
            }
            if (cuState.metrics.endToEndMs > 0L) {
                Text(
                    text = "Latency: ground=${cuState.metrics.observationToGroundingMs}ms • act=${cuState.metrics.groundingToActionMs}ms • verify=${cuState.metrics.actionToVerificationMs}ms • total=${cuState.metrics.endToEndMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            val totalSteps = if (snapshot.maxSteps > 0) snapshot.maxSteps else cuState.maxSteps
            val currentStepNum = if (snapshot.maxSteps > 0) snapshot.stepNumber else cuState.stepNumber
            if (totalSteps > 0) {
                val progress = (currentStepNum.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Step $currentStepNum of $totalSteps",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            if (snapshot.lastError.isNotBlank()) {
                Text(
                    text = snapshot.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error
                )
            }

            if (snapshot.steps.isNotEmpty() || cuState.steps.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Step Timeline",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (snapshot.steps.isNotEmpty()) {
                    snapshot.steps.takeLast(8).reversed().forEach { step ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = if (step.verified) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = if (step.verified) "Verified step" else "Unverified or failed step",
                                tint = if (step.verified) colors.primary else colors.error
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${step.stepNumber} ${step.action} ${step.target}".trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${if (step.verified) "Verified" else if (step.succeeded) "Unconfirmed" else "Failed"} • ${step.evidence}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    cuState.steps.takeLast(8).reversed().forEach { step ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = if (step.verified) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = if (step.verified) "Verified step" else "Unverified or failed step",
                                tint = if (step.verified) colors.primary else colors.error
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${step.stepNumber} ${step.actionType} ${step.targetLabel}".trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${step.status} • ${step.evidence}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (recentAudit.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Audit Log (last 7 days)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                recentAudit.forEach { entry ->
                    Text(
                        text = "${timeFmt.format(Date(entry.at))} [${entry.kind}] ${entry.summary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}
