# Orbit-Drive Tests & Execution Policy

## Layout

- `test/` — Genuine standalone Orbit-Drive Python & shell bridge tests:
  - `test_orbitdrive_listener.py` — Unit tests for `antigem_live_listener.py`
  - `test_shutdown.py` — Listener shutdown behavior tests
  - `test_visual_flow.py` - Visual flow bridge tests (uses optional `Pillow` when installed; the Pillow-specific encoding test is skipped when it is absent)
  - `test_voice_isolation.py` — Text delivery and audio-session ownership tests
  - `test_orbitdrive_mcp.sh` — Live HTTP/1.1 curl verification script against a running phone endpoint
- `test/legacy_desktop/` — Archived historical scripts moved out of `test/tools/` (preserved verbatim, unskipped, categorized in [test/legacy_desktop/README.md](legacy_desktop/README.md)):
  - `interactive/` — `test_error.py`, `test_error_code.py`, `test_gemini_url.py`
  - `network/` — `test_image.py`
  - `windows_manual/` — `test_gpt4all.py`
  - `broken_imports/` — `test_local_brain.py`, `test_presentation.py`, `test_self_heal.py`, `test_sensorium_live.py`
- `app/src/test/java/ai/orbitdrive/agent/` — Android local JVM & Robolectric unit tests (71 test classes, 430/430 passed, 0 failed).
  - Includes `AndroidComputerUseEngineTest.kt`, `AndroidComputerUseIntegrationTest.kt`, `AndroidComputerUseAdversarialTest.kt`, `AndroidComputerUseAZSuiteTest.kt`, `ArchitectureIntegrityAuditTest.kt`, `SkydiveAZParityTest.kt`, `LivePipelineAndStreamingTest.kt`, `SecurityAndRoutingHardeningTest.kt`, `FullAuditRegressionTest.kt`, and `McpBackendVerificationTest.kt` (uses fake `ScreenObservationProvider`/`ComputerActionExecutor` adapters — JVM unit tests only, not device tests).
- `app/src/androidTest/java/ai/orbitdrive/agent/DeviceProbe.kt` — Pure Android `Instrumentation` device probe (modules `1`, `2`, `3`, `5`, `6`, `7`, `8`, `9`, `10`, `11`).

## Test Execution Policy

1. **Do not** skip, mock out, or silently hide failing tests inside `pytest.ini` / `pyproject.toml`.
2. Run Orbit-Drive's active test suites explicitly:

```bash
# Python bridge suite (clean isolated environment, Python 3.11+)
python3 -m venv .venv-test
.venv-test/bin/python -m pip install --upgrade pip
.venv-test/bin/python -m pip install -r requirements-dev.txt
.venv-test/bin/python -m pytest test/test_orbitdrive_listener.py test/test_shutdown.py test/test_visual_flow.py test/test_voice_isolation.py -v

# Live MCP endpoint check (requires running phone bridge + bearer token)
ORBITDRIVE_TOKEN="<your-token>" bash test/test_orbitdrive_mcp.sh

# Android JVM & Robolectric suite
./gradlew :app:testDebugUnitTest --continue

# Compile device probe (execution requires real device or emulator; see docs/device-testing.md)
./gradlew :app:compileDebugAndroidTestKotlin -Porbitdrive.enableScreenControl=true
```

3. Running unfiltered `python3 -m pytest test/ -v` intentionally includes `test/legacy_desktop/` and surfaces the 7 collection errors from deleted desktop modules (`core.*`, `actions.*`, `pyautogui`, `requests`, `stdin` + deliberate `NameError` demos).
4. `Pillow` is not pinned in `requirements-dev.txt` while GHSA-rr9w-vmjp-9cg9 has no fixed release. Without `Pillow`, `test_visual_flow.py::FlowTest::test_private_output_only` still exercises the flow with a mocked JPEG encoder and `test_illustration_jpeg_encoding` skips cleanly. Install `Pillow` separately to run the real encoder test. `test_no_render_no_success` validates inputs before invoking Pillow and runs cleanly either way.
