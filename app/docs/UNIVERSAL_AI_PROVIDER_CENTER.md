# Orbit-Drive Universal Multi-AI Provider Center

## Architecture
The Universal Multi-AI Provider Center lives in `ai.orbitdrive.agent.providers` and integrates directly with Orbit-Drive's existing `OrbitDriveBrain`, `GeminiApiKeyManager`, `OrbitDriveLiveAudioEngine`, and `AgentPrefs`.

- **Registry (`AiProviderRegistry`)**: Extensible registry pre-seeded with Google Gemini, Anthropic Claude, DeepSeek, OpenAI, OpenRouter, Groq, Local/Ollama, and unlimited user-added Custom Providers.
- **Credential Vault (`AiCredentialVault`)**: Unlimited per-provider API credentials encrypted individually via Android Keystore AES-256-GCM (`SecurePreferences`, `enc1:` ciphertext). Metadata is stored separately with masked fingerprints and SHA-256 prefixes only.
- **Adapters (`BuiltInProviderAdapters`)**:
  - `GeminiProviderAdapter` (REST/SSE; Live bidirectional WebSocket remains in `OrbitDriveLiveAudioEngine` / `GeminiLiveWebSocketClient`).
  - `AnthropicClaudeProviderAdapter` (`/v1/messages`, `x-api-key`, `anthropic-version: 2023-06-01`, SSE `content_block_delta`).
  - `OpenAiCompatibleProviderAdapter` (OpenAI, DeepSeek, OpenRouter, Groq, Local/Ollama, Custom OpenAI-compatible).
  - `CustomHttpJsonProviderAdapter` (non-OpenAI custom HTTP JSON endpoints with configurable fields/paths).
- **Failure Classifier (`AiFailureClassifier`)**: Distinguishes 16 failure categories including HTTP 429, provider quota, project-level quota, billing/suspension, invalid key, revoked credential, 401, 403, 5xx, network failure, timeout, unsupported model, unsupported capability, malformed request, context-window limit, and content/safety refusal.
- **Fallback Router (`CrossProviderFallbackRouter`)**: Capability-aware routing with Primary + Fallback, Priority, Health-Aware, and Latency-Aware strategies; per-provider Round-Robin / Priority / Health-Aware key rotation; `Retry-After` cooldowns; shared-project quota cooldown propagation; non-bypass of safety refusals or malformed requests; duplicate/non-idempotent guard (`GeminiKeyExecutionGuard`); and strict `LIVE_BIDIRECTIONAL_AUDIO` gating.
- **Endpoint Validation (`AiEndpointValidator`)**: Requires `https://` for remote hosts; permits `http://` only for loopback (`127.0.0.1`, `localhost`, `::1`); rejects embedded credentials, fragments, unsafe schemes, and cloud metadata addresses.
- **UI (`ui/AiProviderCenterScreen.kt`, `ui/AiProviderDetailScreen.kt`, `ui/AiProviderDialogs.kt`)**: Accessible from the top bar hub button and Settings → **AI Provider Center**.

## Security & Safety Guarantees
- `BuildConfig.ENABLE_SCREEN_CONTROL` remains `false`.
- Raw credentials are never stored in metadata preferences, logs, crash reports, diagnostics, or UI displays.
- Safety refusals (`CONTENT_SAFETY_REFUSAL`) never silently fall back to another provider.
- Non-idempotent actions ending in uncertain failures require reconciliation before retry.
- Live bidirectional audio sessions cannot transparently migrate mid-socket; reconnect closes the socket and opens a new session.

## Known Limitations
- External live API calls for Claude, DeepSeek, OpenAI, and custom endpoints were not tested against live remote provider servers in this environment; adapters and routing are verified with deterministic mock HTTP transports under Robolectric.
- Quota independence across API keys sharing the same provider project cannot be verified solely client-side unless tagged or surfaced in provider error metadata.
- Secondary specialized helpers (e.g., `GeminiModelDiscovery` catalog probes, image/deep-research modules) still target Gemini directly and remain intact.
