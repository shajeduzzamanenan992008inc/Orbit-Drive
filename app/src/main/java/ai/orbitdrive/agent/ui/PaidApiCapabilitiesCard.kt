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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.brain.PaidApiCatalog
import ai.orbitdrive.agent.brain.PaidApiClient
import ai.orbitdrive.agent.brain.PaidCapabilityStatus
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.PaidApiTierMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Paid Gemini API Key & Tiered Capabilities card embedded inside Settings -> Online AI.
 *
 * Pre-wires all advanced/paid Gemini features cleanly without embedding any key in the APK.
 * The user can keep running on the free key today and paste a paid key anytime later.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaidApiCapabilitiesCard(context: Context) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var hasPaidKey by remember { mutableStateOf(AgentPrefs.hasPaidGeminiApiKey(context)) }
    var keyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var tierMode by remember { mutableStateOf(AgentPrefs.getPaidApiTierMode(context)) }
    var statusMessage by remember { mutableStateOf(AgentPrefs.getPaidLastStatus(context)) }
    var verifying by remember { mutableStateOf(false) }
    var showCapabilities by remember { mutableStateOf(true) }
    var showStudio by remember { mutableStateOf(false) }
    var dailyLimit by remember { mutableIntStateOf(AgentPrefs.getPaidDailyLimit(context)) }
    var dailyUsed by remember { mutableIntStateOf(AgentPrefs.getPaidUsageToday(context)) }

    val capabilities = remember(hasPaidKey, tierMode, statusMessage) {
        PaidApiCatalog.evaluate(context)
    }
    val readyPaidCount = capabilities.count { it.status == PaidCapabilityStatus.READY_PAID }
    val needsPaidCount = capabilities.count { it.status == PaidCapabilityStatus.NEEDS_PAID_KEY }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (hasPaidKey) colors.primary.copy(alpha = 0.45f)
            else colors.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .testTag("paid_api_capabilities_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = if (hasPaidKey) colors.primary else colors.onSurfaceVariant
                    )
                    Column {
                        Text(
                            text = "Paid Gemini API Key (Optional)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (hasPaidKey) {
                                "Saved securely • $readyPaidCount paid feature(s) ready"
                            } else {
                                "Not set yet — buy anytime later ($needsPaidCount awaiting key)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasPaidKey) colors.primary else colors.onSurfaceVariant
                        )
                    }
                }
            }

            if (!hasPaidKey) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "All paid integrations are already wired and ready. Keep using your free key today; once you buy a paid Google AI Studio key, paste it below to unlock Deep Research, Pro Reasoning, Live Translation, Music, Video, Maps, Decisions & Layered Images immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                singleLine = true,
                label = {
                    Text(if (hasPaidKey) "Replace paid key (AIza… or AQ.…)" else "Paste paid Gemini API key (AIza… or AQ.…)")
                },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                trailingIcon = {
                    IconButton(
                        onClick = { showKeyText = !showKeyText },
                        modifier = Modifier.testTag("paid_api_key_visibility_toggle")
                    ) {
                        Icon(
                            imageVector = if (showKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKeyText) "Hide API key" else "Show API key"
                        )
                    }
                },
                visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("paid_api_key_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val cleaned = PaidApiClient.cleanKey(keyDraft)
                        if (!PaidApiClient.isValidPaidKeyFormat(cleaned)) {
                            statusMessage = "Enter a valid Google AI Studio key starting with AIza… or AQ.…"
                            return@Button
                        }
                        AgentPrefs.setPaidGeminiApiKey(context, cleaned)
                        hasPaidKey = true
                        keyDraft = ""
                        val savedNote = "Paid key saved securely on device. Tap Verify to check unlocked models."
                        statusMessage = savedNote
                        AgentPrefs.setPaidLastStatus(context, savedNote)
                    },
                    enabled = keyDraft.isNotBlank() && !verifying,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .weight(1f)
                        .testTag("paid_api_key_save_button")
                ) {
                    Text("Save Key")
                }

                FilledTonalButton(
                    onClick = {
                        val target = PaidApiClient.cleanKey(keyDraft).ifBlank { AgentPrefs.getPaidGeminiApiKey(context) }
                        if (target.isBlank()) {
                            statusMessage = "No paid key saved yet."
                            return@FilledTonalButton
                        }
                        verifying = true
                        statusMessage = "Checking unlocked models…"
                        scope.launch {
                            val report = withContext(Dispatchers.IO) {
                                PaidApiClient.verifyPaidKey(target)
                            }
                            verifying = false
                            statusMessage = report.message
                            AgentPrefs.setPaidLastStatus(context, report.message)
                            if (report.ok && keyDraft.isNotBlank()) {
                                AgentPrefs.setPaidGeminiApiKey(context, target)
                                hasPaidKey = true
                                keyDraft = ""
                            }
                        }
                    },
                    enabled = (hasPaidKey || keyDraft.isNotBlank()) && !verifying,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("paid_api_key_verify_button")
                ) {
                    if (verifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Verify")
                    }
                }
            }

            if (hasPaidKey) {
                OutlinedButton(
                    onClick = {
                        AgentPrefs.clearPaidGeminiApiKey(context)
                        hasPaidKey = false
                        keyDraft = ""
                        statusMessage = "Paid key removed. Free key fallback remains active."
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("paid_api_key_clear_button")
                ) {
                    Text("Remove Paid Key")
                }
            }

            if (statusMessage.isNotBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.testTag("paid_api_status_text")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Stored in Keystore-backed device preferences. Never embedded in the APK, logged, or cleared by Reset Memory.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

            Text(
                text = "Key Routing Mode",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PaidApiTierMode.entries.forEach { mode ->
                    FilterChip(
                        selected = tierMode == mode,
                        onClick = {
                            tierMode = mode
                            AgentPrefs.setPaidApiTierMode(context, mode)
                        },
                        label = { Text(mode.label) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("paid_tier_mode_${mode.wireValue}")
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Daily Paid-Request Guardrail",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(
                    onClick = {
                        AgentPrefs.resetPaidUsageToday(context)
                        dailyUsed = 0
                    },
                    enabled = dailyUsed > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("paid_daily_reset_button")
                ) {
                    Text("Reset Counter")
                }
            }
            Text(
                text = "Today: $dailyUsed / $dailyLimit paid requests",
                style = MaterialTheme.typography.bodySmall,
                color = if (dailyUsed >= dailyLimit) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.testTag("paid_daily_usage_text")
            )
            LinearProgressIndicator(
                progress = { (dailyUsed.toFloat() / dailyLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(10, 25, 50, 100, 250).forEach { cap ->
                    FilterChip(
                        selected = dailyLimit == cap,
                        onClick = {
                            dailyLimit = cap
                            AgentPrefs.setPaidDailyLimit(context, cap)
                        },
                        label = { Text("$cap/day") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("paid_daily_limit_$cap")
                    )
                }
            }

            FilledTonalButton(
                onClick = { showStudio = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_skydive_studio_from_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Open Skydive Studio",
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text("Open Skydive Studio (5 Interactive Tools)")
            }

            TextButton(
                onClick = { showCapabilities = !showCapabilities },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("paid_capabilities_toggle_button")
            ) {
                Text(
                    text = if (showCapabilities) "Hide Wired Capabilities (${capabilities.size})" else "Show Wired Capabilities (${capabilities.size})",
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (showCapabilities) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (showCapabilities) "Collapse list" else "Expand list"
                )
            }

            AnimatedVisibility(visible = showCapabilities) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    capabilities.forEach { item ->
                        val badgeColor = when (item.status) {
                            PaidCapabilityStatus.READY_PAID -> colors.primary
                            PaidCapabilityStatus.READY_FREE_FALLBACK -> colors.tertiary
                            PaidCapabilityStatus.NEEDS_PAID_KEY -> colors.onSurfaceVariant
                            PaidCapabilityStatus.BLOCKED_FREE_ONLY -> colors.error
                            PaidCapabilityStatus.UNSUPPORTED_PLATFORM -> colors.outline
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surfaceContainerHigh.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.capability.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = item.activeModel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.primary
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 8.dp)
                                ) {
                                    if (item.status == PaidCapabilityStatus.READY_PAID) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Ready",
                                            tint = badgeColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = item.status.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStudio) {
        SkydiveStudioDialog(
            context = context,
            onDismiss = {
                showStudio = false
                dailyUsed = AgentPrefs.getPaidUsageToday(context)
                dailyLimit = AgentPrefs.getPaidDailyLimit(context)
            }
        )
    }
}
