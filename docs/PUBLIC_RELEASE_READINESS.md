# Orbit-Drive — Public Release Readiness Gate

**Repository:** `https://github.com/shajeduzzamanenan992008inc/Orbit-Drive.git`  
**Android Package / Version:** `ai.orbitdrive` (`namespace = "ai.orbitdrive.agent"`), `4.6.3` (`versionCode = 70`), `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`  
**Pinned Public Upload Certificate (`SHA256withRSA`):**
- `SHA1`: `37:E3:77:F4:DE:12:46:72:4B:EF:EB:BD:87:44:1E:E6:9F:E0:8F:78`
- `SHA256`: `9F:88:45:E9:35:D6:33:24:75:1E:8E:72:B4:1D:66:B2:BB:24:E4:D7:DC:F6:6B:66:76:31:B7:99:E0:85:DC:2C` (`9f8845e935d63324751e8e72b41d66b2bb24e4d7dcf66b667631b799e085dc2c`)

**REAL ANDROID DEVICE TESTING: NOT PERFORMED.** (Explicitly excluded; no physical Android device, emulator, or ADB used.)

Status vocabulary: `PASS`, `FAIL`, `BLOCKED`, `NOT VERIFIED`, `NOT APPLICABLE`.  
Readiness dimensions are kept **strictly separate** — do not merge them into one percentage.

---

## A. GitHub Public Source Readiness

| Gate | Status | Evidence / Details |
| --- | --- | --- |
| Clean Git checkout (`main`, HEAD SHA, working-tree state) | **NOT VERIFIED** | `.git/` absent in this container snapshot. Verify on a full clone. |
| Git history secret & personal-data scan | **NOT VERIFIED** | Run `gitleaks detect` / `git log --all -S` on a full clone; do not force-push or rewrite shared history. |
| Current working-tree secret scan | **PASS** | `CLEAN_TEXT_SECRET_HITS: 0` across non-test text files (`.env` gitignored; unread). |
| Public privacy cleanup (current tree) | **PASS** | Removed 12 legacy `tools/asi_research_evidence/*userdata*/` dirs (104 files) and `tools/_phaseh_evidence/app_window.png`. Sanitized local Windows/macOS paths in preserved evidence and legacy scripts. `REMAINING_USERDATA_DIRS: 0`. |
| `.gitignore` hardening | **PASS** | Ignores `tools/*_evidence/*userdata*/`, `tools/_phaseh_evidence/*.png`, `*.idsig`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `release-checksums.sha256`, `SHA256SUMS.txt`, `.env.*` (`!.env.example`). |
| Python bridge tests & syntax | **PASS** | `compileall` passed; `unittest discover -s test -p "test_*.py" -v`: **37 tests — 36 passed, 1 skipped** (`Pillow` unpinned due to `GHSA-rr9w-vmjp-9cg9`). |
| Workflow security & SHA pinning | **PASS** | `WORKFLOW_POLICY_ERRORS: 0` across `.github/workflows/*.yml`. |
| Documentation & release guides | **PASS** | `README.md`, `SECURITY.md`, `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md`, `docs/GOOGLE_PLAY_READINESS.md`, `docs/RELEASE_NOTES_TEMPLATE.md`, `docs/TROUBLESHOOTING.md`, and this gate doc (`README_BROKEN_LINKS: 0`). |
| Obsolete tooling (`tools/check_release_metadata.py`) | **NOT APPLICABLE** (legacy) | Retained untouched; targets removed `package.json`, `version.txt`, `omega-connect-android/`, `termux/`. |
| Licensing & provenance resolution | **BLOCKED** | Root `LICENSE` is custom Non-Commercial (`© 2026 Shajeduzzaman Enan`). Conflict in `linux/stage/` (left unchanged): `Vikash Kumar` / `@codeninjavik`, `MIT License` classifier, `TITAN` / `NOVA_Assistant` refs, `api.codeninjavik.in`, `t.me/codeninjavik1`. |

## B. Signed Android Release Readiness

| Gate | Status | Evidence / Details |
| --- | --- | --- |
| Fail-closed release signing guard (`app/build.gradle.kts`) | **PASS** | Silent `debugConfig` fallback removed; `./gradlew :app:assembleRelease --dry-run` failed closed as required. |
| Pinned upload certificate fingerprint | **PASS** | `EXPECTED_UPLOAD_CERT_SHA256` pinned to `9f8845e935d63324751e8e72b41d66b2bb24e4d7dcf66b667631b799e085dc2c` (`SHA256withRSA`) in `.github/workflows/android-release.yml` (distinct from debug cert `64ed3ab1...`). |
| Non-signing release graph | **PASS** | `:app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --dry-run` succeeded in 14s. |
| Production upload keystore & CI secrets | **BLOCKED** | Fingerprints alone cannot sign artifacts. Set `ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, and `ANDROID_UPLOAD_KEY_PASSWORD` in GitHub Actions Secrets. |
| Signed production APK & AAB | **BLOCKED** | Not generated (no keystore/passwords available; debug-signed production releases prohibited). |
| APK + AAB signature & cert consistency | **PASS** (tooling) / **BLOCKED** (artifact) | Enforced in `.github/workflows/android-release.yml` and `tools/verify_release.py --mode release --require-elf`. |
| Android unit & Robolectric tests (`:app:testDebugUnitTest`) | **PASS** | **72 classes, 448 tests, 0 failures, 0 errors, 0 skipped**. |
| Android Lint & R8 shrinking execution | **NOT VERIFIED** | Combined Gradle call hit `RPC::DEADLINE_EXCEEDED`; run standalone in CI. |
| Debug APK (`app-debug.apk`, Track C) | **PASS** | `80,356,487` B, SHA-256 `bc689abb803466374ba9b681aeb786f15718f3f85a13fa8618afd5bbc601772e`, `apksigner` v2 valid (`CN=Android Debug`). Not for production. |
| Native 16 KB ELF & ZIP alignment | **PASS** | `zipalign -c -P 16 4` passed (`rc = 0`); pure-Python ELF64/ELF32 parser in `tools/verify_release.py --mode debug --require-elf` verified all 6 `.so` files are `ZIP_STORED`, match directory ABI, and have `PT_LOAD` `min_align = 0x4000`. |

## C. Google Play Submission Readiness

> **Google Play approval is NOT claimed.**

| Gate | Status | Notes |
| --- | --- | --- |
| Track A Play-safe `BuildConfig` & manifest isolation | **PASS** | `ENABLE_SCREEN_CONTROL = false`, `ALLOW_DYNAMIC_SO_DOWNLOAD = false`; `src/sideload/AndroidManifest.xml` excluded. |
| Track B opt-in screen-control separation | **PASS** | Isolated behind `-Porbitdrive.enableScreenControl=true`. |
| Target/Min SDK, app title, backup, network | **PASS** | `targetSdk = 36`, `minSdk = 26`, `"Orbit-Drive"` (11 chars), `allowBackup="false"`, `usesCleartextTraffic="false"` (loopback only). |
| Mic disclosure, AI consent, flagging & reset | **PASS** (source) | `AiPrivacyConsentDialog`, `PrivacyPolicySummaryDialog`, `ReportAiResponseDialog`, `MemoryStore.resetAllPersonalData(...)`, Keystore `SecurePreferences`. |
| Accessibility declaration | **NOT APPLICABLE** (Track A) | Omitted from Play-safe manifest. |
| Hosted Privacy Policy URL, Data Safety, FGS declaration + video, AI declaration, store listing, screenshots, support contact | **BLOCKED** | Manual Play Console submissions required. |

## D. Runtime Verification Readiness

| Gate | Status | Notes |
| --- | --- | --- |
| Physical Android device / emulator / ADB (`DeviceProbe.kt`) | **NOT PERFORMED** | Explicitly excluded. |
| Live mic, Gemini Live calls, TTS, FGS timing, LiteRT-LM GPU/CPU, 32-bit fallback | **NOT VERIFIED** | Requires physical Android hardware. |
