# Security Policy

## Reporting a Vulnerability

Please do **not** open a public GitHub issue for security vulnerabilities, leaked tokens, or permission-bypass reports. Report issues privately to the repository maintainer via GitHub Security Advisories or private contact channels.

## Security Model & Defaults

- **No hardcoded secrets**: Never commit API keys, bearer tokens, `.env` files, or release keystores. Release signing uses environment variables (`ORBITDRIVE_KEYSTORE_PATH`, `ORBITDRIVE_KEYSTORE_PASSWORD`, `ORBITDRIVE_KEY_ALIAS`, `ORBITDRIVE_KEY_PASSWORD`).
- **Loopback MCP bridge**: The local MCP server (`McpServer.kt`) binds to `127.0.0.1:8789` and requires a bearer token.
- **Confirmation staging**: Sensitive actions (calls, SMS, WhatsApp messages, file deletion) are designed to stage user confirmation rather than execute silently.
- **Safe default build configuration**: `app/build.gradle.kts` ships with `ALLOW_DYNAMIC_SO_DOWNLOAD = false` and `ENABLE_SCREEN_CONTROL = false`.
- **Backup & network policy**: `app/src/main/AndroidManifest.xml` sets `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, and references `@xml/network_security_config`.

## Screen-Control Opt-In Gate

The `app/src/sideload/AndroidManifest.xml` overlay (`OrbitDriveAccessibilityService`, `OverlayService`, `OrbitDriveNotificationService`, and restricted permissions such as `MANAGE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `CALL_PHONE`, `SEND_SMS`) is **excluded by default**. It is only merged into the APK when explicitly requested via:

```bash
./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true
```

In both modes, `ExecutionControlGate` single-flight leasing, `AutonomousScreenAgent.emergencyStop()` (with `OrbitDriveAccessibilityService.bumpEpoch()` takeover invalidation and pre-dispatch re-checks), and `SafetyFloorAndTaintGuard` human-confirmation gates remain active.

## Security Audit Checklist (Current State)

| Control | Implementation | Verification |
| --- | --- | --- |
| Play-safe default permissions | `ENABLE_SCREEN_CONTROL = false`; `src/sideload/AndroidManifest.xml` excluded | Verified via default merged manifest inspection |
| Opt-in screen-control permissions | Merged only with `-Porbitdrive.enableScreenControl=true` | Verified via opt-in merged manifest inspection |
| Single-flight leasing & takeover interlock | `ExecutionControlGate` (concurrent lease rejection, unresolved latch, explicit confirm to resume) | Unit-tested (`DeviceReadinessAndSecurityTest`, `AutonomousAgentMasterTest`) |
| Emergency Stop | `cancelEpoch`, `OrbitDriveAccessibilityService.bumpEpoch()`, `cancelDragHold()`, `ExecutionControlGate.pauseByUserTakeover()`, post-planner re-check in `AutonomousScreenAgent`, pause check in `ScreenActionCoordinator` (entry + L2 fallback) and `checkEpochOrReturn()` | Unit-tested (JVM); real-device timing not verified |
| Human confirmation tokens | `SafetyFloorAndTaintGuard` hard-denies password/PIN/OTP fields (English, Hindi, Bangla) and consumes approval tokens single-use | Unit-tested (`DeviceReadinessAndSecurityTest`, `AutonomousAgentMasterTest`) |
| Prompt-injection isolation | Untrusted screen text wrapped in `<untrusted_screen_data>` tags with directive filtering | Unit-tested (`AutonomousAgentMasterTest`) |
| Notification & Overlay access | `OrbitDriveNotificationService` checks `asleep`, lockscreen, `protected()`, and `NOTIFICATION_REPLIES` toggle; `OverlayService.start()` checks `asleep`, `Settings.canDrawOverlays()`, and `FLOATING_OVERLAY_HUD` toggle | Code-audited; real-device grant/revoke not verified |
| Background & FGS types (Android 14+) | `McpService` uses `specialUse|microphone` only when permitted; `OverlayService` uses `specialUse` | Manifest & code audited; real Android 14/15/16 FGS timing not verified |
| Single authoritative execution pipeline | `AutonomousScreenAgent` delegates all actions through `AndroidComputerUseEngine.executeAuthorizedStep()` with `AndroidScreenObservationProvider` and `AndroidComputerActionExecutor` (no bypass loop) | Implemented and unit-tested (`AndroidComputerUseIntegrationTest`) |
| Partial-speech safety | `AndroidComputerUseEngine.handlePartialSpeech()` updates drafts and handles stop/stop-scrolling/don't-click immediately; never executes consequential actions from partial transcripts | Implemented and unit-tested (`AndroidComputerUseIntegrationTest`) |
| Unified computer-use validation | `AndroidComputerUseEngine.validateActionRequest()` enforces preconditions, `ExecutionControlGate.isUserPaused()`, protected screens, focused password fields, coordinate freshness, and strict single-use approval tokens | Unit-tested (`AndroidComputerUseEngineTest`, JVM fake adapters) |
| Native runtime integrity | `ALLOW_DYNAMIC_SO_DOWNLOAD = false`; `NativeRuntimeLoader.loadDownloaded()` throws `UnsupportedOperationException`; loads bundled `liblitertlm_jni.so` only on 64-bit ABIs | Code-audited & ABI-verified against AAR/APK |
