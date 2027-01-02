package ai.orbitdrive.agent.providers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val adapterJson = Json { ignoreUnknownKeys = true }

private fun buildCommonAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String> =
    when (config.authMethod) {
        AiAuthMethod.BEARER_TOKEN -> if (secret.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $secret")
        AiAuthMethod.X_GOOG_API_KEY -> if (secret.isBlank()) emptyMap() else mapOf("x-goog-api-key" to secret)
        AiAuthMethod.X_API_KEY_ANTHROPIC -> if (secret.isBlank()) emptyMap() else mapOf(
            "x-api-key" to secret,
            "anthropic-version" to "2023-06-01"
        )
        AiAuthMethod.CUSTOM_HEADER -> {
            val h = config.customAuthHeaderName.trim()
            if (h.isBlank() || secret.isBlank()) emptyMap() else mapOf(h to secret)
        }
        AiAuthMethod.NONE -> emptyMap()
    }

/**
 * Shared execution loop used by all protocol adapters so streaming, non-streaming,
 * error capture, and safe redaction behave uniformly.
 */
private fun runAdapterRequest(
    adapter: AiProviderAdapter,
    config: AiProviderConfig,
    secret: String,
    request: AiUnifiedRequest,
    transport: AiHttpTransport
): AdapterCallOutcome {
    val streaming = request.onStreamDelta != null && config.capabilities.contains(AiCapability.STREAMING_TEXT)
    val url = adapter.buildEndpointUrl(config, request, streaming)
    val urlCheck = AiEndpointValidator.validateBaseUrl(config.baseUrl)
    if (!urlCheck.valid) {
        return AdapterCallOutcome.ExceptionFailed(IllegalArgumentException(urlCheck.error))
    }
    val headers = buildMap {
        putAll(adapter.buildAuthHeaders(config, secret))
        if (streaming) put("Accept", "text/event-stream")
        if (config.id == BUILTIN_OPENROUTER_ID) {
            put("HTTP-Referer", "https://orbitdrive.ai")
            put("X-Title", "OrbitDrive")
        }
    }
    val bodyJson = adapter.buildRequestBody(config, request, streaming)
    val modelUsed = config.defaultModel.ifBlank { config.configuredModels.firstOrNull().orEmpty() }
    val acc = StringBuilder()
    var lastFinish = ""
    var emittedAny = false

    return try {
        val resp = transport.execute(
            method = "POST",
            url = url,
            headers = headers,
            jsonBody = bodyJson,
            timeoutMs = config.requestTimeoutMs,
            streamLineListener = if (streaming) { line ->
                val (delta, finish) = adapter.parseStreamDelta(line)
                if (!finish.isNullOrBlank()) lastFinish = finish
                if (!delta.isNullOrEmpty()) {
                    emittedAny = true
                    acc.append(delta)
                    request.onStreamDelta?.invoke(delta)
                }
            } else null
        )
        if (resp.statusCode !in 200..299) {
            AdapterCallOutcome.HttpFailed(
                statusCode = resp.statusCode,
                errorBody = resp.body,
                retryAfterHeader = resp.retryAfterHeader,
                rateLimitHeaders = resp.rateLimitHeaders,
                emittedStreamingOutput = emittedAny,
                sideEffectPossiblyDispatched = !request.isIdempotent && resp.statusCode in 500..599
            )
        } else if (streaming) {
            AdapterCallOutcome.Succeeded(
                text = acc.toString(),
                finishReason = lastFinish,
                modelUsed = modelUsed,
                latencyMs = resp.latencyMs,
                emittedStreamingOutput = emittedAny
            )
        } else {
            val (text, finish) = adapter.parseNonStreamResponse(config, resp.body)
            AdapterCallOutcome.Succeeded(
                text = text,
                finishReason = finish,
                modelUsed = modelUsed,
                latencyMs = resp.latencyMs,
                emittedStreamingOutput = false
            )
        }
    } catch (t: Throwable) {
        AdapterCallOutcome.ExceptionFailed(
            error = t,
            emittedStreamingOutput = emittedAny,
            sideEffectPossiblyDispatched = !request.isIdempotent
        )
    }
}

private fun runAdapterConnectionTest(
    adapter: AiProviderAdapter,
    config: AiProviderConfig,
    secret: String,
    transport: AiHttpTransport
): AiConnectionTestResult {
    val urlCheck = AiEndpointValidator.validateBaseUrl(config.baseUrl)
    if (!urlCheck.valid) {
        return AiConnectionTestResult(false, config.id, message = urlCheck.error, failureCategory = AiFailureCategory.MALFORMED_REQUEST)
    }
    if (config.requiresCredential && secret.isBlank()) {
        return AiConnectionTestResult(false, config.id, message = "Add an API credential before testing.", failureCategory = AiFailureCategory.AUTH_401)
    }
    val pingReq = AiUnifiedRequest(
        correlationId = "conn-test-${System.nanoTime()}",
        systemPrompt = "Reply with OK.",
        messages = listOf(AiUnifiedMessage("user", "ping")),
        maxOutputTokens = 16,
        temperature = 0.0
    )
    return when (val out = adapter.execute(config, secret, pingReq, transport)) {
        is AdapterCallOutcome.Succeeded -> AiConnectionTestResult(
            ok = true,
            providerId = config.id,
            statusCode = 200,
            latencyMs = out.latencyMs,
            message = "Connected to ${config.displayName} (${out.modelUsed}) in ${out.latencyMs}ms."
        )
        is AdapterCallOutcome.HttpFailed -> {
            val cls = AiFailureClassifier.classifyHttpFailure(
                statusCode = out.statusCode,
                errorBody = out.errorBody,
                retryAfterHeader = out.retryAfterHeader,
                rateLimitHeaders = out.rateLimitHeaders,
                knownSecrets = listOfNotNull(secret.takeIf { it.isNotBlank() })
            )
            AiConnectionTestResult(
                ok = false,
                providerId = config.id,
                statusCode = out.statusCode,
                message = "${cls.category.displayLabel}: ${cls.safeSummary}",
                failureCategory = cls.category
            )
        }
        is AdapterCallOutcome.ExceptionFailed -> {
            val cls = AiFailureClassifier.classifyException(out.error, knownSecrets = listOfNotNull(secret.takeIf { it.isNotBlank() }))
            AiConnectionTestResult(
                ok = false,
                providerId = config.id,
                message = "${cls.category.displayLabel}: ${cls.safeSummary}",
                failureCategory = cls.category
            )
        }
    }
}

/**
 * Adapter for Google Gemini native REST/SSE API (`generativelanguage.googleapis.com`).
 * Live bidirectional audio remains in the existing `OrbitDriveLiveAudioEngine` / `GeminiLiveWebSocketClient`.
 */
object GeminiProviderAdapter : AiProviderAdapter {
    override val protocolType = AiProtocolType.GEMINI_NATIVE

    override fun buildAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String> =
        buildCommonAuthHeaders(config, secret)

    override fun buildEndpointUrl(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String {
        val base = config.baseUrl.trimEnd('/')
        val model = config.defaultModel.ifBlank { "gemini-2.5-flash" }.removePrefix("models/")
        return if (streaming) "$base/models/$model:streamGenerateContent?alt=sse"
        else "$base/models/$model:generateContent"
    }

    override fun buildRequestBody(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String =
        buildJsonObject {
            if (request.systemPrompt.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", request.systemPrompt) })
                    })
                })
            }
            put("contents", buildJsonArray {
                request.messages.forEach { msg ->
                    val role = if (msg.role == "assistant") "model" else "user"
                    add(buildJsonObject {
                        put("role", role)
                        put("parts", buildJsonArray {
                            if (msg.content.isNotBlank()) {
                                add(buildJsonObject { put("text", msg.content) })
                            }
                            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                                add(buildJsonObject {
                                    put("inlineData", buildJsonObject {
                                        put("mimeType", "image/jpeg")
                                        put("data", msg.imageBase64Jpeg)
                                    })
                                })
                            }
                        })
                    })
                }
            })
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            request.tools.forEach { tool ->
                                add(buildJsonObject {
                                    put("name", tool.name)
                                    put("description", tool.description)
                                    runCatching { adapterJson.parseToJsonElement(tool.jsonSchemaParameters) }
                                        .getOrNull()?.let { put("parameters", it) }
                                })
                            }
                        })
                    })
                })
            }
            put("generationConfig", buildJsonObject {
                put("temperature", request.temperature)
                put("maxOutputTokens", request.maxOutputTokens)
                if (request.requireJsonStructuredOutput) {
                    put("responseMimeType", "application/json")
                }
            })
        }.toString()

    override fun parseNonStreamResponse(config: AiProviderConfig, body: String): Pair<String, String> =
        runCatching {
            val cand = adapterJson.parseToJsonElement(body).jsonObject["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            val finish = cand?.get("finishReason")?.jsonPrimitive?.contentOrNull.orEmpty()
            val text = cand?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?.mapNotNull { el ->
                    val p = el.jsonObject
                    if (p["thought"]?.jsonPrimitive?.contentOrNull == "true") null
                    else p["text"]?.jsonPrimitive?.contentOrNull
                }?.joinToString("").orEmpty()
            text to finish
        }.getOrDefault("" to "")

    override fun parseStreamDelta(rawSseLine: String): Pair<String?, String?> {
        val raw = rawSseLine.trim()
        if (!raw.startsWith("data:")) return null to null
        val payload = raw.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null to null
        return runCatching {
            val cand = adapterJson.parseToJsonElement(payload).jsonObject["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: return@runCatching null to null
            val finish = cand["finishReason"]?.jsonPrimitive?.contentOrNull
            val text = cand["content"]?.jsonObject?.get("parts")?.jsonArray
                ?.mapNotNull { el ->
                    val p = el.jsonObject
                    if (p["thought"]?.jsonPrimitive?.contentOrNull == "true") null
                    else p["text"]?.jsonPrimitive?.contentOrNull
                }?.joinToString("")
            text to finish
        }.getOrDefault(null to null)
    }

    override fun execute(config: AiProviderConfig, secret: String, request: AiUnifiedRequest, transport: AiHttpTransport) =
        runAdapterRequest(this, config, secret, request, transport)

    override fun testConnection(config: AiProviderConfig, secret: String, transport: AiHttpTransport) =
        runAdapterConnectionTest(this, config, secret, transport)
}

/**
 * Adapter for Anthropic Claude Messages API (`https://api.anthropic.com/v1/messages`).
 */
object AnthropicClaudeProviderAdapter : AiProviderAdapter {
    override val protocolType = AiProtocolType.ANTHROPIC_MESSAGES

    override fun buildAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String> =
        buildCommonAuthHeaders(config, secret)

    override fun buildEndpointUrl(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String {
        val base = config.baseUrl.trimEnd('/')
        return if (base.endsWith("/messages")) base else "$base/messages"
    }

    override fun buildRequestBody(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String =
        buildJsonObject {
            put("model", config.defaultModel.ifBlank { "claude-sonnet-4-20250514" })
            put("max_tokens", request.maxOutputTokens.coerceAtLeast(16))
            put("stream", streaming)
            put("temperature", request.temperature)
            if (request.systemPrompt.isNotBlank()) {
                put("system", request.systemPrompt)
            }
            put("messages", buildJsonArray {
                request.messages.filter { it.role != "system" }.forEach { msg ->
                    val role = if (msg.role == "assistant") "assistant" else "user"
                    if (msg.imageBase64Jpeg.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("role", role)
                            put("content", msg.content)
                        })
                    } else {
                        add(buildJsonObject {
                            put("role", role)
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "image")
                                    put("source", buildJsonObject {
                                        put("type", "base64")
                                        put("media_type", "image/jpeg")
                                        put("data", msg.imageBase64Jpeg)
                                    })
                                })
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.content)
                                    })
                                }
                            })
                        })
                    }
                }
            })
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    request.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            val schema = runCatching { adapterJson.parseToJsonElement(tool.jsonSchemaParameters) }
                                .getOrDefault(buildJsonObject { put("type", "object") })
                            put("input_schema", schema)
                        })
                    }
                })
            }
        }.toString()

    override fun parseNonStreamResponse(config: AiProviderConfig, body: String): Pair<String, String> =
        runCatching {
            val root = adapterJson.parseToJsonElement(body).jsonObject
            val finish = root["stop_reason"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val text = root["content"]?.jsonArray
                ?.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "text" }
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("").orEmpty()
            text to finish
        }.getOrDefault("" to "")

    override fun parseStreamDelta(rawSseLine: String): Pair<String?, String?> {
        val raw = rawSseLine.trim()
        if (!raw.startsWith("data:")) return null to null
        val payload = raw.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null to null
        return runCatching {
            val obj = adapterJson.parseToJsonElement(payload).jsonObject
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "content_block_delta" -> {
                    val deltaObj = obj["delta"]?.jsonObject
                    if (deltaObj?.get("type")?.jsonPrimitive?.contentOrNull == "text_delta") {
                        deltaObj["text"]?.jsonPrimitive?.contentOrNull to null
                    } else null to null
                }
                "message_delta" -> {
                    null to obj["delta"]?.jsonObject?.get("stop_reason")?.jsonPrimitive?.contentOrNull
                }
                else -> null to null
            }
        }.getOrDefault(null to null)
    }

    override fun execute(config: AiProviderConfig, secret: String, request: AiUnifiedRequest, transport: AiHttpTransport) =
        runAdapterRequest(this, config, secret, request, transport)

    override fun testConnection(config: AiProviderConfig, secret: String, transport: AiHttpTransport) =
        runAdapterConnectionTest(this, config, secret, transport)
}

/**
 * Adapter for OpenAI, DeepSeek, OpenRouter, Groq, Local/Ollama, and Custom OpenAI-Compatible endpoints.
 */
object OpenAiCompatibleProviderAdapter : AiProviderAdapter {
    override val protocolType = AiProtocolType.OPENAI_CHAT_COMPLETIONS

    override fun buildAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String> =
        buildCommonAuthHeaders(config, secret)

    override fun buildEndpointUrl(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String {
        val base = config.baseUrl.trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    override fun buildRequestBody(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String =
        buildJsonObject {
            put("model", config.defaultModel.ifBlank { "gpt-4o-mini" })
            put("stream", streaming)
            put("temperature", request.temperature)
            put("max_tokens", request.maxOutputTokens.coerceAtLeast(16))
            if (request.requireJsonStructuredOutput && config.capabilities.contains(AiCapability.STRUCTURED_OUTPUT)) {
                put("response_format", buildJsonObject { put("type", "json_object") })
            }
            put("messages", buildJsonArray {
                if (request.systemPrompt.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", request.systemPrompt)
                    })
                }
                request.messages.forEach { msg ->
                    if (msg.imageBase64Jpeg.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("role", msg.role)
                            put("content", msg.content)
                        })
                    } else {
                        add(buildJsonObject {
                            put("role", msg.role)
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.content)
                                })
                                add(buildJsonObject {
                                    put("type", "image_url")
                                    put("image_url", buildJsonObject {
                                        put("url", "data:image/jpeg;base64,${msg.imageBase64Jpeg}")
                                    })
                                })
                            })
                        })
                    }
                }
            })
            if (request.tools.isNotEmpty() && config.capabilities.contains(AiCapability.TOOL_CALLING)) {
                put("tools", buildJsonArray {
                    request.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                val schema = runCatching { adapterJson.parseToJsonElement(tool.jsonSchemaParameters) }
                                    .getOrDefault(buildJsonObject { put("type", "object") })
                                put("parameters", schema)
                            })
                        })
                    }
                })
            }
        }.toString()

    override fun parseNonStreamResponse(config: AiProviderConfig, body: String): Pair<String, String> =
        runCatching {
            val choice = adapterJson.parseToJsonElement(body).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            val finish = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull.orEmpty()
            val text = choice?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
            text to finish
        }.getOrDefault("" to "")

    override fun parseStreamDelta(rawSseLine: String): Pair<String?, String?> {
        val raw = rawSseLine.trim()
        if (!raw.startsWith("data:")) return null to null
        val payload = raw.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null to null
        return runCatching {
            val choice = adapterJson.parseToJsonElement(payload).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: return@runCatching null to null
            val finish = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
            val delta = choice["delta"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            delta to finish
        }.getOrDefault(null to null)
    }

    override fun execute(config: AiProviderConfig, secret: String, request: AiUnifiedRequest, transport: AiHttpTransport) =
        runAdapterRequest(this, config, secret, request, transport)

    override fun testConnection(config: AiProviderConfig, secret: String, transport: AiHttpTransport) =
        runAdapterConnectionTest(this, config, secret, transport)
}

/**
 * Adapter for explicit non-OpenAI-compatible custom HTTP JSON providers.
 * Allows configurable JSON request field names and dot-separated response extraction path.
 */
object CustomHttpJsonProviderAdapter : AiProviderAdapter {
    override val protocolType = AiProtocolType.CUSTOM_HTTP_JSON

    override fun buildAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String> =
        buildCommonAuthHeaders(config, secret)

    override fun buildEndpointUrl(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String =
        config.baseUrl.trimEnd('/')

    override fun buildRequestBody(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String =
        buildJsonObject {
            if (config.defaultModel.isNotBlank()) put("model", config.defaultModel)
            if (request.systemPrompt.isNotBlank()) {
                put(config.customSystemField.ifBlank { "system" }, request.systemPrompt)
            }
            val joinedPrompt = request.messages.joinToString("\n") { "${it.role}: ${it.content}" }
            put(config.customPromptField.ifBlank { "prompt" }, joinedPrompt)
            put("max_tokens", request.maxOutputTokens)
        }.toString()

    override fun parseNonStreamResponse(config: AiProviderConfig, body: String): Pair<String, String> {
        val path = config.customResponseTextPath.ifBlank { "text" }.split('.').filter { it.isNotBlank() }
        val extracted = runCatching {
            var cur: JsonElement? = adapterJson.parseToJsonElement(body)
            for (seg in path) {
                cur = when (cur) {
                    is JsonObject -> cur[seg]
                    is JsonArray -> seg.toIntOrNull()?.let { cur.getOrNull(it) }
                    else -> null
                }
            }
            (cur as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
        return (extracted ?: "") to "stop"
    }

    override fun parseStreamDelta(rawSseLine: String): Pair<String?, String?> =
        OpenAiCompatibleProviderAdapter.parseStreamDelta(rawSseLine)

    override fun execute(config: AiProviderConfig, secret: String, request: AiUnifiedRequest, transport: AiHttpTransport) =
        runAdapterRequest(this, config, secret, request, transport)

    override fun testConnection(config: AiProviderConfig, secret: String, transport: AiHttpTransport) =
        runAdapterConnectionTest(this, config, secret, transport)
}

object AiProviderAdapterFactory {
    fun forProtocol(protocol: AiProtocolType): AiProviderAdapter = when (protocol) {
        AiProtocolType.GEMINI_NATIVE -> GeminiProviderAdapter
        AiProtocolType.ANTHROPIC_MESSAGES -> AnthropicClaudeProviderAdapter
        AiProtocolType.OPENAI_CHAT_COMPLETIONS,
        AiProtocolType.CUSTOM_OPENAI_COMPATIBLE -> OpenAiCompatibleProviderAdapter
        AiProtocolType.CUSTOM_HTTP_JSON -> CustomHttpJsonProviderAdapter
    }
}
