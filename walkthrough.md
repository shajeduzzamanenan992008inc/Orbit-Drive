# Orbit-Drive Walkthrough

## Verified Architecture & Defaults
- **Package / ID:** `ai.orbitdrive` (`namespace = "ai.orbitdrive.agent"`), `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`.
- **Default Play-safe build:** `BuildConfig.ALLOW_DYNAMIC_SO_DOWNLOAD = false`, `BuildConfig.ENABLE_SCREEN_CONTROL = false`, default merged manifest free of restricted permissions (`DEFAULT_MANIFEST_CLEAN=true`).
- **Opt-in screen-control build:** `./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true` merges `app/src/sideload/AndroidManifest.xml` including `OrbitDriveAccessibilityService`, `OverlayService`, `OrbitDriveNotificationService`, and `MediaProjectionForegroundService` (`FOREGROUND_SERVICE_MEDIA_PROJECTION`).

## Key Capabilities Completed
1. **Opt-in MediaProjection Consent & Lifecycle (`vision/MediaProjectionSessionController.kt`, `vision/MediaProjectionForegroundService.kt`, `MainActivity.kt`, `ui/LiveVoiceCallOverlay.kt`)**
   - Explicit OS consent via `MediaProjectionManager.createScreenCaptureIntent()` and `ActivityResultContracts.StartActivityForResult()`.
   - Single-flight request guard, single-use consent token handoff, `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` promotion prior to `getMediaProjection()`, `START_NOT_STICKY`, notification Stop action, `onStop()` revocation handling, Accessibility fallback reporting, and idempotent cleanup on call end.
2. **Unified Screen Capture & Audio Hardware Fixes (`vision/ScreenVisionStreamer.kt`, `voice/OrbitDriveLoudAudioEngine.kt`, `voice/OrbitDriveLiveAudioEngine.kt`)**
   - Prevents duplicate `VirtualDisplay` instances, guards `registerCallback()` failure, releases `AcousticEchoCanceler`/`NoiseSuppressor` if `AudioRecord.startRecording()` fails, handles mid-call Bluetooth/wired/USB headset routing via `AudioDeviceCallback`, and interrupts speaker playback on `AUDIOFOCUS_LOSS`/`AUDIOFOCUS_LOSS_TRANSIENT`.
3. **Configurable Interaction Speed (`computeruse/ComputerUseModels.kt`, `AndroidComputerUseEngine.kt`, `ComputerUseSessionStore.kt`, `ui/LiveAgentActivityPanel.kt`)**
   - `Slow` / `Normal` / `Fast` / `Custom` timing wired into `executeAuthorizedStep()` for `SWIPE`, `DRAG_DROP`, and `LONG_PRESS`, clamped to safe bounds (`80..2500 ms` duration, `80..2000 ms` settle), and persisted backward-compatibly in `ComputerUseSessionStore`.
4. **Hardware Keyboard Control Shortcuts (`control/AndroidControlShortcuts.kt`, `MainActivity.onKeyDown`)**
   - Strictly `Ctrl+Shift` chords so ordinary typing is never intercepted: `X` (Emergency Stop), `P` (Pause requiring explicit Resume), `M` (Mute), `V` (Voice ↔ Text mode), plus Play-safe-gated `S` (Screen Share) and `O` (Overlay annotations).
5. **Security & Hardening (`mcp/McpServer.kt`, `capabilities/SystemSettingsHub.kt`, `holo/OrbitDriveHoloOverlayManager.kt`)**
   - Recursive approval-key stripping and nested boundary validation on remote MCP calls, URL credential/control-char rejection, 2 MB / 48-char sanitized filename cap on standalone HTML exports.
6. **Final Skydive Parity Additions (`AndroidComputerUseEngine.kt`, `FreehandDrawingState.kt`, `ui/FreehandDrawingPad.kt`, `brain/ModelSpeedResolver.kt`, `core/MemoryStore.kt`, `control/AndroidControlShortcuts.kt`)**
   - Safe real-time streaming early action (`OPEN_APP` allowlist, deduplication, contradiction invalidation, unsafe keyword blocking).
   - Multi-stroke freehand drawing pad (touch/stylus, undo/redo, eraser, clear-all, rotation projection, stale AI stroke expiry) available on all builds including Play-safe, plus independent overlay color/alpha/stroke customization persisted in `ComputerUseSessionStore`.
   - Capability-aware AI Response Speed (`Default`/`Fast`) using only real configured model IDs with honest fallback explanations.
   - Coordinated multi-store `MemoryStore.resetAllPersonalData()` with confirmation `AlertDialog` preserving API keys, MCP tokens, and unrelated settings.
   - Double-Escape Emergency Stop (`Esc Esc` within 700 ms in focused `MainActivity.onKeyDown`).
   - Added `docs/skydive-parity-matrix.md` and `docs/privacy-data-lifecycle.md`.
7. **Paid Gemini API Readiness, Skydive Studio & Overlay Sync (`brain/PaidApiCatalog.kt`, `brain/PaidApiClient.kt`, `ui/PaidApiCapabilitiesCard.kt`, `ui/SkydiveStudioDialog.kt`, `overlay/OverlayService.kt`)**
   - Separate Keystore-backed optional Paid Gemini API key slot (`AgentPrefs`), routing modes (`FREE_ONLY`, `AUTO_PAID_WHEN_CONFIGURED`, `PREFER_PAID`), and a daily paid-request spending guardrail (default `50/day`, clamped `1..500`, auto-resets on day rollover, manual reset button).
   - Full **Skydive Studio** dialog with 5 interactive real-HTTPS screens (Research: Deep/Search/Maps; Docs: PDF/DOCX/XLSX/PPTX/TXT via zero-permission `OpenDocument`; Memory: semantic embeddings via `gemini-embedding-2` + on-device cosine similarity; Media: Image layers, 16:9/9:16 Video, Music via Lyria with optional zero-permission `PickVisualMedia`; Decide: `gemini-decision-2` rubric scoring).
   - Independent overlay styling fields (`textColorHex`, `backgroundColorHex`, `alpha`, `strokeColorHex`, `strokeWidthDp`) and rotation-projected freehand strokes forwarded from `OverlayAnnotationBridge` to `OverlayService` (when opt-in screen-control build is used).
   - Honest `"Needs Paid Key"` states — zero fake or simulated AI responses when no paid key is saved.

## Latest Verified Results
- **Android Unit & Robolectric Tests:** `438/438 passed, 0 failed, 0 skipped` (72 test classes, including `PaidApiSupportTest` 8/8 and `SkydiveFinalParityTest` 10/10) via `./gradlew :app:testDebugUnitTest --no-daemon`.
- **Android Lint:** `0 errors, 138 warnings` via `./gradlew :app:lintDebug --no-daemon`.
- **Opt-In Instrumentation Compile:** `:app:processDebugManifest :app:compileDebugAndroidTestKotlin -Porbitdrive.enableScreenControl=true --no-daemon` succeeded.
- **Default Play-Safe Debug APK:** `app/build/outputs/apk/debug/app-debug.apk` (`81,226,615` bytes, SHA-256 `41bb33f6dcb940dcb20a0a8007bd1bdbe336093fe29d01a823e6e9579fa892dc`).
- **Python Bridge Tests:** `35 passed, 1 error` (`test_visual_flow.py::FlowTest::test_private_output_only` requires `Pillow==11.1.0` from `requirements-dev.txt`; unavailable in container without `pip`/`ensurepip`).

## Remaining External Verification
- Physical Android device / emulator execution of `DeviceProbe` modules `1, 2, 3, 5, 6, 7, 8, 9, 10, 11`, OS MediaProjection consent dialog, Accessibility binding, and hardware mic/speaker/Bluetooth audio (`BLOCKED`: no emulator/`adb`/device in container).
- Running `python3 -m pip install -r requirements-dev.txt && python3 -m pytest -q` in a provisioned Python environment (`BLOCKED`: no `pip`/`ensurepip` in container).
