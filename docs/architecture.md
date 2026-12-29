# Orbit-Drive Architecture Overview

This document reflects the actual structure implemented in the repository.

## 1. Android Application (`app/`)

- **Namespace**: `ai.orbitdrive.agent`
- **Application ID**: `ai.orbitdrive`
- **UI**: Jetpack Compose + Material 3 (`app/src/main/java/ai/orbitdrive/agent/ui/`)
- **Entry points**:
  - `OrbitDriveApplication.kt`
  - `MainActivity.kt` (supports `MAIN/LAUNCHER` and `SEND` share intents for `text/plain` and `image/*`)
  - `VoiceLaunch.kt`
- **Services & Receivers**:
  - `service/McpService.kt` — foreground `specialUse|microphone` service hosting the local loopback MCP server and voice session
  - `service/DeepDiveQuickTileService.kt` — Quick Settings tile
  - `service/CallActionReceiver.kt`, `service/BootReceiver.kt`
  - `accessibility/OrbitDriveAccessibilityService.kt` & `service/OrbitDriveNotificationService.kt` (present in `src/main/java`, gated by `BuildConfig.ENABLE_SCREEN_CONTROL`)

### Package Map (`app/src/main/java/ai/orbitdrive/agent/`)

| Package | Responsibility |
| --- | --- |
| `accessibility/` | Accessibility service wrapper, screen reliability, visual tap proof |
| `agent/` | Media/file hub and phone agent backend |
| `automation/` | Voice navigation, playback, document/WhatsApp/Instagram helpers, rule engine |
| `brain/` | Command routing, context memory, model discovery, LiteRT-LM runtime loader (`NativeRuntimeLoader.kt`) |
| `capabilities/` | Contacts, file ops, image tools, macros, system settings, cross-script matching |
| `control/` | Execution control gate |
| `core/` | Preferences, memory stores, policy, persona, identity, encrypted preferences |
| `education/` | Visual lesson presenter and engine |
| `holo/` | WebView hologram HUD template, image engine, deep research, overlay manager |
| `mcp/` | Loopback HTTP MCP server and AntiGem bridge helpers |
| `overlay/` | Floating cursor, briefing view, glass overlay, ink marks, overlay service |
| `permissions/` | Runtime and special permission checks |
| `screen/` | Accessibility tree reader, coordinate mapping, gesture executor, target resolution |
| `security/` | Safety floor and taint guard |
| `service/` | Foreground MCP service, Quick Tile, boot/call receivers, notification listener |
| `ui/` | Compose screens, theme (`ui/theme/OrbitDriveTheme.kt`), settings directory, overlays |
| `vision/` | Screen memory and vision streamer |
| `voice/` | Live audio/VAD, Gemini Live WebSocket client, Cartesia/local TTS, approval & interruption |

### Bundled Assets (`app/src/main/assets/` & `app/src/main/res/`)

- Persona `.webp` sets: `aero/`, `aura/`, `lumi/`, `nova/`, `pulse/`, `winged_visor/` (10 files each)
- Web fonts for `briefing.html`: `manrope.woff2`, `space.woff2`, `tomorrow.woff2` (with license files)
- Compose font resources: `res/font/*.ttf`
- Notification icon: `res/drawable/ic_orbitdrive_notif.xml`
- Launcher adaptive icons: `res/mipmap-anydpi-v26/ic_launcher*.xml`

## 2. Optional MCP Listener & Companion Scripts

- `antigem_live_listener.py` — Connects over HTTP/1.1 keep-alive to the phone's loopback MCP server (`127.0.0.1:8789/mcp`), using `OrbitDriveKeepAliveClient`.
- `Start-OrbitDrive.bat`, `Start-OrbitDrive.ps1`, `Start-OrbitDrive.command` — Platform launchers that check `adb` connectivity and prompt for/read the bearer token.
- `pair_antigem_all_agents.sh` — Registers the MCP endpoint with installed CLI agents (`agy`, `claude`, `opencode`, `codex`, `dsh`).
- `server/chatterbox_tts_server.py` & `server/setup_antigem_autostart.sh` — Optional local TTS server and macOS launch agent setup.

## 3. Legacy / Auxiliary Directories

- `engine/` (39 Python files), `features/` (21 Python files), `linux/` (66 Python files), and `tools/` (87 top-level Python files + historical phase evidence JSON/XML files) originate from earlier desktop/research iterations of the repository. They are retained in place without deletion.

## 4. Autonomous Agent Loop & Observability

Orbit-Drive implements a real Android-native agent loop (`OBSERVE -> PLAN -> ACT -> VERIFY -> RECOVER -> COMPLETE`) using existing subsystems:

- **`brain/AutonomousScreenAgent.kt`**:
  - Exposes live `StateFlow<AutonomousAgentSnapshot>` (`phase`, `goal`, `currentApp`, `currentAction`, `stepNumber`/`maxSteps`, `steps`, `verificationStatus`, `lastError`).
  - Integrates `ExecutionControlGate` single-flight leasing and `emergencyStop()` (user-takeover interlock + immediate cancellation epoch).
  - Validates planner decisions (`validateDecisionAction`), guards against duplicate-action loops on the same FNV-1a UI fingerprint (`buildActionSignature` / `isDuplicateActionExceeded`), and enforces execution timeout (`DEFAULT_TIMEOUT_MS = 120_000L`).
  - Evaluates consequential actions through `SafetyFloorAndTaintGuard.evaluateAction(...)` before dispatch and logs step/task outcomes to `ActivityJournal`.
- **`screen/ScreenActionCoordinator.kt` & `screen/ActionVerifier.kt`**:
  - 3-level click pipeline: Accessibility `ACTION_CLICK` → `GestureDescription` → ML Kit OCR.
  - Evidence-based postcondition verification (folder open, reels viewer, chat header, text entry, prompt submission, generic click change).
- **`security/SafetyFloorAndTaintGuard.kt`**:
  - Hard-denies password/PIN/OTP fields and destructive commands; requires single-use on-device human approval tokens for outbound send, payment, purchase, deletion, publishing, and security-setting actions (English, Hindi, and Bangla keywords).
  - Sanitizes and wraps third-party screen text inside `<untrusted_screen_data>` tags to neutralize prompt injection.
- **`computeruse/`** (unified Android Computer Use orchestration layer):
  - `ComputerUseModels.kt`: 13 validated `ComputerUseState` lifecycle states, `ExecutionProfile` (`SAFE`/`BALANCED`/`FAST`), 15 `ComputerActionType` actions, `ScreenObservation`, `GroundedTarget`, `ComputerUseLatencyMetrics`, and `VisualAnnotationSpec`.
  - `VisualGroundingAndObservation.kt`: FNV-1a change detector (`ScreenChangeKind`), target grounding with clickable-parent promotion, password exclusion, ambiguity rejection, and coordinate/annotation freshness checks.
  - `BanglaEnglishIntentParser.kt`: Bangla + English voice/text command parser (open, scroll, search, copy, tap, back, home, stop, resume, live redirect).
  - `AndroidComputerUseEngine.kt`: Authoritative `StateFlow<ComputerUseTaskState>` orchestrator wrapping `ExecutionControlGate`, `SafetyFloorAndTaintGuard`, and `OrbitDriveAccessibilityService`, plus `runBoundedWorkflow()` with retry budget, no-op loop prevention, confirmation pause, and Emergency Stop cancellation.
- **`ui/LiveAgentActivityPanel.kt`** (embedded in `PrefPage.TASKS`):
  - Collects both `AutonomousScreenAgent.state` and `AndroidComputerUseEngine.taskState` to display state, execution profile selector (`Safe`/`Balanced`/`Fast`), Clear button, Emergency Stop button, goal, app/screen trail, observation summary, action note, planned action, confirmation banner, recovery note, real latency metrics, step timeline, and persisted 7-day `ActivityJournal` audit log.
- **Language Support (`VoiceLanguagePref`)**:
  - `AUTO`, `EN_IN` (English), `HI_IN` (Hindi), and `BN_BD` (Bangla), wired across `CompanionPersonaEngine`, `OrbitDriveBrainMemoryDb`, `SilentContinuousAudioSession`, `VoiceAssistantEngine` (Bengali script `0x0980..0x09FF` detection), and `ContinuousTaskEngine` (Bangla stop/cancel/resume/full-task patterns).

## 5. Build Configuration & Native ABI Matrix

- **Default Play-Safe Build (`./gradlew :app:assembleDebug`)**: `BuildConfig.ENABLE_SCREEN_CONTROL = false`, `BuildConfig.ALLOW_DYNAMIC_SO_DOWNLOAD = false`. Excludes `app/src/sideload/AndroidManifest.xml` (no `OrbitDriveAccessibilityService`, `OrbitDriveNotificationService`, `OverlayService`, `MANAGE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `CALL_PHONE`, or `SEND_SMS`).
- **Opt-In Screen-Control Build (`./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true`)**: `BuildConfig.ENABLE_SCREEN_CONTROL = true`. Merges `app/src/sideload/AndroidManifest.xml` into `debug`/`release` source sets without product flavors.
- **Native Libraries Verified in `litertlm-android-0.19.0.aar` & APK**:
  - `lib/arm64-v8a/liblitertlm_jni.so` (22,692,856 bytes) — **Supported**
  - `lib/x86_64/liblitertlm_jni.so` (26,847,200 bytes) — **Supported**
  - `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096 bytes)
  - `lib/x86_64/libandroidx.graphics.path.so` (10,760 bytes)
  - `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252 bytes) — no LiteRT-LM binary shipped by Google
  - `lib/x86/libandroidx.graphics.path.so` (9,284 bytes) — no LiteRT-LM binary shipped by Google
- **32-bit Fallback**: `LocalModelManager.isRuntimeInstalled()` returns `false` when `supportedAbi() == null`; `refreshStatusCacheLocked()` reports `OnDeviceReadiness.UnsupportedAbi`; `QwenLocalHub` and Settings UI direct 32-bit devices cleanly to Cloud AI instead of claiming on-device runtime readiness.

## 6. Verification Status Matrix

| Category / Feature | Implemented | Unit-Tested | Instrumentation-Tested | Emulator-Tested | Physical-Device-Tested | Unsupported | Not Verified |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Play-safe default build & manifest isolation | Yes | Verified | N/A | No | No | — | Device install/run |
| Opt-in screen-control build & manifest merge | Yes | Compiled | Compiled (`DeviceProbe`) | No | No | — | Live binding/run |
| 64-bit LiteRT-LM native inference (`arm64-v8a`, `x86_64`) | Yes | ABI logic tested | Probe module `10` | No | No | — | Real GPU/CPU inference |
| 32-bit LiteRT-LM native inference (`armeabi-v7a`, `x86`) | Fallback only | Yes (`UnsupportedAbi`) | Probe module `10` | N/A | N/A | **Yes** (upstream AAR is 64-bit only) | — |
| `ExecutionControlGate`, `SafetyFloorAndTaintGuard`, Emergency Stop | Yes | Yes | Probe module `9` | No | No | — | Real gesture cancel timing |
| `OrbitDriveAccessibilityService` lifecycle, gestures, node discovery, app switching | Yes | Helper logic only | Probe modules `2`, `7`, `8`, `10` | No | No | — | Real OS Accessibility execution |
| Bangla voice pref (`bn-BD`), stop/resume, safety keywords | Yes | Yes | Probe module `11` | No | No | — | Real STT/TTS audio on device |
| Android JVM / Robolectric suite (`./gradlew :app:testDebugUnitTest --continue`) | Yes | **352/352 (61 classes)** | N/A | N/A | N/A | — | — |
| Python bridge suite (`test/test_*.py`) | Yes | **36/36 (27 subtests)** | N/A | N/A | N/A | — | Live phone MCP endpoint |
| Legacy desktop scripts (`test/legacy_desktop/`) | Archived | **7 collection errors** | N/A | N/A | N/A | Deleted desktop modules | — |
| Acceptance workflows A–G (`docs/device-testing.md`) | Ready | Partial logic | Prepared | No | No | — | **All A–G require real device/emulator** |

## 7. A. Internal Engineering Status Matrix

Status labels: `Implemented`, `Implemented and unit-tested`, `Instrumentation-compiled`, `Instrumentation-tested`, `Emulator-verified`, `Physical-device-verified`, `Partially implemented`, `Unsupported`, `Not implemented`.

| Component / Capability | Source Path(s) | Status | Evidence / Notes |
| --- | --- | --- | --- |
| Unified `AndroidComputerUseEngine` authoritative pipeline | `computeruse/AndroidComputerUseEngine.kt` | Implemented and unit-tested | Single `executeAuthorizedStep()` + `runBoundedWorkflow()` (`AndroidComputerUseEngineTest`, `AndroidComputerUseIntegrationTest`) |
| Production `ScreenObservationProvider` | `computeruse/AndroidProductionAdapters.kt` (`AndroidScreenObservationProvider`) | Implemented | Wired to `OrbitDriveAccessibilityService`, `DisplayManager` rotation, lockscreen & `protected()` checks; real OS read needs device |
| Production `ComputerActionExecutor` | `computeruse/AndroidProductionAdapters.kt` (`AndroidComputerActionExecutor`) | Implemented | Routes all 18 `ComputerActionType` actions via `PhoneAgentBackend`, `DeviceCornerAtlas`, and `waitForWindowChange`; real dispatch needs device |
| `AutonomousScreenAgent` refactored (planner only) | `brain/AutonomousScreenAgent.kt` | Implemented and unit-tested | Direct `backend.call(...)` execution loop removed; maps JSON via `toComputerActionRequest()` into `AndroidComputerUseEngine` |
| Shared `StateFlow<ComputerUseTaskState>` | `computeruse/ComputerUseModels.kt`, `ui/LiveAgentActivityPanel.kt` | Implemented and unit-tested | Tracks goal, state, modality, partial transcript, app trail, confirmation, recovery, metrics, profile, overlay settings |
| Multi-app task decomposition | `computeruse/MultiAppTaskPlanner.kt` | Implemented and unit-tested | English + Bangla clause decomposition with step dependencies (`AndroidComputerUseIntegrationTest`) |
| Real-time partial speech & live redirect | `voice/OrbitDriveLiveAudioEngine.kt`, `voice/OrbitDriveLiveToolsDispatcher.kt`, `computeruse/BanglaEnglishIntentParser.kt` | Implemented and unit-tested | `handlePartialSpeech()`, `applyLiveFeedback()`, `redirect_active_task`, `cancel_active_task` |
| Voice ↔ Text modality switching | `computeruse/AndroidComputerUseEngine.kt` (`switchModality`) | Implemented and unit-tested | Preserves `taskId`, goal, history, confirmation, and recovery state |
| Overlay annotation rendering & settings | `computeruse/AndroidProductionAdapters.kt` (`OverlayAnnotationBridge`), `overlay/OverlayService.kt`, `service/McpService.kt` | Implemented and unit-tested | Renders `spotlight`, `rect`, `circle`, `arrow`, `label`, `step_marker`, `pointer`, `verified`; enforces fingerprint, rotation, protection, touch passthrough |
| Safe / Balanced / Fast execution profiles | `computeruse/ComputerUseModels.kt`, `ui/LiveAgentActivityPanel.kt` | Implemented and unit-tested | Tunes real grounding confidence (`0.72f`/`0.55f`), observation reuse (`0`/`160`/`350ms`), settle delays, retry count, adaptive verify timeouts |
| SafetyFloor, single-use tokens, Emergency Stop | `security/SafetyFloorAndTaintGuard.kt`, `control/ExecutionControlGate.kt` | Implemented and unit-tested, Instrumentation-compiled | Hard-denies password/PIN/OTP (EN/HI/BN); single-use tokens; `cancelDragHold()` + `bumpEpoch()` (Probe `9`) |
| Default Play-safe build & manifest isolation | `app/build.gradle.kts` | Implemented and verified | `ENABLE_SCREEN_CONTROL=false`, `ALLOW_DYNAMIC_SO_DOWNLOAD=false`, default merged manifest `CLEAN_PLAY_SAFE` |
| Opt-in screen-control build | `app/build.gradle.kts`, `app/src/sideload/AndroidManifest.xml` | Instrumentation-compiled | `:app:compileDebugAndroidTestKotlin -Porbitdrive.enableScreenControl=true` succeeded |
| 64-bit LiteRT-LM native inference | `brain/LocalModelManager.kt` | Instrumentation-compiled | `arm64-v8a` & `x86_64` shipped in `litertlm-android:0.19.0` (Probe `10`) |
| 32-bit LiteRT-LM native inference | `brain/LocalModelManager.kt` | Unsupported | Upstream AAR is 64-bit only; graceful Cloud AI fallback unit-tested |
| Android JVM / Robolectric suite | `app/src/test/java/ai/orbitdrive/agent/` | Implemented and unit-tested | **352/352 passed across 61 classes** |
| Python MCP bridge suite | `test/test_*.py` | Implemented and unit-tested | **36 passed, 27 subtests passed in 0.30s** |
| Emulator / Physical-device verification | `app/src/androidTest/java/ai/orbitdrive/agent/DeviceProbe.kt` | Not implemented (environment blocker) | No `adb`, emulator, or physical Android device available in this container |

## 8. B. Skydive Feature Parity Status Matrix

| Skydive-Inspired Capability | Orbit-Drive Android Mapping | Status | Notes / Verification Gap |
| --- | --- | --- | --- |
| Single unified computer-use agent loop | `AndroidComputerUseEngine` + `AutonomousScreenAgent` | Implemented and unit-tested | Zero competing direct action loop |
| Real OS accessibility observation & action | `AndroidScreenObservationProvider` + `AndroidComputerActionExecutor` | Implemented | Needs physical Android device verification |
| Continuous voice + live screen collaboration | `OrbitDriveLiveAudioEngine` + `LiveScreenMemoryEngine` + `ScreenVisionStreamer` | Implemented | Live audio/screen coordinated lifecycle (`onSessionTerminated`); real audio/video stream needs device |
| Start working safely while user speaks | `handlePartialSpeech()` | Implemented and unit-tested | Safe draft & immediate stop/dont-click/stop-scrolling; never executes dangerous partial actions |
| Live bidirectional mid-task redirection | `applyLiveFeedback()` + `consumePendingRedirect()` + `redirect_active_task` | Implemented and unit-tested | Works in English & Bangla; interrupts running `AutonomousScreenAgent` & cancels obsolete plan |
| Seamless voice ↔ text switching | `switchModality()` + shared `ComputerUseTaskState` | Implemented and unit-tested | Preserves active task identity and history |
| Rich visual overlay annotations (arrows/rects/labels/steps/verified) | `OverlayAnnotationBridge` + `OverlayService.HighlightCanvasView` | Implemented and unit-tested | User toggles (On/Off, Motion, Color) in `LiveAgentActivityPanel`; real window drawing needs device |
| Execution speed profiles (Safe / Balanced / Fast) | `ExecutionProfile` | Implemented and unit-tested | Never bypasses safety or confirmation |
| Multi-app workflow decomposition & recovery | `MultiAppTaskPlanner` + `runBoundedWorkflow()` | Implemented and unit-tested | Bounded retries, loop prevention, app trail tracking |
| Hardware Emergency Stop & User Takeover | `emergencyStop()` + `ExecutionControlGate` | Implemented and unit-tested, Instrumentation-compiled | Physical gesture cancel timing requires real device |
| Authorized on-demand screenshot evidence | `CAPTURE_SCREEN` + `captureScreenJpeg` | Partially implemented | Consent/precondition gate wired; live `MediaProjection` capture needs device |
| End-to-end physical-device benchmark suite | `docs/device-testing.md` | Not implemented (environment blocker) | No emulator or physical device in container |
