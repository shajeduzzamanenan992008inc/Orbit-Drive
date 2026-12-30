# Orbit-Drive

Orbit-Drive is an Android-primary Kotlin / Jetpack Compose autonomous AI computer-use agent (unified `ai.orbitdrive.agent.computeruse` orchestration layer) with an optional Python loopback MCP bridge (`antigem_live_listener.py`) and a separately attributed optional Linux desktop companion (`linux/`).

- **Android package / applicationId**: `ai.orbitdrive` (`namespace = "ai.orbitdrive.agent"`)
- **Primary application**: Native Android app (`app/`) — `engine/`, `features/`, and `linux/` are legacy/optional companion components
- **Bundled LiteRT-LM native libraries**: 64-bit only (`arm64-v8a`, `x86_64`); `armeabi-v7a` and `x86` include `libandroidx.graphics.path.so` only
- **Current Android version**: `4.6.3` (`versionCode = 70`)
- **Minimum / Target / Compile SDK**: `26` / `36` / `36`
- **License**: Custom proprietary Non-Commercial license (`LICENSE`) — see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- **Repository**: https://github.com/shajeduzzamanenan992008inc/Orbit-Drive.git

## Repository Structure

```
.
├── app/                          # Native Android app (Kotlin, Jetpack Compose, Gradle KTS)
│   ├── src/main/                 # Core application source, assets, resources, and manifest
│   ├── src/test/                 # Android local JVM unit & Robolectric tests (71 Kotlin files)
│   ├── src/androidTest/          # Instrumented probe (DeviceProbe.kt)
│   └── src/{playStore,sideload,voiceLite}/  # Optional overlays (`sideload/AndroidManifest.xml` active only with `-Porbitdrive.enableScreenControl=true`)
├── antigem_live_listener.py      # Optional Python MCP bridge listener (phone ↔ desktop/CLI)
├── server/                       # Optional TTS server & macOS launch-agent autostart helper
│   ├── chatterbox_tts_server.py
│   └── setup_antigem_autostart.sh
├── test/                         # Standalone Python & shell tests
│   ├── test_orbitdrive_listener.py
│   ├── test_orbitdrive_mcp.sh
│   ├── test_shutdown.py
│   ├── test_visual_flow.py
│   ├── test_voice_isolation.py
│   ├── README.md
│   └── legacy_desktop/           # Archived legacy desktop scripts (see test/legacy_desktop/README.md)
├── docs/
│   └── architecture.md           # Package and integration overview
├── engine/                       # Legacy Python desktop assistant modules (39 files)
├── features/                     # Standalone Python feature scripts (21 files)
├── linux/                        # Orbit-Drive for Linux desktop app, packaging & build scripts
├── tools/                        # Utility, asset-generation, and historical audit scripts (87 root Python files)
├── Start-OrbitDrive.bat          # Windows launcher (invokes Start-OrbitDrive.ps1)
├── Start-OrbitDrive.ps1          # PowerShell launcher for antigem_live_listener.py
├── Start-OrbitDrive.command      # macOS launcher for antigem_live_listener.py
├── Start-OrbitDrive-Linux.sh     # Linux launcher for the linux/stage desktop app
├── pair_antigem_all_agents.sh    # MCP registration helper for CLI agents
├── CHANGELOG.md
├── CODE_OF_CONDUCT.md
├── CONTRIBUTING.md
├── SECURITY.md
└── settings.gradle.kts / build.gradle.kts / gradle.properties
```

## Android Build

Requirements: JDK 17+, Android SDK 36, Gradle wrapper (`./gradlew`).

```bash
./gradlew :app:assembleDebug
```

Debug APK output path: `app/build/outputs/apk/debug/app-debug.apk`.

The default configuration in `app/build.gradle.kts` sets Google Play-safe build flags and excludes the restricted sideload manifest (`app/src/sideload/AndroidManifest.xml`):
- `BuildConfig.ALLOW_DYNAMIC_SO_DOWNLOAD = false`
- `BuildConfig.ENABLE_SCREEN_CONTROL = false`

To build the explicitly authorized screen-control configuration (merges `OrbitDriveAccessibilityService`, `OverlayService`, `OrbitDriveNotificationService`, and restricted permissions for local/ADB testing only — never use for Play Store submission):

```bash
./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true
```

Debug signing uses `${rootDir}/debug.keystore` (`debugConfig`) strictly for `debug`/test builds. Production release packaging (`:app:assembleRelease`, `:app:bundleRelease`) **fails closed** unless all four env vars (`ORBITDRIVE_KEYSTORE_PATH`, `ORBITDRIVE_KEYSTORE_PASSWORD`, `ORBITDRIVE_KEY_ALIAS`, `ORBITDRIVE_KEY_PASSWORD`) are set and point to an existing, non-empty keystore file — it never falls back to debug signing.

See [docs/GOOGLE_PLAY_READINESS.md](docs/GOOGLE_PLAY_READINESS.md) for the exact separation between:
- **Track A:** Google Play distribution build (default Play-safe release, no restricted permissions/services)
- **Track B:** Authorized opt-in screen-control build (`-Porbitdrive.enableScreenControl=true`, local/ADB only)
- **Track C:** Debug/test build (`assembleDebug`, `debugConfig`)

## Running Tests

### Python & Shell Tests (`test/`)

```bash
python3 -m unittest discover -s test -p "test_*.py" -v
```

Install optional Python test dependencies first (not required by the Android app):

```bash
python3 -m pip install -r requirements-dev.txt
```

To run the MCP end-to-end verification script against a running Orbit-Drive phone endpoint:

```bash
ORBITDRIVE_TOKEN="<your-token>" bash test/test_orbitdrive_mcp.sh
```

### Android Unit Tests (`app/src/test/`, 72 test suites / 448 tests: 448 passed, 0 failed)

```bash
./gradlew :app:testDebugUnitTest
```

See [test/README.md](test/README.md) for details on each test suite.

## Optional MCP Listener Bridge

Start the loopback listener (requires `adb` and an authorized Android device):

- **Windows**: `Start-OrbitDrive.bat` or `Start-OrbitDrive.ps1`
- **macOS**: `./Start-OrbitDrive.command`
- **Direct**: `python3 antigem_live_listener.py`

Supported environment variables (legacy `SKYDIVE_*` names are kept as fallbacks):

| Variable | Purpose |
| --- | --- |
| `ORBITDRIVE_MCP_TOKEN` | Bearer token for the local MCP server |
| `ORBITDRIVE_TOKEN_FILE` | Path to file containing the bearer token (default `~/.orbitdrive_token`) |
| `ORBITDRIVE_ADB_TARGET` | Optional Wireless ADB target (`<ip:port>`) |
| `ORBITDRIVE_URL` | MCP endpoint URL for `pair_antigem_all_agents.sh` (default `http://127.0.0.1:8789/mcp`) |

Pair local CLI agents (`agy`, `claude`, `opencode`, `codex`, `dsh`) with the running MCP endpoint:

```bash
./pair_antigem_all_agents.sh "<your-bearer-token>"
```

## Orbit-Drive for Linux (Desktop)

The `linux/` folder contains the Orbit-Drive Linux desktop assistant (`linux/stage/`) and its wheel builder (`linux/build_linux.py`).

```bash
# Run from a repository checkout (requires Python 3.10+ and the system libraries listed in linux/README.md)
bash Start-OrbitDrive-Linux.sh

# Build the orbit-drive-linux wheel into linux/dist/
python3 linux/build_linux.py
```

See [linux/README.md](linux/README.md) for install/update commands, supported features, and Linux system requirements.

## Documentation

- [Public Release Readiness Gate](docs/PUBLIC_RELEASE_READINESS.md)
- [Google Play Release Readiness & Build Tracks](docs/GOOGLE_PLAY_READINESS.md)
- [Third-Party Notices & License Inventory](THIRD_PARTY_NOTICES.md)
- [Release Notes Template](docs/RELEASE_NOTES_TEMPLATE.md)
- [Troubleshooting Guide](docs/TROUBLESHOOTING.md)
- [Privacy & Data Lifecycle](docs/privacy-data-lifecycle.md)
- [Orbit-Drive for Linux](linux/README.md)
- [Architecture Overview](docs/architecture.md)
- [Real Android Device Testing Guide](docs/device-testing.md)
- [Testing Guide](test/README.md)
- [Contributing](CONTRIBUTING.md)
- [Security Policy](SECURITY.md)
- [Changelog](CHANGELOG.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
