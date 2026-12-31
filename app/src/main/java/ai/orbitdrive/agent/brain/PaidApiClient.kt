package ai.orbitdrive.agent.brain

import android.content.Context
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.service.McpState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

sealed class PaidApiResult {
    data class Success(val model: String, val body: String, val usedPaidKey: Boolean) : PaidApiResult()
    data class NeedsPaidKey(val capability: PaidCapabilityId, val reason: String) : PaidApiResult()
    data class DailyLimitReached(val used: Int, val limit: Int) : PaidApiResult()
    data class HttpError(val code: Int, val message: String) : PaidApiResult()
    data class Error(val message: String) : PaidApiResult()
}

data class PaidKeyVerifyReport(
    val ok: Boolean,
    val message: String,
    val unlockedModels: List<String> = emptyList()
)

/**
 * Real HTTPS REST client and payload builders for Orbit-Drive's paid/advanced Gemini capabilities.
 *
 * Security guarantees:
 * - Reads keys exclusively from [AgentPrefs.resolveGeminiKeyForCapability] (`SecurePreferences`).
 * - Sends keys strictly in the `x-goog-api-key` header (never URL query strings or logs).
 * - Never fabricates mock AI responses when a paid API key has not been purchased/entered yet.
 */
object PaidApiClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    private const val USER_AGENT = "orbitdrive-android"
    private val PAID_MODEL_WATCHLIST = listOf(
        "gemini-4-carbon",
        "gemini-4-neon",
        "gemini-4-live",
        "gemini-4-live-translate",
        "gemini-helium",
        "deep-research-preview-04-2026",
        "gemini-nano-banana-3",
        "gemini-omni-1.2-flash",
        "lyria-4",
        "lyria-3.5",
        "lyria-3-clip-preview",
        "gemini-decision-2",
        "gemini-embedding-2",
        "gemini-3.5-transcribe"
    )

    fun cleanKey(raw: String): String =
        raw.trim().replace(Regex("\\s+"), "")

    fun isValidPaidKeyFormat(raw: String): Boolean {
        val cleaned = cleanKey(raw)
        if (cleaned.length < 24) return false
        return cleaned.startsWith("AIza") || cleaned.startsWith("AQ.")
    }

    /**
     * Real cosine similarity for `gemini-embedding-2` semantic ranking on-device.
     */
    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 0.0) 0f else (dot / denom).toFloat()
    }

    /**
     * Parses a float vector from a real `embedContent` JSON response (`embedding.values`).
     */
    fun parseEmbeddingValues(rawJson: String): FloatArray? = runCatching {
        val root = Json.parseToJsonElement(rawJson) as? JsonObject ?: return null
        val values = (root["embedding"] as? JsonObject)?.get("values")?.jsonArray ?: return null
        FloatArray(values.size) { i -> values[i].jsonPrimitive.contentOrNull?.toFloatOrNull() ?: 0f }
    }.getOrNull()

    /**
     * Extracts clean human-readable text from `generateContent` / `interactions` / `decisions`
     * JSON responses without swallowing raw errors.
     */
    fun extractReadableText(rawJson: String): String {
        val parsed = runCatching { Json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return rawJson.take(1_600)
        // Standard generateContent: candidates[0].content.parts[].text
        val candidateText = runCatching {
            val parts = (parsed["candidates"]?.jsonArray?.firstOrNull() as? JsonObject)
                ?.get("content")?.let { it as? JsonObject }
                ?.get("parts")?.jsonArray
            parts?.mapNotNull { p -> (p as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
        if (!candidateText.isNullOrBlank()) return candidateText
        // Interactions / Decisions direct output_text / decision / result fallback
        listOf("output_text", "text", "decision", "label").forEach { key ->
            parsed[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return rawJson.take(1_600)
    }

    fun buildGenerateContentRequest(
        prompt: String,
        enableGoogleSearch: Boolean = false,
        enableGoogleMaps: Boolean = false,
        inlineMimeType: String? = null,
        inlineBase64: String? = null,
        systemInstruction: String? = null
    ): JsonObject = buildJsonObject {
        if (!systemInstruction.isNullOrBlank()) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    addJsonObject { put("text", systemInstruction.trim()) }
                }
            }
        }
        putJsonArray("contents") {
            addJsonObject {
                put("role", "user")
                putJsonArray("parts") {
                    if (!inlineMimeType.isNullOrBlank() && !inlineBase64.isNullOrBlank()) {
                        addJsonObject {
                            putJsonObject("inlineData") {
                                put("mimeType", inlineMimeType.trim())
                                put("data", inlineBase64.trim())
                            }
                        }
                    }
                    addJsonObject { put("text", prompt.trim()) }
                }
            }
        }
        if (enableGoogleSearch || enableGoogleMaps) {
            putJsonArray("tools") {
                if (enableGoogleSearch) {
                    addJsonObject { putJsonObject("googleSearch") {} }
                }
                if (enableGoogleMaps) {
                    addJsonObject { putJsonObject("googleMaps") {} }
                }
            }
        }
    }

    fun buildDecisionRequest(
        prompt: String,
        rubricOptions: List<String> = listOf("yes", "no")
    ): JsonObject = buildJsonObject {
        put("model", "gemini-decision-2")
        put("input", prompt.trim())
        put("options", buildJsonArray { rubricOptions.filter { it.isNotBlank() }.forEach { add(it.trim()) } })
    }

    fun buildEmbeddingRequest(
        text: String,
        taskType: String = "SEMANTIC_SIMILARITY"
    ): JsonObject = buildJsonObject {
        put("model", "models/gemini-embedding-2")
        put("taskType", taskType)
        putJsonObject("content") {
            putJsonArray("parts") {
                addJsonObject { put("text", text.trim()) }
            }
        }
    }

    fun buildInteractionRequest(
        model: String,
        prompt: String,
        aspectRatio: String? = null,
        imageMimeType: String? = null,
        imageBase64: String? = null
    ): JsonObject = buildJsonObject {
        put("model", model.trim())
        put("input", buildJsonArray {
            if (!imageMimeType.isNullOrBlank() && !imageBase64.isNullOrBlank()) {
                addJsonObject {
                    put("type", "image")
                    put("mime_type", imageMimeType.trim())
                    put("data", imageBase64.trim())
                }
            }
            addJsonObject {
                put("type", "text")
                put("text", prompt.trim())
            }
        })
        if (!aspectRatio.isNullOrBlank()) {
            val safeRatio = if (aspectRatio == "9:16") "9:16" else "16:9"
            putJsonObject("generation_config") {
                put("aspect_ratio", safeRatio)
            }
        }
    }

    fun buildMusicRequest(
        prompt: String,
        model: String = "lyria-4",
        imageMimeType: String? = null,
        imageBase64: String? = null
    ): JsonObject {
        val safeModel = when (model.trim().lowercase()) {
            "lyria-3.5" -> "lyria-3.5"
            "lyria-3-clip-preview" -> "lyria-3-clip-preview"
            else -> "lyria-4"
        }
        return buildJsonObject {
            put("model", safeModel)
            put("prompt", prompt.trim())
            if (!imageMimeType.isNullOrBlank() && !imageBase64.isNullOrBlank()) {
                putJsonObject("image") {
                    put("mimeType", imageMimeType.trim())
                    put("data", imageBase64.trim())
                }
            }
        }
    }

    /**
     * Queries Google AI Studio `v1beta/models` with the candidate paid API key and reports
     * which watchlist paid/advanced models are actually visible to that key.
     */
    fun verifyPaidKey(rawKey: String): PaidKeyVerifyReport {
        val cleaned = cleanKey(rawKey)
        if (!isValidPaidKeyFormat(cleaned)) {
            return PaidKeyVerifyReport(
                ok = false,
                message = "Enter a valid Google AI Studio key (starts with AIza… or AQ.…)."
            )
        }
        val conn = (URL("$BASE_URL/models?pageSize=200").openConnection() as HttpURLConnection)
        return try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("x-goog-api-key", cleaned)
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code !in 200..299) {
                return PaidKeyVerifyReport(
                    ok = false,
                    message = GeminiModelDiscovery.httpError(code, "paid-key-verify")
                )
            }
            val body = conn.inputStream.use {
                ai.orbitdrive.agent.providers.DefaultHttpTransport.readBoundedTextOrThrow(it, 2 * 1024 * 1024, "Gemini models")
            }
            val root = Json.parseToJsonElement(body) as? JsonObject
            val names = root?.get("models")?.jsonArray?.mapNotNull { el ->
                (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
            }.orEmpty().toSet()
            val unlocked = PAID_MODEL_WATCHLIST.filter { it in names }
            val msg = if (unlocked.isEmpty()) {
                "Key verified, but none of the paid preview models are currently listed for this key."
            } else {
                "Key verified! ${unlocked.size} advanced model(s) visible."
            }
            McpState.appendLog("PaidApiKey verified (${unlocked.size} watchlist models)")
            PaidKeyVerifyReport(ok = true, message = msg, unlockedModels = unlocked)
        } catch (e: Exception) {
            PaidKeyVerifyReport(ok = false, message = "Verification failed: ${e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Executes a real HTTPS POST against Google AI Studio `v1beta`.
     * Returns [PaidApiResult.NeedsPaidKey] immediately when the required key is absent.
     */
    fun executeJsonPost(
        context: Context,
        path: String,
        bodyJson: JsonObject,
        capability: PaidCapabilityId
    ): PaidApiResult {
        if (!capability.androidSupported) {
            return PaidApiResult.NeedsPaidKey(capability, capability.summary)
        }
        val keyRes = AgentPrefs.resolveGeminiKeyForCapability(context, capability.requiresPaidKey)
        if (keyRes.apiKey.isBlank()) {
            val reason = when (keyRes.source) {
                "blocked_by_free_only" -> "Disabled while Free Only routing mode is active."
                else -> "Paid Gemini API key required for ${capability.title} (${capability.primaryModel}). Add it in Online AI settings when ready."
            }
            return PaidApiResult.NeedsPaidKey(capability, reason)
        }
        if (keyRes.isPaidSlot && !AgentPrefs.canMakePaidRequest(context)) {
            val limit = AgentPrefs.getPaidDailyLimit(context)
            val used = AgentPrefs.getPaidUsageToday(context)
            return PaidApiResult.DailyLimitReached(used = used, limit = limit)
        }
        val safePath = path.trimStart('/')
        val requestId = "paid_${capability.name}_${System.nanoTime()}"
        val isIdempotent = capability !in setOf(PaidCapabilityId.VIDEO_GEN, PaidCapabilityId.MUSIC_GEN)
        val failover = ai.orbitdrive.agent.core.GeminiApiKeyManager.executeWithFailover(
            context = context,
            requestId = requestId,
            isIdempotent = isIdempotent,
            requiresPaid = capability.requiresPaidKey,
            endpointKind = "paid_api"
        ) { resolved ->
            if (resolved.isPaidSlot && !AgentPrefs.canMakePaidRequest(context)) {
                val limit = AgentPrefs.getPaidDailyLimit(context)
                val used = AgentPrefs.getPaidUsageToday(context)
                return@executeWithFailover ai.orbitdrive.agent.core.GeminiApiKeyManager.AttemptOutcome.Succeeded(
                    PaidApiResult.DailyLimitReached(used = used, limit = limit)
                )
            }
            val conn = (URL("$BASE_URL/$safePath").openConnection() as HttpURLConnection)
            var bytesSent = false
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 8_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("x-goog-api-key", resolved.apiKey)
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.outputStream.use { out ->
                    out.write(bodyJson.toString().toByteArray(Charsets.UTF_8))
                }
                bytesSent = true
                val code = conn.responseCode
                val isOk = code in 200..299
                val stream = if (isOk) conn.inputStream else conn.errorStream
                val text = stream?.use {
                    if (isOk) ai.orbitdrive.agent.providers.DefaultHttpTransport.readBoundedTextOrThrow(it, 8 * 1024 * 1024, "Gemini Paid API")
                    else ai.orbitdrive.agent.providers.DefaultHttpTransport.readBoundedText(it, 64 * 1024)
                }.orEmpty()
                if (code in 200..299) {
                    if (resolved.isPaidSlot) {
                        AgentPrefs.recordPaidRequestUsage(context)
                    }
                    ai.orbitdrive.agent.core.GeminiApiKeyManager.AttemptOutcome.Succeeded(
                        PaidApiResult.Success(capability.primaryModel, text, resolved.isPaidSlot)
                    )
                } else {
                    val retryAfter = conn.getHeaderField("Retry-After")
                    val rlHeaders = buildMap {
                        conn.getHeaderField("x-ratelimit-remaining-requests")?.let { put("x-ratelimit-remaining-requests", it) }
                        conn.getHeaderField("x-ratelimit-limit-requests")?.let { put("x-ratelimit-limit-requests", it) }
                        conn.getHeaderField("x-ratelimit-reset-requests")?.let { put("x-ratelimit-reset-requests", it) }
                    }
                    ai.orbitdrive.agent.core.GeminiApiKeyManager.AttemptOutcome.HttpFailed(
                        statusCode = code,
                        errorBody = text,
                        retryAfterHeader = retryAfter,
                        rateLimitHeaders = rlHeaders,
                        sideEffectPossiblyDispatched = !isIdempotent && code >= 500
                    )
                }
            } catch (e: Exception) {
                ai.orbitdrive.agent.core.GeminiApiKeyManager.AttemptOutcome.NetworkFailed(
                    error = e,
                    sideEffectPossiblyDispatched = bytesSent && !isIdempotent
                )
            } finally {
                conn.disconnect()
            }
        }
        return when (failover) {
            is ai.orbitdrive.agent.core.GeminiFailoverResult.Success -> failover.value
            is ai.orbitdrive.agent.core.GeminiFailoverResult.ReconcileRequired ->
                PaidApiResult.Error(failover.reason)
            is ai.orbitdrive.agent.core.GeminiFailoverResult.DuplicateBlocked ->
                PaidApiResult.Error("Duplicate request prevented while previous request is active.")
            is ai.orbitdrive.agent.core.GeminiFailoverResult.Exhausted -> {
                if (failover.lastErrorCategory == ai.orbitdrive.agent.core.GeminiKeyErrorCategory.RATE_LIMIT_429 ||
                    failover.lastErrorCategory == ai.orbitdrive.agent.core.GeminiKeyErrorCategory.PROJECT_QUOTA_SHARED
                ) {
                    PaidApiResult.HttpError(429, failover.reason)
                } else if (failover.lastErrorCategory == ai.orbitdrive.agent.core.GeminiKeyErrorCategory.AUTH_401_403 ||
                    failover.lastErrorCategory == ai.orbitdrive.agent.core.GeminiKeyErrorCategory.INVALID_OR_REVOKED
                ) {
                    PaidApiResult.HttpError(403, failover.reason)
                } else {
                    PaidApiResult.Error(failover.reason)
                }
            }
        }
    }
}
