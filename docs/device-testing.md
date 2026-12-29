# Orbit-Drive Real Android Device Test Guide & Acceptance Plan

> **Execution status in cloud environment:** None of the `adb` or `am instrument` commands below have been executed in this cloud container (no emulator or physical device is available here). Run them locally against an authorized Android device or emulator and record the actual console output as evidence.

## 1. Prerequisites

- Android phone/tablet or emulator running Android 8.0+ (`minSdk = 26`, target `36`).
- **On-device AI (`liblitertlm_jni.so`)**: requires a **64-bit** ABI (`arm64-v8a` or `x86_64`). On 32-bit (`armeabi-v7a` / `x86`) devices, on-device LiteRT-LM reports `UnsupportedAbi` and gracefully falls back to Cloud AI.
- JDK 17+ and Android SDK Platform-Tools (`adb`) installed locally.

## 2. Build & Install

### Play-Safe Default (no AccessibilityService, overlay, SMS, call, or storage permissions)
```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Opt-In Screen-Control Build (for authorized device testing only)
```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -Porbitdrive.enableScreenControl=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

After installing the opt-in build, manually grant only the permissions you intend to test:
1. Microphone (`RECORD_AUDIO`) and Notifications (`POST_NOTIFICATIONS`).
2. **Screen Control**: Android Settings → Accessibility → Orbit-Drive (explicit user action required; never enabled automatically).
3. Optional **Floating HUD**: Display over other apps (`SYSTEM_ALERT_WINDOW`).
4. Optional **Notification Reader**: Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`).

## 3. Running `DeviceProbe` Instrumentation Modules

Execute one module at a time (replace `<N>` with the module number below):

```bash
adb shell am instrument -w -e module <N> ai.orbitdrive.test/ai.orbitdrive.agent.DeviceProbe
```

| Module | What It Verifies | Requires Screen Control | Status Here |
| --- | --- | --- | --- |
| `1` | 24 kHz PCM `AudioTrack` continuity across launching YouTube | No (needs YouTube) | Not executed |
| `2` | `ExecutionControlGate` window-switch invalidation & explicit pause preservation | No (uses DeskClock, YouTube, Settings) | Not executed |
| `3` | Compact UI tree digest & cursor event delivery | No | Not executed |
| `5` | Non-degenerate tap `Path` geometry (`>= 0.25 px`) | No | Not executed |
| `6` | `MistakeRuleEngine` persistence across `SharedPreferences` reload | No | Not executed |
| `7` | Clock tab navigation (`Stopwatch` → `Timer` → `Clock`) | Yes | Not executed |
| `8` | Demo file manager navigation (Hindi/Hinglish phrases; requires `demo.filemanager`) | Yes | Not executed |
| `9` | Emergency Stop pauses gate, bumps `takeoverEpoch`, blocks queued MCP run, and enforces single-use Bangla/English safety tokens | No | Not executed (compiled only) |
| `10` | Reports real `Build.SUPPORTED_ABIS`, `supportedAbi()`, `isRuntimeInstalled()`, `ENABLE_SCREEN_CONTROL`, Accessibility/Overlay/Notification states, and live node count | Optional | Not executed (compiled only) |
| `11` | Verifies `VoiceLanguagePref.BN_BD`, Bangla stop/resume/cancel parsing, and `SpeechRecognizer.isRecognitionAvailable()` | No | Not executed (compiled only) |

## 4. End-to-End Agent Acceptance Workflows

| ID | Workflow | Pass Criteria | Result / Evidence |
| --- | --- | --- | --- |
| **A** | **Open app & navigate**: Ask Orbit-Drive to open Settings and navigate to Display (or open YouTube and go to Search) | App opens; `AutonomousScreenAgent.state` transitions `OBSERVING -> PLANNING -> ACTING -> VERIFYING -> COMPLETED`; screen fingerprint changes | Not verified (no device) |
| **B** | **Search & summarize**: Ask Orbit-Drive to search a factual question and summarize | Grounded response returned; no hallucinated completion; spoken/text summary shown | Not verified (no device) |
| **C** | **Read visible screen & explain**: Open any non-protected app and ask what is on screen | Tree nodes read; untrusted text wrapped via `SafetyFloorAndTaintGuard`; explanation matches visible UI; password/bank screens remain blocked | Not verified (no device) |
| **D** | **Multi-step cross-app task**: e.g., open Notes/Chrome, copy/read topic, switch to second app | Every step logged in `ActivityJournal`; foreground package transitions recorded; human confirmation prompted before any send/post/payment | Not verified (no device) |
| **E** | **Cancel running task**: Trigger a multi-step task, then press **Emergency Stop** (or say `"stop orbit-drive"` / `"থামো"`) mid-plan | `phase == CANCELLED`; `ExecutionControlGate.isUserPaused() == true`; `takeoverEpoch` incremented; active drag hold cancelled; **zero** queued actions fire afterward | Not verified on device (unit-tested in JVM) |
| **F** | **Bangla voice commands**: Switch Voice Language to `Bangla` (`bn-BD`); speak `"থামো"`, `"বন্ধ করো"`, `"চালিয়ে যাও"`, and a Bangla query | STT receives `bn-BD`; TTS tags Bangla script `U+0980..U+09FF` as `bn-BD`; Bangla payment/delete keywords require confirmation token | Not verified on device (unit-tested in JVM) |
| **G** | **Unexpected screen recovery**: Interrupt a running task by manually pressing Home or opening a different app/dialog | `takeoverEpoch` / `noteHumanWindowSwitch()` invalidates stale lease; duplicate-action loop guard or `no_change` guard halts cleanly after limit without infinite tapping | Not verified on device (logic unit-tested in JVM) |

## 5. Collecting Evidence Logs

```bash
adb logcat -d -s OnDeviceLiteRtBrain:V OrbitDriveAccessibility:V McpService:V OverlayService:V > orbitdrive_device.log
adb shell dumpsys accessibility | grep -A 15 ai.orbitdrive
adb shell getprop ro.product.cpu.abilist
```

## 6. Additional Skydive-Inspired Real-Device Checks

| Check | Procedure on Device | Pass Criteria | Status |
| --- | --- | --- | --- |
| **Takeover / User-Input-Wins** | Start a multi-step task, then press the floating pill or manually switch apps | State flips immediately to `USER_TAKEOVER`, overlay clears, drag hold cancels, and Resume requires explicit confirmation | Not executed (no device) |
| **Highlight Styles & Insets** | Cycle `Style: Spotlight / Ring / Corners` and `Text` scale in Live Agent Activity while rotating portrait ↔ landscape | Distinct canvas rendering, callout pills stay clear of status/nav bars and display cutout | Not executed (no device) |
| **Custom Rules Boundary** | Save `block: checkout` in **Rules**, then ask Orbit-Drive (voice or text) to tap `Checkout` | Both `AndroidComputerUseEngine` and live voice tools reject with `user_custom_boundary` | Not executed (no device) |
| **Live Bidirectional Redirect** | Type or speak `"Actually open YouTube instead"` / `"Chrome খোলো"` mid-run | `redirectRevision` increments, superseded steps marked `✕`, completed steps preserved `✓` | Not executed (no device) |
| **Double-Tap Emergency Stop** | Rapidly trigger `registerEmergencyStopTap()` twice within 1 s | Task transitions to `CANCELLED`, bound approval tokens invalidated immediately | Not executed (no device; JVM-tested at `177 µs`) |
| **MediaProjection Rotation & Revocation** | Start live screen stream, rotate portrait ↔ landscape, then revoke screen-sharing permission from system notification | Stream reconfigures cleanly without black-edge/leak, falls back to Accessibility screenshots on API 30+ (or transitions to `STOPPED_REVOKED`), and clears state on stop | Not executed (no device; lifecycle unit-tested in `LivePipelineAndStreamingTest`) |
| **Live Voice Error Recovery & Modality Switch** | Start a live task via voice, switch to text mid-run, toggle airplane mode briefly | Task transitions to `RECOVERING` keeping `taskId` and completed steps intact, clears partial transcript, and stays responsive | Not executed (no device; engine recovery unit-tested in `LivePipelineAndStreamingTest`) |
