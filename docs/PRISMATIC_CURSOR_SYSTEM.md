# Orbit-Drive — Prismatic AI Cursor System

Native Android integration of the **DIM v3.2 - Prismatic** cursor system into Orbit-Drive's existing overlay and computer-use architecture (no competing overlay service).

## 1. Licensing, Ownership & Redistribution Status

- **Source pack inspected:** `Premium/Prismatic/` (48 files total: 1 INF installer, 1 preview JPG, 17 primary `.ani`, 13 bonus `.ani`, 16 bonus static `.cur`).
- **Creator credit from INF header:** `;DIM v3.2 - Prismatic (Premium) by TheBlueGuy07`
- **Bundled license / redistribution permission:** **None found** inside `Premium/Prismatic/`.
- **Root repository `LICENSE`:** Preserved untouched.
- **Compliance decision:** Proprietary cursor binaries and converted PNG sprite atlases are **not** bundled into `app/src/main/assets/` or public APKs. Instead:
  1. Orbit-Drive ships an **original procedural Prismatic vector/shader renderer** (`PrismaticCursorRenderer.kt`) covering all 17 roles out of the box with zero third-party bitmaps.
  2. Users who hold authorized local files can convert them offline with `tools/convert_prismatic_cursors.py` and import the resulting deterministic ZIP via Android's **zero-permission Storage Access Framework (SAF)** picker (`ActivityResultContracts.OpenDocument`) into app-private storage (`filesDir/prismatic_cursor_pack/`).

## 2. Source-to-Android Inventory & INF Mapping (46 Cursor Assets + 1 INF + 1 Preview)

Converted locally into `build/prismatic-cursor-pack/` (outside APK assets):
- **Total cursor assets converted:** `46` (`17` primary `.ani`, `13` bonus `.ani`, `16` bonus static `.cur`)
- **Total deterministic PNG atlas size:** `919,984` bytes (~898 KB)
- **Manifest SHA-256:** `a903b8806034739cdfe46ede4bab897075eea1fa5d61054e6d2a1d616444a8ae`
- **ZIP Pack SHA-256:** `82641579010c3544047e82b88a179e09428c4b6a8bafaec9ebcaa03feca1dca0`

### Primary Roles (Exact INF `[Scheme.Reg]` Order)

| # | INF Key | `PrismaticCursorRole` | Source File | Frames / Steps | Hotspot (px) | Format | Total Duration |
|---|---------|-----------------------|-------------|----------------|--------------|--------|----------------|
| 1 | `pointer` | `NORMAL_SELECT` | `[PREMIUM] [PR] Normal Select v3.2.ani` | 98 / 99 (`seq`) | (5, 3) | 32×32 BMP32 | 13,892 ms |
| 2 | `help` | `HELP_SELECT` | `[PREMIUM] [PR] Help Select v3.2.ani` | 45 / 45 | (1, 8) | 32×32 BMP32 | 167,894 ms (9999j hold) |
| 3 | `work` | `WORKING_IN_BACKGROUND` | `[PREMIUM] [PR] Working In Background v3.2.ani` | 40 / 40 | (5, 3) | 32×32 BMP32 | 1,320 ms |
| 4 | `busy` | `BUSY` | `[PREMIUM] [PR] Busy v3.2.ani` | 46 / 46 | (5, 3) | 32×32 BMP32 | 1,518 ms |
| 5 | `cross` | `PRECISION_SELECT` | `[PREMIUM] [PR] Precision Select v3.2.ani` | 90 / 90 | (15, 15) | 32×32 BMP32 | 2,970 ms |
| 6 | `text` | `TEXT_SELECT` | `[PREMIUM] [PR] Text Select v3.2.ani` | 50 / 50 | (5, 3) | 32×32 BMP32 | 168,267 ms (9999j hold) |
| 7 | `hand` | `HANDWRITING` | `[PREMIUM] [PR] Handwriting v3.2.ani` | 20 / 20 | (10, 3) | 32×32 BMP32 | 167,277 ms (9999j hold) |
| 8 | `unavailiable`* | `UNAVAILABLE` | `[PREMIUM] [PR] Unavailable v3.2.ani` | 30 / 30 | (5, 3) | 32×32 BMP32 | 990 ms |
| 9 | `vert` | `VERTICAL_RESIZE` | `[PREMIUM] [PR] Vertical Resize v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,714 ms (9999j hold) |
| 10 | `horz` | `HORIZONTAL_RESIZE` | `[PREMIUM] [PR] Horizontal Resize v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,714 ms (9999j hold) |
| 11 | `dgn1` | `DIAGONAL_RESIZE_1` | `[PREMIUM] [PR] Diagonal Resize 1 v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,714 ms (9999j hold) |
| 12 | `dgn2` | `DIAGONAL_RESIZE_2` | `[PREMIUM] [PR] Diagonal Resize 2 v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,714 ms (9999j hold) |
| 13 | `move` | `MOVE` | `[PREMIUM] [PR] Move v3.2.ani` | 60 / 60 | (5, 3) | 32×32 BMP32 | 168,373 ms (9999j hold) |
| 14 | `alternate` | `ALTERNATE_SELECT` | `[PREMIUM] [PR] Alternate Select v3.2.ani` | 20 / 20 | (10, 3) | 32×32 BMP32 | 167,277 ms (9999j hold) |
| 15 | `link` | `LINK_SELECT` | `[PREMIUM] [PR] Link Select v3.2.ani` | 25 / 25 | (5, 3) | 32×32 BMP32 | 825 ms |
| 16 | `pin` | `LOCATION_SELECT` | `[PREMIUM] [PR] Location Select v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,970 ms (9999j hold) |
| 17 | `person` | `PERSON_SELECT` | `[PREMIUM] [PR] Person Select v3.2.ani` | 41 / 41 | (5, 3) | 32×32 BMP32 | 167,970 ms (9999j hold) |

*\*INF spells this key `unavailiable`; preserved verbatim in `PrismaticCursorRole.UNAVAILABLE.infKey` and `tools/convert_prismatic_cursors.py`.*

### Bonus Animated Variants (13 `.ani`) & Bonus Static Variants (16 `.cur`)
All 13 bonus `.ani` variants (`Busy Classic/Full Glow`, `Link Select Classic/Glow`, `Normal Select Classic`, `Precision Select Style 1 w Mid-Point / Style 2 No Mid-Point / Style 2 w Mid-Point`, `Text Select Classic`, `Working In Background Classic / Glow Disc / Quarter Disc / Tron`) and all 16 bonus static `.cur` files under `Bonus/Statics/` are converted, checksummed, cataloged in `PrismaticBonusCatalog`, and selectable in Settings.

## 3. Architecture & Reuse

No competing overlay service was created. The Prismatic Cursor System extends Orbit-Drive's existing overlay stack:
- `tools/convert_prismatic_cursors.py` — Offline, deterministic, zero-dependency Python 3 stdlib RIFF/ANI + CUR/ICO -> RGBA PNG sprite-atlas + JSON manifest converter (supports BMP 1/4/8/24/32-bit + embedded PNG, preserves `seq`, `rate` jiffies->ms, hotspots, dimensions, and SHA-256).
- `app/src/main/java/ai/orbitdrive/agent/overlay/PrismaticCursorModels.kt` — 17-role enum, theme enum, bonus variant catalog, settings model, `@Serializable` manifest schema, pure frame/timing/hotspot math helpers.
- `app/src/main/java/ai/orbitdrive/agent/overlay/PrismaticCursorPreferences.kt` — Private SharedPreferences store + reactive `StateFlow` + `restoreDefaults()`.
- `app/src/main/java/ai/orbitdrive/agent/overlay/PrismaticCursorPackManager.kt` — Zero-permission SAF ZIP importer with ZIP-slip/size/checksum validation, `LruCache<String, Bitmap>` (8 MB cap), and `onTrimMemory()` eviction.
- `app/src/main/java/ai/orbitdrive/agent/overlay/PrismaticCursorRenderer.kt` — Zero-allocation `Canvas` renderer supporting imported PNG sprite atlases and procedural Prismatic vector fallback for all 17 roles.
- `app/src/main/java/ai/orbitdrive/agent/overlay/PrismaticCursorRoleRouter.kt` — Context-aware router with hysteresis debounce (`180ms`), immediate safety overrides (`UNAVAILABLE`/`BUSY`), and honest outcome feedback (`VERIFIED_SUCCESS` only when `dispatched && verified`).
- `app/src/main/java/ai/orbitdrive/agent/overlay/OrbitDriveCursorView.kt` — Existing overlay view reused on both `TYPE_ACCESSIBILITY_OVERLAY` (`OrbitDriveAccessibilityService`) and `TYPE_APPLICATION_OVERLAY` (`OverlayService`).
- `app/src/main/java/ai/orbitdrive/agent/ui/PrismaticCursorSettingsSection.kt` — Compose M3 settings panel inside `LiveAgentActivityPanel` (`Cursor` chip) with live animated preview, sliders, toggles, 17-role preview, bonus variant picker, SAF import, and Restore Defaults.

## 3.1 Android Execution Integration, Root Causes & Coordinate System (Update)

See [`PRISMATIC_CURSOR_ANDROID_ARCHITECTURE.md`](PRISMATIC_CURSOR_ANDROID_ARCHITECTURE.md) for the
full root-cause report, the action-to-cursor bridge (`PrismaticCursorActionBridge`), event replay
on overlay attach, default-role persistence (`PrismaticCursorSettings.defaultRole`, default
Working In Background), `CursorCoordinateSystem`, capability reporting
(`PrismaticCursorCapabilities`), and lifecycle/rotation fixes.

## 4. Platform Limitations & Safety Invariants

- Orbit-Drive's AI cursor is a **touch-passthrough Android overlay** (not a system OS hardware mouse pointer).
- Play-safe invariant preserved: `BuildConfig.ENABLE_SCREEN_CONTROL = false` by default.
- Zero broad storage permissions requested (pack import uses `ActivityResultContracts.OpenDocument`).
- Zero idle animation frame pumping when hidden, detached, paused, or reduced-motion is enabled.
- Verified click feedback is **never** displayed when an Android action fails or is cancelled.

## 5. Cursor Feature Parity Matrix

| Capability | Status | Evidence |
|---|---|---|
| Full 17 primary role mapping (INF order) | Implemented and automated-tested | `PrismaticCursorSystemTest`, `tools/test_convert_prismatic_cursors.py` |
| Bonus `.ani` (13) & Static `.cur` (16) conversion + catalog | Implemented and automated-tested | Converter converted 46/46 assets deterministically; catalog tested |
| Deterministic offline ANI/CUR -> PNG atlas + JSON manifest | Implemented and automated-tested | Identical SHA-256 across repeated runs; 5/5 Python tests pass |
| Corrupt/truncated/out-of-bounds ANI/CUR rejection | Implemented and automated-tested | `test_corrupt_and_truncated_inputs_fail_cleanly` |
| Native animated frame playback, `seq`/`rate`, speed & reduced motion | Implemented and automated-tested | `frame_progression_respects_sequence_timing_speed_and_reduced_motion` |
| Hotspot offset alignment under scaling & edge flipping | Implemented and automated-tested | `hotspot_offset_keeps_exact_tip_alignment_across_scaling_and_edge_flip` |
| Context-aware routing with debounce & safety overrides | Implemented and automated-tested | `context_router_maps_all_engine_states_actions_and_debounces_flicker` |
| Honest action-outcome sync (no fake success on failure) | Implemented and automated-tested | `action_feedback_never_claims_success_when_action_failed` |
| Settings persistence, bonus selection & Restore Defaults | Implemented and automated-tested | `settings_persist_bonus_variants_and_restore_defaults` |
| Zero-permission SAF pack import + ZIP-slip/SHA-256 validation | Implemented but runtime-unverified | Unit-tested manifest validation; real SAF picker requires device test |
| Live overlay rendering on Accessibility/Application overlay | Implemented but runtime-unverified | Compiles & stress-tested in Robolectric; visual check deferred to device |
| Action-to-cursor sync (real engine actions, honest success/failure/blocked/interrupted) | Implemented and automated-tested | `PrismaticCursorIntegrationTest` (engine + bridge tests) |
| First-event replay on overlay attach & main-thread attach fix | Implemented; unit-tested helper | `latest_cursor_event_replay_returns_only_fresh_events`; overlay attach path needs device check |
| Coordinate system (rotation, density, bounds, overlay origin, hotspots) | Implemented and automated-tested | `coordinate_system_maps_rotation_density_bounds_and_overlay_origin` |
| Persisted default role (Working In Background default) + temporary role return | Implemented and automated-tested | `default_role_is_working_in_background_and_persists_across_reload`, `temporary_role_override_returns_to_default_role`, `cursor_view_temporary_role_and_terminal_feedback_return_to_default` |
| Capability detection & truthful permission/limitation report | Implemented and automated-tested | `cursor_capability_report_is_truthful_about_missing_permissions` |
| Renderer atlas failure fallback | Implemented and automated-tested | `renderer_falls_back_safely_when_atlas_bitmap_is_too_small_or_recycled` |
| Real-device display cutouts, rotation, multi-window & battery profiling | Not applicable | No emulator/ADB/physical device permitted in this environment |
| Bundling third-party DIM v3.2 binaries in public APK | Blocked | No redistribution license bundled with `Premium/Prismatic/` |

## 6. Deferred Real-Device Verification
- Live overlay attach/detach, rotation change, and first-event replay on physical devices.
- Visual fidelity comparison of imported DIM v3.2 atlases vs Windows desktop preview on physical AMOLED/LCD screens.
- Live gesture-to-cursor alignment across portrait/landscape rotation, display cutouts, split-screen multi-window, and 120Hz displays.
- Interactive Android SAF document picker end-to-end import flow.
- Real-device GPU frame-time, thermal, and battery profiling during sustained animations.
