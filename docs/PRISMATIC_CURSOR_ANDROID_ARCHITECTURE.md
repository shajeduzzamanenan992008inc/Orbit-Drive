# Orbit-Drive — Prismatic Cursor Android Architecture

This document explains why the Prismatic Cursor did not work reliably on Android, how it is
now wired into the real computer-use lifecycle, and which Android platform limits remain.
It complements `docs/PRISMATIC_CURSOR_SYSTEM.md` (asset pipeline and licensing).

## 1. Root Causes Found

| # | Root cause | File / function (before fix) | Effect |
|---|---|---|---|
| 1 | First cursor event was dropped | `McpService.kt` `McpState._cursorEvents` (`replay = 0`) + `OrbitDriveAccessibilityService.attachCursorOverlaySafely()` / `OverlayService.observeState()` attached the collector asynchronously | Cursor did not appear on the first tap/action after service connect, wake, or overlay re-attach. |
| 2 | Main-thread tap preview never attached the cursor overlay | `OrbitDriveAccessibilityService.previewTap()` returned early on the main thread before `attachCursorOverlaySafely()` / fallback | After sleep/wake or service reconnect the visual cursor could stay absent for all main-thread taps. |
| 3 | Real computer-use actions were not connected to cursor positioning | `AndroidComputerActionExecutor.execute()` and `AndroidComputerUseEngine.executeAuthorizedStep()` executed actions without calling `notifyCursorPoint` | Cursor role could change, but the arrow was never moved to the action coordinates and no honest success/failure state was emitted by the engine. |
| 4 | Cursor state was not synchronized for pause / takeover / cancel / stop | `AndroidComputerUseEngine.pause()`, `emergencyStop()`, `triggerUserTakeover()`, `onUserInteractionDetected()` updated `_taskState` directly, bypassing `transitionTo()` (the only place that drove `PrismaticCursorRoleRouter`) | Cursor stayed on a stale role (for example BUSY or an action role) after the real engine had stopped. |
| 5 | Terminal feedback was never cleared | `OrbitDriveCursorView.setFeedback()` stored `VERIFIED_SUCCESS` / `FAILED` forever | Cursor kept showing green/red after the interaction ended. |
| 6 | Temporary role override could desynchronize router and view | `OrbitDriveCursorView.point()` wrote `activeRole` locally and called debounced `updateRole()` | View and router could disagree; returning to the default role was not guaranteed. |
| 7 | Default role was not configurable or persisted | `PrismaticCursorSettings` had no `defaultRole`; router hard-coded `WORKING_IN_BACKGROUND` | User could not persist a resting role; other subsystems could not reset to the persisted default. |
| 8 | Rotation / resize left stale cursor pixels | `OrbitDriveCursorView.onSizeChanged()` kept old coordinates; `OrbitDriveAccessibilityService` had no `onConfigurationChanged()` | After portrait/landscape change the cursor could be drawn at old, wrong coordinates. |
| 9 | Imported atlas frame could fail to draw with no fallback | `PrismaticCursorRenderer.drawCursor()` drew atlas frame without bounds check or exception guard | Corrupt/mismatched atlas frames could throw or draw nothing instead of using the procedural fallback. |
| 10 | Overlay capability was not reported truthfully | No capability model existed | User could not tell whether the cursor was a visual-only overlay, an app-local preview, or backed by real Accessibility gesture input. |

## 2. Architecture

```
AI request (voice / text / planner / provider adapters)
        |
        v
AndroidComputerUseEngine.executeAuthorizedStep()
   - ground target -> validate -> safety gate -> epoch re-check
   - PrismaticCursorRoleRouter role update (action role)
   - PrismaticCursorActionBridge.onActionStarted()  -> move cursor to real target
        |
        v
ComputerActionExecutor (AndroidComputerActionExecutor)  -- real action execution
        |
        v
verify / detect screen change / cancellation check
   - PrismaticCursorRoleRouter.reportActionOutcome(dispatched, verified)
   - PrismaticCursorActionBridge.onActionFinished()  -> honest success / failure / unconfirmed
   - blocked / confirmation / interrupted paths -> onActionBlocked / onConfirmationRequired / onActionInterrupted
        |
        v
McpState.notifyCursorPoint()  ->  CursorEvent(atMs, xPx, yPx, press, role, feedback)
        |
        +--> OrbitDriveAccessibilityService  (TYPE_ACCESSIBILITY_OVERLAY, primary)
        |       deliverCursorEvent() + fresh-event replay on attach
        +--> OverlayService                   (TYPE_APPLICATION_OVERLAY, fallback)
                deliverCursorEvent() + fresh-event replay on attach
        |
        v
OrbitDriveCursorView.point()
   - CursorCoordinateSystem.displayToOverlayLocal()  (display px -> overlay-local px)
   - PrismaticCursorRoleRouter.beginTemporaryRole() / endTemporaryRole()
   - glide ValueAnimator, press ripple, callout, flip near edges
        |
        v
PrismaticCursorRenderer.drawCursor()
   - imported PNG sprite atlas frame (bounds-checked) or procedural Prismatic vector fallback
   - hotspot aligned to exact tip pixel, density/size scaled, opacity applied
```

### Safety invariant

`PrismaticCursorActionBridge` is a one-way visual bridge. It only calls
`McpState.notifyCursorPoint()`, `McpState.clearCursor()`, and `PrismaticCursorRoleRouter`
functions. It holds no reference to any executor and can never execute, retry, or invent a
computer-use action. `press = true` and `VERIFIED_SUCCESS` are emitted only when the action
was both dispatched and verified.

## 3. Rendering Pipeline

- **Primary overlay**: `TYPE_ACCESSIBILITY_OVERLAY` full-screen, non-focusable, touch-passthrough
  window (`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`,
  `PixelFormat.TRANSLUCENT`, `fitInsetsTypes = 0`, cutout mode `ALWAYS` on API 30+).
- **Fallback overlay**: `TYPE_APPLICATION_OVERLAY` with the same flags when Accessibility is not
  connected but `SYSTEM_ALERT_WINDOW` is granted.
- **App-local**: in-app settings preview (`PrismaticPreviewView`) always works, including
  Play-safe builds.
- **Atlas path**: local user-imported PNG sprite atlas (converted offline from `.ani`/`.cur` by
  `tools/convert_prismatic_cursors.py`). Source `.ani`/`.cur` files are never bundled or renamed.
  Frame rect is bounds-checked against the bitmap; any failure falls back to procedural art.
- **Animation**: frame timing from `sequence` + `durationsMs`, multiplied by `animationSpeed`;
  reduced motion / animation disabled locks to frame 0. Frames are pumped with
  `postInvalidateOnAnimation()` only while visible, attached, unpaused, and animatable.
- **Hotspot**: `PrismaticCursorMath.computeHotspotOffsetPx()` aligns the frame hotspot to the
  exact target pixel; near the right/bottom edge the cursor flips around the hotspot.

## 4. Role Mapping (all 17 primary roles from DIM v3.2 INF)

| Role | Wire ID | Real trigger |
|---|---|---|
| Working In Background | `WORKING_IN_BACKGROUND` | **Built-in default.** Idle, completed, observing, planning, recovering, wait-for-state. Restored after every temporary override. |
| Normal Select | `NORMAL_SELECT` | User-selectable resting role only. Never used during normal idle unless the user explicitly chose it as default. |
| Precision Select | `PRECISION_SELECT` | READ_SCREEN, CAPTURE_SCREEN, precision/crosshair hints |
| Help Select | `HELP_SELECT` | LISTENING, WAITING_CONFIRMATION, human confirmation required |
| Text Select | `TEXT_SELECT` | TYPE_TEXT, CLEAR_TEXT, FOCUS_FIELD, PRESS_ENTER |
| Link Select | `LINK_SELECT` | TAP, SELECT_ELEMENT |
| Busy | `BUSY` | Engine EXECUTING / VERIFYING |
| Unavailable | `UNAVAILABLE` | PAUSED, USER_TAKEOVER, safety-blocked, interrupted, CANCEL_ACTION |
| Move | `MOVE` | DRAG_DROP |
| Vertical Resize | `VERTICAL_RESIZE` | SWIPE/SCROLL down/up |
| Horizontal Resize | `HORIZONTAL_RESIZE` | SWIPE/SCROLL left/right |
| Diagonal Resize 1 / 2 | `DIAGONAL_RESIZE_1` / `DIAGONAL_RESIZE_2` | SWIPE/SCROLL diagonal, zoom in/out hints |
| Alternate Select | `ALTERNATE_SELECT` | LONG_PRESS |
| Handwriting | `HANDWRITING` | Freehand drawing mode |
| Location Select | `LOCATION_SELECT` | OPEN_APP, OPEN_SETTING |
| Person Select | `PERSON_SELECT` | Contact/call/person targets |
| Help / others | see above | All 17 source assets exist as `.ani` in `Premium/Prismatic/`; bonus variants remain cataloged in `PrismaticBonusCatalog`. |

## 5. Coordinate System

Single documented convention (`CursorCoordinateSystem`):

1. **Display space** — raw physical display pixels in the current rotation, origin at the full
   display top-left (including cutout/inset area). Same space as `AccessibilityNodeInfo`
   `getBoundsInScreen()`, `CoordinateMapper`, and the full-screen cursor overlay window.
2. **Overlay-local space** — `display - View.getLocationOnScreen()`, clamped to the overlay
   bounds. `OrbitDriveCursorView.point()` uses `CursorCoordinateSystem.displayToOverlayLocal()`.
3. **Normalized space** — 0..1000 portrait-oriented AI coordinates mapped to rotated display
   pixels by `CursorCoordinateSystem.normalizedToDisplay()`, which delegates to
   `VisualGroundingAndObservation.mapNormalizedToDisplayPixels()` (rotation 0/90/180/270).

Supports portrait, landscape, rotation, different sizes, densities (`dpToPx`/`pxToDp`), cutouts
and edge insets (window origin subtraction), and edge clamping.

## 6. Computer-Use Integration

Wired in `AndroidComputerUseEngine.executeAuthorizedStep()`:

- **Before dispatch**: `PrismaticCursorActionBridge.onActionStarted()` moves the cursor to the
  grounded target center or normalized coordinate (rotation-aware) with `DISPATCHING` feedback.
  It never presses.
- **After verification**: `reportActionOutcome(dispatched, verified)` and
  `onActionFinished()` emit:
  - dispatched + verified → `VERIFIED_SUCCESS`, press ripple at target (swipe/drag end point)
  - not dispatched → `FAILED`, no press
  - dispatched but unverified → no success color, no press
- **Blocked** (invalid coordinate, safety hard-deny, ambiguous/not-found target) →
  `onActionBlocked()` = `UNAVAILABLE` + `FAILED`, no press; executor is never called.
- **Confirmation required** → `onConfirmationRequired()` = `HELP_SELECT`, no press.
- **Interrupted / cancelled / paused** → `onActionInterrupted()` = `UNAVAILABLE`, feedback
  `NONE`, no press.
- **User takeover / emergency stop** → `onUserTakeover()` clears cursor and sets `UNAVAILABLE`.
- **Terminal engine states** → `syncCursorForState()` returns to the configured default role
  (Working In Background) and clears feedback.

This bridge sits in the existing engine, so voice, text, planners, and every provider adapter
(Gemini, Claude, DeepSeek, OpenAI, custom compatible) use the same cursor/action interface.
The cursor engine has no provider credentials or API-key logic.

## 7. Android Permission Requirements and Limitations

| Capability | Requirement | If missing |
|---|---|---|
| Global cursor overlay (primary) | User enables Orbit-Drive Accessibility service (opt-in screen-control build) | Falls back to app overlay |
| Global cursor overlay (fallback) | `SYSTEM_ALERT_WINDOW` ("Display over other apps") granted by user | App-local preview only |
| Real input injection (tap/swipe/type) | Accessibility service + Screen Control feature enabled + Act mode + safety gates | Cursor is visual-only; no fake actions |
| Screen capture | Explicit MediaProjection consent per session (opt-in build) | Not captured |
| Play-safe default build | `BuildConfig.ENABLE_SCREEN_CONTROL = false` | No overlay/accessibility services registered; in-app preview works |

Android has no desktop-equivalent global hardware pointer. The cursor overlay is a visual
layer only; actual input happens through the existing Accessibility gesture/action path.
`PrismaticCursorCapabilities.inspect(context)` reports the exact active presentation, the
missing permission/limitation, and a safe alternative, shown in the cursor settings panel.

## 8. Lifecycle and Performance

- Overlay attach is idempotent (`isAttachedToWindow` guard); detach cancels collectors and
  removes the view (`hideNow()` + `removeViewImmediate`).
- Rotation/config change hides stale cursor pixels (`onConfigurationChanged` in both services,
  `onSizeChanged` in the view).
- Fresh-event replay recovers events emitted while the overlay was detached (1.5 s window).
- Animations stop when hidden, detached, paused (app foreground), or reduced motion is on.
- Terminal success/failure feedback auto-clears after 1.6 s.
- Imported atlas bitmaps use an 8 MB `LruCache` and are evicted on trim memory.
- No continuous background rendering without a visible cursor event.

## 9. Automated Test Evidence

`app/src/test/java/ai/orbitdrive/agent/PrismaticCursorIntegrationTest.kt` covers:

- coordinate mapping for rotations 0/90/180/270, bounds clamping, overlay origin subtraction,
  density conversion, display-size rotation swap, hotspot alignment;
- Working In Background default role, persistence across reload, restore-defaults fallback,
  invalid-role fallback, settings validation;
- temporary role override and return to default, manual preview behavior, view autoreturn and
  feedback auto-clear;
- action bridge movement, honest success/failure/unconfirmed outcomes, rotation-aware swipe end
  point, blocked/interrupted/confirmation states, user takeover clearing;
- proof that cursor view + bridge never execute a computer-use action;
- fresh cursor event replay window;
- renderer fallback on out-of-bounds/recycled atlas bitmap;
- engine-level success, failure, safety-blocked (executor never called), and interrupted paths.

Existing `PrismaticCursorSystemTest` remains in place (17 roles, atlas math, pack manifest,
renderer stress, Play-safe invariant).

### Executed results (this environment: Windows, Android SDK compileSdk 36)

- Cursor suites (`PrismaticCursorSystemTest` 8 + `PrismaticCursorIntegrationTest` 14):
  **22/22 passed, 0 failed, 0 skipped**.
- Full available unit suite (`:app:testDebugUnitTest`, 78 suites): **522 tests, 518 passed,
  4 failed, 0 errors, 0 skipped**. The 4 failures are outside the cursor system and are
  pre-existing/environmental: two `McpBackendVerificationTest` expectations in
  phone-macro / brand-label code not touched by this work, one `ReleaseReadinessAuditTest`
  Windows invalid-filename `IOException`, and one `RuntimeIntegrityTest` Windows symlink
  privilege error (`A required privilege is not held by the client`).
- `:app:compileDebugKotlin` and `:app:compileDebugUnitTestKotlin`: **BUILD SUCCESSFUL**
  (only existing Kotlin warnings; no errors).
- `:app:lintDebug`: **BUILD SUCCESSFUL** (report: `app/build/reports/lint-results-debug.html`).
- No physical device, emulator, or ADB was used.

## 10. Remaining Android Platform Limitations

- Visual cursor only: no global hardware pointer on Android.
- Global overlay requires user-granted Accessibility or overlay permission; Play-safe builds
  show only in-app preview.
- Multi-window / split-screen and gesture-navigation insets need real-device visual verification.
- Real-device 90/120 Hz frame timing, thermal, and battery behavior require device testing.
- Real gesture-to-pixel alignment under display cutouts and foldables requires device testing.
