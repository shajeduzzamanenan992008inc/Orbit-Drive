# Orbit-Drive Central AI Orchestrator

## Architecture Overview

Orbit-Drive uses **one authoritative `CentralAiOrchestrator`** (`ai.orbitdrive.agent.providers.CentralAiOrchestrator`) layered directly over the existing `AiProviderRegistry`, `CrossProviderFallbackRouter`, `AiProviderAdapterFactory`, and `AiCredentialVault`. No competing orchestrator, registry, or credential store exists.

```text
CENTRAL AI ORCHESTRATOR (CentralAiOrchestrator)
    │  ├── Dispatchers.IO enforcement (zero main-thread network I/O)
    │  ├── Bounded concurrency (Semaphore, maxConcurrency = 8)
    │  ├── Cooperative coroutine cancellation & live non-secret status StateFlow
    │  ├── Safety-refusal & malformed-request non-bypass
    │  ├── Non-idempotent reconciliation guard (GeminiKeyExecutionGuard)
    │  └── Strict capability matching (text, streaming, vision, JSON, tools, embeddings, live audio)
    ▼
AiProviderRegistry + CrossProviderFallbackRouter + AiCredentialVault (AES-256-GCM)
    ├── Google Gemini (unlimited encrypted API keys, synced with GeminiApiKeyManager)
    ├── Anthropic Claude (unlimited encrypted API keys)
    ├── DeepSeek (unlimited encrypted API keys)
    ├── OpenAI (unlimited encrypted API keys)
    └── Custom & Registry Providers (OpenRouter, Groq, Local/Ollama, Custom OpenAI / HTTP JSON)
```

## Module Integration Matrix

| Orbit-Drive Module | Path | Integration Status | Notes |
| --- | --- | --- | --- |
| Central Orchestrator | `providers/CentralAiOrchestrator.kt` | Authoritative Hub | Single entry point & live `AiOrchestratorStatus` |
| Hybrid Chat & Streaming | `brain/OrbitDriveBrain.kt` | Routed | `cloudConfigured`, `streamFromProvider`, and `callGeminiVisionJson` fallback route through `CentralAiOrchestrator` |
| Screen Understanding | `brain/OrbitDriveBrain.kt` | Routed | Supports non-Gemini vision primaries (Claude/OpenAI/OpenRouter) and cross-provider fallback, preserving OCR fallback |
| Computer-Use Planning | `brain/AutonomousScreenAgent.kt` | Routed | `executeStructuredJson(..., isIdempotent = false)` blocks blind replay on uncertain timeouts (`ReconcileRequired`) |
| Voice Assistant / Live | `voice/VoiceAssistantEngine.kt`, `voice/OrbitDriveLiveAudioEngine.kt` | Routed | Uses `resolveLiveSession` enforcing `LIVE_BIDIRECTIONAL_AUDIO`; records honest socket-reopen diagnostics |
| Continuous WAV STT | `voice/SilentContinuousAudioSession.kt` | Specialized Exception | Gemini-native `inlineData` audio/wav; credential rotation & telemetry routed via `CentralAiOrchestrator` |
| Live Web Research | `holo/OrbitDriveDeepResearchEngine.kt`, `brain/OrbitDriveCommandRouter.kt` | Specialized Exception | Google Search `WEB_GROUNDING` stays Gemini-native; credential rotation & telemetry routed via `CentralAiOrchestrator` |
| Realtime Knowledge | `brain/RealtimeKnowledgeEngine.kt` | Specialized Exception | `google_search` grounding requires `WEB_GROUNDING`; no fabricated web results from non-grounded providers |
| Hologram Image Gen | `holo/HoloImageEngine.kt` | Specialized Exception | Gemini-native `IMAGE` output modality; credential rotation & telemetry routed via `CentralAiOrchestrator` |
| Embeddings | `CentralAiOrchestrator.executeEmbeddings` | Routed | Invokes Gemini `embedContent` or OpenAI-compatible `/embeddings`; returns honest `Unsupported` if unconfigured |
| Live WS Transcribe | `voice/GeminiLiveTranscribeClient.kt` | Specialized Exception | Gemini-native `BidiGenerateContent` WebSocket protocol; caller supplies resolved credential |
| Model Catalog Discovery | `brain/GeminiModelDiscovery.kt` | Specialized Exception | Gemini `v1beta/models` schema discovery only |
| Paid Gemini Features | `brain/PaidApiClient.kt` | Synced Key Pool | Uses `GeminiApiKeyManager` (synced into `AiProviderRegistry`) with `GeminiKeyExecutionGuard` |
| Provider Center UI | `ui/AiProviderCenterScreen.kt` | Connected | Displays live `CentralAiOrchestrator` telemetry (`In flight`, `Routed`, `Fallbacks`, `Safety stops`) |

## Honest Constraints & Safety Guarantees

- **Gemini Live WebSockets**: Active bidirectional sockets cannot transparently migrate API keys or providers mid-connection. Recovery closes the existing socket and reopens a new session with an eligible `LIVE_BIDIRECTIONAL_AUDIO` provider/credential.
- **Safety Refusals & Malformed Requests**: `CONTENT_SAFETY_REFUSAL` and `MALFORMED_REQUEST` halt rotation and cross-provider fallback immediately.
- **Non-Idempotent Operations**: Uncertain outcomes on side-effecting requests return `ReconcileRequired` so actions are never blindly replayed.
- **Play-Safe Defaults**: `BuildConfig.ENABLE_SCREEN_CONTROL` remains `false`; all consent, confirmation, permission, human takeover, emergency stop, and privacy controls are unchanged.
- **Zero Secret Leakage**: Secrets are encrypted with AES-256-GCM (`enc1:`), redacted from diagnostics/errors, excluded from `toString()`, and never persisted in metadata JSON.
