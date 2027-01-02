<a id="top"></a>

<!-- Orbit-Drive repository README. All paths are repository-relative. -->

<p align="center">
  <a href="https://github.com/shajeduzzamanenan992008inc/Orbit-Drive">
    <img src="assets/logo-wordmark.svg" alt="Orbit-Drive" width="480">
  </a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="assets/banner.png">
    <img src="assets/banner.svg" alt="Orbit-Drive — autonomous AI computer-use assistant for Android" width="100%">
  </picture>
</p>

<p align="center">
  <img src="assets/badges.svg" alt="Orbit-Drive platform, stack, version and license badges">
</p>

<p align="center">
  <img src="assets/typing.svg" alt="Agent loop: observe, plan, act and verify" width="92%">
</p>

<p align="center">
  <a href="#overview">Overview</a> ·
  <a href="#capabilities">Capabilities</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#android-build">Build</a> ·
  <a href="#security-and-user-control">Security</a> ·
  <a href="#visual-asset-library">Assets</a> ·
  <a href="#license">License</a>
</p>

<img src="assets/divider-pulse.svg" alt="Animated Orbit-Drive divider" width="100%">

## <a id="overview"></a>Overview

**Orbit-Drive is an Android-first AI computer-use assistant** built with Kotlin and Jetpack Compose. It is designed to help a user express a goal in natural language, observe the current phone context, plan bounded steps, execute authorized interactions, verify their outcomes, and pause or recover when the user changes direction.

The Android application is the primary product. This repository also retains an optional Python loopback MCP bridge, companion scripts, and a separately attributed Linux desktop component; those are not part of the Android APK.

<p align="center">
  <img src="assets/previews/banner.webp" alt="Orbit-Drive visual identity preview" width="100%">
</p>

### Project facts

| Item | Current repository configuration |
|---|---|
| Android application ID | `ai.orbitdrive` |
| Android Gradle namespace | `ai.orbitdrive.agent` |
| Android UI | Kotlin · Jetpack Compose · Material 3 |
| `versionName` / `versionCode` | `4.6.3` / `70` |
| `minSdk` / `targetSdk` / `compileSdk` | `26` / `36` / `36` |
| Java / Kotlin bytecode target | JVM 17 |
| On-device LiteRT-LM native runtime | `arm64-v8a` and `x86_64`; 32-bit devices use the unsupported-runtime fallback path |
| Default screen-control build flag | `ENABLE_SCREEN_CONTROL = false` |
| Default dynamic native-library download flag | `ALLOW_DYNAMIC_SO_DOWNLOAD = false` |
| Primary implementation | [`app/`](app/) |

<img src="assets/divider.svg" alt="Section divider" width="100%">

## <a id="capabilities"></a>Capabilities

<img src="assets/headers/features.svg" alt="Features" width="100%">

<p align="center">
  <img src="assets/features.svg" alt="Orbit-Drive feature overview" width="100%">
</p>

<p align="center">
  <img src="assets/previews/features.webp" alt="Orbit-Drive feature cards preview" width="100%">
</p>

| Capability | What the Android implementation provides |
|---|---|
| Natural voice and text input | Voice sessions, text prompts, language preference including Bangla (`bn-BD`), English and Hindi, and live task redirection. |
| Autonomous task lifecycle | Observable task state and step history across observe, plan, act, verify, recovery and completion phases. |
| Screen understanding | Accessibility-backed UI tree reading and screen/vision adapters; protected content is excluded by safety checks. |
| Grounded interaction | Target resolution, clickable-parent promotion, ambiguity rejection, coordinate freshness checks and post-action verification. |
| Multi-step workflows | Bounded execution, retry budgets, duplicate-action protection, workflow exclusivity and recoverable task state. |
| User takeover | Pause, resume, stop and takeover controls; stale work and bound approvals are invalidated when the execution context changes. |
| Visual guidance | Screen annotations, spotlight/ring/corner styles, floating HUD components and in-app freehand drawing tools. Device-level overlay behavior still requires device verification. |
| Human approval | Consequential actions such as send, payment, purchase, deletion and publishing require explicit, context-bound approval. Password, PIN and OTP entry is blocked. |
| AI runtime options | Cloud/provider integrations and optional on-device LiteRT-LM runtime where a supported native ABI is available. |
| Local MCP bridge | Optional loopback MCP endpoint for authorized local tooling; it is not an exposed public cloud service. |
| Activity and memory | Local task journal, context/memory stores and reset controls with secrets kept separate from personal-memory reset. |

### Interaction principles

1. **Observe before acting.** Actions are grounded in the current screen context rather than assumed coordinates.
2. **Make progress visible.** Task state, current step, verification, recovery and history are observable in the Android UI.
3. **Keep the user in control.** A user can pause, stop, redirect or take over; task restoration does not silently restart cancelled work.
4. **Confirm consequential actions.** Sensitive or external actions require a fresh, context-bound approval.
5. **Report outcomes honestly.** The implementation distinguishes a verified action from a failed, blocked, stale or unverified attempt.



## <a id="architecture"></a>Architecture

The flow diagrams use Orbit-Drive's cyan, blue, violet, mint, amber and coral design tokens. Moving dashed routes indicate only active, authorized progress; blocked, stale, rejected and user-takeover routes remain static. The two animated SVG companions below provide a browser-rendered motion fallback alongside the editable Mermaid source.

<img src="assets/headers/how-it-works.svg" alt="How it works" width="100%">

<p align="center">
  <img src="assets/agent-demo.svg" alt="Illustrative step-by-step Orbit-Drive agent interaction" width="100%">
</p>

The core Android workflow is coordinated by the computer-use engine and its safety boundary. Individual adapters provide observations and dispatch platform actions; the UI consumes observable state rather than inventing execution results.

<p align="center">
  <img src="assets/flowcharts/execution-flow-animated.svg" alt="Animated Orbit-Drive execution flow: observe, plan, safety-check, execute and verify, with blocked and approval paths kept distinct" width="100%">
</p>

```mermaid
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","secondaryColor":"#241D3B","tertiaryColor":"#0D1422","clusterBkg":"#0D1422","clusterBorder":"#568BFF","edgeLabelBackground":"#141F31","fontFamily":"Inter, Segoe UI, Arial, sans-serif"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":48,"rankSpacing":60}}}%%
flowchart TD
    A["Voice / text goal"] e1@--> B["Observe current Android context"]
    B e2@--> C["Plan a bounded step"]
    C e3@--> D{"Safety + freshness gate"}
    D e4@-->|Authorized| F["Execute grounded action"]
    D e5@-->|Approval required| E["Pause and request user approval"]
    D e6@-->|Blocked or stale| J["Block action and explain why"]
    E e7@-->|Approve + revalidate| C
    E e8@-->|Reject / stop| K["Return control to user"]
    F e9@--> G["Verify the postcondition"]
    G e10@-->|Verified · complete| I["Show confirmed result"]
    G e11@-->|Verified · more steps| B
    G e12@-->|Verification failed| J
    G e13@-->|User takeover| K

    e1@{ animation: slow }
    e2@{ animation: slow }
    e3@{ animation: fast }
    e4@{ animation: fast }
    e5@{ animate: false }
    e6@{ animate: false }
    e7@{ animation: slow }
    e8@{ animate: false }
    e9@{ animation: fast }
    e10@{ animation: fast }
    e11@{ animate: false }
    e12@{ animate: false }
    e13@{ animate: false }

    classDef input fill:#141F31,stroke:#38E8FF,color:#F4F7FB,stroke-width:2px
    classDef data fill:#102B35,stroke:#35DCFF,color:#F4F7FB,stroke-width:1.8px
    classDef process fill:#14243A,stroke:#568BFF,color:#F4F7FB,stroke-width:1.8px
    classDef decision fill:#241D3B,stroke:#A78BFA,color:#F4F7FB,stroke-width:2px
    classDef success fill:#102C28,stroke:#4DE2B1,color:#F4F7FB,stroke-width:2px
    classDef warning fill:#342B1A,stroke:#FFCA70,color:#F4F7FB,stroke-width:1.8px
    classDef danger fill:#351C28,stroke:#FF647C,color:#F4F7FB,stroke-width:2px
    classDef active stroke:#35DCFF,stroke-width:2.4px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef inactive stroke:#536176,stroke-width:1.6px
    class A input
    class B,G data
    class C,F process
    class D decision
    class I success
    class E,K warning
    class J danger
    class e1,e2,e3,e4,e7,e9,e10 active
    class e5,e6,e8,e11,e12,e13 inactive
```

<p align="center">
  <img src="assets/architecture.svg" alt="Orbit-Drive architecture overview" width="100%">
</p>

<p align="center">
  <img src="assets/orbit-map.svg" alt="Orbit-Drive system capability map" width="100%">
</p>

### Android package map

| Package | Responsibility |
|---|---|
| `agent/` | Phone agent backend and media/file hub |
| `automation/` | Voice navigation, playback, app-specific helpers and rule engine |
| `brain/` | Routing, context memory, provider/model discovery and local runtime loading |
| `capabilities/` | Contacts, file operations, image tools, macros and system settings |
| `computeruse/` | Unified computer-use models, observation, grounding, execution and verification |
| `control/` | Single-flight execution gate, pause and takeover controls |
| `core/` | Preferences, identity, policy, memory stores and encrypted preferences |
| `holo/` / `overlay/` | Holographic HUD, visual annotations and overlay infrastructure |
| `mcp/` / `service/` | Local MCP endpoint, foreground service, Quick Settings tile and receivers |
| `screen/` / `accessibility/` | Screen tree, target resolution, gestures and accessibility integration |
| `security/` | Safety floor, untrusted screen-data handling and approval-token checks |
| `vision/` / `voice/` | Screen memory/streaming, live audio, provider sockets and speech output |
| `ui/` | Compose screens, theme, settings, task panels and visual components |

### Core action lifecycle

```mermaid
sequenceDiagram
    participant U as User
    participant UI as Compose UI
    participant E as Computer-use engine
    participant S as Safety guard
    participant OS as Android adapters
    U->>UI: Voice or text goal
    UI->>E: Submit goal / redirect
    E->>OS: Observe screen context
    OS-->>E: Current observation + targets
    E->>S: Validate action, target and freshness
    alt Approval required
        S-->>UI: Pause with approval request
        UI-->>U: Explain action and ask
        U->>UI: Approve or reject
        UI->>E: Bound approval decision
    else Blocked
        S-->>UI: Block reason
    else Authorized
        S-->>E: Authorized request
        E->>OS: Execute bounded action
        OS-->>E: Dispatch result
        E->>OS: Verify postcondition
        OS-->>E: Verification evidence
    end
    E-->>UI: Updated task state and timeline
    UI-->>U: Show result / allow takeover
```

### User takeover and interruption

A user interruption is not task success. The **No** branch remains static, while the takeover route is highlighted separately so that an interrupted action is never presented as completed.

<p align="center">
  <img src="assets/flowcharts/user-takeover-animated.svg" alt="Animated Orbit-Drive user takeover flow: interrupt, cancel active work, invalidate stale approvals and return control to the user" width="100%">
</p>

```mermaid
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","secondaryColor":"#241D3B","tertiaryColor":"#0D1422","clusterBkg":"#0D1422","clusterBorder":"#568BFF","edgeLabelBackground":"#141F31","fontFamily":"Inter, Segoe UI, Arial, sans-serif"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":48,"rankSpacing":60}}}%%
flowchart LR
    A["Task running"] e1@--> B{"User interrupts?"}
    B e2@-->|Yes| C["Cancel active and queued work"]
    B e3@-->|No| D["Continue current bounded step"]
    C e4@--> E["Invalidate stale approvals and leases"]
    E e5@--> F["Hand control back to the user"]
    F e6@--> G["Resume only after a fresh user request"]

    e1@{ animation: slow }
    e2@{ animation: fast }
    e3@{ animate: false }
    e4@{ animation: fast }
    e5@{ animation: slow }
    e6@{ animate: false }

    classDef process fill:#14243A,stroke:#568BFF,color:#F4F7FB,stroke-width:1.8px
    classDef decision fill:#241D3B,stroke:#A78BFA,color:#F4F7FB,stroke-width:2px
    classDef active stroke:#35DCFF,stroke-width:2.4px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef inactive stroke:#536176,stroke-width:1.6px
    classDef warning fill:#342B1A,stroke:#FFCA70,color:#F4F7FB,stroke-width:2px
    class A,D process
    class B decision
    class C,E,F,G warning
    class e1,e2,e4,e5 active
    class e3,e6 inactive
```

### Main implementation references

- [`AndroidComputerUseEngine.kt`](app/src/main/java/ai/orbitdrive/agent/computeruse/AndroidComputerUseEngine.kt)
- [`ComputerUseModels.kt`](app/src/main/java/ai/orbitdrive/agent/computeruse/ComputerUseModels.kt)
- [`VisualGroundingAndObservation.kt`](app/src/main/java/ai/orbitdrive/agent/computeruse/VisualGroundingAndObservation.kt)
- [`SafetyFloorAndTaintGuard.kt`](app/src/main/java/ai/orbitdrive/agent/security/SafetyFloorAndTaintGuard.kt)
- [`LiveAgentActivityPanel.kt`](app/src/main/java/ai/orbitdrive/agent/ui/LiveAgentActivityPanel.kt)
- [`OrbitDriveTheme.kt`](app/src/main/java/ai/orbitdrive/agent/ui/theme/OrbitDriveTheme.kt)
- [Architecture documentation](docs/architecture.md)

<p align="center"><a href="#top">↑ Back to top</a></p>



## <a id="android-build"></a>Android build and installation

<img src="assets/headers/installation.svg" alt="Installation" width="100%">

### Requirements

- JDK 17 or newer
- Android SDK Platform 36 and Build Tools available through Android Studio / SDK Manager
- Android Gradle wrapper included in the repository
- For device interaction tests: an Android 8.0+ phone or emulator; see [`docs/device-testing.md`](docs/device-testing.md)

### Build the default debug APK

```bash
# macOS / Linux
./gradlew :app:assembleDebug

# Windows PowerShell
.\gradlew.bat :app:assembleDebug
```

APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The default build keeps screen control disabled and does not merge the restricted sideload manifest.

### Optional authorized screen-control build

For local testing on a device you own or are explicitly authorized to control:

```bash
./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true
```

This opt-in configuration merges `app/src/sideload/AndroidManifest.xml`. Android Accessibility, overlay and other special access still require the user to enable the relevant controls explicitly in system settings. Do not use this configuration as the Google Play distribution build.

### Release signing

Release packaging fails closed unless all four environment variables are set and the keystore file exists:

```text
ORBITDRIVE_KEYSTORE_PATH
ORBITDRIVE_KEYSTORE_PASSWORD
ORBITDRIVE_KEY_ALIAS
ORBITDRIVE_KEY_PASSWORD
```

Never place signing secrets in the repository or README. See [`docs/GOOGLE_PLAY_READINESS.md`](docs/GOOGLE_PLAY_READINESS.md) for distribution tracks and remaining submission tasks.



## <a id="commands"></a>Commands and local MCP bridge

<img src="assets/headers/commands.svg" alt="Commands" width="100%">

The optional Python listener connects local tools to the phone's loopback MCP service. It requires a running, authorized Android endpoint and a bearer token. It is not required to build or run the Android application.

```bash
# Windows
Start-OrbitDrive.bat

# macOS
./Start-OrbitDrive.command

# Direct Python launch
python3 antigem_live_listener.py
```

### Environment variables

| Variable | Purpose |
|---|---|
| `ORBITDRIVE_MCP_TOKEN` | Bearer token for the local MCP service |
| `ORBITDRIVE_TOKEN_FILE` | File containing the bearer token; default `~/.orbitdrive_token` |
| `ORBITDRIVE_ADB_TARGET` | Optional Wireless ADB target (`ip:port`) |
| `ORBITDRIVE_URL` | MCP endpoint used by the local pairing helper; default `http://127.0.0.1:8789/mcp` |

Pair supported local CLI clients only after the phone service is running and the token is configured:

```bash
./pair_antigem_all_agents.sh "<your-bearer-token>"
```

**Security note:** keep the MCP endpoint loopback/private, protect the bearer token, and do not expose the listener to an untrusted network. Do not paste real tokens into issues, logs, screenshots or chat transcripts.





## <a id="security-and-user-control"></a>Security and user control

<img src="assets/headers/security.svg" alt="Security" width="100%">

Orbit-Drive treats computer-use actions as privileged operations. The Android implementation includes the following safeguards:

- Password, PIN and OTP targets are excluded or blocked by the safety boundary.
- Consequential actions use single-use, context-bound human approval tokens.
- Third-party screen text is treated as untrusted data and wrapped before it enters prompt context.
- Target and coordinate freshness is checked to prevent stale-screen interaction.
- Bounded execution, duplicate-action limits, no-op detection and timeouts constrain task loops.
- Stop/takeover cancels active work and invalidates stale approvals.
- The default Play-safe build keeps restricted screen-control functionality opt-in.
- App backup is disabled and cleartext network traffic is disabled by the Android manifest policy; local loopback handling is configured separately.

<p align="center">
  <img src="assets/previews/agent-demo.webp" alt="Agent interaction preview" width="100%">
</p>

Read [`SECURITY.md`](SECURITY.md), [`docs/privacy-data-lifecycle.md`](docs/privacy-data-lifecycle.md), and [`docs/GOOGLE_PLAY_READINESS.md`](docs/GOOGLE_PLAY_READINESS.md) before enabling privileged features or distributing a build.

### Verification status

The repository contains JVM/Robolectric tests and a device instrumentation probe. A passing JVM test does not prove Android accessibility, screen capture, microphone, overlay, GPU inference or real-device behavior. Physical-device/emulator checks are separately specified in [`docs/device-testing.md`](docs/device-testing.md); Google Play approval is not claimed by this README.



## Testing and quality checks



```bash
# Android JVM / Robolectric tests
./gradlew :app:testDebugUnitTest --continue

# Android lint
./gradlew :app:lintDebug

# Compile the Android instrumentation probe (screen-control configuration)
./gradlew :app:compileDebugAndroidTestKotlin -Porbitdrive.enableScreenControl=true

# Python bridge tests
python3 -m unittest discover -s test -p "test_*.py" -v

# MCP endpoint test (requires a running phone endpoint and token)
ORBITDRIVE_TOKEN="<your-token>" bash test/test_orbitdrive_mcp.sh
```

The legacy desktop test archive is intentionally separate under [`test/legacy_desktop/`](test/legacy_desktop/). Use the active test commands above rather than interpreting every historical desktop script as part of the Android test suite.



## <a id="roadmap"></a>Roadmap and release readiness

<img src="assets/headers/roadmap.svg" alt="Roadmap" width="100%">

Current engineering work is tracked in the repository's release and device-verification documents. The next proof points are real-device validation of voice/microphone continuity, accessibility lifecycle, screen-capture consent and revocation, overlay insets, takeover timing, and supported on-device model inference.

- [Public release readiness gate](docs/PUBLIC_RELEASE_READINESS.md)
- [Google Play readiness](docs/GOOGLE_PLAY_READINESS.md)
- [Device testing and acceptance plan](docs/device-testing.md)
- [Changelog](CHANGELOG.md)



## Repository layout

```text
Orbit-Drive/
├── app/                         # Primary Android Kotlin / Jetpack Compose app
│   ├── src/main/java/            # Android source
│   ├── src/main/assets/           # Persona artwork, fonts and bundled web assets
│   ├── src/main/res/              # Android drawable, font, mipmap and XML resources
│   ├── src/test/                  # JVM / Robolectric tests
│   └── src/androidTest/           # Instrumentation device probe
├── assets/                       # Repository / README visual identity pack
│   ├── headers/                  # Section header illustrations
│   ├── previews/                 # Static WebP preview renders
│   └── README-usage.md            # Asset display and regeneration notes
├── antigem_live_listener.py      # Optional Python loopback MCP bridge
├── server/                       # Optional TTS and launch helpers
├── docs/                         # Architecture, release, privacy and device docs
├── test/                         # Active bridge tests + archived desktop tests
├── linux/                        # Separately attributed optional Linux component
├── engine/                       # Retained legacy / auxiliary Python modules
├── features/                     # Retained legacy / auxiliary scripts
└── tools/                        # Build, audit and historical engineering tools
```



## <a id="contributing"></a>Contributing

<img src="assets/headers/contributing.svg" alt="Contributing" width="100%">

Contributions should preserve the Android-first architecture, safety boundaries, opt-in permission model and existing tests. Before opening a pull request:

1. Read [`CONTRIBUTING.md`](CONTRIBUTING.md) and [`SECURITY.md`](SECURITY.md).
2. Keep changes scoped; do not weaken approval, protected-screen or user-takeover controls.
3. Run the relevant Android tests, lint and bridge checks.
4. Include reproducible evidence and state clearly what was not tested on a physical device.

Please do not include API keys, bearer tokens, signing keys, personal screen captures or other secrets in commits or issues.



## <a id="visual-asset-library"></a>Brand and publishing assets

The existing repository artwork is placed in the sections where it best explains the product. Every tracked visual file—including the two dedicated animated flowchart SVGs—is referenced **exactly once** across this README; no artwork is repeated.

<p align="center">
  <img src="assets/app-icon.svg" alt="app icon" width="120">
  <img src="assets/apple-touch-icon.png" alt="apple touch icon" width="120">
  <img src="assets/favicon-16.png" alt="favicon 16" width="120">
  <img src="assets/favicon-32.png" alt="favicon 32" width="120">
  <img src="assets/favicon-48.png" alt="favicon 48" width="120">
  <img src="assets/favicon.svg" alt="favicon" width="120">
  <img src="assets/icon-192.png" alt="icon 192" width="120">
  <img src="assets/icon-512.png" alt="icon 512" width="120">
  <img src="assets/logo.png" alt="logo" width="120">
  <img src="assets/logo.svg" alt="logo" width="120">
  <img src="assets/social-preview.png" alt="social preview" width="100%">
  <img src="assets/social-preview.svg" alt="social preview" width="100%">
</p>

- [ICO favicon](assets/favicon.ico) — linked as a file because GitHub Markdown does not reliably render ICO images.
- [Animated browser asset preview](assets/preview.html)
- [Asset usage guide](assets/README-usage.md): reduced-motion fallback, SVG animation support, favicon use and regeneration instructions.

> **Asset rights:** `THIRD_PARTY_NOTICES.md` records unresolved rights-confirmation items for some bundled persona and media artwork. A file's presence in the repository is not, by itself, proof of redistribution rights.

## <a id="license"></a>License and third-party notices

<img src="assets/headers/license.svg" alt="License" width="100%">

Orbit-Drive's root [`LICENSE`](LICENSE) is a **custom Attribution–Non-Commercial–ShareAlike license**. It is **not** an OSI-approved Open Source license. Commercial use requires a separate prior written license from the licensor. Third-party software, fonts, model weights, icons and media remain under their own licenses and terms; the root license does not relicense them.

Review [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for dependency notices, font licenses, desktop component attribution questions and unresolved bundled-media provenance. This README is project documentation, not legal advice.

---

<p align="center">
  <img src="assets/footer.svg" alt="Orbit-Drive — observe, understand, act and verify" width="100%">
</p>

<p align="center">
  <sub>Orbit-Drive · Android-first AI computer-use assistant · Built with Kotlin and Jetpack Compose</sub>
</p>

<p align="center"><a href="#top">↑ Back to top</a></p>
