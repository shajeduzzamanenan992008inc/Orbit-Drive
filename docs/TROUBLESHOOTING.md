# Orbit-Drive Troubleshooting Guide

## 1. Production Release Build Fails With "Production release signing is not configured"

This is **intentional fail-closed protection** in `app/build.gradle.kts`. Production release packaging (`:app:assembleRelease`, `:app:bundleRelease`) refuses to fall back to `debug.keystore`.

- **For an explicitly named debug/test build:** Run `./gradlew :app:assembleDebug` (uses `debugConfig`).
- **For a production signed release:** Set all four environment variables before running Gradle:
  - `ORBITDRIVE_KEYSTORE_PATH` (must point to an existing, non-empty keystore file)
  - `ORBITDRIVE_KEYSTORE_PASSWORD`
  - `ORBITDRIVE_KEY_ALIAS`
  - `ORBITDRIVE_KEY_PASSWORD`
- **For non-signing CI verification:** Run `./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8`.

Never commit keystores, `.jks`, `.p12`, `.pem`, or passwords to Git.

## 2. `llvm-readelf` Cross-Check Unavailable in `tools/verify_release.py`

The Android NDK is optional in minimal build containers. `tools/verify_release.py` always verifies 16 KB `PT_LOAD` alignment, ELF class, ABI/`e_machine`, and `ZIP_STORED` packaging with its built-in pure-Python ELF64/ELF32 parser (`"verifier": "python-elf"`), and automatically cross-checks against `llvm-readelf` when NDK is installed under `$ANDROID_SDK_ROOT/ndk/*` (`"verifier": "python-elf+llvm-readelf"`).

## 3. `test/test_visual_flow.py` Skips `test_illustration_jpeg_encoding`

`Pillow` is intentionally unpinned in `requirements-dev.txt` due to upstream advisory `GHSA-rr9w-vmjp-9cg9` (`Pillow <= 13.0.0`). The test skips cleanly when `Pillow` is absent. Run core bridge tests with:

```bash
python3 -m unittest discover -s test -p "test_*.py" -v
```

## 4. `python3 -m pytest test/` Fails Collecting `test/legacy_desktop/`

That directory preserves archived desktop scripts intentionally excluded from the Android bridge test runner. Run only the active suites:

```bash
python3 -m pytest test/test_orbitdrive_listener.py test/test_shutdown.py test/test_visual_flow.py test/test_voice_isolation.py -v
```

## 5. On-Device LiteRT-LM Unavailable on 32-Bit Devices

`com.google.ai.edge.litertlm:litertlm-android:0.19.0` ships `liblitertlm_jni.so` only for 64-bit ABIs (`arm64-v8a` and `x86_64`). `LocalModelManager` detects 32-bit devices (`armeabi-v7a`, `x86`), reports `UnsupportedAbi`, and routes users to configured Cloud AI providers.

## 6. Local MCP Bridge Cannot Connect

- Confirm the Android MCP service is started and listening on `127.0.0.1:8789/mcp`.
- Confirm the bearer token matches `ORBITDRIVE_MCP_TOKEN` or `ORBITDRIVE_TOKEN_FILE` (`~/.orbitdrive_token`).
- Confirm `adb forward tcp:8789 tcp:8789` (or wireless ADB target) if connecting from a desktop companion.
- Remember: `network_security_config.xml` permits cleartext HTTP **only** to `127.0.0.1` and `localhost`.

## 7. Gradle Network Timeouts or HTTP 429

Use the CI retry wrapper for transient Maven repository rate limits:

```bash
bash tools/gradle-ci-retry.sh :app:testDebugUnitTest --no-daemon --console=plain
```

The wrapper retries only transient network/repository errors and fails immediately on real compile or test errors.
