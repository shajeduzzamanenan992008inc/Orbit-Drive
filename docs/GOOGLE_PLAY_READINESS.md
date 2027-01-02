# Google Play Release Readiness & Build-Track Matrix

> **Important:** This document records engineering readiness checks against the current source tree and manifests. It does **not** claim Google Play approval, policy sign-off, or real-device verification.

---

## 1. Three-Track Build Separation

| Property | A. Google Play Distribution Build (`assembleRelease` / `bundleRelease`, default flag) | B. Authorized Opt-In Screen-Control Build (`-Porbitdrive.enableScreenControl=true`) | C. Debug / Test Build (`assembleDebug`) |
| --- | --- | --- | --- |
| **Intended use** | Public Google Play submission (once signed with production upload keystore) | Explicitly authorized local/ADB sideload testing ONLY | Development & automated CI smoke testing |
| **`BuildConfig.ENABLE_SCREEN_CONTROL`** | `false` | `true` | `false` (default) / `true` (opt-in) |
| **`BuildConfig.ALLOW_DYNAMIC_SO_DOWNLOAD`** | `false` | `false` | `false` |
| **Signing config** | `signingConfigs.release` (fails closed if `ORBITDRIVE_KEYSTORE_*` missing) | `release` (if env configured) or `debugConfig` for debug variant | `signingConfigs.debugConfig` (`debug.keystore`) |
| **`app/src/sideload/AndroidManifest.xml`** | **Excluded** | **Merged** | Excluded by default |
| **Accessibility Service** | **Not declared / unavailable** | `OrbitDriveAccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) | Not declared by default |
| **Notification Listener** | **Not declared / unavailable** | `OrbitDriveNotificationService` (`BIND_NOTIFICATION_LISTENER_SERVICE`) | Not declared by default |
| **Floating Overlay Service** | **Not declared / unavailable** | `OverlayService` (`SYSTEM_ALERT_WINDOW`, `specialUse`) | Not declared by default |
| **MediaProjection Screen Capture** | **Not declared / unavailable** | `MediaProjectionForegroundService` (`FOREGROUND_SERVICE_MEDIA_PROJECTION`) | Not declared by default |
| **Restricted Phone / Storage Permissions** | **Excluded** (`MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_*`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_CONTACTS`, `CALL_PHONE`, `SEND_SMS`, `WRITE_SETTINGS`, `ACCESS_NOTIFICATION_POLICY`) | Merged (explicitly restricted to sideload/dev build) | Excluded by default |
| **PiP Support (`MainActivity`)** | `supportsPictureInPicture="true"` | `supportsPictureInPicture="false"` | `true` by default |

**Do NOT advertise** autonomous cross-app screen control, floating overlay HUD, live MediaProjection screen sharing, notification reading, direct calls, direct SMS, or `MANAGE_EXTERNAL_STORAGE` file management as available in Track A (the default Google Play distribution build).

---

## 2. Default Play-Safe Configuration Audit (`app/build.gradle.kts` & `app/src/main/AndroidManifest.xml`)

| Check | Configured Value | Status / Notes |
| --- | --- | --- |
| `applicationId` | `ai.orbitdrive` | Confirmed in `app/build.gradle.kts` |
| `namespace` | `ai.orbitdrive.agent` | Confirmed in `app/build.gradle.kts` |
| `minSdk` / `targetSdk` / `compileSdk` | `26` / `36` / `36` | Confirmed in `app/build.gradle.kts` |
| `versionCode` / `versionName` | `70` / `"4.6.3"` | Confirmed in `app/build.gradle.kts` |
| `RECORD_AUDIO` permission | Declared (`AndroidManifest.xml:14`) | Runtime prompt; required for voice sessions |
| `POST_NOTIFICATIONS` permission | Declared (`AndroidManifest.xml:16`) | Runtime prompt (Android 13+) |
| `FOREGROUND_SERVICE` + types | `specialUse\|microphone` on `McpService` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` | Requires Google Play Console FGS declaration form & demo video during submission |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `MODIFY_AUDIO_SETTINGS`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `SET_ALARM`, `SET_WALLPAPER` | Declared (normal/install-time permissions) | Confirmed in `app/src/main/AndroidManifest.xml` |
| Package visibility | Explicit `<queries>` list (no `QUERY_ALL_PACKAGES`) | Confirmed in `app/src/main/AndroidManifest.xml` |
| Backup & extraction | `android:allowBackup="false"`, `backup_rules.xml` & `data_extraction_rules.xml` exclude sharedprefs and databases | Confirmed |
| Network security | `android:usesCleartextTraffic="false"`; `network_security_config.xml` allows cleartext ONLY for loopback (`127.0.0.1`, `localhost`) | Confirmed for local MCP bridge |
| Dynamic code loading | `ALLOW_DYNAMIC_SO_DOWNLOAD = false`; `NativeRuntimeLoader.loadDownloaded()` disallowed | Confirmed |
| Native ABI packaging | `abiFilters = ["arm64-v8a", "armeabi-v7a", "x86_64", "x86"]`; LiteRT-LM (`liblitertlm_jni.so`) is 64-bit only (`arm64-v8a`, `x86_64`); 32-bit falls back cleanly to Cloud AI | Confirmed in source/docs; runtime ABI check needs device |
| 16 KB page-size alignment | `packaging { jniLibs { useLegacyPackaging = false } }` configured | **ELF alignment verification requires `llvm-readelf` (NDK)**; `tools/verify_release.py` checks automatically when NDK is present |
| App title | `"Orbit-Drive"` (11 chars, <= 30 chars, no emojis/ALL CAPS/buzzwords) | Confirmed in `app/src/main/res/values/strings.xml` |

---

## 3. User Consent, Privacy Disclosure & Controls (Source Evidence)

- **AI Privacy Consent Dialog:** `AiPrivacyConsentDialog` (`app/src/main/java/ai/orbitdrive/agent/ui/AiComplianceComponents.kt`) shown before AI usage (wired in `MainActivity.kt` and `OrbitDriveScreens.kt`). Discloses microphone usage, cloud provider data flows, paired assistant access, and links to the privacy summary.
- **In-App Privacy Policy Summary:** `PrivacyPolicySummaryDialog` (`AiComplianceComponents.kt`) describes voice/chat, cloud vs. local models, shared content, paired assistants, Keystore-encrypted credentials, local flags, and data removal. Conditionally shows "Developer controls" text only when `BuildConfig.ENABLE_SCREEN_CONTROL == true`.
- **AI Response Flagging:** `ReportAiResponseDialog` (`AiComplianceComponents.kt`) records flag reason/time locally on device via `AgentPrefs.recordAiContentFlag(...)` and clearly discloses that the developer does not receive flags.
- **Data Retention & Reset:** See `docs/privacy-data-lifecycle.md`. `MemoryStore.resetAllPersonalData(...)` wipes Markdown memories, chat history logs, media recall JSON, SQLite brain DB, and recoverable computer-use session while intentionally preserving API keys, MCP bearer tokens, and security settings.
- **Keystore Credential Protection:** `SecurePreferences.kt` uses Android Keystore `AES/GCM/NoPadding` (`enc1:` prefix) with session-only in-memory fallback if Keystore is unavailable.

---

## 4. Play Console Manual Submission Items (Not Verifiable in Repo)

Before submitting Track A to Google Play, the publisher must complete these items in Play Console:

1. **Production upload keystore** creation/enrollment in Play App Signing (currently **BLOCKED** — secrets not present in this environment).
2. **Hosted public Privacy Policy URL** matching `docs/privacy-data-lifecycle.md` and `PrivacyPolicySummaryDialog`.
3. **Data Safety form** accurately reflecting user-configured cloud AI providers (audio/text/selected images transmitted directly to the user's chosen API provider), optional local storage, and absence of developer telemetry.
4. **Foreground Service declaration** (`specialUse` + `microphone`) with justification and short demonstration video for `McpService`.
5. **AI-generated content policy declaration** confirming in-app flagging (`ReportAiResponseDialog`) and safety safeguards.
6. **16 KB page-size & real-device smoke tests** on physical Android 14/15/16 hardware.
7. **Target audience / Content rating** questionnaires.
