package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.orbitdrive.agent.providers.AiKeyRotationStrategy
import ai.orbitdrive.agent.providers.AiProviderConfig
import ai.orbitdrive.agent.providers.AiProviderRegistry
import ai.orbitdrive.agent.providers.AiRoutingStrategy
import ai.orbitdrive.agent.providers.BUILTIN_CLAUDE_ID
import ai.orbitdrive.agent.providers.BUILTIN_DEEPSEEK_ID
import ai.orbitdrive.agent.providers.BUILTIN_GEMINI_ID
import ai.orbitdrive.agent.providers.BUILTIN_OPENAI_ID
import ai.orbitdrive.agent.providers.CentralAiOrchestrator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * First screen of the Universal Multi-AI Provider Center.
 *
 * Presents:
 * 1. Provider Dashboard (active provider, primary provider, health & credential counts, Live notice).
 * 2. Primary provider cards: Google Gemini, Anthropic Claude, DeepSeek, OpenAI, Custom Provider,
 *    and Additional Providers / Provider Registry.
 * 3. Automatic Fallback Settings & Safe Switching Diagnostics History.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiProviderCenterScreen(context: Context) {
    LaunchedEffect(context) {
        AiProviderRegistry.ensureLoaded(context)
        AiProviderRegistry.syncFromGeminiPool(context)
    }

    var selectedProviderId by remember { mutableStateOf<String?>(null) }
    var showAddCustomDialog by remember { mutableStateOf(false) }
    var showRegistryExtras by remember { mutableStateOf(false) }
    var showFallbackSettings by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("") }

    selectedProviderId?.let { pid ->
        AiProviderDetailScreen(
            context = context,
            providerId = pid,
            onBack = { selectedProviderId = null }
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val snap by AiProviderRegistry.snapshot.collectAsStateWithLifecycle()
    val orchStatus by CentralAiOrchestrator.status.collectAsStateWithLifecycle()
    val nowMs = System.currentTimeMillis()
    val coreIds = listOf(BUILTIN_GEMINI_ID, BUILTIN_CLAUDE_ID, BUILTIN_DEEPSEEK_ID, BUILTIN_OPENAI_ID)
    val coreProviders = coreIds.mapNotNull { id -> snap.providers.firstOrNull { it.id == id } }
    val customProviders = snap.providers.filter { !it.isBuiltIn }
    val extraRegistryProviders = snap.providers.filter { it.isBuiltIn && it.isRegistryExtra }
    val primaryCfg = snap.providerById(snap.settings.primaryProviderId)
    val activeCfg = snap.activeProviderId?.let { snap.providerById(it) }
    val totalCreds = snap.credentials.size
    val totalReady = snap.credentials.count { it.isEligible(nowMs) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("universal_ai_provider_center"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Dashboard Summary Hero
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.primaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = colors.primary) {
                        Icon(
                            Icons.Rounded.Hub,
                            contentDescription = "AI Provider Center",
                            tint = colors.onPrimary,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Universal AI Provider Center",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            "${snap.providers.size} providers · $totalCreds key(s) · $totalReady ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DashChip("Primary: ${primaryCfg?.displayName ?: "Gemini"}", colors.surface, colors.onSurface)
                    if (activeCfg != null) {
                        DashChip("Active: ${activeCfg.displayName}", colors.secondaryContainer, colors.onSecondaryContainer)
                    }
                    DashChip(
                        if (snap.settings.autoFallbackEnabled) "Auto-fallback: ON" else "Auto-fallback: OFF",
                        if (snap.settings.autoFallbackEnabled) colors.tertiaryContainer else colors.surfaceContainerHighest,
                        if (snap.settings.autoFallbackEnabled) colors.onTertiaryContainer else colors.onSurfaceVariant
                    )
                    if (orchStatus.inFlightCount > 0) {
                        DashChip("In flight: ${orchStatus.inFlightCount}/${orchStatus.maxConcurrency}", colors.primaryContainer, colors.onPrimaryContainer)
                    }
                    if (orchStatus.totalRouted > 0L) {
                        DashChip("Routed: ${orchStatus.totalRouted}", colors.surface, colors.onSurfaceVariant)
                    }
                    if (orchStatus.totalFallbacks > 0L) {
                        DashChip("Fallbacks: ${orchStatus.totalFallbacks}", colors.secondaryContainer, colors.onSecondaryContainer)
                    }
                    if (orchStatus.totalBlockedBySafety > 0L) {
                        DashChip("Safety stops: ${orchStatus.totalBlockedBySafety}", colors.errorContainer, colors.onErrorContainer)
                    }
                }
                if (snap.lastSwitchNotice.isNotBlank()) {
                    Text(snap.lastSwitchNotice, style = MaterialTheme.typography.bodySmall, color = colors.primary)
                }
                if (statusBanner.isNotBlank()) {
                    Text(statusBanner, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
                }
            }
        }

        // Core 4 Provider Cards: Gemini, Claude, DeepSeek, OpenAI
        Text("AI Providers", style = MaterialTheme.typography.labelLarge, color = colors.primary)
        coreProviders.forEach { cfg ->
            ProviderEntryCard(
                config = cfg,
                credCount = snap.credentialsFor(cfg.id).size,
                readyCount = snap.eligibleCredentialCount(cfg.id, nowMs),
                isPrimary = snap.settings.primaryProviderId == cfg.id,
                isActive = snap.activeProviderId == cfg.id,
                hasSharedWarning = snap.sharedQuotaWarnings.containsKey(cfg.id),
                onClick = { selectedProviderId = cfg.id }
            )
        }

        // 5. Custom Provider Card (plus user-added custom providers)
        customProviders.forEach { cfg ->
            ProviderEntryCard(
                config = cfg,
                credCount = snap.credentialsFor(cfg.id).size,
                readyCount = snap.eligibleCredentialCount(cfg.id, nowMs),
                isPrimary = snap.settings.primaryProviderId == cfg.id,
                isActive = snap.activeProviderId == cfg.id,
                hasSharedWarning = snap.sharedQuotaWarnings.containsKey(cfg.id),
                onClick = { selectedProviderId = cfg.id }
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showAddCustomDialog = true }
                .testTag("provider_card_custom_add")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = colors.secondaryContainer) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.padding(10.dp).size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Custom Provider", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Connect OpenAI-compatible, Anthropic, Gemini, or custom HTTP JSON endpoints.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }

        // 6. Additional Providers / Provider Registry
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showRegistryExtras = !showRegistryExtras }
                        .testTag("provider_card_registry_extras"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, tint = colors.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Additional Providers / Registry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${extraRegistryProviders.size} built-in extra provider(s): OpenRouter, Groq, Local/Ollama", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(if (showRegistryExtras) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
                AnimatedVisibility(visible = showRegistryExtras) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        extraRegistryProviders.forEach { cfg ->
                            ProviderEntryCard(
                                config = cfg,
                                credCount = snap.credentialsFor(cfg.id).size,
                                readyCount = snap.eligibleCredentialCount(cfg.id, nowMs),
                                isPrimary = snap.settings.primaryProviderId == cfg.id,
                                isActive = snap.activeProviderId == cfg.id,
                                hasSharedWarning = snap.sharedQuotaWarnings.containsKey(cfg.id),
                                onClick = { selectedProviderId = cfg.id }
                            )
                        }
                    }
                }
            }
        }

        // Automatic Fallback Settings
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showFallbackSettings = !showFallbackSettings }
                        .testTag("ai_fallback_settings_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.primary)
                    Text("Automatic Fallback Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(if (showFallbackSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
                AnimatedVisibility(visible = showFallbackSettings) {
                    val s = snap.settings
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingSwitchRow("Automatic cross-provider fallback", s.autoFallbackEnabled) { v ->
                            AiProviderRegistry.updateSettings(context) { it.copy(autoFallbackEnabled = v) }
                        }
                        SettingSwitchRow("Strict capability matching", s.strictCapabilityMatching) { v ->
                            AiProviderRegistry.updateSettings(context) { it.copy(strictCapabilityMatching = v) }
                        }
                        SettingSwitchRow("Prefer lower latency", s.preferLowerLatency) { v ->
                            AiProviderRegistry.updateSettings(context) { it.copy(preferLowerLatency = v) }
                        }
                        SettingSwitchRow("Notify on provider switch", s.notifyOnSwitch) { v ->
                            AiProviderRegistry.updateSettings(context) { it.copy(notifyOnSwitch = v) }
                        }
                        Text("Routing Strategy", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AiRoutingStrategy.entries.forEach { st ->
                                FilterChip(
                                    selected = s.routingStrategy == st,
                                    onClick = { AiProviderRegistry.updateSettings(context) { it.copy(routingStrategy = st) } },
                                    label = { Text(st.displayLabel) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("routing_strategy_${st.wireValue}")
                                )
                            }
                        }
                        Text(s.routingStrategy.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Text("Key Rotation Within Provider", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AiKeyRotationStrategy.entries.forEach { kr ->
                                FilterChip(
                                    selected = s.keyRotationStrategy == kr,
                                    onClick = { AiProviderRegistry.updateSettings(context) { it.copy(keyRotationStrategy = kr) } },
                                    label = { Text(kr.displayLabel) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Max safe retries per provider: ${s.maxSafeRetries}", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { AiProviderRegistry.updateSettings(context) { it.copy(maxSafeRetries = (it.maxSafeRetries - 1).coerceAtLeast(1)) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("−") }
                                TextButton(onClick = { AiProviderRegistry.updateSettings(context) { it.copy(maxSafeRetries = (it.maxSafeRetries + 1).coerceAtMost(10)) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("+") }
                            }
                        }
                    }
                }
            }
        }

        // Security & Live notice
        Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                    Text("Encrypted Vault & Honest Live Audio Policy", style = MaterialTheme.typography.labelMedium)
                }
                Text(snap.liveReconnectNotice, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }

        // Switching Diagnostics History
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showDiagnostics = !showDiagnostics }
                        .testTag("ai_diagnostics_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = colors.primary)
                    Text("Switching History (${snap.recentDiagnostics.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(if (showDiagnostics) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
                AnimatedVisibility(visible = showDiagnostics) {
                    if (snap.recentDiagnostics.isEmpty()) {
                        Text("No routing or failover diagnostics yet.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            snap.recentDiagnostics.take(25).forEach { ev ->
                                Surface(shape = RoundedCornerShape(10.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text("${ev.fromProviderId.ifBlank { "start" }} → ${ev.toProviderId} (${ev.outcome})", style = MaterialTheme.typography.labelMedium)
                                            Text(
                                                "${formatDiagTime(ev.timestampMs)} · ${ev.failureCategory.displayLabel}" +
                                                    (if (ev.latencyMs > 0L) " · ${ev.latencyMs}ms" else "") +
                                                    (if (ev.reason.isNotBlank()) " · ${ev.reason}" else ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddCustomDialog) {
        CustomProviderEditorDialog(
            context = context,
            onDismiss = { showAddCustomDialog = false },
            onCreated = { providerId, msg ->
                statusBanner = msg
                showAddCustomDialog = false
                selectedProviderId = providerId
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEntryCard(
    config: AiProviderConfig,
    credCount: Int,
    readyCount: Int,
    isPrimary: Boolean,
    isActive: Boolean,
    hasSharedWarning: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val statusLabel = when {
        !config.enabled -> "Disabled"
        readyCount > 0 -> "Ready"
        credCount > 0 -> "Cooldown / Error"
        !config.requiresCredential -> "Local Ready"
        else -> "Not configured"
    }
    val (bg, fg) = when {
        !config.enabled -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        readyCount > 0 || !config.requiresCredential -> colors.primaryContainer to colors.onPrimaryContainer
        credCount > 0 -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(
            width = if (isPrimary) 1.5.dp else 1.dp,
            color = if (isPrimary) colors.primary else colors.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("provider_card_${config.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = bg) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = fg, modifier = Modifier.padding(9.dp).size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(config.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${config.defaultModel.ifBlank { "No model" }} · $credCount key(s) · P${config.priority}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Configure ${config.displayName}", tint = colors.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DashChip(statusLabel, bg, fg)
                if (isPrimary) DashChip("Primary", colors.primary, colors.onPrimary)
                if (isActive && !isPrimary) DashChip("Active", colors.secondaryContainer, colors.onSecondaryContainer)
                DashChip(if (config.fallbackEligible) "Fallback OK" else "Fallback Off", colors.surfaceContainerHighest, colors.onSurfaceVariant)
                if (hasSharedWarning) DashChip("Shared Quota", colors.errorContainer, colors.onErrorContainer)
            }
            if (config.lastConnectionOk != null) {
                Text(
                    config.lastConnectionStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (config.lastConnectionOk) colors.primary else colors.error
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DashChip(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

private fun formatDiagTime(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return runCatching { SimpleDateFormat("MMM d HH:mm:ss", Locale.US).format(Date(epochMs)) }.getOrDefault("—")
}
