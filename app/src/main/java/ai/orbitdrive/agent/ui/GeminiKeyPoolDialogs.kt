package ai.orbitdrive.agent.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import ai.orbitdrive.agent.core.GeminiApiKeyManager
import ai.orbitdrive.agent.core.GeminiKeyMutationResult
import ai.orbitdrive.agent.core.GeminiKeyRecord

/**
 * Add/Edit dialog for registering or updating a Gemini API key entry.
 * Raw API keys are masked by default and existing encrypted secrets are never echoed back.
 */
@Composable
internal fun GeminiKeyEditorDialog(
    context: Context,
    existing: GeminiKeyRecord?,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    var label by remember { mutableStateOf(existing?.label.orEmpty()) }
    var rawKey by remember { mutableStateOf("") }
    var showRawKey by remember { mutableStateOf(false) }
    var projectGroup by remember { mutableStateOf(existing?.projectGroup.orEmpty()) }
    var priorityText by remember { mutableStateOf(existing?.priority?.toString().orEmpty()) }
    var isPaidSlot by remember { mutableStateOf(existing?.isPaidSlot ?: false) }
    var errorText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) "Add Gemini API Key" else "Edit '${existing.label}'")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional)") },
                    placeholder = { Text("e.g. Project A Key 1") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_dialog_label_input")
                )

                OutlinedTextField(
                    value = rawKey,
                    onValueChange = {
                        rawKey = it
                        errorText = ""
                    },
                    label = {
                        Text(
                            if (existing == null) "Gemini API Key" else "Replace API Key (optional)"
                        )
                    },
                    placeholder = {
                        Text(if (existing == null) "AIza…" else "Leave blank to keep ${existing.maskedFingerprint}")
                    },
                    singleLine = true,
                    visualTransformation = if (showRawKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showRawKey = !showRawKey },
                            modifier = Modifier.testTag("gemini_dialog_toggle_key_visibility")
                        ) {
                            Icon(
                                imageVector = if (showRawKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showRawKey) "Hide API key" else "Show API key"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_dialog_key_input")
                )

                OutlinedTextField(
                    value = projectGroup,
                    onValueChange = { projectGroup = it },
                    label = { Text("Google Cloud Project Tag (optional)") },
                    placeholder = { Text("e.g. prod-gcp-project-1") },
                    supportingText = {
                        Text("Keys sharing a project tag are flagged for shared quota limits.")
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_dialog_project_input")
                )

                OutlinedTextField(
                    value = priorityText,
                    onValueChange = { value ->
                        if (value.isEmpty() || value.matches(Regex("-?\\d{0,5}"))) {
                            priorityText = value
                        }
                    },
                    label = { Text("Priority (lower runs first)") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_dialog_priority_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Paid / Billed Tier Key",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Kept blocked when Tier Mode is Free Only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isPaidSlot,
                        onCheckedChange = { isPaidSlot = it },
                        modifier = Modifier.testTag("gemini_dialog_paid_switch")
                    )
                }

                if (errorText.isNotBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedPriority = priorityText.toIntOrNull()
                    val result = if (existing == null) {
                        GeminiApiKeyManager.addKey(
                            context = context,
                            rawKey = rawKey,
                            label = label,
                            projectGroup = projectGroup,
                            isPaidSlot = isPaidSlot,
                            priority = parsedPriority
                        )
                    } else {
                        GeminiApiKeyManager.updateKey(
                            context = context,
                            keyId = existing.id,
                            label = label.ifBlank { existing.label },
                            projectGroup = projectGroup,
                            isPaidSlot = isPaidSlot,
                            priority = parsedPriority ?: existing.priority,
                            newRawKey = rawKey.takeIf { it.isNotBlank() }
                        )
                    }
                    when (result) {
                        is GeminiKeyMutationResult.Success -> onSaved(result.message)
                        is GeminiKeyMutationResult.Error -> errorText = result.message
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("gemini_dialog_save_button")
            ) {
                Text(if (existing == null) "Save Key" else "Update")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("gemini_dialog_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun GeminiKeyDeleteConfirmDialog(
    record: GeminiKeyRecord,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove API Key?") },
        text = {
            Text(
                "Remove '${record.label}' (${record.maskedFingerprint}) and permanently delete its encrypted credential from device storage?"
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("gemini_delete_confirm_button")
            ) {
                Text("Remove")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("gemini_delete_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
