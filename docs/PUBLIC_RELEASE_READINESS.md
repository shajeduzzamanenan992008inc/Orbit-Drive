# Orbit-Drive — Public Release Readiness Gate

**Repository:** `https://github.com/shajeduzzamanenan992008inc/Orbit-Drive.git`  
**Android Package / Version:** `ai.orbitdrive` (`namespace = "ai.orbitdrive.agent"`), `4.6.3` (`versionCode = 70`), `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`  
**Pinned Public Upload Certificate (`SHA256withRSA`):**
- `SHA1`: `37:E3:77:F4:DE:12:46:72:4B:EF:EB:BD:87:44:1E:E6:9F:E0:8F:78`
- `SHA256`: `9F:88:45:E9:35:D6:33:24:75:1E:8E:72:B4:1D:66:B2:BB:24:E4:D7:DC:F6:6B:66:76:31:B7:99:E0:85:DC:2C` (`9f8845e935d63324751e8e72b41d66b2bb24e4d7dcf66b667631b799e085dc2c`)

**REAL ANDROID DEVICE TESTING: NOT PERFORMED.** (Explicitly excluded; no physical Android device, emulator, or ADB used.)  
**GIT METADATA:** `.git/` is **unavailable** in this container snapshot; exact branch, HEAD SHA, working-tree diff, and full Git history secret scan cannot be verified here.

Status vocabulary: `PASS`, `BLOCKED`, `NOT VERIFIED`, `NOT APPLICABLE`.  
Readiness dimensions are kept **strictly separate** — do not merge them into one percentage.

---

## A. GitHub Public Source Readiness

| Gate | Status | Evidence / Command / File | Remaining Action & Owner |
| --- | --- | --- | --- |
| Clean Git checkout (`main`, HEAD SHA, working-tree state) | **NOT VERIFIED** | `.git/` absent in container snapshot (`if [ -d .git ]` → `GIT=UNAVAILABLE`). | Maintainer: verify `git status`, branch, and HEAD SHA on full clone. |
| Git history secret & personal-data scan | **NOT VERIFIED** | `.git/` absent and `gitleaks` not installed in container. | Maintainer: run `gitleaks detect` against full clone history; rotate any exposed historical credentials without rewriting shared history unless coordinated. |
| Current working-tree secret scan | **PASS** | Custom Python regex scan across non-binary source/config/doc files (`.env` skipped/unscanned). 5 pattern hits, all synthetic test fixtures in `app/src/test/` (`OrbitDriveProductionAcceptanceTest.kt:299`, `PaidApiSupportTest.kt:62-63`, `SkydiveFinalParityTest.kt:387,396`); 1 anonymized comment (`C:\Users\<user>`) in `linux/stage/orbit_drive_modules/license_client.py:33`. `0` real secrets, `0` private keys, `0` userdata dirs, `0` `.db` files, `0` screenshots under `tools/`. | Maintainer: confirm `.env` remains untracked/gitignored. |
| `.gitignore` hardening | **PASS** | `.gitignore` ignores `.env`, `.env.*` (`!.env.example`), `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `*.idsig`, `release-checksums.sha256`, `SHA256SUMS.txt`, `tools/*_evidence/*userdata*/`, `tools/_phaseh_evidence/*.png`. | None. |
| Python syntax & bridge unit tests | **PASS** | `python3 -m compileall -q linux antigem_live_listener.py jarvis_trends.py server tools/verify_release.py` → exit 0; `python3 -m unittest discover -s test -p "test_*.py" -v` → **37 tests: 36 passed, 1 skipped** (`Pillow not installed`), 0 failed, 0 errors. | Optional: run visual JPEG test with patched Pillow if required. |
| GitHub Actions policy & SHA pinning | **PASS** (policy) / **NOT VERIFIED** (YAML parser) | 5 workflows in `.github/workflows/*.yml` checked: `POLICY_ERRORS=0`, all actions pinned to 40-char commit SHAs, explicit least-privilege `permissions:`, zero `pull_request_target`, hardened manifest regex & pinned cert check added to `android-release.yml` and `android-ci.yml`. `ruby` and `PyYAML` unavailable in container. | CI runner: confirm `validate_github_config.rb` passes on GitHub Actions. |
| Documentation & link integrity | **PASS** | 12 Markdown files checked (`README.md`, `SECURITY.md`, `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md`, `docs/*.md`) → `BROKEN_LINKS=0`. Stale test/ELF/APK claims updated in `README.md`, `docs/TROUBLESHOOTING.md`, `docs/skydive-parity-matrix.md`. | None. |
| License & asset provenance | **BLOCKED** | Root `LICENSE` unchanged (custom Non-Commercial © 2026 Shajeduzzaman Enan). `linux/stage/` classified as separately attributed optional desktop component (`Vikash Kumar` / `codeninjavik.in` / MIT classifier / `NOVA_Assistant` / `TITAN` / GPL-AGPL desktop deps — never bundled in Android APK). Compose `.ttf` OpenType copyright notices extracted & recorded in `THIRD_PARTY_NOTICES.md`; 60 `.webp`, 4 `jarvis_*_body.png`, 2 `creator_*.jpg`, 1 `orbitdrive_intro.mp4` marked **`NEEDS RIGHTS CONFIRMATION`**. | Maintainer/legal: confirm `linux/stage/` license terms, add missing OFL license text files for `montserrat_bold.ttf`, `noto_sans_devanagari_bold.ttf`, and `playfair_display_bold.ttf`, and confirm rights for flagged visual/media assets. |

## B. Signed Android Release Readiness

| Gate | Status | Evidence / Command / File | Remaining Action & Owner |
| --- | --- | --- | --- |
| Fail-closed release signing guard (`app/build.gradle.kts`) | **PASS** | `./gradlew :app:assembleRelease --dry-run --console=plain` exited `1` in 2s reporting missing `ORBITDRIVE_KEYSTORE_PATH`, `ORBITDRIVE_KEYSTORE_PASSWORD`, `ORBITDRIVE_KEY_ALIAS`, `ORBITDRIVE_KEY_PASSWORD` (no debug fallback). | None. |
| GitHub secret → Gradle env var mapping | **PASS** | `.github/workflows/android-release.yml` maps `ANDROID_UPLOAD_KEYSTORE_BASE64` (decoded to `$RUNNER_TEMP/upload-keystore.jks` with `umask 077`, `chmod 600`, `shred -u` on `always()`), `ANDROID_UPLOAD_STORE_PASSWORD` → `ORBITDRIVE_KEYSTORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS` → `ORBITDRIVE_KEY_ALIAS`, `ANDROID_UPLOAD_KEY_PASSWORD` → `ORBITDRIVE_KEY_PASSWORD`. | Maintainer: verify secrets exist in GitHub repo settings. |
| Pinned upload certificate verification | **PASS** (tooling) / **BLOCKED** (secret) | `EXPECTED_UPLOAD_CERT_SHA256` pinned to `9f8845e935d63324751e8e72b41d66b2bb24e4d7dcf66b667631b799e085dc2c`; workflow requires 64-char hex, rejects `CN=Android Debug`, compares keystore, APK, and AAB against pinned SHA-256, and passes it to `tools/verify_release.py --mode release --require-elf`. | Maintainer: supply matching upload keystore secrets in CI. |
| Production upload keystore & CI secrets | **BLOCKED** | Signing credentials absent in this environment. Debug-signed production releases are prohibited. | Maintainer: configure the 4 `ANDROID_UPLOAD_*` GitHub Actions secrets. |
| Signed production APK & AAB | **BLOCKED** | Not generated (no production signing credentials). | Run `.github/workflows/android-release.yml` on a tagged commit on `main` once secrets are configured. |
| Android unit & Robolectric tests | **PASS** | `./gradlew :app:testDebugUnitTest --max-workers=2 --console=plain` → **72 test suites, 448 tests, 448 passed, 0 failures, 0 errors, 0 skipped** (2m 59s). | None. |
| Android Debug Lint (`:app:lintDebug`) | **PASS** | `BUILD SUCCESSFUL` (4m 13s): **0 Error, 0 Fatal, 300 Warning** (`SetWorldReadable=0`, `DrawAllocation=0`, `StaticFieldLeak=0`, `DataExtractionRules=0`, `UnsafeDynamicallyLoadedCode=0`). Top warnings: `UseKtx` (184), `ObsoleteSdkInt` (32), `Recycle` (25), `UseTomlInstead` (21), `GradleDependency` (12). | Optional backlog cleanup. |
| Android Release Lint (`:app:lintRelease`) | **PASS** | `BUILD SUCCESSFUL` (2m 11s): **0 Error, 0 Fatal, 300 Warning**, 0 watched security/perf lint IDs. | Optional backlog cleanup. |
| Release compilation (`:app:compileReleaseJavaWithJavac`) | **PASS** | `BUILD SUCCESSFUL` (1m 13s). Deprecated API compiler warnings only; 0 errors. | None. |
| R8 shrinking & mapping (`:app:minifyReleaseWithR8`) | **PASS** | `BUILD SUCCESSFUL` (3m 45s). Mapping: `app/build/intermediates/mapping/release/minifyReleaseWithR8/mapping.txt` (`88,612,404` bytes). `verify_release.py --mode ci` confirmed `HoloJsBridge` + all 4 `@JavascriptInterface` methods kept, `$$serializer` (14), `com.google.ai.edge.litertlm.` (98), `com.google.mlkit.` (199). `resources.txt` (`533K`), `seeds.txt` (`1.8M`), `usage.txt` (`5.3M`), `configuration.txt` (`43K`). | Retain `mapping.txt` on every signed release for crash deobfuscation. |
| Debug APK (`app-debug.apk`, Track C — NOT FOR PRODUCTION) | **PASS** | `80,356,487` bytes, SHA-256 `a1540b460833013fda65ecb8cbd562c6fbeff13f052c9d3a23440956bd7bd2f0`, `apksigner` valid (`debugConfig` cert SHA-256 `896d576de0a2a7943b2f942445c7f5d65d6730f364558b30bf3354bda13d3dbf`). | Not for production release. |
| Native 16 KB ELF & ZIP alignment | **PASS** (`python-elf` + `zipalign`) / **NOT VERIFIED** (`llvm-readelf`) | `zipalign -c -P 16 4 app/build/outputs/apk/debug/app-debug.apk` → **PASS**. `python3 tools/verify_release.py --mode debug --require-elf` → **PASS** for all 6 `.so` libs (`ZIP_STORED`, matching ABI/`e_machine`, 3 `PT_LOAD` segments each, `min_align = 0x4000`). NDK `llvm-readelf` unavailable in container. | CI runner with NDK: confirm `python-elf+llvm-readelf` cross-check on signed APK & AAB. |

## C. Google Play Submission Readiness

> **Google Play approval is NOT claimed.**

| Gate | Status | Evidence / Details | Remaining Action & Owner |
| --- | --- | --- | --- |
| Track A Play-safe `BuildConfig` & merged manifests (debug & release) | **PASS** | `ALLOW_DYNAMIC_SO_DOWNLOAD = false`, `ENABLE_SCREEN_CONTROL = false`; `src/sideload/AndroidManifest.xml` excluded. Zero restricted permissions or services in both `debug` and `release` merged manifests. | None. |
| Track B opt-in screen-control isolation | **PASS** | Isolated behind `-Porbitdrive.enableScreenControl=true`. | Keep disabled for Play builds. |
| SDK, branding, adaptive icon, backup, network policy | **PASS** | `minSdk=26`, `targetSdk=36`, `compileSdk=36`, `"Orbit-Drive"` (11 chars), custom adaptive icon (`ic_launcher_foreground/background/monochrome`), `allowBackup="false"`, `usesCleartextTraffic="false"` (loopback only via `network_security_config.xml`). | None. |
| In-app AI consent, privacy summary, flagging, reset, Keystore | **PASS** (source) | `AiPrivacyConsentDialog`, `PrivacyPolicySummaryDialog`, `ReportAiResponseDialog` (local-only flag storage disclosed), `MemoryStore.resetAllPersonalData(...)`, `SecurePreferences` (Keystore AES-GCM). Note: transitive ML Kit `com.google.android.datatransport.runtime.*` components appear in merged manifest — reflect SDK behavior accurately in Data Safety. | Maintainer: align hosted Privacy Policy and Data Safety form with actual ML Kit & user-configured cloud provider flows. |
| Accessibility declaration (Track A) | **NOT APPLICABLE** | Omitted from Play-safe manifest. | N/A for Track A. |
| Hosted Privacy Policy URL, Data Safety, FGS (`specialUse\|microphone`) declaration + video, AI content declaration, store listing, screenshots, support contact, content rating, app access instructions | **BLOCKED** | Manual Google Play Console items cannot be completed or verified inside this repository. | Publisher: complete directly in Google Play Console before submitting Track A. |

## D. Runtime Verification Readiness

| Gate | Status | Details |
| --- | --- | --- |
| Physical Android device / emulator / ADB (`DeviceProbe.kt`) | **NOT PERFORMED** | Explicitly excluded. |
| Live mic, Gemini Live calls, TTS, FGS timing, LiteRT-LM GPU/CPU, 32-bit fallback | **NOT VERIFIED** | Requires physical Android hardware before public launch. |
