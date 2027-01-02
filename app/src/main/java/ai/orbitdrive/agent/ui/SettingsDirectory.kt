package ai.orbitdrive.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.orbitdrive.agent.ui.theme.SpaceMonoLabelFamily

internal enum class PrefPage(val group: String, val title: String, val hint: String, val icon: ImageVector, val tags: String = "") {
    GUIDE("Help", "Quick guide", "Try a voice command or check access.", Icons.Rounded.HelpOutline, "reels auto scroll notifications phone screen messages permissions"),
    MCP("Connections", "AntiGem MCP", "Let AntiGem help with research, coding and images.", Icons.Rounded.Devices, "pc mac computer listener server port connect pairing laptop"),
    AI("Voice & AI", "AI Provider Center", "Gemini, Claude, DeepSeek, OpenAI, Custom & fallback.", Icons.Rounded.Hub, "api key google studio gemini claude anthropic deepseek openai groq openrouter custom provider fallback router"),
    OFFLINE("Voice & AI", "On-device AI", "Download a model for offline conversations.", Icons.Rounded.CloudDownload, "qwen gemma speed cpu gpu ollama"),
    PHONE("Phone & privacy", "Phone controls", "Choose what OrbitDrive can tap, read or do in other apps.", Icons.Rounded.TouchApp, "automation studio whatsapp messages notifications reply reels scroll ads routines macros floating visual robot"),
    ACCESS("Phone & privacy", "Permissions", if (ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL) "Files, Screen Control, notifications, calls and overlay." else "Microphone, Notifications & Battery.", Icons.Rounded.Lock, "files storage microphone accessibility screen control notification access contacts calls sms battery overlay privacy permissions स्क्रीन फाइल अनुमति"),
    TASKS("Personal", "History", "Review recent requests and phone actions.", Icons.Rounded.History, "logs history pause actions"),
    VOICE("Voice & AI", "Voice", "Choose how OrbitDrive sounds and speaks.", Icons.Rounded.Mic, "hindi english deepx jarvis robot friendly"),
    PROFILE("Personalize", "About you", "Tell OrbitDrive what to call you and how you prefer answers.", Icons.Rounded.Person, "name instructions profile"),
    MEMORY("Personalize", "Memory", "Review saved details or turn off memory and chat history.", Icons.Rounded.Psychology, "remember forget delete"),
    LOOK("Personalize", "Appearance", "Change the theme, colors and font.", Icons.Rounded.Palette, "light dark mode colour"),
    LOCAL("More", "Custom voice server", "Optional. Use your own speech server instead of a hosted voice.", Icons.Rounded.Dns, "kokoro piper tts chatterbox"),
    CONTACT("Personal", "Contacts", "Save important numbers and find creator channels.", Icons.Rounded.Forum, "youtube whatsapp deep x dipeshkyd follow subscribe mom family contact call")
}

internal fun mcpLabel(running: Boolean, listening: Boolean, paired: Boolean, error: String?) = when {
    !running && !error.isNullOrBlank() -> "Couldn’t start"
    !running -> "Off"
    listening -> "Listening"
    paired -> "Listener idle"
    else -> "Waiting for AntiGem"
}

internal fun searchWords(q: String) = q.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").trim()
    .replace("anti gem", "antigem").replace("whats app", "whatsapp")
    .replace("वाट्सऐप", "whatsapp").replace("व्हाट्सएप", "whatsapp").replace("व्हाट्सऐप", "whatsapp")
    .replace("आवाज", "voice").replace("ऑफलाइन", "offline").replace("replies", "reply")

internal val mainPages = listOf(
    PrefPage.ACCESS,
    PrefPage.PHONE,
    PrefPage.VOICE,
    PrefPage.AI,
    PrefPage.OFFLINE,
    PrefPage.LOCAL,
    PrefPage.PROFILE,
    PrefPage.MEMORY,
    PrefPage.LOOK,
    PrefPage.CONTACT,
    PrefPage.TASKS,
    PrefPage.MCP,
    PrefPage.GUIDE
)

internal fun searchPages(input: String): List<PrefPage> {
    val q = searchWords(input)
    if (q.isEmpty()) return mainPages
    return mainPages.filter { p ->
        val haystack = searchWords("${p.title} ${p.tags} ${p.hint} ${p.group}")
        q.split(' ').all { it in haystack }
    }.sortedWith(
        compareBy<PrefPage> { p ->
            val title = searchWords(p.title)
            when {
                title.startsWith(q) -> 0
                q in title -> 1
                q in p.tags -> 2
                else -> 3
            }
        }.thenBy { p ->
            val idx = searchWords(p.tags).indexOf(q)
            if (idx < 0) Int.MAX_VALUE else idx
        }
    )
}

@Composable
internal fun SearchSettingsField(query: String, change: (String) -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val focus = LocalFocusManager.current
    val container = if (isDark) OrbitDriveBrandColors.DeepNavy else Color.White
    val border = if (isDark) OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.85f) else Color(0xFFD6E0F5)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = container,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("control_search_field")
    ) {
        TextField(
            value = query,
            onValueChange = change,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            placeholder = {
                Text(
                    "Search controls, AI, voice, permissions…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "Search settings",
                    tint = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { change("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = OrbitDriveBrandColors.DriveOrange
            )
        )
    }
}

@Composable
internal fun ControlTelemetrySummaryCard(
    brainLive: Boolean,
    serverRunning: Boolean,
    mcpStatus: String,
    macroCount: Int,
    onOpenAi: () -> Unit,
    onOpenMcp: () -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val border = if (isDark) OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.85f) else Color(0xFFD6E0F5)
    val surface = if (isDark) OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.94f) else Color.White

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = surface,
        border = BorderStroke(1.dp, border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryStatPill(
                label = "AI BRAIN",
                value = if (brainLive) "Online" else "Standby",
                accent = if (brainLive) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.DriveOrange,
                isDark = isDark,
                onClick = onOpenAi,
                modifier = Modifier.weight(1f)
            )
            TelemetryStatPill(
                label = "MCP LINK",
                value = if (serverRunning && brainLive) "Live" else mcpStatus.take(9),
                accent = if (serverRunning && brainLive) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.OrbitBright,
                isDark = isDark,
                onClick = onOpenMcp,
                modifier = Modifier.weight(1f)
            )
            TelemetryStatPill(
                label = "ROUTINES",
                value = "$macroCount Ready",
                accent = OrbitDriveBrandColors.OrbitIndigo,
                isDark = isDark,
                onClick = onOpenPermissions,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TelemetryStatPill(
    label: String,
    value: String,
    accent: Color,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (isDark) 0.14f else 0.09f),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.38f)),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = SpaceMonoLabelFamily,
                fontSize = 8.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SettingsIndex(
    query: String,
    change: (String) -> Unit,
    status: String,
    brainLive: Boolean = false,
    open: (PrefPage) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val colors = MaterialTheme.colorScheme
    val pages = remember(query) { searchPages(query) }
    if (pages.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("No matching controls", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { change("") }) { Text("Clear search") }
        }
        return
    }
    val focus = LocalFocusManager.current
    val cardBg = if (isDark) OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.92f) else Color.White
    val cardBorder = if (isDark) OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.78f) else Color(0xFFD6E0F5)

    pages.groupBy { it.group }.forEach { (group, entries) ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(OrbitDriveBrandColors.DriveOrange)
                )
                Text(
                    text = group.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = SpaceMonoLabelFamily,
                    letterSpacing = 1.2.sp,
                    color = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo
                )
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder)
            ) {
                Column {
                    entries.forEachIndexed { i, page ->
                        if (i > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                                color = cardBorder.copy(alpha = 0.65f)
                            )
                        }
                        val iconTint = when (page) {
                            PrefPage.AI, PrefPage.VOICE, PrefPage.OFFLINE ->
                                if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo
                            PrefPage.PHONE, PrefPage.ACCESS -> OrbitDriveBrandColors.DriveOrange
                            PrefPage.MCP ->
                                if (brainLive) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.OrbitBright
                            else -> colors.primary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .clickable {
                                    focus.clearFocus()
                                    open(page)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("control_row_${page.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(iconTint.copy(alpha = if (isDark) 0.16f else 0.11f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = page.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = iconTint
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = page.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface
                                    )
                                    if (page == PrefPage.MCP) {
                                        val isLiveMcp = status == "Listening" || brainLive
                                        val badgeColor = if (isLiveMcp) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.DriveOrange
                                        Surface(
                                            shape = CircleShape,
                                            color = badgeColor.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = if (isLiveMcp) "LIVE" else status.uppercase().take(10),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = SpaceMonoLabelFamily,
                                                fontSize = 8.sp,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (page == PrefPage.AI) {
                                        Surface(
                                            shape = CircleShape,
                                            color = OrbitDriveBrandColors.OrbitIndigo.copy(alpha = if (isDark) 0.25f else 0.12f)
                                        ) {
                                            Text(
                                                text = "HUB",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = SpaceMonoLabelFamily,
                                                fontSize = 8.sp,
                                                color = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (page == PrefPage.MCP) "Optional desktop bridge · $status" else page.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OrbitDriveQuickGuide(link: () -> Unit, access: () -> Unit, memory: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val colors = MaterialTheme.colorScheme
    val cardBg = if (isDark) OrbitDriveBrandColors.DeepNavy.copy(alpha = 0.92f) else Color.White
    val cardBorder = if (isDark) OrbitDriveBrandColors.OrbitBorder.copy(alpha = 0.78f) else Color(0xFFD6E0F5)

    listOf(
        "Talk while you work" to "Start a call and tap Float. Say “Stop” to interrupt scrolling, or “Good night OrbitDrive” to end the session and disconnect.",
        "Read and reply" to "Say “Read messages from Sandeep on WhatsApp”, then “What should I reply?” Check the chat before saying “Send that reply”.",
        "Watch a reel" to "Open Reels and say “Auto scroll after each reel”. OrbitDrive waits for playback timing. If the app hides it, say “Next reel”.",
        "Call someone" to "Add Mom in Contacts. Say “Call Mom” and check the number before you confirm.",
        "Get current answers" to "Ask “What’s trending in Nepal?” with internet access. For coding or images, connect AntiGem."
    ).forEachIndexed { idx, (title, body) ->
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(OrbitDriveBrandColors.OrbitIndigo.copy(alpha = if (isDark) 0.28f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = SpaceMonoLabelFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) OrbitDriveBrandColors.OrbitPeriwinkle else OrbitDriveBrandColors.OrbitIndigo
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        TextButton(onClick = link) { Text("Read more about AntiGem →") }
        TextButton(onClick = access) { Text("Permissions and privacy →") }
        TextButton(onClick = memory) { Text("Review saved memories →") }
    }
}

@Composable
internal fun LinkGuide(
    running: Boolean,
    live: Boolean,
    status: String,
    error: String?,
    copied: Boolean,
    toggle: () -> Unit,
    copy: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val colors = MaterialTheme.colorScheme
    val ready = running && live
    val statusColor = if (ready) OrbitDriveBrandColors.VerifiedEmerald else OrbitDriveBrandColors.DriveOrange
    val cardBg = statusColor.copy(alpha = if (isDark) 0.13f else 0.08f)
    val cardBorder = statusColor.copy(alpha = 0.48f)

    Surface(
        color = cardBg,
        border = BorderStroke(1.2.dp, cardBorder),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(statusColor, CircleShape))
                Text(
                    text = if (ready) "Connected · Telemetry Live" else "Standby · Disconnected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
            if (!ready && status != "Off") {
                Text(
                    text = status.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = SpaceMonoLabelFamily,
                    color = colors.onSurface
                )
            }
            Text(
                text = when {
                    ready -> "AntiGem recently checked in. Try asking OrbitDrive to research a topic. Keep the listener running for follow-up tasks."
                    !running -> "MCP is the optional bridge between OrbitDrive and AntiGem. You can skip this if you only want phone or Gemini features."
                    else -> "Your phone is ready. AntiGem needs to start checking for tasks before it can help."
                },
                style = MaterialTheme.typography.bodyMedium
            )
            if (!error.isNullOrBlank() && !ready) {
                Text("Connection issue — $error", style = MaterialTheme.typography.bodySmall, color = OrbitDriveBrandColors.DrivePeach)
            }
        }
    }
    if (!ready) {
        val steps = listOf(
            "Start the connection on this phone",
            "Copy the private setup message",
            "Paste it into your trusted AntiGem chat and send it. Keep the listener running."
        )
        val active = if (!running) 0 else if (!copied) 1 else 2
        steps.forEachIndexed { i, step ->
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(28.dp)
                        .background(
                            if (i <= active) OrbitDriveBrandColors.OrbitIndigo else colors.surfaceVariant,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (i < active) {
                        Icon(Icons.Rounded.Check, "Done", Modifier.size(16.dp), tint = Color.White)
                    } else {
                        Text(
                            "${i + 1}",
                            color = if (i == active) Color.White else colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                Text(
                    text = step,
                    modifier = Modifier.weight(1f).padding(top = 3.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (i == active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
        Text(
            text = "The message includes an access key for phone tools. Keep it private.",
            modifier = Modifier.padding(vertical = 12.dp),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = if (running) copy else toggle,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (running) OrbitDriveBrandColors.DriveOrange else OrbitDriveBrandColors.OrbitIndigo,
                contentColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        ) {
            Text(if (!running) "Start connection" else if (copied) "Copy again" else "Copy setup message")
        }
        if (copied && running) {
            Text("Copied. Waiting for AntiGem to check in.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (running) {
        OutlinedButton(
            onClick = toggle,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp)
        ) {
            Text("Stop connection")
        }
    }
}
