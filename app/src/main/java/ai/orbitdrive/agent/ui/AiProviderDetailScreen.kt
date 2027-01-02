package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.orbitdrive.agent.providers.AiCapability
import ai.orbitdrive.agent.providers.AiCredentialHealthState
import ai.orbitdrive.agent.providers.AiCredentialRecord
import ai.orbitdrive.agent.providers.AiProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Independent provider configuration screen supporting unlimited API credentials,
 * model selection, capability inspection, priority adjustment, connection testing,
 * shared project warnings, and safe cooldown reset.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiProviderDetailScreen(
    context: Context,
    providerId: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val snap by AiProviderRegistry.snapshot.collectAsStateWithLifecycle()
    val provider = snap.providerById(providerId)

    if (provider == null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Provider not found.", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back to Provider Center") }
        }
        return
    }

    val creds = remember(snap.credentials, providerId) { snap.credentialsFor(providerId) }
    val isPrimary = snap.settings.primaryProviderId == provider.id
    val sharedWarning = snap.sharedQuotaWarnings[provider.id].orEmpty()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val anyCooldown = remember(creds, nowMs) { creds.any { it.isInCooldown(nowMs) } }
    LaunchedEffect(anyCooldown) {
        while (anyCooldown) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    var testing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var customModelDraft by remember { mutableStateOf("") }
    var showAddCred by remember { mutableStateOf(false) }
    var editingCred by remember { mutableStateOf<AiCredentialRecord?>(null) }
    var deletingCred by remember { mutableStateOf<AiCredentialRecord?>(null) }
    var confirmRemoveProvider by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("ai_provider_detail_${provider.id}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header bar
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("ai_detail_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Provider Center")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(provider.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(provider.vendorIdentity, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (!provider.isBuiltIn) {
                IconButton(onClick = { confirmRemoveProvider = true }, modifier = Modifier.testTag("ai_delete_custom_provider")) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove custom provider", tint = colors.error)
                }
            }
        }

        // Core controls card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Provider Enabled", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = provider.enabled,
                        onCheckedChange = { AiProviderRegistry.updateProvider(context, provider.id, enabled = it) },
                        modifier = Modifier.testTag("ai_detail_enabled_switch")
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Participate in Auto-Fallback", style = MaterialTheme.typography.bodyLarge)
                        Text("Disable to keep keys saved without automatic switching.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Switch(
                        checked = provider.fallbackEligible,
                        onCheckedChange = { AiProviderRegistry.updateProvider(context, provider.id, fallbackEligible = it) },
                        modifier = Modifier.testTag("ai_detail_fallback_switch")
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Priority Order: P${provider.priority}", style = MaterialTheme.typography.bodyMedium)
                    Row {
                        IconButton(
                            onClick = { AiProviderRegistry.updateProvider(context, provider.id, priority = (provider.priority - 1).coerceAtLeast(0)) },
                            modifier = Modifier.testTag("ai_detail_priority_up")
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Increase priority")
                        }
                        IconButton(
                            onClick = { AiProviderRegistry.updateProvider(context, provider.id, priority = provider.priority + 1) },
                            modifier = Modifier.testTag("ai_detail_priority_down")
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Decrease priority")
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isPrimary) {
                        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Primary")
                        }
                    } else {
                        Button(
                            onClick = {
                                AiProviderRegistry.setPrimaryProvider(context, provider.id)
                                statusText = "${provider.displayName} set as primary provider."
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_detail_set_primary_button")
                        ) {
                            Text("Set Primary")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (!testing) {
                                testing = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        AiProviderRegistry.testProviderConnection(context, provider.id)
                                    }
                                    statusText = res.message
                                    testing = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_detail_test_conn_button")
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Test")
                        }
                    }
                }
                Text(
                    text = "Connection: ${provider.lastConnectionStatus}",
                    style = MaterialTheme.typography.bodySmall,
                    color = when (provider.lastConnectionOk) {
                        true -> colors.primary
                        false -> colors.error
                        null -> colors.onSurfaceVariant
                    }
                )
                if (statusText.isNotBlank()) {
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
                }
            }
        }

        // Endpoint & Model configuration
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Models & Protocol", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Endpoint: ${provider.baseUrl}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Text("Protocol: ${provider.protocolType.displayLabel} · Auth: ${provider.authMethod.displayLabel}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    provider.configuredModels.forEach { model ->
                        FilterChip(
                            selected = provider.defaultModel == model,
                            onClick = { AiProviderRegistry.updateProvider(context, provider.id, defaultModel = model) },
                            label = { Text(model) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customModelDraft,
                        onValueChange = { customModelDraft = it },
                        label = { Text("Add / use model ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ai_detail_model_input")
                    )
                    Button(
                        onClick = {
                            val m = customModelDraft.trim()
                            if (m.isNotEmpty()) {
                                AiProviderRegistry.updateProvider(context, provider.id, defaultModel = m)
                                customModelDraft = ""
                                statusText = "Active model updated to $m."
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("ai_detail_model_add_button")
                    ) {
                        Text("Use")
                    }
                }
                Text("Capabilities", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    provider.capabilities.forEach { cap: AiCapability ->
                        Surface(shape = RoundedCornerShape(8.dp), color = colors.secondaryContainer) {
                            Text(cap.displayLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSecondaryContainer, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }

        if (sharedWarning.isNotBlank()) {
            Surface(shape = RoundedCornerShape(14.dp), color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Warning, contentDescription = "Shared quota warning", tint = colors.onErrorContainer, modifier = Modifier.size(18.dp))
                    Text(sharedWarning, style = MaterialTheme.typography.bodySmall, color = colors.onErrorContainer)
                }
            }
        }

        // Credentials section (unlimited)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("API Credentials (${creds.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Unlimited encrypted keys · AES-256-GCM at rest", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Button(
                        onClick = { showAddCred = true },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("ai_detail_add_cred_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Add")
                    }
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                if (creds.isEmpty()) {
                    Text(
                        if (provider.requiresCredential) "No keys added yet. Tap Add to connect ${provider.displayName}."
                        else "No credential required for this local endpoint. You can still add an optional token.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    creds.forEach { cred ->
                        val remSec = (cred.remainingCooldownMs(nowMs) / 1000L).coerceAtLeast(0L)
                        val (bg, fg) = when (cred.healthState) {
                            AiCredentialHealthState.HEALTHY -> colors.primaryContainer to colors.onPrimaryContainer
                            AiCredentialHealthState.COOLDOWN, AiCredentialHealthState.QUOTA_SHARED, AiCredentialHealthState.DEGRADED -> colors.tertiaryContainer to colors.onTertiaryContainer
                            AiCredentialHealthState.INVALID, AiCredentialHealthState.AUTH_ERROR, AiCredentialHealthState.BILLING_ERROR -> colors.errorContainer to colors.onErrorContainer
                            AiCredentialHealthState.DISABLED -> colors.surfaceContainerHighest to colors.onSurfaceVariant
                        }
                        Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cred.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("${cred.maskedFingerprint} · P${cred.priority}${if (cred.isPaidTier) " · Paid" else ""}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = cred.enabled,
                                        onCheckedChange = { AiProviderRegistry.setCredentialEnabled(context, cred.id, it) }
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
                                        Text(cred.healthState.displayLabel, style = MaterialTheme.typography.labelSmall, color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                    if (cred.authVerified == true) {
                                        Surface(shape = RoundedCornerShape(8.dp), color = colors.secondaryContainer) {
                                            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(12.dp), tint = colors.onSecondaryContainer)
                                                Text("Verified", style = MaterialTheme.typography.labelSmall, color = colors.onSecondaryContainer)
                                            }
                                        }
                                    }
                                    if (cred.effectiveProjectScope().isNotBlank()) {
                                        Surface(shape = RoundedCornerShape(8.dp), color = colors.surfaceContainerHighest) {
                                            Text("Project: ${cred.effectiveProjectScope()}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                    if (remSec > 0L) {
                                        Surface(shape = RoundedCornerShape(8.dp), color = colors.tertiaryContainer) {
                                            Text("Cooldown ${remSec}s", style = MaterialTheme.typography.labelSmall, color = colors.onTertiaryContainer, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                Text(
                                    "Req ${cred.totalRequests} · OK ${cred.totalSuccesses} · Fail ${cred.totalFailures}" +
                                        (if (cred.avgLatencyMs > 0L) " · ${cred.avgLatencyMs}ms" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                                if (cred.lastQuotaResetHint.isNotBlank()) {
                                    Text("Reset hint: ${cred.lastQuotaResetHint}", style = MaterialTheme.typography.bodySmall, color = colors.tertiary)
                                }
                                if (cred.lastErrorSummary.isNotBlank()) {
                                    Text("${cred.lastFailureCategory.displayLabel}: ${cred.lastErrorSummary}", style = MaterialTheme.typography.bodySmall, color = colors.error)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    if (remSec > 0L || cred.healthState != AiCredentialHealthState.HEALTHY) {
                                        TextButton(onClick = { AiProviderRegistry.resetCredentialHealth(context, cred.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                            Text("Reset Health")
                                        }
                                    }
                                    IconButton(onClick = { editingCred = cred }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit ${cred.label}")
                                    }
                                    IconButton(onClick = { deletingCred = cred }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove ${cred.label}", tint = colors.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddCred) {
        AiCredentialEditorDialog(
            context = context,
            providerId = provider.id,
            providerName = provider.displayName,
            existing = null,
            onDismiss = { showAddCred = false },
            onSaved = { msg -> statusText = msg; showAddCred = false }
        )
    }
    editingCred?.let { target ->
        AiCredentialEditorDialog(
            context = context,
            providerId = provider.id,
            providerName = provider.displayName,
            existing = target,
            onDismiss = { editingCred = null },
            onSaved = { msg -> statusText = msg; editingCred = null }
        )
    }
    deletingCred?.let { target ->
        ConfirmDeleteDialog(
            title = "Remove API Key?",
            body = "Remove '${target.label}' (${target.maskedFingerprint}) and delete its encrypted secret?",
            onDismiss = { deletingCred = null },
            onConfirm = {
                AiProviderRegistry.removeCredential(context, target.id)
                deletingCred = null
                statusText = "Removed '${target.label}'."
            }
        )
    }
    if (confirmRemoveProvider) {
        ConfirmDeleteDialog(
            title = "Remove Custom Provider?",
            body = "Delete '${provider.displayName}' and all of its encrypted credentials?",
            onDismiss = { confirmRemoveProvider = false },
            onConfirm = {
                AiProviderRegistry.removeCustomProvider(context, provider.id)
                confirmRemoveProvider = false
                onBack()
            }
        )
    }
}
