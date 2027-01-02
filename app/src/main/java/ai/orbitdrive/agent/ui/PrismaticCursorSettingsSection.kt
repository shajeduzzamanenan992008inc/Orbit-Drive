package ai.orbitdrive.agent.ui

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.orbitdrive.agent.overlay.CursorActionFeedback
import ai.orbitdrive.agent.overlay.PrismaticBonusCatalog
import ai.orbitdrive.agent.overlay.PrismaticCursorCapabilities
import ai.orbitdrive.agent.overlay.PrismaticCursorPackManager
import ai.orbitdrive.agent.overlay.PrismaticCursorPreferences
import ai.orbitdrive.agent.overlay.PrismaticCursorRenderer
import ai.orbitdrive.agent.overlay.PrismaticCursorRole
import ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter
import ai.orbitdrive.agent.overlay.PrismaticCursorSettings
import ai.orbitdrive.agent.overlay.PrismaticCursorTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Full settings, live animated preview, 17-role picker, bonus variant selector, and
 * zero-permission SAF local pack importer for Orbit-Drive's Prismatic AI Cursor System.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrismaticCursorSettingsSection(
    context: Context,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        PrismaticCursorPreferences.reload(context)
        PrismaticCursorPackManager.ensureLoaded(context)
    }

    val settings by PrismaticCursorPreferences.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var previewRole by remember { mutableStateOf(PrismaticCursorRole.DEFAULT) }
    var statusMessage by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    // Clear manual preview override when leaving settings
    DisposableEffect(Unit) {
        onDispose { PrismaticCursorRoleRouter.setManualPreviewRole(null) }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isImporting = true
        statusMessage = "Validating & importing cursor pack..."
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PrismaticCursorPackManager.importPackZip(context, uri)
            }
            isImporting = false
            statusMessage = result.message
        }
    }

    val colors = MaterialTheme.colorScheme
    val bonusOptions = remember(previewRole) { PrismaticBonusCatalog.optionsFor(previewRole) }
    val selectedVariant = settings.variantFor(previewRole)
    val packLoaded = settings.importedPackAssetCount > 0
    val capability = remember {
        PrismaticCursorCapabilities.inspect(context)
    }

    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("prismatic_cursor_settings_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = colors.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Prismatic AI Cursor System",
                        tint = colors.primary
                    )
                    Column {
                        Text(
                            text = "Prismatic AI Cursor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = if (packLoaded) {
                                "Imported pack: ${settings.importedPackName} (${settings.importedPackAssetCount} assets)"
                            } else {
                                "Built-in procedural Prismatic renderer (17 roles)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { enabled ->
                        PrismaticCursorPreferences.update(context) { it.copy(enabled = enabled) }
                    },
                    modifier = Modifier
                        .semantics { contentDescription = "Enable Prismatic AI Cursor" }
                        .testTag("prismatic_cursor_enable_switch")
                )
            }

            // Live animated preview using the exact same PrismaticCursorRenderer as the overlay
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .testTag("prismatic_cursor_preview_surface"),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerHighest
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AndroidView(
                        factory = { ctx -> PrismaticPreviewView(ctx) },
                        update = { view ->
                            view.updatePreview(previewRole, settings)
                        },
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("prismatic_cursor_preview_canvas")
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = previewRole.displayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = previewRole.purposeSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = "INF: ${previewRole.infKey} • Hotspot: (${previewRole.defaultHotspotX}, ${previewRole.defaultHotspotY}) • Variant: $selectedVariant",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary
                        )
                    }
                }
            }

            // Theme selector
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrismaticCursorTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = settings.theme == theme,
                        onClick = {
                            PrismaticCursorPreferences.update(context) { it.copy(theme = theme) }
                        },
                        label = { Text(theme.displayName) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cursor_theme_${theme.wireId}_chip")
                    )
                }
            }

            // Default cursor role (Working In Background by default; restored after every interaction)
            Text(
                text = "Default cursor role (resting / idle)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val orderedRoles = listOf(PrismaticCursorRole.DEFAULT) +
                    PrismaticCursorRole.entries.filter { it != PrismaticCursorRole.DEFAULT }
                orderedRoles.forEach { role ->
                    FilterChip(
                        selected = settings.defaultRole == role,
                        onClick = {
                            PrismaticCursorPreferences.update(context) { it.copy(defaultRole = role) }
                            statusMessage = "Default cursor role set to ${role.displayLabel}."
                        },
                        label = {
                            Text(if (role == PrismaticCursorRole.DEFAULT) "${role.displayLabel} (built-in default)" else role.displayLabel)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cursor_default_role_${role.wireId.lowercase(Locale.US)}_chip")
                    )
                }
            }
            Text(
                text = "Working In Background is the built-in default. Temporary roles from real actions return here when the interaction ends.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )

            // Android capability status: what the overlay can and cannot do on this device
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Cursor capability: ${capability.activePresentation}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    modifier = Modifier.testTag("cursor_capability_status_text")
                )
                Text(
                    text = capability.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                if (!capability.visualOverlayAvailable) {
                    Text(
                        text = "Unavailable: ${capability.limitation}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.testTag("cursor_capability_limitation_text")
                    )
                }
                Text(
                    text = "Input control: ${if (capability.gestureInputAvailable) "Accessibility gestures enabled" else "Not available (see above)"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = "Alternative: ${capability.alternative}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            // Feature toggles
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.animationEnabled,
                    onClick = {
                        PrismaticCursorPreferences.update(context) { it.copy(animationEnabled = !it.animationEnabled) }
                    },
                    label = { Text("Animate") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_animate_toggle_chip")
                )
                FilterChip(
                    selected = settings.glowEnabled,
                    onClick = {
                        PrismaticCursorPreferences.update(context) { it.copy(glowEnabled = !it.glowEnabled) }
                    },
                    label = { Text("Glow") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_glow_toggle_chip")
                )
                FilterChip(
                    selected = settings.reducedMotion,
                    onClick = {
                        PrismaticCursorPreferences.update(context) { it.copy(reducedMotion = !it.reducedMotion) }
                    },
                    label = { Text("Reduced Motion") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_reduced_motion_chip")
                )
                FilterChip(
                    selected = settings.preferStaticVariants,
                    onClick = {
                        PrismaticCursorPreferences.update(context) { it.copy(preferStaticVariants = !it.preferStaticVariants) }
                    },
                    label = { Text("Static Mode") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_static_mode_chip")
                )
            }

            // Sliders: Animation Speed, Size, Opacity
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = String.format(Locale.US, "Animation speed: %.1fx", settings.animationSpeed),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface
                )
                Slider(
                    value = settings.animationSpeed,
                    onValueChange = { v ->
                        PrismaticCursorPreferences.update(context) { it.copy(animationSpeed = v) }
                    },
                    valueRange = 0.4f..2.5f,
                    modifier = Modifier.testTag("cursor_speed_slider")
                )

                Text(
                    text = String.format(Locale.US, "Cursor size: %.1fx", settings.sizeScale),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface
                )
                Slider(
                    value = settings.sizeScale,
                    onValueChange = { v ->
                        PrismaticCursorPreferences.update(context) { it.copy(sizeScale = v) }
                    },
                    valueRange = 0.6f..2.0f,
                    modifier = Modifier.testTag("cursor_size_slider")
                )

                Text(
                    text = "Cursor opacity: ${(settings.opacity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface
                )
                Slider(
                    value = settings.opacity,
                    onValueChange = { v ->
                        PrismaticCursorPreferences.update(context) { it.copy(opacity = v) }
                    },
                    valueRange = 0.25f..1.0f,
                    modifier = Modifier.testTag("cursor_opacity_slider")
                )
            }

            // All 17 primary cursor roles preview picker
            Text(
                text = "Preview all 17 Prismatic cursor roles",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PrismaticCursorRole.entries.forEach { role ->
                    FilterChip(
                        selected = previewRole == role,
                        onClick = {
                            previewRole = role
                            PrismaticCursorRoleRouter.setManualPreviewRole(role)
                        },
                        label = { Text(role.displayLabel) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cursor_role_${role.wireId.lowercase(Locale.US)}_chip")
                    )
                }
            }

            // Bonus animated & static variant selector for the currently previewed role
            if (bonusOptions.size > 1) {
                Text(
                    text = "Bonus & static variants for ${previewRole.displayLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bonusOptions.forEach { option ->
                        FilterChip(
                            selected = selectedVariant == option.variantId,
                            onClick = {
                                PrismaticCursorPreferences.setVariantForRole(
                                    context = context,
                                    role = previewRole,
                                    variantId = option.variantId
                                )
                            },
                            label = { Text(option.label) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cursor_variant_${option.variantId}_chip")
                        )
                    }
                }
            }

            // Local SAF pack import + Restore Defaults
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    enabled = !isImporting,
                    onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_import_pack_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = "Import converted Prismatic cursor pack ZIP",
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(if (isImporting) "Importing..." else "Import Pack ZIP")
                }

                if (packLoaded) {
                    OutlinedButton(
                        onClick = {
                            PrismaticCursorPackManager.removeImportedPack(context)
                            statusMessage = "Removed local imported pack. Using built-in procedural renderer."
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cursor_remove_pack_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove imported cursor pack",
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Remove Pack")
                    }
                }

                OutlinedButton(
                    onClick = {
                        PrismaticCursorPreferences.restoreDefaults(context)
                        PrismaticCursorRoleRouter.resetToDefault()
                        previewRole = PrismaticCursorRole.DEFAULT
                        statusMessage = "Prismatic cursor settings restored to defaults (Working In Background)."
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cursor_restore_defaults_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Restore cursor defaults",
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text("Restore Defaults")
                }
            }

            if (statusMessage.isNotBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                    modifier = Modifier.testTag("cursor_settings_status_text")
                )
            }

            Text(
                text = "Attribution & Licensing: DIM v3.2 - Prismatic is created by TheBlueGuy07. " +
                    "Because no public redistribution license is bundled with the source files, Orbit-Drive " +
                    "uses its built-in procedural Prismatic renderer by default and never redistributes " +
                    "third-party cursor binaries in public builds. You may locally import a pack ZIP you " +
                    "convert from authorized files with tools/convert_prismatic_cursors.py.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

private class PrismaticPreviewView(context: Context) : View(context) {
    private val renderer = PrismaticCursorRenderer()
    private var role: PrismaticCursorRole = PrismaticCursorRole.DEFAULT
    private var settings: PrismaticCursorSettings = PrismaticCursorSettings()
    private val originMs: Long = SystemClock.uptimeMillis()

    fun updatePreview(nextRole: PrismaticCursorRole, nextSettings: PrismaticCursorSettings) {
        role = nextRole
        settings = nextSettings
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val elapsed = (SystemClock.uptimeMillis() - originMs).coerceAtLeast(0L)
        val sizePx = (minOf(width, height) * 0.62f).coerceAtLeast(24f)
        val atlas = if (settings.theme == PrismaticCursorTheme.PRISMATIC) {
            PrismaticCursorPackManager.resolveAsset(role, settings)
        } else null
        val bmp = atlas?.let { PrismaticCursorPackManager.getAtlasBitmap(context, it) }
        val tipX = width * 0.5f
        val tipY = height * 0.5f
        // Center drawn cursor inside preview frame by offsetting from hotspot to visual center
        val hx = atlas?.hotspotX ?: role.defaultHotspotX
        val hy = atlas?.hotspotY ?: role.defaultHotspotY
        val fw = atlas?.frameWidth ?: role.defaultFrameWidth
        val fh = atlas?.frameHeight ?: role.defaultFrameHeight
        val normHx = hx.toFloat() / fw.coerceAtLeast(1).toFloat()
        val normHy = hy.toFloat() / fh.coerceAtLeast(1).toFloat()
        val drawn = sizePx * settings.sizeScale.coerceIn(0.6f, 2.0f)
        val adjustedTipX = tipX + (normHx - 0.5f) * drawn
        val adjustedTipY = tipY + (normHy - 0.5f) * drawn

        renderer.drawCursor(
            canvas = canvas,
            role = role,
            tipX = adjustedTipX,
            tipY = adjustedTipY,
            baseSizePx = sizePx,
            settings = settings,
            elapsedMs = elapsed,
            atlasAsset = atlas,
            atlasBitmap = bmp,
            feedback = CursorActionFeedback.NONE
        )
        if (isAttachedToWindow && visibility == VISIBLE && settings.shouldAnimate()) {
            postInvalidateOnAnimation()
        }
    }
}
