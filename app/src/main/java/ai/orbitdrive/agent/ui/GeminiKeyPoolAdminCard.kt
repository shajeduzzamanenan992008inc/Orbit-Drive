package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyHealthState
import ai.orbitdrive.agent.core.GeminiKeyRecord
import ai.orbitdrive.agent.core.GeminiKeySelectionStrategy
import ai.orbitdrive.agent.core.GeminiKeySwitchEvent
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Admin UI for Orbit-Drive's unlimited Multi-Gemini API Key Pool & Intelligent Failover engine.
 *
 * Displays only masked fingerprints and redacted diagnostics — raw API keys are never rendered.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeminiKeyPoolAdminCard(context: Context) {
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(context) {
        GeminiApiKeyManager.ensureLoaded(context)
    }
    val snap by GeminiApiKeyManager.snapshot.collectAsStateWithLifecycle()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val hasActiveCooldown = remember(snap.keys, nowMs) {
        snap.keys.any { it.isInCooldown(nowMs) }
    }
    LaunchedEffect(hasActiveCooldown) {
        while (hasActiveCooldown) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    var expanded by remember { mutableStateOf(true) }
    var showHistory by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingKey by remember { mutableStateOf<GeminiKeyRecord?>(null) }
    var deletingKey by remember { mutableStateOf<GeminiKeyRecord?>(null) }
    var statusBanner by remember { mutableStateOf("") }

    val readyCount = snap.keys.count { it.isEligible(nowMs) }
    val coolingCount = snap.keys.count { it.enabled && it.isInCooldown(nowMs) }
    val errorCount = snap.keys.count {
        it.enabled && (it.healthState == GeminiKeyHealthState.INVALID || it.healthState == GeminiKeyHealthState.AUTH_ERROR)
    }
    val activeKey = snap.keys.firstOrNull { it.id == snap.activeKeyId }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_key_pool_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = "Gemini Key Pool",
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Gemini Key Pool & Failover",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "${snap.keys.size} key(s) · Unlimited · $readyCount ready · $coolingCount cooling",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("gemini_pool_expand_button")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse key pool" else "Expand key pool",
                        tint = colors.onSurfaceVariant
                    )
                }
            }

            // Summary KPI pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PoolBadge("Total: ${snap.keys.size}", colors.secondaryContainer, colors.onSecondaryContainer)
                PoolBadge("Ready: $readyCount", colors.primaryContainer, colors.onPrimaryContainer)
                if (coolingCount > 0) {
                    PoolBadge("Cooldown: $coolingCount", colors.tertiaryContainer, colors.onTertiaryContainer)
                }
                if (errorCount > 0) {
                    PoolBadge("Error: $errorCount", colors.errorContainer, colors.onErrorContainer)
                }
                if (activeKey != null) {
                    PoolBadge(
                        "Active: ${activeKey.label} (${activeKey.maskedFingerprint})",
                        colors.surfaceContainerHighest,
                        colors.onSurface
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Action row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("gemini_pool_add_key_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Add Gemini Key")
                        }
                        OutlinedButton(
                            onClick = {
                                GeminiApiKeyManager.reload(context)
                                nowMs = System.currentTimeMillis()
                                statusBanner = "Key pool refreshed from encrypted storage."
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("gemini_pool_refresh_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh key pool", modifier = Modifier.size(18.dp))
                        }
                    }

                    if (statusBanner.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = statusBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Selection strategy chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Selection Strategy",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeminiKeySelectionStrategy.entries.forEach { strat ->
                                FilterChip(
                                    selected = snap.strategy == strat,
                                    onClick = {
                                        GeminiApiKeyManager.setStrategy(context, strat)
                                        statusBanner = "Strategy set to ${strat.displayLabel}."
                                    },
                                    label = { Text(strat.displayLabel) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("gemini_strategy_${strat.wireValue}")
                                )
                            }
                        }
                        Text(
                            text = snap.strategy.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }

                    // Shared GCP project quota warning banner
                    if (snap.sharedQuotaWarning.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_shared_quota_warning")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = "Shared quota warning",
                                    tint = colors.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = snap.sharedQuotaWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onErrorContainer
                                )
                            }
                        }
                    }

                    // Honest encryption & Live reconnect notice
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Encrypted at rest (Android Keystore AES-256-GCM)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurface
                                )
                            }
                            Text(
                                text = snap.liveReconnectNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                    // Registered keys
                    if (snap.keys.isEmpty()) {
                        Text(
                            text = "No Gemini API keys registered yet. Tap Add Gemini Key to add as many keys as needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            snap.keys.forEachIndexed { index, record ->
                                GeminiKeyPoolItemRow(
                                    record = record,
                                    isActive = record.id == snap.activeKeyId,
                                    nowMs = nowMs,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < snap.keys.lastIndex,
                                    onToggleEnabled = { enabled ->
                                        GeminiApiKeyManager.setEnabled(context, record.id, enabled)
                                        nowMs = System.currentTimeMillis()
                                    },
                                    onMoveUp = {
                                        val prev = snap.keys[index - 1]
                                        val swapP = if (prev.priority == record.priority) prev.priority - 1 else prev.priority
                                        GeminiApiKeyManager.updateKey(context, record.id, priority = swapP)
                                        GeminiApiKeyManager.updateKey(context, prev.id, priority = record.priority)
                                    },
                                    onMoveDown = {
                                        val next = snap.keys[index + 1]
                                        val swapP = if (next.priority == record.priority) next.priority + 1 else next.priority
                                        GeminiApiKeyManager.updateKey(context, record.id, priority = swapP)
                                        GeminiApiKeyManager.updateKey(context, next.id, priority = record.priority)
                                    },
                                    onClearCooldown = {
                                        GeminiApiKeyManager.clearCooldown(context, record.id)
                                        nowMs = System.currentTimeMillis()
                                        statusBanner = "Cooldown cleared for '${record.label}'."
                                    },
                                    onEdit = { editingKey = record },
                                    onDelete = { deletingKey = record }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                    // Switch history toggle
                    TextButton(
                        onClick = { showHistory = !showHistory },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("gemini_pool_history_toggle")
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (showHistory) {
                                "  Hide Failover History (${snap.recentSwitches.size})"
                            } else {
                                "  Show Failover History (${snap.recentSwitches.size})"
                            }
                        )
                    }

                    AnimatedVisibility(visible = showHistory) {
                        if (snap.recentSwitches.isEmpty()) {
                            Text(
                                text = "No failover or Live reconnect switches recorded yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                snap.recentSwitches.take(25).forEach { ev ->
                                    SwitchHistoryRow(ev)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        GeminiKeyEditorDialog(
            context = context,
            existing = null,
            onDismiss = { showAddDialog = false },
            onSaved = { msg ->
                statusBanner = msg
                nowMs = System.currentTimeMillis()
                showAddDialog = false
            }
        )
    }

    editingKey?.let { target ->
        GeminiKeyEditorDialog(
            context = context,
            existing = target,
            onDismiss = { editingKey = null },
            onSaved = { msg ->
                statusBanner = msg
                nowMs = System.currentTimeMillis()
                editingKey = null
            }
        )
    }

    deletingKey?.let { target ->
        GeminiKeyDeleteConfirmDialog(
            record = target,
            onDismiss = { deletingKey = null },
            onConfirm = {
                GeminiApiKeyManager.removeKey(context, target.id)
                statusBanner = "Removed '${target.label}' and wiped encrypted credential."
                nowMs = System.currentTimeMillis()
                deletingKey = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiKeyPoolItemRow(
    record: GeminiKeyRecord,
    isActive: Boolean,
    nowMs: Long,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onClearCooldown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val (badgeBg, badgeFg) = when (record.healthState) {
        GeminiKeyHealthState.HEALTHY -> colors.primaryContainer to colors.onPrimaryContainer
        GeminiKeyHealthState.DEGRADED,
        GeminiKeyHealthState.COOLDOWN,
        GeminiKeyHealthState.QUOTA_SHARED -> colors.tertiaryContainer to colors.onTertiaryContainer
        GeminiKeyHealthState.INVALID,
        GeminiKeyHealthState.AUTH_ERROR -> colors.errorContainer to colors.onErrorContainer
        GeminiKeyHealthState.DISABLED -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    val remainingSec = (record.remainingCooldownMs(nowMs) / 1000L).coerceAtLeast(0L)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) colors.primary else colors.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_key_item_${record.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = "${record.maskedFingerprint} · P${record.priority} · ${if (record.isPaidSlot) "Paid" else "Free"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = record.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier
                        .semantics { contentDescription = "Toggle ${record.label}" }
                        .testTag("gemini_key_toggle_${record.id}")
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PoolBadge(record.healthState.displayLabel, badgeBg, badgeFg)
                if (isActive) {
                    PoolBadge("Active", colors.secondaryContainer, colors.onSecondaryContainer)
                }
                if (record.effectiveProjectScope().isNotBlank()) {
                    PoolBadge("Project: ${record.effectiveProjectScope()}", colors.surfaceContainerHighest, colors.onSurface)
                }
                if (remainingSec > 0L) {
                    PoolBadge("Cooldown ${remainingSec}s", colors.tertiaryContainer, colors.onTertiaryContainer)
                }
            }

            Text(
                text = buildString {
                    append("Req ${record.totalRequests} · OK ${record.totalSuccesses} · Fail ${record.totalFailures}")
                    if (record.totalFailoversFrom > 0L) append(" · Switched ${record.totalFailoversFrom}")
                    if (record.avgLatencyMs > 0L) append(" · ${record.avgLatencyMs}ms")
                    if (record.lastUsedMs > 0L) append(" · Used ${formatShortTime(record.lastUsedMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )

            if (record.lastQuotaResetHint.isNotBlank()) {
                Text(
                    text = "Reset hint: ${record.lastQuotaResetHint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.tertiary
                )
            }
            if (record.observedRateLimitInfo.isNotBlank()) {
                Text(
                    text = "Rate limit: ${record.observedRateLimitInfo}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (record.sharedQuotaNote.isNotBlank()) {
                Text(
                    text = record.sharedQuotaNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error
                )
            }
            if (record.lastErrorSummary.isNotBlank()) {
                Text(
                    text = "${record.lastErrorCategory.displayLabel}: ${record.lastErrorSummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (remainingSec > 0L || record.healthState == GeminiKeyHealthState.COOLDOWN ||
                    record.healthState == GeminiKeyHealthState.QUOTA_SHARED ||
                    record.healthState == GeminiKeyHealthState.AUTH_ERROR ||
                    record.healthState == GeminiKeyHealthState.INVALID
                ) {
                    TextButton(
                        onClick = onClearCooldown,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gemini_key_clear_cooldown_${record.id}")
                    ) {
                        Text("Reset Health")
                    }
                }
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.testTag("gemini_key_up_${record.id}")
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Increase priority of ${record.label}")
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.testTag("gemini_key_down_${record.id}")
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Decrease priority of ${record.label}")
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("gemini_key_edit_${record.id}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${record.label}")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("gemini_key_delete_${record.id}")
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove ${record.label}", tint = colors.error)
                }
            }
        }
    }
}

@Composable
private fun SwitchHistoryRow(ev: GeminiKeySwitchEvent) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Rounded.SwapHoriz,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${ev.fromLabel} → ${ev.toLabel} (${ev.endpointKind})",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "${formatShortTime(ev.timestampMs)} · ${ev.errorCategory.displayLabel}: ${ev.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PoolBadge(
    label: String,
    background: androidx.compose.ui.graphics.Color,
    foreground: androidx.compose.ui.graphics.Color
) {
    Surface(shape = RoundedCornerShape(8.dp), color = background) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = foreground,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatShortTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return runCatching {
        SimpleDateFormat("MMM d HH:mm:ss", Locale.US).format(Date(epochMs))
    }.getOrDefault("—")
}
