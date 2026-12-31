package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ai.orbitdrive.agent.providers.AiAuthMethod
import ai.orbitdrive.agent.providers.AiCapability
import ai.orbitdrive.agent.providers.AiCredentialRecord
import ai.orbitdrive.agent.providers.AiProtocolType
import ai.orbitdrive.agent.providers.AiProviderMutationResult
import ai.orbitdrive.agent.providers.AiProviderRegistry

@Composable
internal fun AiCredentialEditorDialog(
    context: Context,
    providerId: String,
    providerName: String,
    existing: AiCredentialRecord?,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    var label by remember { mutableStateOf(existing?.label.orEmpty()) }
    var rawSecret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }
    var projectScope by remember { mutableStateOf(existing?.projectScope.orEmpty()) }
    var priorityText by remember { mutableStateOf(existing?.priority?.toString().orEmpty()) }
    var isPaidTier by remember { mutableStateOf(existing?.isPaidTier ?: false) }
    var errorText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) "Add $providerName Key" else "Edit '${existing.label}'")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional)") },
                    placeholder = { Text("e.g. Workspace A Key 1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai_cred_label_input")
                )
                OutlinedTextField(
                    value = rawSecret,
                    onValueChange = { rawSecret = it; errorText = "" },
                    label = { Text(if (existing == null) "API Key / Credential" else "Replace Credential (optional)") },
                    placeholder = { Text(if (existing == null) "Paste secret key" else "Keep ${existing.maskedFingerprint}") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showSecret) "Hide secret" else "Show secret"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("ai_cred_secret_input")
                )
                OutlinedTextField(
                    value = projectScope,
                    onValueChange = { projectScope = it },
                    label = { Text("Project / Org Tag (optional)") },
                    supportingText = { Text("Keys with the same project tag are grouped for shared quota limits.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai_cred_project_input")
                )
                OutlinedTextField(
                    value = priorityText,
                    onValueChange = { v -> if (v.isEmpty() || v.matches(Regex("-?\\d{0,5}"))) priorityText = v },
                    label = { Text("Priority (lower runs first)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("ai_cred_priority_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Paid / Billed Tier Credential", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Skipped when Tier Mode is Free Only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isPaidTier, onCheckedChange = { isPaidTier = it })
                }
                if (errorText.isNotBlank()) {
                    Text(errorText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = if (existing == null) {
                        AiProviderRegistry.addCredential(
                            context = context,
                            providerId = providerId,
                            rawSecret = rawSecret,
                            label = label,
                            projectScope = projectScope,
                            isPaidTier = isPaidTier,
                            priority = priorityText.toIntOrNull()
                        )
                    } else {
                        AiProviderRegistry.updateCredential(
                            context = context,
                            credentialId = existing.id,
                            label = label.ifBlank { existing.label },
                            projectScope = projectScope,
                            isPaidTier = isPaidTier,
                            priority = priorityText.toIntOrNull() ?: existing.priority,
                            newRawSecret = rawSecret.takeIf { it.isNotBlank() }
                        )
                    }
                    when (res) {
                        is AiProviderMutationResult.Success -> onSaved(res.message)
                        is AiProviderMutationResult.Error -> errorText = res.message
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("ai_cred_save_button")
            ) {
                Text(if (existing == null) "Save Encrypted" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomProviderEditorDialog(
    context: Context,
    onDismiss: () -> Unit,
    onCreated: (String, String) -> Unit
) {
    var displayName by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("https://") }
    var modelId by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(AiProtocolType.CUSTOM_OPENAI_COMPATIBLE) }
    var authMethod by remember { mutableStateOf(AiAuthMethod.BEARER_TOKEN) }
    var customHeader by remember { mutableStateOf("X-API-Key") }
    var initialApiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var sysField by remember { mutableStateOf("system") }
    var promptField by remember { mutableStateOf("prompt") }
    var respPath by remember { mutableStateOf("text") }
    var fallbackEligible by remember { mutableStateOf(true) }
    var selectedCaps by remember {
        mutableStateOf(setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING_TEXT))
    }
    var errorText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Custom AI Provider") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; errorText = "" },
                    label = { Text("Display Name") },
                    placeholder = { Text("e.g. Together AI / Self-Hosted") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_provider_name_input")
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; errorText = "" },
                    label = { Text("API Base URL") },
                    supportingText = { Text("HTTPS required (HTTP allowed only for localhost/127.0.0.1).") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_provider_url_input")
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it; errorText = "" },
                    label = { Text("Default Model Identifier") },
                    placeholder = { Text("e.g. llama-3.3-70b-instruct") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_provider_model_input")
                )
                Text("Protocol", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        AiProtocolType.CUSTOM_OPENAI_COMPATIBLE,
                        AiProtocolType.CUSTOM_HTTP_JSON,
                        AiProtocolType.ANTHROPIC_MESSAGES,
                        AiProtocolType.GEMINI_NATIVE
                    ).forEach { proto ->
                        FilterChip(
                            selected = protocol == proto,
                            onClick = { protocol = proto },
                            label = { Text(proto.displayLabel) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Text("Authentication", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AiAuthMethod.entries.forEach { method ->
                        FilterChip(
                            selected = authMethod == method,
                            onClick = { authMethod = method },
                            label = { Text(method.displayLabel) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                if (authMethod == AiAuthMethod.CUSTOM_HEADER) {
                    OutlinedTextField(
                        value = customHeader,
                        onValueChange = { customHeader = it },
                        label = { Text("Header Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (authMethod != AiAuthMethod.NONE) {
                    OutlinedTextField(
                        value = initialApiKey,
                        onValueChange = { initialApiKey = it },
                        label = { Text("Initial API Key (optional)") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle visibility")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("custom_provider_key_input")
                    )
                }
                if (protocol == AiProtocolType.CUSTOM_HTTP_JSON) {
                    OutlinedTextField(value = sysField, onValueChange = { sysField = it }, label = { Text("System JSON Field") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = promptField, onValueChange = { promptField = it }, label = { Text("Prompt JSON Field") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = respPath, onValueChange = { respPath = it }, label = { Text("Response Text Path (e.g. data.text)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Text("Supported Capabilities", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AiCapability.entries.forEach { cap ->
                        val active = cap in selectedCaps
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedCaps = if (active && selectedCaps.size > 1) selectedCaps - cap else selectedCaps + cap
                            },
                            label = { Text(cap.displayLabel) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Allow automatic fallback", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = fallbackEligible, onCheckedChange = { fallbackEligible = it })
                }
                if (errorText.isNotBlank()) {
                    Text(errorText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = AiProviderRegistry.registerCustomProvider(
                        context = context,
                        displayName = displayName,
                        baseUrl = baseUrl,
                        protocolType = protocol,
                        authMethod = authMethod,
                        defaultModel = modelId,
                        capabilities = selectedCaps,
                        customAuthHeaderName = customHeader,
                        customSystemField = sysField,
                        customPromptField = promptField,
                        customResponseTextPath = respPath,
                        fallbackEligible = fallbackEligible,
                        initialApiKey = initialApiKey
                    )
                    when (res) {
                        is AiProviderMutationResult.Success -> onCreated(res.providerId, res.message)
                        is AiProviderMutationResult.Error -> errorText = res.message
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("custom_provider_save_button")
            ) {
                Text("Add Provider")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun ConfirmDeleteDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("ai_confirm_delete_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}
