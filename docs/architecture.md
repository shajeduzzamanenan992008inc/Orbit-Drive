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
| Android JVM / Robolectric suite (`./gradlew :app:testDebugUnitTest --continue`) | Yes | **344/344 (60 classes)** | N/A | N/A | N/A | — | — |
| Python bridge suite (`test/test_*.py`) | Yes | **36/36 (27 subtests)** | N/A | N/A | N/A | — | Live phone MCP endpoint |
| Legacy desktop scripts (`test/legacy_desktop/`) | Archived | **7 collection errors** | N/A | N/A | N/A | Deleted desktop modules | — |
| Acceptance workflows A–G (`docs/device-testing.md`) | Ready | Partial logic | Prepared | No | No | — | **All A–G require real device/emulator** |


## 7. A–Z Computer-Use Feature Status Matrix

Status legend: `Implemented`, `Unit-tested`, `Instrumentation-compiled`, `Emulator-tested`, `Physical-device-tested`, `Partially implemented`, `Unsupported`, `Not implemented`.

| ID | Capability | Status | Evidence / Notes |
| --- | --- | --- | --- |
| A | Unified `AndroidComputerUseEngine` orchestration layer | Implemented, Unit-tested | `computeruse/AndroidComputerUseEngine.kt`; wired into `AutonomousScreenAgent` & `LiveAgentActivityPanel` |
| B | 13-state validated task lifecycle (`IDLE`..`CANCELLED`) | Implemented, Unit-tested | `ComputerUseState.canTransitionTo()` verified in `AndroidComputerUseEngineTest` |
| C | Execution profiles (`SAFE`/`BALANCED`/`FAST`) | Implemented, Unit-tested | UI chips in `LiveAgentActivityPanel` (`execution_profile_*`) |
| D | 15 validated Android action types | Implemented, Unit-tested | `ComputerActionType` + precondition checks in `validateActionRequest()` |
| E | Screen observation & FNV-1a fingerprinting | Implemented, Unit-tested | `VisualGroundingAndObservation.buildObservation()` |
| F | Screen change classification (`NO_OP`, `LOADING`, `PERMISSION_PROMPT`, etc.) | Implemented, Unit-tested | `detectScreenChange()` verified across transitions |
| G | UI target grounding & clickable-parent promotion | Implemented, Unit-tested | `groundTarget()` with ambiguity rejection & password exclusion |
| H | Coordinate & annotation freshness guard | Implemented, Unit-tested | `isCoordinateFresh()` & `isAnnotationFresh()` |
| I | Multi-app flow trail tracking | Implemented, Unit-tested | `appTrail` tracked across `com.android.chrome` → `com.example.notes` |
| J | Bounded retry & recovery loop | Implemented, Unit-tested | `runBoundedWorkflow()` with `maxRetriesPerStep` |
| K | No-op loop prevention | Implemented, Unit-tested | `seenNoOpSignatures` verified in JVM test |
| L | Emergency Stop & queued action cancellation | Implemented, Unit-tested, Instrumentation-compiled | `cancelEpoch`, `bumpEpoch()`, `cancelDragHold()`, `ExecutionControlGate` (Probe `9`) |
| M | SafetyFloor & strict single-use approval tokens | Implemented, Unit-tested | Password/PIN/OTP hard-deny (EN/HI/BN) + token replay rejection |
| N | Prompt-injection isolation | Implemented, Unit-tested | `<untrusted_screen_data>` tagging (`AutonomousAgentMasterTest`) |
| O | Live bidirectional feedback & redirection | Implemented, Unit-tested | `applyLiveFeedback()` cancels obsolete plan on redirect |
| P | Bangla + English intent parsing | Implemented, Unit-tested, Instrumentation-compiled | `BanglaEnglishIntentParser` + `bn-BD` voice tags (Probe `11`) |
| Q | Live Agent Activity panel & 7-day `ActivityJournal` | Implemented | `LiveAgentActivityPanel.kt` (real device UI rendering unverified) |
| R | Play-safe default build & manifest isolation | Implemented, Unit-tested | `ENABLE_SCREEN_CONTROL=false`; default merged manifest clean |
| S | Opt-in screen-control build & `AccessibilityService` | Implemented, Instrumentation-compiled | `-Porbitdrive.enableScreenControl=true`; real OS binding requires device |
| T | 64-bit LiteRT-LM native inference (`arm64-v8a`, `x86_64`) | Implemented, Instrumentation-compiled | Bundled in `litertlm-android:0.19.0` AAR (Probe `10`) |
| U | 32-bit LiteRT-LM native inference (`armeabi-v7a`, `x86`) | Unsupported | Upstream AAR ships 64-bit only; graceful Cloud AI fallback unit-tested |
| V | MediaProjection screen capture execution | Partially implemented | Consent/precondition gate enforced (`CAPTURE_SCREEN`); live capture needs device |
| W | OCR-based screen fallback (`ObservationSource.OCR`) | Partially implemented | Model/confidence path wired; real-device OCR latency unbenchmarked |
| X | Visual overlay annotations (runtime rendering) | Partially implemented | Spec/freshness engine implemented; real `OverlayService` drawing needs device |
| Y | Real-device / emulator execution verification | Not implemented | No ADB/emulator hardware available in this cloud build environment |
| Z | Python MCP loopback bridge suite | Implemented, Unit-tested | `test/test_*.py`: 36/36 passed (27 subtests); live phone endpoint untested |

*Emulator-tested*: **None** (no emulator available in this environment).  
*Physical-device-tested*: **None** (no physical Android device available in this environment).
