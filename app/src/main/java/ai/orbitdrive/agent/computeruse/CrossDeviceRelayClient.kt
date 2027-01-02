package ai.orbitdrive.agent.computeruse

import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signed cross-device relay envelope matching `desktop/relay_protocol.py`.
 * Uses HMAC-SHA256 over `timestamp|nonce|method|path|payloadJson` for tamper & replay protection.
 */
data class SignedRelayEnvelope(
    val timestampSec: Long,
    val nonce: String,
    val method: String,
    val path: String,
    val payloadJson: String,
    val signatureHex: String
)

/**
 * Validation result for a relay endpoint URL.
 */
data class RelayEndpointPolicy(
    val allowed: Boolean,
    val isLoopback: Boolean,
    val normalizedBaseUrl: String,
    val reason: String
)

/**
 * Pure-Kotlin cross-device relay protocol client contract for Phone <-> PC orchestration.
 * - Zero hardcoded secrets (shared pairing token must be supplied explicitly per session).
 * - Enforces `https://` for every non-loopback host (`http://` allowed only for loopback).
 * - Signs every request with HMAC-SHA256 + unique cryptographic nonce + unix timestamp.
 * - Uses constant-time signature verification ([MessageDigest.isEqual]).
 */
object CrossDeviceRelayClient {

    private const val HMAC_ALGO = "HmacSHA256"
    private val secureRandom = SecureRandom()
    private val loopbackHosts = setOf("127.0.0.1", "localhost", "::1", "[::1]")

    fun evaluateEndpoint(baseUrl: String): RelayEndpointPolicy {
        val raw = baseUrl.trim().trimEnd('/')
        if (raw.isEmpty()) {
            return RelayEndpointPolicy(false, false, "", "Relay URL is empty")
        }
        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return RelayEndpointPolicy(false, false, "", "Malformed relay URL")
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) {
            return RelayEndpointPolicy(false, false, "", "Relay URL is missing host")
        }
        val isLoopback = host in loopbackHosts
        return when {
            scheme == "https" -> RelayEndpointPolicy(true, isLoopback, raw, "TLS encrypted endpoint")
            scheme == "http" && isLoopback -> RelayEndpointPolicy(true, true, raw, "Localhost loopback allowed")
            scheme == "http" -> RelayEndpointPolicy(false, false, raw, "Refusing plaintext HTTP for non-loopback host '$host' — TLS (https://) required")
            else -> RelayEndpointPolicy(false, isLoopback, raw, "Unsupported scheme '$scheme'")
        }
    }

    fun generateNonce(bytes: Int = 16): String {
        val buf = ByteArray(bytes.coerceIn(12, 32))
        secureRandom.nextBytes(buf)
        return buf.toHexLower()
    }

    fun canonicalMessage(
        timestampSec: Long,
        nonce: String,
        method: String,
        path: String,
        payloadJson: String
    ): String {
        val normMethod = method.trim().uppercase(Locale.US)
        val normPath = if (path.startsWith('/')) path else "/$path"
        return "$timestampSec|$nonce|$normMethod|$normPath|$payloadJson"
    }

    fun computeHmacSha256Hex(secretToken: String, message: String): String {
        require(secretToken.isNotBlank()) { "Relay pairing token must not be blank" }
        val mac = Mac.getInstance(HMAC_ALGO)
        mac.init(SecretKeySpec(secretToken.toByteArray(StandardCharsets.UTF_8), HMAC_ALGO))
        val digest = mac.doFinal(message.toByteArray(StandardCharsets.UTF_8))
        return digest.toHexLower()
    }

    fun signEnvelope(
        secretToken: String,
        method: String,
        path: String,
        payloadJson: String,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
        nonce: String = generateNonce()
    ): SignedRelayEnvelope {
        val canonical = canonicalMessage(timestampSec, nonce, method, path, payloadJson)
        val sig = computeHmacSha256Hex(secretToken, canonical)
        val normPath = if (path.startsWith('/')) path else "/$path"
        return SignedRelayEnvelope(
            timestampSec = timestampSec,
            nonce = nonce,
            method = method.trim().uppercase(Locale.US),
            path = normPath,
            payloadJson = payloadJson,
            signatureHex = sig
        )
    }

    fun verifyEnvelope(
        secretToken: String,
        envelope: SignedRelayEnvelope,
        nowSec: Long = System.currentTimeMillis() / 1000L,
        maxSkewSec: Long = 60L
    ): Boolean {
        if (secretToken.isBlank() || envelope.nonce.length < 16) return false
        if (kotlin.math.abs(nowSec - envelope.timestampSec) > maxSkewSec) return false
        val canonical = canonicalMessage(
            envelope.timestampSec,
            envelope.nonce,
            envelope.method,
            envelope.path,
            envelope.payloadJson
        )
        val expected = computeHmacSha256Hex(secretToken, canonical)
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            envelope.signatureHex.trim().lowercase(Locale.US).toByteArray(StandardCharsets.UTF_8)
        )
    }

    /**
     * Escapes minimal JSON strings cleanly without adding runtime dependencies.
     */
    fun jsonEscape(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    fun buildCommandPayload(
        targetDevice: TargetDevice,
        action: String,
        paramsJson: String = "{}",
        confirmToken: String? = null
    ): String {
        val confirmPart = if (!confirmToken.isNullOrBlank()) {
            ""","confirm_token":"${jsonEscape(confirmToken)}""""
        } else {
            ""
        }
        return """{"device":"${targetDevice.name.lowercase(Locale.US)}","action":"${jsonEscape(action)}","params":$paramsJson$confirmPart}"""
    }

    fun buildClipboardHandoffPayload(
        text: String,
        direction: String,
        userOptIn: Boolean
    ): String = """{"direction":"${jsonEscape(direction)}","opt_in":$userOptIn,"text":"${jsonEscape(text)}"}"""

    private fun ByteArray.toHexLower(): String {
        val hex = CharArray(size * 2)
        val chars = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hex[i * 2] = chars[v ushr 4]
            hex[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(hex)
    }
}
