# Orbit-Drive Architecture Overview

This document reflects the actual structure implemented in the repository.

## 1. Android Application (`app/`)

- **Namespace**: `ai.orbitdrive.agent`
- **Application ID**: `ai.orbitdrive`
- **UI**: Jetpack Compose + Material 3 (`app/src/main/java/ai/orbitdrive/agent/ui/`)
- **Entry points**:
  - `OrbitDriveApplication.kt`
  - `MainActivity.kt` (supports `MAIN/LAUNCHER` and `SEND` share intents for `text/plain` and `image/*`)
  - `VoiceLaunch.kt`
- **Services & Receivers**:
  - `service/McpService.kt` — foreground `specialUse|microphone` service hosting the local loopback MCP server and voice session
  - `service/DeepDiveQuickTileService.kt` — Quick Settings tile
  - `service/CallActionReceiver.kt`, `service/BootReceiver.kt`
  - `accessibility/OrbitDriveAccessibilityService.kt` & `service/OrbitDriveNotificationService.kt` (present in `src/main/java`, gated by `BuildConfig.ENABLE_SCREEN_CONTROL`)

### Package Map (`app/src/main/java/ai/orbitdrive/agent/`)

| Package | Responsibility |
| --- | --- |
| `accessibility/` | Accessibility service wrapper, screen reliability, visual tap proof |
| `agent/` | Media/file hub and phone agent backend |
| `automation/` | Voice navigation, playback, document/WhatsApp/Instagram helpers, rule engine |
| `brain/` | Command routing, context memory, model discovery, LiteRT-LM runtime loader (`NativeRuntimeLoader.kt`) |
| `capabilities/` | Contacts, file ops, image tools, macros, system settings, cross-script matching |
| `control/` | Execution control gate |
| `core/` | Preferences, memory stores, policy, persona, identity, encrypted preferences |
| `education/` | Visual lesson presenter and engine |
| `holo/` | WebView hologram HUD template, image engine, deep research, overlay manager |
| `mcp/` | Loopback HTTP MCP server and AntiGem bridge helpers |
| `overlay/` | Floating cursor, briefing view, glass overlay, ink marks, overlay service |
| `permissions/` | Runtime and special permission checks |
| `screen/` | Accessibility tree reader, coordinate mapping, gesture executor, target resolution |
| `security/` | Safety floor and taint guard |
| `service/` | Foreground MCP service, Quick Tile, boot/call receivers, notification listener |
| `ui/` | Compose screens, theme (`ui/theme/OrbitDriveTheme.kt`), settings directory, overlays |
| `vision/` | Screen memory and vision streamer |
| `voice/` | Live audio/VAD, Gemini Live WebSocket client, Cartesia/local TTS, approval & interruption |

### Bundled Assets (`app/src/main/assets/` & `app/src/main/res/`)

- Persona `.webp` sets: `aero/`, `aura/`, `lumi/`, `nova/`, `pulse/`, `winged_visor/` (10 files each)
- Web fonts for `briefing.html`: `manrope.woff2`, `space.woff2`, `tomorrow.woff2` (with license files)
- Compose font resources: `res/font/*.ttf`
- Notification icon: `res/drawable/ic_orbitdrive_notif.xml`
- Launcher adaptive icons: `res/mipmap-anydpi-v26/ic_launcher*.xml`

## 2. Optional MCP Listener & Companion Scripts

- `antigem_live_listener.py` — Connects over HTTP/1.1 keep-alive to the phone's loopback MCP server (`127.0.0.1:8789/mcp`), using `OrbitDriveKeepAliveClient`.
- `Start-OrbitDrive.bat`, `Start-OrbitDrive.ps1`, `Start-OrbitDrive.command` — Platform launchers that check `adb` connectivity and prompt for/read the bearer token.
- `pair_antigem_all_agents.sh` — Registers the MCP endpoint with installed CLI agents (`agy`, `claude`, `opencode`, `codex`, `dsh`).
- `server/chatterbox_tts_server.py` & `server/setup_antigem_autostart.sh` — Optional local TTS server and macOS launch agent setup.

## 3. Legacy / Auxiliary Directories

- `engine/` (39 Python files), `features/` (21 Python files), `linux/` (66 Python files), and `tools/` (87 top-level Python files + historical phase evidence JSON/XML files) originate from earlier desktop/research iterations of the repository. They are retained in place without deletion.
