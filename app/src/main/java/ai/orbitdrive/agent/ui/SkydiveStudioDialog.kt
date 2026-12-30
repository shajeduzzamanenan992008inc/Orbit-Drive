package ai.orbitdrive.agent.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.orbitdrive.agent.brain.PaidApiCatalog
import ai.orbitdrive.agent.brain.PaidApiClient
import ai.orbitdrive.agent.brain.PaidApiResult
import ai.orbitdrive.agent.brain.PaidCapabilityId
import ai.orbitdrive.agent.brain.PaidCapabilityStatus
import ai.orbitdrive.agent.core.AgentMemoryItem
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.MemoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

private const val MAX_INLINE_ATTACHMENT_BYTES = 4 * 1024 * 1024 // 4 MB inline base64 cap

enum class StudioTab(val label: String, val icon: ImageVector, val testTag: String) {
    RESEARCH("Research", Icons.Rounded.Search, "studio_tab_research"),
    DOCS("Docs", Icons.Rounded.Description, "studio_tab_docs"),
    MEMORY("Memory", Icons.Rounded.Memory, "studio_tab_memory"),
    MEDIA("Media", Icons.Rounded.Image, "studio_tab_media"),
    DECIDE("Decide", Icons.Rounded.Rule, "studio_tab_decide")
}

private enum class ResearchMode(val label: String, val capability: PaidCapabilityId) {
    DEEP("Deep Research", PaidCapabilityId.DEEP_RESEARCH),
    SEARCH("Search", PaidCapabilityId.SEARCH_GROUNDING),
    MAPS("Maps", PaidCapabilityId.MAPS_GROUNDING)
}

private enum class MediaMode(val label: String, val capability: PaidCapabilityId) {
    IMAGE("Image Layers", PaidCapabilityId.IMAGE_LAYERS),
    VIDEO("Video", PaidCapabilityId.VIDEO_GEN),
    MUSIC("Music", PaidCapabilityId.MUSIC_GEN)
}

private data class PickedAttachment(
    val name: String,
    val mimeType: String,
    val sizeBytes: Int,
    val base64: String
)

private data class MemoryRankEntry(
    val item: AgentMemoryItem,
    val score: Float
)

private data class StudioFeedback(
    val isError: Boolean = false,
    val isWarning: Boolean = false,
    val heading: String = "",
    val body: String = "",
    val meta: String = ""
)

private val DOC_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain"
)

private fun readAttachmentSafely(
    context: Context,
    uri: Uri,
    fallbackMime: String
): Result<PickedAttachment> = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMime
    var displayName = "attachment"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            }
        }
    }
    val stream = resolver.openInputStream(uri)
        ?: error("Unable to open the selected file.")
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    stream.use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_INLINE_ATTACHMENT_BYTES) {
                error("File exceeds the 4 MB inline limit. Choose a smaller file.")
            }
            output.write(buffer, 0, read)
        }
    }
    if (total == 0) error("Selected file is empty.")
    val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    PickedAttachment(name = displayName, mimeType = mime, sizeBytes = total, base64 = encoded)
}

private fun formatBytes(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}

private fun mapApiResultToFeedback(result: PaidApiResult): StudioFeedback = when (result) {
    is PaidApiResult.Success -> StudioFeedback(
        isError = false,
        isWarning = false,
        heading = "Response (${result.model})",
        body = PaidApiClient.extractReadableText(result.body),
        meta = if (result.usedPaidKey) "Routed via Paid API key slot" else "Routed via Free Gemini key slot"
    )
    is PaidApiResult.NeedsPaidKey -> StudioFeedback(
        isError = false,
        isWarning = true,
        heading = "Needs Paid Key",
        body = result.reason,
        meta = "Capability: ${result.capability.title}"
    )
    is PaidApiResult.DailyLimitReached -> StudioFeedback(
        isError = false,
        isWarning = true,
        heading = "Daily Paid-Request Guardrail Reached",
        body = "You have used ${result.used} of ${result.limit} paid requests today. Raise the limit or reset the counter in Online AI settings.",
        meta = "Spending safety guardrail active"
    )
    is PaidApiResult.HttpError -> StudioFeedback(
        isError = true,
        isWarning = false,
        heading = "HTTP ${result.code}",
        body = result.message,
        meta = "Google AI Studio v1beta"
    )
    is PaidApiResult.Error -> StudioFeedback(
        isError = true,
        isWarning = false,
        heading = "Request Failed",
        body = result.message,
        meta = "Check network connection and try again"
    )
}

/**
 * Unified Skydive Studio dialog exposing all 5 interactive Paid Gemini API screens:
 * Research, Docs, Memory (semantic embeddings), Media (image/video/music), and Decide.
 *
 * Uses real HTTPS requests via [PaidApiClient] when a key is configured, enforces the daily
 * paid-request guardrail, and shows honest "Needs Paid Key" guidance otherwise.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkydiveStudioDialog(
    context: Context,
    initialTab: StudioTab = StudioTab.RESEARCH,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(initialTab) }
    var paidUsed by remember { mutableIntStateOf(AgentPrefs.getPaidUsageToday(context)) }
    var paidLimit by remember { mutableIntStateOf(AgentPrefs.getPaidDailyLimit(context)) }
    var busy by remember { mutableStateOf(false) }

    // Per-tab states
    var researchMode by remember { mutableStateOf(ResearchMode.DEEP) }
    var researchPrompt by remember { mutableStateOf("") }
    var researchResult by remember { mutableStateOf<StudioFeedback?>(null) }

    var docAttachment by remember { mutableStateOf<PickedAttachment?>(null) }
    var docError by remember { mutableStateOf("") }
    var docQuestion by remember { mutableStateOf("") }
    var docResult by remember { mutableStateOf<StudioFeedback?>(null) }

    var memoryQuery by remember { mutableStateOf("") }
    var memoryResults by remember { mutableStateOf<List<MemoryRankEntry>>(emptyList()) }
    var memoryFeedback by remember { mutableStateOf<StudioFeedback?>(null) }

    var mediaMode by remember { mutableStateOf(MediaMode.IMAGE) }
    var mediaAspectRatio by remember { mutableStateOf("16:9") }
    var musicModel by remember { mutableStateOf("lyria-4") }
    var mediaPrompt by remember { mutableStateOf("") }
    var mediaPhoto by remember { mutableStateOf<PickedAttachment?>(null) }
    var mediaPhotoError by remember { mutableStateOf("") }
    var mediaResult by remember { mutableStateOf<StudioFeedback?>(null) }

    var decideScenario by remember { mutableStateOf("") }
    var decideOptions by remember { mutableStateOf("yes, no") }
    var decideResult by remember { mutableStateOf<StudioFeedback?>(null) }

    val refreshUsage = {
        paidUsed = AgentPrefs.getPaidUsageToday(context)
        paidLimit = AgentPrefs.getPaidDailyLimit(context)
    }

    val readinessMap = remember(selectedTab, paidUsed, paidLimit) {
        PaidApiCatalog.evaluate(context).associateBy { it.capability }
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        docError = ""
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                readAttachmentSafely(context, uri, "application/pdf")
            }
            loaded.onSuccess { docAttachment = it }
                .onFailure { docError = it.message ?: "Failed to read document." }
        }
    }

    val mediaPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        mediaPhotoError = ""
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                readAttachmentSafely(context, uri, "image/jpeg")
            }
            loaded.onSuccess { mediaPhoto = it }
                .onFailure { mediaPhotoError = it.message ?: "Failed to read image." }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .testTag("skydive_studio_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.primary
                        )
                        Column {
                            Text(
                                text = "Skydive Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Paid usage today: $paidUsed / $paidLimit • Auto-mirror voice ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.testTag("studio_daily_usage_text")
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("studio_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Skydive Studio")
                    }
                }

                LinearProgressIndicator(
                    progress = { (paidUsed.toFloat() / paidLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                // Tab bar
                ScrollableTabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    edgePadding = 12.dp,
                    containerColor = colors.surfaceContainerHigh
                ) {
                    StudioTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            text = { Text(tab.label) },
                            icon = { Icon(tab.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(tab.testTag)
                        )
                    }
                }

                // Scrollable tab content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 500.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        StudioTab.RESEARCH -> {
                            val readiness = readinessMap[researchMode.capability]
                            CapabilityStatusBanner(
                                title = researchMode.capability.title,
                                status = readiness?.status,
                                detail = readiness?.detail.orEmpty()
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ResearchMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = researchMode == mode,
                                        onClick = { researchMode = mode },
                                        label = { Text(mode.label) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("studio_research_mode_${mode.name.lowercase(Locale.US)}")
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = researchPrompt,
                                onValueChange = { researchPrompt = it.take(1_200) },
                                label = {
                                    Text(
                                        when (researchMode) {
                                            ResearchMode.DEEP -> "Topic or multi-step research question"
                                            ResearchMode.SEARCH -> "Ask with live Google Search grounding"
                                            ResearchMode.MAPS -> "Ask about places, routes, or locations"
                                        }
                                    )
                                },
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_research_prompt_input")
                            )
                            Button(
                                onClick = {
                                    val query = researchPrompt.trim()
                                    if (query.isEmpty()) return@Button
                                    busy = true
                                    researchResult = null
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            when (researchMode) {
                                                ResearchMode.DEEP -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "interactions",
                                                    bodyJson = PaidApiClient.buildInteractionRequest(
                                                        model = "deep-research-preview-04-2026",
                                                        prompt = query
                                                    ),
                                                    capability = PaidCapabilityId.DEEP_RESEARCH
                                                )
                                                ResearchMode.SEARCH -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "models/gemini-helium:generateContent",
                                                    bodyJson = PaidApiClient.buildGenerateContentRequest(
                                                        prompt = query,
                                                        enableGoogleSearch = true
                                                    ),
                                                    capability = PaidCapabilityId.SEARCH_GROUNDING
                                                )
                                                ResearchMode.MAPS -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "models/gemini-helium:generateContent",
                                                    bodyJson = PaidApiClient.buildGenerateContentRequest(
                                                        prompt = query,
                                                        enableGoogleMaps = true
                                                    ),
                                                    capability = PaidCapabilityId.MAPS_GROUNDING
                                                )
                                            }
                                        }
                                        refreshUsage()
                                        researchResult = mapApiResultToFeedback(res)
                                        busy = false
                                    }
                                },
                                enabled = researchPrompt.isNotBlank() && !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_research_run_button")
                            ) {
                                RunButtonContent(busy = busy, label = "Run ${researchMode.label}")
                            }
                            researchResult?.let { FeedbackCard(it, "studio_research_result_card") }
                        }

                        StudioTab.DOCS -> {
                            val readiness = readinessMap[PaidCapabilityId.DOC_ANALYSIS]
                            CapabilityStatusBanner(
                                title = PaidCapabilityId.DOC_ANALYSIS.title,
                                status = readiness?.status,
                                detail = readiness?.detail.orEmpty()
                            )
                            Text(
                                text = "Supports PDF, Word (.docx), Excel (.xlsx), PowerPoint (.pptx), and plain text up to 4 MB using Android's zero-permission document picker.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { docPicker.launch(DOC_MIME_TYPES) },
                                enabled = !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_docs_pick_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.UploadFile,
                                    contentDescription = "Choose document",
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Text(docAttachment?.let { "Replace: ${it.name}" } ?: "Choose Document")
                            }
                            docAttachment?.let { att ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceContainerLowest,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${att.name} • ${att.mimeType} • ${formatBytes(att.sizeBytes)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            if (docError.isNotBlank()) {
                                Text(docError, style = MaterialTheme.typography.bodySmall, color = colors.error)
                            }
                            OutlinedTextField(
                                value = docQuestion,
                                onValueChange = { docQuestion = it.take(1_000) },
                                label = { Text("What should Orbit-Drive extract or summarize?") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_docs_question_input")
                            )
                            Button(
                                onClick = {
                                    val att = docAttachment ?: return@Button
                                    val prompt = docQuestion.trim().ifBlank { "Summarize the key points, figures, and action items in this document." }
                                    busy = true
                                    docResult = null
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            PaidApiClient.executeJsonPost(
                                                context = context,
                                                path = "models/gemini-helium:generateContent",
                                                bodyJson = PaidApiClient.buildGenerateContentRequest(
                                                    prompt = prompt,
                                                    inlineMimeType = att.mimeType,
                                                    inlineBase64 = att.base64
                                                ),
                                                capability = PaidCapabilityId.DOC_ANALYSIS
                                            )
                                        }
                                        refreshUsage()
                                        docResult = mapApiResultToFeedback(res)
                                        busy = false
                                    }
                                },
                                enabled = docAttachment != null && !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_docs_analyze_button")
                            ) {
                                RunButtonContent(busy = busy, label = "Analyze Document")
                            }
                            docResult?.let { FeedbackCard(it, "studio_docs_result_card") }
                        }

                        StudioTab.MEMORY -> {
                            val readiness = readinessMap[PaidCapabilityId.EMBEDDINGS]
                            val savedCount = remember(memoryFeedback, selectedTab) { MemoryStore.listAll(context).size }
                            CapabilityStatusBanner(
                                title = PaidCapabilityId.EMBEDDINGS.title,
                                status = readiness?.status,
                                detail = "${readiness?.detail.orEmpty()} ($savedCount saved memory note(s), ranks top 8 on-device)"
                            )
                            OutlinedTextField(
                                value = memoryQuery,
                                onValueChange = { memoryQuery = it.take(400) },
                                label = { Text("Semantic search across saved memories") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_memory_query_input")
                            )
                            Button(
                                onClick = {
                                    val query = memoryQuery.trim()
                                    if (query.isEmpty()) return@Button
                                    val notes = MemoryStore.listAll(context).take(8)
                                    if (notes.isEmpty()) {
                                        memoryResults = emptyList()
                                        memoryFeedback = StudioFeedback(
                                            isWarning = true,
                                            heading = "No Saved Memories",
                                            body = "Save notes in Memory first, then run semantic search to rank them by meaning."
                                        )
                                        return@Button
                                    }
                                    busy = true
                                    memoryResults = emptyList()
                                    memoryFeedback = null
                                    scope.launch {
                                        val (feedback, ranked) = withContext(Dispatchers.IO) {
                                            val qRes = PaidApiClient.executeJsonPost(
                                                context = context,
                                                path = "models/gemini-embedding-2:embedContent",
                                                bodyJson = PaidApiClient.buildEmbeddingRequest(query, "RETRIEVAL_QUERY"),
                                                capability = PaidCapabilityId.EMBEDDINGS
                                            )
                                            if (qRes !is PaidApiResult.Success) {
                                                return@withContext mapApiResultToFeedback(qRes) to emptyList()
                                            }
                                            val qVec = PaidApiClient.parseEmbeddingValues(qRes.body)
                                                ?: return@withContext StudioFeedback(
                                                    isError = true,
                                                    heading = "Invalid Embedding Response",
                                                    body = "The API did not return a numeric embedding vector for your query."
                                                ) to emptyList()

                                            val scored = ArrayList<MemoryRankEntry>()
                                            var lastIssue: StudioFeedback? = null
                                            for (item in notes) {
                                                val docText = "${item.description}: ${item.text}".take(900)
                                                val dRes = PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "models/gemini-embedding-2:embedContent",
                                                    bodyJson = PaidApiClient.buildEmbeddingRequest(docText, "RETRIEVAL_DOCUMENT"),
                                                    capability = PaidCapabilityId.EMBEDDINGS
                                                )
                                                if (dRes is PaidApiResult.Success) {
                                                    val dVec = PaidApiClient.parseEmbeddingValues(dRes.body)
                                                    if (dVec != null) {
                                                        scored.add(MemoryRankEntry(item, PaidApiClient.cosineSimilarity(qVec, dVec)))
                                                    }
                                                } else {
                                                    lastIssue = mapApiResultToFeedback(dRes)
                                                    break
                                                }
                                            }
                                            val sorted = scored.sortedByDescending { it.score }
                                            val status = lastIssue ?: StudioFeedback(
                                                heading = "Ranked ${sorted.size} Memory Note(s)",
                                                body = "Computed real on-device cosine similarity using gemini-embedding-2 vectors.",
                                                meta = if (qRes.usedPaidKey) "Routed via Paid API key slot" else "Routed via Free Gemini key slot"
                                            )
                                            status to sorted
                                        }
                                        refreshUsage()
                                        memoryFeedback = feedback
                                        memoryResults = ranked
                                        busy = false
                                    }
                                },
                                enabled = memoryQuery.isNotBlank() && !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_memory_search_button")
                            ) {
                                RunButtonContent(busy = busy, label = "Rank Memories Semantically")
                            }
                            memoryFeedback?.let { FeedbackCard(it, "studio_memory_feedback_card") }
                            memoryResults.forEach { entry ->
                                val pct = (entry.score * 100f).coerceIn(-100f, 100f)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = entry.item.file,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = String.format(Locale.US, "%.1f%% match", pct),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Text(
                                            text = entry.item.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = entry.item.text.take(220),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        StudioTab.MEDIA -> {
                            val readiness = readinessMap[mediaMode.capability]
                            CapabilityStatusBanner(
                                title = mediaMode.capability.title,
                                status = readiness?.status,
                                detail = readiness?.detail.orEmpty()
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MediaMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = mediaMode == mode,
                                        onClick = { mediaMode = mode },
                                        label = { Text(mode.label) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("studio_media_mode_${mode.name.lowercase(Locale.US)}")
                                    )
                                }
                            }
                            if (mediaMode == MediaMode.VIDEO) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("16:9", "9:16").forEach { ratio ->
                                        FilterChip(
                                            selected = mediaAspectRatio == ratio,
                                            onClick = { mediaAspectRatio = ratio },
                                            label = { Text("Aspect $ratio") },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("studio_media_aspect_${ratio.replace(':', 'x')}")
                                        )
                                    }
                                }
                            }
                            if (mediaMode == MediaMode.MUSIC) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("lyria-4", "lyria-3.5", "lyria-3-clip-preview").forEach { modelId ->
                                        FilterChip(
                                            selected = musicModel == modelId,
                                            onClick = { musicModel = modelId },
                                            label = { Text(modelId) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("studio_music_model_${modelId.replace('-', '_')}")
                                        )
                                    }
                                }
                            }
                            if (mediaMode != MediaMode.IMAGE) {
                                OutlinedButton(
                                    onClick = {
                                        mediaPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !busy,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("studio_media_pick_photo_button")
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = "Pick reference photo", modifier = Modifier.padding(end = 8.dp))
                                    Text(mediaPhoto?.let { "Photo: ${it.name}" } ?: "Optional Reference Photo")
                                }
                                if (mediaPhoto != null) {
                                    Text(
                                        text = "Attached ${mediaPhoto!!.name} (${formatBytes(mediaPhoto!!.sizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.primary
                                    )
                                }
                                if (mediaPhotoError.isNotBlank()) {
                                    Text(mediaPhotoError, style = MaterialTheme.typography.bodySmall, color = colors.error)
                                }
                            }
                            OutlinedTextField(
                                value = mediaPrompt,
                                onValueChange = { mediaPrompt = it.take(1_000) },
                                label = {
                                    Text(
                                        when (mediaMode) {
                                            MediaMode.IMAGE -> "Describe image or editable SVG layers"
                                            MediaMode.VIDEO -> "Describe scene, camera motion, and style"
                                            MediaMode.MUSIC -> "Describe genre, mood, instruments, or tempo"
                                        }
                                    )
                                },
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_media_prompt_input")
                            )
                            Button(
                                onClick = {
                                    val prompt = mediaPrompt.trim()
                                    if (prompt.isEmpty()) return@Button
                                    busy = true
                                    mediaResult = null
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            when (mediaMode) {
                                                MediaMode.IMAGE -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "models/gemini-nano-banana-3:generateContent",
                                                    bodyJson = PaidApiClient.buildGenerateContentRequest(prompt = prompt),
                                                    capability = PaidCapabilityId.IMAGE_LAYERS
                                                )
                                                MediaMode.VIDEO -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "interactions",
                                                    bodyJson = PaidApiClient.buildInteractionRequest(
                                                        model = "gemini-omni-1.2-flash",
                                                        prompt = prompt,
                                                        aspectRatio = mediaAspectRatio,
                                                        imageMimeType = mediaPhoto?.mimeType,
                                                        imageBase64 = mediaPhoto?.base64
                                                    ),
                                                    capability = PaidCapabilityId.VIDEO_GEN
                                                )
                                                MediaMode.MUSIC -> PaidApiClient.executeJsonPost(
                                                    context = context,
                                                    path = "models/$musicModel:generateContent",
                                                    bodyJson = PaidApiClient.buildMusicRequest(
                                                        prompt = prompt,
                                                        model = musicModel,
                                                        imageMimeType = mediaPhoto?.mimeType,
                                                        imageBase64 = mediaPhoto?.base64
                                                    ),
                                                    capability = PaidCapabilityId.MUSIC_GEN
                                                )
                                            }
                                        }
                                        refreshUsage()
                                        mediaResult = mapApiResultToFeedback(res)
                                        busy = false
                                    }
                                },
                                enabled = mediaPrompt.isNotBlank() && !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_media_generate_button")
                            ) {
                                RunButtonContent(busy = busy, label = "Generate ${mediaMode.label}")
                            }
                            mediaResult?.let { FeedbackCard(it, "studio_media_result_card") }
                        }

                        StudioTab.DECIDE -> {
                            val readiness = readinessMap[PaidCapabilityId.DECISIONS]
                            CapabilityStatusBanner(
                                title = PaidCapabilityId.DECISIONS.title,
                                status = readiness?.status,
                                detail = readiness?.detail.orEmpty()
                            )
                            OutlinedTextField(
                                value = decideScenario,
                                onValueChange = { decideScenario = it.take(1_200) },
                                label = { Text("Scenario or question to score / classify") },
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_decide_scenario_input")
                            )
                            OutlinedTextField(
                                value = decideOptions,
                                onValueChange = { decideOptions = it.take(300) },
                                label = { Text("Rubric options (comma-separated)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_decide_options_input")
                            )
                            Button(
                                onClick = {
                                    val scenario = decideScenario.trim()
                                    if (scenario.isEmpty()) return@Button
                                    val opts = decideOptions.split(',')
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .ifEmpty { listOf("yes", "no") }
                                    busy = true
                                    decideResult = null
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            PaidApiClient.executeJsonPost(
                                                context = context,
                                                path = "models/gemini-decision-2:generateContent",
                                                bodyJson = PaidApiClient.buildDecisionRequest(scenario, opts),
                                                capability = PaidCapabilityId.DECISIONS
                                            )
                                        }
                                        refreshUsage()
                                        decideResult = mapApiResultToFeedback(res)
                                        busy = false
                                    }
                                },
                                enabled = decideScenario.isNotBlank() && !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_decide_score_button")
                            ) {
                                RunButtonContent(busy = busy, label = "Score & Decide")
                            }
                            decideResult?.let { FeedbackCard(it, "studio_decide_result_card") }
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "Requests use real Google AI Studio v1beta HTTPS endpoints when a valid key is saved. No fake or simulated answers are generated when no paid key is present.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CapabilityStatusBanner(
    title: String,
    status: PaidCapabilityStatus?,
    detail: String
) {
    val colors = MaterialTheme.colorScheme
    val isReady = status == PaidCapabilityStatus.READY_PAID || status == PaidCapabilityStatus.READY_FREE_FALLBACK
    val container = when {
        status == PaidCapabilityStatus.READY_PAID -> colors.primaryContainer.copy(alpha = 0.6f)
        status == PaidCapabilityStatus.READY_FREE_FALLBACK -> colors.tertiaryContainer.copy(alpha = 0.6f)
        status == PaidCapabilityStatus.BLOCKED_FREE_ONLY -> colors.errorContainer.copy(alpha = 0.55f)
        else -> colors.secondaryContainer.copy(alpha = 0.7f)
    }
    val contentTint = when {
        status == PaidCapabilityStatus.READY_PAID -> colors.primary
        status == PaidCapabilityStatus.READY_FREE_FALLBACK -> colors.tertiary
        status == PaidCapabilityStatus.BLOCKED_FREE_ONLY -> colors.error
        else -> colors.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                contentDescription = status?.label ?: "Status",
                tint = contentTint,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$title • ${status?.label ?: "Checking"}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentTint
                )
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun RunButtonContent(busy: Boolean, label: String) {
    if (busy) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )
    } else {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
        Text(label)
    }
}

@Composable
private fun FeedbackCard(feedback: StudioFeedback, tag: String) {
    val colors = MaterialTheme.colorScheme
    val bg = when {
        feedback.isError -> colors.errorContainer.copy(alpha = 0.55f)
        feedback.isWarning -> colors.tertiaryContainer.copy(alpha = 0.55f)
        else -> colors.surfaceContainerLowest
    }
    val accent = when {
        feedback.isError -> colors.error
        feedback.isWarning -> colors.tertiary
        else -> colors.primary
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (feedback.isError || feedback.isWarning) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = feedback.heading,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            if (feedback.body.isNotBlank()) {
                Text(
                    text = feedback.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface
                )
            }
            if (feedback.meta.isNotBlank()) {
                Text(
                    text = feedback.meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}
