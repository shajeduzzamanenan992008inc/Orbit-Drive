# Orbit-Drive Release Notes Template (`vX.Y.Z`)

> Copy and fill in verified values only. Do **not** advertise capabilities unavailable in the Play-safe build under the Google Play release section. Do **not** publish a release signed with a debug certificate.

## Release Summary

- **Version:** `vX.Y.Z` (`versionCode = N`)
- **Build Date (UTC):** `YYYY-MM-DD`
- **Source Commit SHA:** `<40-char git sha>`
- **Track:**
  - [ ] **Track A — Google Play Distribution Build** (`ENABLE_SCREEN_CONTROL = false`, signed with upload keystore)
  - [ ] **Track B — Opt-In Screen-Control Build** (`-Porbitdrive.enableScreenControl=true`, sideload/testing only, NOT for Google Play)
  - [ ] **Track C — Debug / Test Build** (`assembleDebug`, debug-signed, NOT for production)

## What Changed

- **Added:**
  - ...
- **Fixed:**
  - ...
- **Security & Privacy:**
  - ...

## Build Artifacts & SHA-256 Checksums

Verify locally with `sha256sum -c SHA256SUMS.txt`.

| Artifact | Size | SHA-256 | Signer Cert SHA-256 |
| --- | ---: | --- | --- |
| `Orbit-Drive-vX.Y.Z.apk` | `...` | `...` | `...` |
| `Orbit-Drive-vX.Y.Z.aab` | `...` | `...` | `...` |

## Feature Availability Notice

- **Included in Play-safe Track A:** Voice/chat UI, user-configured cloud AI integrations, on-device LiteRT-LM runtime (64-bit `arm64-v8a` / `x86_64` only; Cloud AI fallback on 32-bit), offline ML Kit OCR/subject segmentation, local loopback MCP bridge (`127.0.0.1:8789`), local memory controls & reset, Android Keystore credential storage, in-app privacy disclosures & response flagging.
- **Excluded from Play-safe Track A (Track B opt-in only):** `OrbitDriveAccessibilityService` cross-app screen control, `OverlayService` floating HUD, `OrbitDriveNotificationService` notification reader, `MediaProjectionForegroundService` screen capture, direct call/SMS/contacts/broad storage permissions.

## Verification Status

| Check | Status | Notes |
| --- | --- | --- |
| Android unit & Robolectric tests | `PASS / FAIL / NOT VERIFIED` | ... |
| Python bridge tests | `PASS / FAIL / NOT VERIFIED` | ... |
| Android Lint | `PASS / FAIL / NOT VERIFIED` | ... |
| Release R8 shrinking & mapping check | `PASS / FAIL / NOT VERIFIED` | ... |
| Play-safe manifest & `BuildConfig` check | `PASS / FAIL / NOT VERIFIED` | ... |
| APK + AAB signature & cert consistency | `PASS / FAIL / NOT VERIFIED` | ... |
| 16 KB ELF alignment check | `PASS / FAIL / NOT VERIFIED` | ... |
| Physical Android device testing | `NOT VERIFIED` | Skipped / pending hardware check |

## Known Limitations

- 32-bit Android ABIs (`armeabi-v7a`, `x86`) do not include `liblitertlm_jni.so` (upstream AAR limitation) and fall back to cloud AI.
- Cloud AI requests require the user's own configured API key; provider retention rules apply.
- Licensing: governed by `LICENSE` (custom non-commercial license) and third-party terms in `THIRD_PARTY_NOTICES.md`.
