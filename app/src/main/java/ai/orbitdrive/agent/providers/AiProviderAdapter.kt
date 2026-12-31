package ai.orbitdrive.agent.providers

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Low-level HTTP transport result returned by provider adapters before classification.
 */
data class AdapterHttpResponse(
    val statusCode: Int,
    val body: String = "",
    val retryAfterHeader: String? = null,
    val rateLimitHeaders: Map<String, String> = emptyMap(),
    val latencyMs: Long = 0L
)

/**
 * Execution outcome returned by a single provider adapter attempt.
 */
sealed class AdapterCallOutcome {
    data class Succeeded(
        val text: String,
        val finishReason: String = "",
        val modelUsed: String,
        val latencyMs: Long,
        val emittedStreamingOutput: Boolean = false
    ) : AdapterCallOutcome()

    data class HttpFailed(
        val statusCode: Int,
        val errorBody: String = "",
        val retryAfterHeader: String? = null,
        val rateLimitHeaders: Map<String, String> = emptyMap(),
        val emittedStreamingOutput: Boolean = false,
        val sideEffectPossiblyDispatched: Boolean = false
    ) : AdapterCallOutcome()

    data class ExceptionFailed(
        val error: Throwable,
        val emittedStreamingOutput: Boolean = false,
        val sideEffectPossiblyDispatched: Boolean = false
    ) : AdapterCallOutcome()
}

/**
 * Pluggable transport abstraction for connection testing and unit-test mocking without live network.
 */
fun interface AiHttpTransport {
    fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String?,
        timeoutMs: Int,
        streamLineListener: ((String) -> Unit)?
    ): AdapterHttpResponse
}

object DefaultHttpTransport : AiHttpTransport {
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024
    private const val MAX_ERROR_BODY_BYTES = 64 * 1024

    override fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String?,
        timeoutMs: Int,
        streamLineListener: ((String) -> Unit)?
    ): AdapterHttpResponse {
        val t0 = System.currentTimeMillis()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = timeoutMs.coerceIn(3_000, 15_000)
            readTimeout = timeoutMs.coerceIn(4_000, 60_000)
            setRequestProperty("Connection", "keep-alive")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val retryAfter = conn.getHeaderField("Retry-After")
            val rlHeaders = conn.headerFields.entries
                .filter { it.key != null && (it.key.lowercase().startsWith("x-ratelimit") || it.key.lowercase().startsWith("anthropic-ratelimit")) }
                .associate { it.key to it.value.joinToString(",") }

            if (code in 200..299 && streamLineListener != null) {
                BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        streamLineListener(line.orEmpty())
                    }
                }
                AdapterHttpResponse(code, "", retryAfter, rlHeaders, System.currentTimeMillis() - t0)
            } else {
                val isOk = code in 200..299
                val stream = if (isOk) conn.inputStream else conn.errorStream
                val body = stream?.use {
                    if (isOk) readBoundedTextOrThrow(it, MAX_BODY_BYTES, "Provider")
                    else readBoundedText(it, MAX_ERROR_BODY_BYTES)
                }.orEmpty()
                AdapterHttpResponse(code, body, retryAfter, rlHeaders, System.currentTimeMillis() - t0)
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    internal fun readBoundedText(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - total)
            val n = stream.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    internal fun readBoundedBytesOrThrow(
        stream: java.io.InputStream,
        maxBytes: Int,
        label: String = "HTTP"
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw java.io.IOException("$label response exceeded $maxBytes byte safety limit")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    internal fun readBoundedTextOrThrow(
        stream: java.io.InputStream,
        maxBytes: Int,
        label: String = "HTTP"
    ): String = String(readBoundedBytesOrThrow(stream, maxBytes, label), StandardCharsets.UTF_8)
}

/**
 * Unified adapter interface keeping auth headers, request/response schemas, SSE parsing,
 * and connection testing isolated per provider protocol.
 */
interface AiProviderAdapter {
    val protocolType: AiProtocolType
    fun buildAuthHeaders(config: AiProviderConfig, secret: String): Map<String, String>
    fun buildEndpointUrl(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String
    fun buildRequestBody(config: AiProviderConfig, request: AiUnifiedRequest, streaming: Boolean): String
    fun parseNonStreamResponse(config: AiProviderConfig, body: String): Pair<String, String>
    fun parseStreamDelta(rawSseLine: String): Pair<String?, String?> // (deltaText, finishReason)
    fun execute(
        config: AiProviderConfig,
        secret: String,
        request: AiUnifiedRequest,
        transport: AiHttpTransport = DefaultHttpTransport
    ): AdapterCallOutcome
    fun testConnection(
        config: AiProviderConfig,
        secret: String,
        transport: AiHttpTransport = DefaultHttpTransport
    ): AiConnectionTestResult
}
