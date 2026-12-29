# Tests

## Layout

- `test/` — Standalone Python unit tests and shell verification scripts for the Orbit-Drive MCP bridge:
  - `test_orbitdrive_listener.py` — Unit tests for `antigem_live_listener.py`
  - `test_shutdown.py` — Listener shutdown behavior tests
  - `test_visual_flow.py` — Visual flow bridge tests (requires Pillow / `PIL`)
  - `test_voice_isolation.py` — Text delivery and audio-session ownership tests
  - `test_orbitdrive_mcp.sh` — Live HTTP/1.1 curl verification script against a running phone endpoint
- `test/tools/` — Legacy desktop/tooling test scripts moved out of `tools/`:
  - `test_error.py`, `test_error_code.py`, `test_gemini_url.py`, `test_gpt4all.py`, `test_image.py`, `test_local_brain.py`, `test_presentation.py`, `test_self_heal.py`, `test_sensorium_live.py`
- `app/src/test/java/ai/orbitdrive/agent/` — Android local JVM & Robolectric tests (kept inside `app/src/test/` as required by Gradle).
- `app/src/androidTest/java/ai/orbitdrive/agent/DeviceProbe.kt` — Android instrumentation probe (kept inside `app/src/androidTest/` as required by Gradle).

## Running Tests

From the repository root:

```bash
# Python bridge unit tests
python3 -m unittest discover -s test -p "test_*.py" -v

# Individual test file
python3 -m unittest test/test_orbitdrive_listener.py

# Live MCP endpoint check
ORBITDRIVE_TOKEN="<your-token>" bash test/test_orbitdrive_mcp.sh

# Android unit tests
./gradlew :app:testDebugUnitTest
```
