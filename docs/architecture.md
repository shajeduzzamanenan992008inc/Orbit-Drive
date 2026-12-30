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
- `Start-OrbitDrive-Linux.sh` — Launches the `linux/stage/` Orbit-Drive Linux desktop app from a repository checkout.
- `pair_antigem_all_agents.sh` — Registers the MCP endpoint with installed CLI agents (`agy`, `claude`, `opencode`, `codex`, `dsh`).
- `server/chatterbox_tts_server.py` & `server/setup_antigem_autostart.sh` — Optional local TTS server and macOS launch agent setup.

## 3. Orbit-Drive for Linux Desktop (`linux/`)

- `linux/stage/` — Standalone PyQt5 Orbit-Drive desktop assistant source (same UI/features as the Windows build, with Linux system-control shims).
- `linux/src/` — Linux launcher (`orbit_drive_linux_boot.py`), Linux tool patches (`orbit_drive_linux_tools.py`), and desktop integration patches (`linux_extra.py`). `linux/build_linux.py` syncs these overrides into a temporary build copy of `stage/`.
- `linux/build_linux.py` — Builds the `orbit-drive-linux` wheel into `linux/dist/`; entry points are `orbit-drive-linux`, `orbit-drive-linux-gui`, and `orbit-drive`.
- `linux/stage/orbit_drive/` — Packaging/CLI shim (`orbit_drive/cli.py`) that launches `Main_normal.py`.
- `linux/stage/orbit_drive_modules/` & `linux/stage/website_builder/` — Feature modules and the WebForge website builder embedded by the Linux desktop app.
- Android CI compiles all Linux desktop Python sources as part of the static gate.

## 4. Legacy / Auxiliary Directories

- `engine/` (39 Python files), `features/` (21 Python files), and `tools/` (87 top-level Python files + historical phase evidence JSON/XML files) originate from earlier desktop/research iterations of the repository. They are retained in place without deletion.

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
  - `ComputerUseModels.kt`: 13 validated `ComputerUseState` lifecycle states, `ExecutionProfile` (`SAFE`/`BALANCED`/`FAST`), 18 `ComputerActionType` actions, `ScreenObservation`, `GroundedTarget`, `ComputerUseLatencyMetrics`, and `VisualAnnotationSpec`.
  - `VisualGroundingAndObservation.kt`: FNV-1a change detector (`ScreenChangeKind`), target grounding with clickable-parent promotion, password exclusion, ambiguity rejection, and coordinate/annotation freshness checks.
  - `BanglaEnglishIntentParser.kt`: Bangla + English voice/text command parser (open, scroll, search, copy, tap, back, home, stop, resume, live redirect).
  - `AndroidComputerUseEngine.kt`: Authoritative `StateFlow<ComputerUseTaskState>` orchestrator wrapping `ExecutionControlGate`, `SafetyFloorAndTaintGuard`, and `OrbitDriveAccessibilityService`, plus `runBoundedWorkflow()` with shared workflow-exclusivity lock (`tryAcquireWorkflow()`/`releaseWorkflow()`), wall-clock freshness option (`enforceWallClockFreshness`), retry budget, no-op loop prevention, confirmation pause, and Emergency Stop cancellation (including invalidating all bound approval tokens).
- **`ui/LiveAgentActivityPanel.kt`** (embedded in `PrefPage.TASKS`):
  - Collects both `AutonomousScreenAgent.state` and `AndroidComputerUseEngine.taskState` to display state, **Take over** / **Pause** / **Stop** / **Resume** / **Restore** / **Clear** controls, execution profile selector (`Safe`/`Balanced`/`Fast`), overlay customization (`Overlay On/Off`, `Motion On/Off`, `Cyan/Jade`, `Style: Spotlight/Ring/Corners`, `Text Scale`), additive **Custom Rules** editor (`block: ...`, `নিষেধ: ...`), **live bidirectional text redirect input**, multi-app plan card (completed / pending / invalidated / conditional / confirmation flags), goal, app/screen trail, observation summary, action note, planned action, confirmation banner, recovery note, real latency metrics, unified step timeline (`snapshot.steps` or `cuState.steps`), and persisted 7-day `ActivityJournal` audit log.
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
| Android JVM / Robolectric suite (`./gradlew :app:testDebugUnitTest --continue`) | Yes | **430/430 passed, 0 failed (71 classes)** | N/A | N/A | N/A | — | Includes `SkydiveFinalParityTest` (10/10), `InteractionSpeedAndShortcutsTest` (4/4), `MediaProjectionLifecycleTest` (8/8), `SecurityAndRoutingHardeningTest` (9/9), `McpBackendVerificationTest` (28/28), `LivePipelineAndStreamingTest` (5/5), and `FullAuditRegressionTest` (5/5) |
| Python bridge suite (`unittest discover -s test -p 'test_*.py'`) | Yes | **35 passed, 1 error (missing `PIL`)** | N/A | N/A | N/A | — | `test_visual_flow.py::test_private_output_only` requires pinned `Pillow==11.1.0` (`requirements-dev.txt`); unavailable in container without `pip`/`ensurepip` |
| Legacy desktop scripts (`test/legacy_desktop/`) | Archived | Not re-run | N/A | N/A | N/A | Deleted desktop modules | — |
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
| Multi-app task decomposition & conditional planning | `computeruse/MultiAppTaskPlanner.kt` | AUTOMATED TESTED | English + Bangla clause decomposition, `if ... then` / `যদি ... তাহলে` conditions, `isConditionMet()`, risk hints, fallback hints (`SkydiveAZParityTest`) |
| Dynamic step replacement / redirection | `computeruse/AndroidComputerUseEngine.kt` (`replacePendingSteps`, `redirectMultiAppPlan`) | AUTOMATED TESTED | Preserves completed steps, invalidates superseded steps without index collision (`SkydiveAZParityTest`) |
| Real-time partial speech, mixed Bangla-English, & live redirect | `voice/OrbitDriveLiveAudioEngine.kt`, `voice/OrbitDriveLiveToolsDispatcher.kt`, `computeruse/BanglaEnglishIntentParser.kt` | AUTOMATED TESTED | `handlePartialSpeech()`, `applyLiveFeedback()`, mixed EN/BN commands (`open করো`, `search করো`, `stop করো`, `pause করো`, `scroll বন্ধ করো`), `recoverFromProviderError()` on socket drop, and UI tools routed through `AndroidComputerUseEngine.executeAuthorizedStep()` (`LivePipelineAndStreamingTest`; hardware mic/audio needs device) |
| Live screen capture & streaming | `vision/MediaProjectionSessionController.kt`, `vision/MediaProjectionForegroundService.kt`, `vision/ScreenVisionStreamer.kt`, `voice/OrbitDriveLiveAudioEngine.kt`, `MainActivity.kt`, `ui/LiveVoiceCallOverlay.kt` | IMPLEMENTED / AUTOMATED TESTED (hardware deferred) | Full opt-in consent launcher (`MediaProjectionManager.createScreenCaptureIntent()` via `ActivityResultContracts.StartActivityForResult()`), single-flight guard, single-use consent handoff, `FOREGROUND_SERVICE_MEDIA_PROJECTION` service (`app/src/sideload/AndroidManifest.xml` ONLY — default Play-safe manifest stays clean), `StreamHealthState` lifecycle, `reconfigure()` on rotation/size/density, protected-screen capture guard, Accessibility fallback (`captureAccessibilityFrame`), OS revocation `onStop()` cleanup, and idempotent `stopAndRelease()` (`MediaProjectionLifecycleTest`, `LivePipelineAndStreamingTest`, `FullAuditRegressionTest`). Physical/emulator OS dialog & VirtualDisplay execution require a device |
| Voice ↔ Text modality switching | `computeruse/AndroidComputerUseEngine.kt` (`switchModality`) | AUTOMATED TESTED | Preserves `taskId`, goal, history, confirmation, and recovery state (`LivePipelineAndStreamingTest`) |
| Overlay annotation rendering & settings | `computeruse/AndroidProductionAdapters.kt` (`OverlayAnnotationBridge`), `overlay/OverlayService.kt`, `service/McpService.kt` | IMPLEMENTED / AUTOMATED TESTED | Distinct `spotlight`, `ring`, `corners`, `progress`, `arrow`, `rect`, `circle`, `label`, `step_marker`, `pointer`, `verified` paths; real `rootWindowInsets` clamping; target-identity expire; real window drawing needs device |
| Safe / Balanced / Fast execution profiles | `computeruse/ComputerUseModels.kt`, `ui/LiveAgentActivityPanel.kt` | AUTOMATED TESTED | Tunes real grounding confidence (`0.72f`/`0.55f`), observation reuse (`0`/`160`/`350ms`), settle delays, retry count, adaptive verify timeouts (`SkydiveAZParityTest`) |
| Custom rules & additive boundaries | `computeruse/AndroidComputerUseEngine.kt`, `computeruse/ComputerUseSessionStore.kt`, `ui/LiveAgentActivityPanel.kt` | AUTOMATED TESTED | Parses EN/BN `block:`/`নিষেধ:` keywords, persists across restore, enforces in engine & live voice tools (`SkydiveAZParityTest`) |
| SafetyFloor, single-use tokens, Takeover & Emergency Stop | `security/SafetyFloorAndTaintGuard.kt`, `control/ExecutionControlGate.kt`, `accessibility/OrbitDriveAccessibilityService.kt` | AUTOMATED TESTED, INSTRUMENTATION COMPILED | Hard-denies password/PIN/OTP (EN/HI/BN); single-use tokens; `triggerUserTakeover()`, `onUserInteractionDetected()`, double-tap `registerEmergencyStopTap()`, `cancelDragHold()` (Probe `9`) |
| Default Play-safe build & manifest isolation | `app/build.gradle.kts` | VERIFIED | `ENABLE_SCREEN_CONTROL=false`, `ALLOW_DYNAMIC_SO_DOWNLOAD=false`, default merged manifest clean |
| Opt-in screen-control build | `app/build.gradle.kts`, `app/src/sideload/AndroidManifest.xml` | INSTRUMENTATION COMPILED | `:app:compileDebugAndroidTestKotlin -Porbitdrive.enableScreenControl=true` succeeded |
| 64-bit LiteRT-LM native inference | `brain/LocalModelManager.kt` | INSTRUMENTATION COMPILED | `arm64-v8a` & `x86_64` shipped in `litertlm-android:0.19.0` (Probe `10`) |
| 32-bit LiteRT-LM native inference | `brain/LocalModelManager.kt` | UNSUPPORTED | Upstream AAR is 64-bit only; graceful Cloud AI fallback unit-tested |
| Android JVM / Robolectric suite | `app/src/test/java/ai/orbitdrive/agent/` | AUTOMATED TESTED | **430/430 passed, 0 failed (71 classes)**, **0 Lint errors** (134 warnings) — includes `SkydiveFinalParityTest` (10/10), `InteractionSpeedAndShortcutsTest` (4/4), `MediaProjectionLifecycleTest` (8/8), `ArchitectureIntegrityAuditTest` (10/10), `SkydiveAZParityTest` (8/8), `LivePipelineAndStreamingTest` (5/5), `SecurityAndRoutingHardeningTest` (9/9), `FullAuditRegressionTest` (5/5), and `McpBackendVerificationTest` (28/28) |
| CI & release workflows | `.github/workflows/*.yml`, `.github/project-profile.json` | CONFIG-VALIDATED | All 5 workflows policy-checked (`orbitdrive` IDs, `DeviceProbe`, `ORBITDRIVE_KEYSTORE_*`, Play-safe `BuildConfig`/manifest gates, pinned 40-char SHAs, boot-timeout & failure diagnostics trap in emulator E2E); GitHub Actions run not executed in container |
| Python MCP bridge suite | `test/test_*.py` | AUTOMATED TESTED (1 env error) | **35 passed, 1 error** (`test_visual_flow.py::test_private_output_only` requires pinned `Pillow==11.1.0` from `requirements-dev.txt`, unavailable in container without `pip`/`ensurepip`) |
| Emulator / Physical-device verification | `app/src/androidTest/java/ai/orbitdrive/agent/DeviceProbe.kt` | NOT IMPLEMENTED (environment blocker) | No `adb`, emulator, or physical Android device available in this container |

## 8. B. Skydive Feature Parity Status Matrix

| Skydive-Inspired Capability | Orbit-Drive Android Mapping | Status | Notes / Verification Gap |
| --- | --- | --- | --- |
| Single unified computer-use agent loop | `AndroidComputerUseEngine` + `AutonomousScreenAgent` + `OrbitDriveLiveToolsDispatcher` | AUTOMATED TESTED | All Android UI tools (`open_app` fallback, `tap_node`, `tap_normalized`, `tap_text` non-quick-send, `type_text`, `scroll`, `global_action` `back`/`home`) route through `executeAuthorizedStep()`; non-UI utilities/staged confirmations stay on `PhoneAgentBackend` (`LivePipelineAndStreamingTest`) |
| Real OS accessibility observation & action | `AndroidScreenObservationProvider` + `AndroidComputerActionExecutor` | IMPLEMENTED | Needs physical Android device verification |
| Continuous voice + live screen collaboration | `OrbitDriveLiveAudioEngine` + `LiveScreenMemoryEngine` + `ScreenVisionStreamer` | AUTOMATED TESTED | `StreamHealthState`, dynamic `reconfigure()`, protected-screen guard, revocation fallback, `recoverFromProviderError()`, and `onSessionTerminated()` cleanup unit-tested; real audio/video stream needs device |
| Start working safely while user speaks | `handlePartialSpeech()` | AUTOMATED TESTED | Safe draft & immediate stop/dont-click/stop-scrolling; never executes dangerous partial actions |
| Live bidirectional mid-task redirection | `applyLiveFeedback()` + `replacePendingSteps()` + `LiveAgentActivityPanel` redirect bar | AUTOMATED TESTED | Works in English & Bangla; preserves completed steps & invalidates obsolete pending steps |
| Seamless voice ↔ text switching | `switchModality()` + shared `ComputerUseTaskState` | AUTOMATED TESTED | Preserves active task identity and history |
| Rich visual overlay annotations (spotlight/ring/corners/arrows/progress/labels/steps/verified) | `OverlayAnnotationBridge` + `OverlayService.HighlightCanvasView` | AUTOMATED TESTED | Distinct style rendering, `rootWindowInsets` clamping, text scale & color toggles; real window drawing needs device |
| Custom instructions & boundaries | `setCustomInstructions()` + `checkUserCustomBoundary()` + `LiveAgentActivityPanel` editor | AUTOMATED TESTED | Additive to built-in safety floor; persisted across session restore |
| Execution speed profiles (Safe / Balanced / Fast) | `ExecutionProfile` | AUTOMATED TESTED | Never bypasses safety or confirmation |
| Multi-app conditional workflow decomposition & recovery | `MultiAppTaskPlanner` + `runBoundedWorkflow()` | AUTOMATED TESTED | Conditional EN/BN steps, risk hints, fallback hints, loop prevention |
| User-Input-Wins Takeover & double-tap Emergency Stop | `triggerUserTakeover()` + `onUserInteractionDetected()` + `registerEmergencyStopTap()` | AUTOMATED TESTED / INSTRUMENTATION COMPILED | Physical gesture cancel timing requires real device |
| Authorized on-demand screenshot evidence | `CAPTURE_SCREEN` + `MediaProjectionSessionController` + `ScreenVisionStreamer` | AUTOMATED TESTED (hardware deferred) | Consent launcher wired in `MainActivity.kt` (opt-in `ENABLE_SCREEN_CONTROL`), `MediaProjectionForegroundService` registered only in `src/sideload/AndroidManifest.xml`, single-use token handoff, `canCapture` guard, Accessibility fallback, `reconfigure()`, and `release()` unit-tested; OS consent dialog & capture require a device |
| End-to-end physical-device benchmark suite | `docs/device-testing.md` | NOT IMPLEMENTED (environment blocker) | No emulator or physical device in container |
