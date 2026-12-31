package ai.orbitdrive.agent.providers

import java.net.URI
import java.util.Locale

/**
 * Validates custom AI provider endpoints to reject unsafe schemes, embedded credentials,
 * cloud metadata hosts, and unencrypted remote HTTP URLs.
 */
object AiEndpointValidator {

    data class ValidationResult(val valid: Boolean, val normalizedUrl: String = "", val error: String = "")

    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog"
    )

    fun validateBaseUrl(rawUrl: String): ValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return ValidationResult(false, error = "Enter an API base URL.")
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            return ValidationResult(false, error = "API URL cannot contain spaces or control characters.")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ValidationResult(false, error = "Invalid URL syntax.")
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "https" && scheme != "http") {
            return ValidationResult(false, error = "Only https:// URLs (or http:// on localhost) are allowed.")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return ValidationResult(false, error = "Do not embed usernames or passwords inside the URL.")
        }
        if (!uri.fragment.isNullOrBlank()) {
            return ValidationResult(false, error = "Remove the URL fragment (#...).")
        }
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank()) {
            return ValidationResult(false, error = "URL must include a valid host name.")
        }
        if (host in BLOCKED_METADATA_HOSTS) {
            return ValidationResult(false, error = "Cloud metadata addresses are blocked.")
        }
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
        if (scheme == "http" && !isLoopback) {
            return ValidationResult(
                false,
                error = "Remote endpoints must use HTTPS. Plain HTTP is only allowed for localhost/127.0.0.1."
            )
        }
        return ValidationResult(true, normalizedUrl = trimmed)
    }

    fun isLoopbackUrl(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        return host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
    }
}
