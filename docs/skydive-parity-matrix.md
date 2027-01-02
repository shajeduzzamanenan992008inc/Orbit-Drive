# Orbit-Drive vs. OpenAI Skydive Parity Matrix

**Reference:**
- https://openai.com/index/meet-skydive/
- https://learn.chatgpt.com/docs/features/skydive

**Reference inventory (official product documentation):**
- Text or voice requests are interpreted and executed across apps in real time.
- Safe early execution may begin while the remaining utterance is still being spoken.
- Live interrupt and correction is supported, including stopping and resuming control.
- An overlay communicates activity; visual annotations and screen grounding are available.
- Microphone and screen-control access are explicit setup steps.
- Android adaptations use Accessibility nodes, display-space gestures, screen capture consent,
  app launch intents, and bounded verification; desktop-only global pointer assumptions are not
  represented as Android-native functionality.

**Verified Baseline (this environment):**
- Android unit tests (Robolectric/JVM): **448/448 passed across 72 suites** (0 failed, 0 errors, 0 skipped)
- Android Lint (`:app:lintDebug` and `:app:lintRelease`): **0 errors, 0 fatal, 300 warnings** (0 watched security/perf lint IDs)
- Default Play-safe manifest & flags: `ENABLE_SCREEN_CONTROL = false`, `ALLOW_DYNAMIC_SO_DOWNLOAD = false`, zero restricted permissions/services leaked (debug & release merged manifests)
- Default debug APK: `80,356,487` bytes (`SHA-256: a1540b460833013fda65ecb8cbd562c6fbeff13f052c9d3a23440956bd7bd2f0`)
- Python bridge tests (`unittest`): **37 tests — 36 passed, 1 skipped** (`Pillow` optional dependency absent)
- **Hardware device / emulator execution:** **Not performed** (explicitly excluded; no physical Android device, emulator, or ADB used).

## Status Legend
- **COMPLETE (Unit-Verified):** Implemented in authoritative Android architecture and covered by passing JVM/Robolectric unit tests; physical device UX still awaits hardware verification.
- **PARTIAL:** Implemented with platform or environment constraints explicitly documented (e.g., Android OS focus restriction, Play-safe build gating).
- **DEVICE_UNVERIFIED:** Code implemented and compiles, but requires a physical Android device or emulator for end-to-end verification.
- **BLOCKED:** Blocked by missing container toolchain or external service (never faked or mocked).

## 27-Item Parity Checklist

| # | Capability | Orbit-Drive Authoritative Implementation | Verification | Status |
|---|---|---|---|---|
| 1 | Android-native standalone operation (no PC required) | `app/` Kotlin/Compose app; optional Python companion (`antigem_live_listener.py`) is strictly optional | Unit tests + Play-safe APK build | **COMPLETE (Unit-Verified)** |
| 2 | Live bidirectional voice conversation | `OrbitDriveLiveAudioEngine`, `OrbitDriveLoudAudioEngine`, `VoiceAssistantEngine` | Compiles + unit tests; mic/BT routing awaits real device | **PARTIAL (Device-Unverified)** |
| 3 | True real-time streaming early action while speaking | `AndroidComputerUseEngine.handlePartialSpeech()` — allowlists safe reversible `OPEN_APP`, deduplicates repeated partials, rejects unsafe keywords | `SkydiveFinalParityTest` (4 tests) | **COMPLETE (Unit-Verified)** |
| 4 | Mid-utterance correction & invalidation of obsolete steps | `AndroidComputerUseEngine.handlePartialSpeech()` + `invalidatePendingEarlyAction()` + `applyLiveFeedback()` | `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 5 | Bilingual Bangla + English natural command parsing | `BanglaEnglishIntentParser` (open, tap, scroll, redirect, stop, ordinal, contextual clarification) | Existing parser tests + `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 6 | Unified screen capture (Accessibility + MediaProjection) | `MediaProjectionSessionController`, `MediaProjectionForegroundService` (`sideload` manifest only), `ScreenVisionStreamer` | `MediaProjectionLifecycleTest` (8/8); real capture awaits device | **PARTIAL (Device-Unverified)** |
| 7 | Explicit screen-capture consent & lifecycle safety | Activity Result API `createScreenCaptureIntent()`, single-flight guard, `onStop()` cleanup, revocation handling | `MediaProjectionLifecycleTest` (8/8) | **COMPLETE (Unit-Verified)** |
| 8 | Authoritative observe → ground → validate → act → verify loop | `AndroidComputerUseEngine.executeAuthorizedStep()` & `runBoundedWorkflow()` | Unit test suite | **COMPLETE (Unit-Verified)** |
| 9 | Multi-app task planning & dynamic redirection | `MultiAppTaskPlanner`, `redirectMultiAppPlan()`, `replacePendingSteps()` | Unit tests | **COMPLETE (Unit-Verified)** |
| 10 | Protected-screen & password-field blocking | `validateActionRequest()`, `SafetyFloorAndTaintGuard` | Unit tests + `SecurityAndRoutingHardeningTest` | **COMPLETE (Unit-Verified)** |
| 11 | Context-bound human confirmation tokens | `SafetyFloorAndTaintGuard` (`consumeBoundApprovalToken`, invalidation on context change) | Unit tests | **COMPLETE (Unit-Verified)** |
| 12 | Additive custom user instructions & blocked keywords | `AndroidComputerUseEngine.setCustomInstructions()`, `checkUserCustomBoundary()`, UI Rules editor | Unit tests | **COMPLETE (Unit-Verified)** |
| 13 | User-Input-Wins manual takeover & hand-back | `triggerUserTakeover()`, `onUserInteractionDetected()`, `handBackToAgent()` | Unit tests | **COMPLETE (Unit-Verified)** |
| 14 | Execution profiles (`SAFE` / `BALANCED` / `FAST`) | `ExecutionProfile` enum + `LiveAgentActivityPanel` chips | Unit tests | **COMPLETE (Unit-Verified)** |
| 15 | Interaction / gesture speed (`SLOW` / `NORMAL` / `FAST` / `CUSTOM`) | `InteractionSpeed`, `InteractionSpeedConfig`, persisted in `ComputerUseSessionStore` | `InteractionSpeedAndShortcutsTest` (4/4) | **COMPLETE (Unit-Verified)** |
| 16 | Capability-aware AI response speed (`DEFAULT` / `FAST`) | `ModelSpeedResolver`, `AgentPrefs.get/setAiResponseSpeed()`, `LiveAgentActivityPanel` chips (real model IDs only, no silent provider switch) | `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 17 | Visual collaboration overlays (spotlight, ring, corners, labels) | `OverlayAnnotationBridge`, `OverlayService`, `VisualAnnotationSpec` with staleness pruning; Prismatic Cursor action sync via `PrismaticCursorActionBridge` + `AndroidComputerUseEngine.executeAuthorizedStep()` (role/feedback/coords tied to real actions; default Working In Background; no fake success) | `PrismaticCursorIntegrationTest` (coordinate/role/bridge/engine sync), `PrismaticCursorSystemTest`; floating window & live overlay attachment await device | **PARTIAL (Device-Unverified)** |
| 18 | Independent overlay customization (text/BG/accent/stroke/alpha) | `OverlayVisualSettings` + `ComputerUseSessionStore` + `LiveAgentActivityPanel` controls | `SkydiveFinalParityTest` (2 tests) | **COMPLETE (Unit-Verified)** |
| 19 | Freehand multi-stroke drawing (undo/redo/eraser/clear/rotation/expiry) | `FreehandDrawingState` + in-app Compose `FreehandDrawingPadDialog` (works on Play-safe builds too) | `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 20 | Hardware keyboard shortcuts (`Ctrl+Shift+X/P/M/V/S/O`) | `AndroidControlShortcuts` + `MainActivity.onKeyDown()` (Play-safe gating on `S`/`O`) | `InteractionSpeedAndShortcutsTest` | **COMPLETE (Unit-Verified)** |
| 21 | Double-Escape Emergency Stop | `AndroidControlShortcuts.registerEscapePress()` (700 ms window) + `MainActivity.onKeyDown()` *(focused activity only; Android blocks global cross-app key hooks)* | `SkydiveFinalParityTest` | **PARTIAL (OS Focus Scope)** |
| 22 | Cross-app Emergency Stop (non-keyboard) | Quick Settings tile, floating controls, ongoing notification Stop action, double-tap helper | Unit tests; overlay/tile await device | **PARTIAL (Device-Unverified)** |
| 23 | Unified multi-store personal memory & secret redaction | `MemoryStore` (Markdown + opt-in history), `PersonalMemory`, `OrbitDriveBrainMemoryDb` (SQLite) | Unit tests | **COMPLETE (Unit-Verified)** |
| 24 | Complete confirmed multi-store Memory Reset | `MemoryStore.resetAllPersonalData()` + `AlertDialog` in `LiveAgentActivityPanel` (preserves API keys, MCP tokens & settings) | `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 25 | Recoverable session persistence across restarts | `ComputerUseSessionStore` (restores into `PAUSED`, never auto-restarts cancelled tasks) | Unit tests + `SkydiveFinalParityTest` | **COMPLETE (Unit-Verified)** |
| 26 | Play-safe default build isolation | Default build omits `BIND_ACCESSIBILITY_SERVICE`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, SMS/media storage permissions | Verified merged manifest & `BuildConfig` | **COMPLETE (Unit-Verified)** |
| 27 | Optional Python visual-flow bridge test | `test/test_visual_flow.py::FlowTest::test_private_output_only` | **Error:** `ModuleNotFoundError: No module named 'PIL'` (no `pip`/`ensurepip` in container) | **BLOCKED (Env Missing Pillow)** |

## Honest Parity Summary
- **Unit-verified COMPLETE (code + passing JVM/Robolectric tests):** **20 / 27 (74.1%)**
- **PARTIAL (real implementation; requires physical device or constrained by Android OS):** **6 / 27 (22.2%)**
- **BLOCKED (external container dependency missing — Pillow):** **1 / 27 (3.7%)**

> Note: Physical Android device testing has **not** been executed inside this cloud container. No unverified or device-only capability is counted as device-complete.
