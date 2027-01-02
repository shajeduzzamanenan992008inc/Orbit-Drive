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
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","secondaryColor":"#0D1422","tertiaryColor":"#141F31","clusterBkg":"#0D1422","clusterBorder":"#536176","edgeLabelBackground":"#141F31","fontFamily":"Inter, Segoe UI, Arial, sans-serif"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":46,"rankSpacing":58}}}%%
flowchart TD
    A["Voice / text goal"] e01@--> B["Observe current Android context"]
    B e02@--> C["Plan one bounded step"]
    C e03@--> D{"Safety + freshness gate"}
    D e04@-->|"Authorized"| F["Execute grounded Android action"]
    D e05@-->|"Approval required"| E["Pause and ask the user"]
    D e06@-->|"Blocked / stale"| J["Block action and explain why"]
    E e07@-->|"Approve + revalidate"| C
    E e08@-->|"Reject / stop"| K["Return control to the user"]
    F e09@--> G["Verify the postcondition"]
    G e10@-->|"Verified · complete"| I["Show confirmed result"]
    G e11@-->|"Verified · more steps"| B
    G e12@-->|"Verification failed"| J
    G e13@-->|"User takeover"| K

    classDef input fill:#141F31,stroke:#38E8FF,color:#F4F7FB,stroke-width:2px
    classDef data fill:#102B35,stroke:#35DCFF,color:#F4F7FB,stroke-width:1.8px
    classDef process fill:#14243A,stroke:#568BFF,color:#F4F7FB,stroke-width:1.8px
    classDef decision fill:#241D3B,stroke:#A78BFA,color:#F4F7FB,stroke-width:2px
    classDef success fill:#102C28,stroke:#4DE2B1,color:#F4F7FB,stroke-width:2px
    classDef warning fill:#342B1A,stroke:#FFCA70,color:#F4F7FB,stroke-width:1.8px
    classDef danger fill:#351C28,stroke:#FF647C,color:#F4F7FB,stroke-width:2px
    classDef active stroke:#35DCFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeBlue stroke:#568BFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeMint stroke:#4DE2B1,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeViolet stroke:#A78BFA,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeAmber stroke:#FFCA70,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef inactive stroke:#536176,stroke-width:1.6px
    class A input
    class B,G data
    class C,F process
    class D decision
    class E,K warning
    class I success
    class J danger
    class e01,e02 activeBlue
    class e03,e04,e09 active
    class e05 activeAmber
    class e07 activeViolet
    class e10,e11 activeMint
    %% Explicit blocked, rejected, stale and takeover edges remain static.
    class e06,e08,e12,e13 inactive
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

### Neural core state lifecycle

The native assistant moves through explicit states. Only normal, verified progression is animated; stale verification and user takeover remain static.

```mermaid
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","secondaryColor":"#0D1422","tertiaryColor":"#141F31","clusterBkg":"#0D1422","clusterBorder":"#536176","edgeLabelBackground":"#141F31","fontFamily":"Inter, Segoe UI, Arial, sans-serif"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":46,"rankSpacing":58}}}%%
flowchart LR
    IDLE(["IDLE · ready"])
    LISTEN(["LISTENING · voice input"])
    THINK(["THINKING · plan and reason"])
    EXEC(["EXECUTING · bounded action"])
    VERIFY{"Postcondition verified?"}
    SUCCESS(["SUCCESS · confirmed result"])
    BLOCK(["ERROR · blocked / unverified"])
    TAKE(["USER TAKEOVER · control returned"])

    IDLE e21@--> LISTEN
    LISTEN e22@--> THINK
    THINK e23@--> EXEC
    EXEC e24@--> VERIFY
    VERIFY e25@-->|"Yes · complete"| SUCCESS
    VERIFY e26@-->|"Yes · next step"| THINK
    VERIFY e27@-->|"No / stale"| BLOCK
    EXEC e28@-->|"Stop / take over"| TAKE

    classDef input fill:#141F31,stroke:#38E8FF,color:#F4F7FB,stroke-width:2px
    classDef data fill:#102B35,stroke:#35DCFF,color:#F4F7FB,stroke-width:1.8px
    classDef process fill:#14243A,stroke:#568BFF,color:#F4F7FB,stroke-width:1.8px
    classDef decision fill:#241D3B,stroke:#A78BFA,color:#F4F7FB,stroke-width:2px
    classDef success fill:#102C28,stroke:#4DE2B1,color:#F4F7FB,stroke-width:2px
    classDef warning fill:#342B1A,stroke:#FFCA70,color:#F4F7FB,stroke-width:1.8px
    classDef danger fill:#351C28,stroke:#FF647C,color:#F4F7FB,stroke-width:2px
    classDef active stroke:#35DCFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeBlue stroke:#568BFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeMint stroke:#4DE2B1,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeViolet stroke:#A78BFA,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeAmber stroke:#FFCA70,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef inactive stroke:#536176,stroke-width:1.6px
    class IDLE input
    class LISTEN,THINK data
    class EXEC process
    class VERIFY decision
    class SUCCESS success
    class BLOCK danger
    class TAKE warning
    class e21,e22 activeBlue
    class e23 activeViolet
    class e24 active
    class e25 activeMint
    class e26 activeBlue
    %% Unverified and user-stop paths are intentionally static.
    class e27,e28 inactive
```

### Core action lifecycle

```mermaid
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","actorBkg":"#141F31","actorBorder":"#38E8FF","actorTextColor":"#F4F7FB","actorLineColor":"#536176","signalColor":"#38E8FF","signalTextColor":"#F4F7FB","labelBoxBkgColor":"#241D3B","labelBoxBorderColor":"#A78BFA","labelTextColor":"#F4F7FB","activationBkgColor":"#102B35","activationBorderColor":"#35DCFF"},"sequence":{"diagramMarginX":28,"diagramMarginY":24,"actorMargin":50,"messageMargin":34}}}%%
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
%%{init: {"theme":"base","themeVariables":{"background":"#070B14","primaryColor":"#141F31","primaryTextColor":"#F4F7FB","primaryBorderColor":"#38E8FF","lineColor":"#568BFF","secondaryColor":"#0D1422","tertiaryColor":"#141F31","clusterBkg":"#0D1422","clusterBorder":"#536176","edgeLabelBackground":"#141F31","fontFamily":"Inter, Segoe UI, Arial, sans-serif"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":46,"rankSpacing":58}}}%%
flowchart LR
    A["Task running"] e31@--> B{"User interrupts?"}
    B e32@-->|"Yes · stop"| C["Cancel active and queued work"]
    B e33@-->|"No"| D["Continue current bounded step"]
    C e34@--> E["Invalidate stale approvals and leases"]
    E e35@--> F["Hand control back to the user"]
    F e36@--> G["Resume only after a fresh user request"]

    classDef input fill:#141F31,stroke:#38E8FF,color:#F4F7FB,stroke-width:2px
    classDef data fill:#102B35,stroke:#35DCFF,color:#F4F7FB,stroke-width:1.8px
    classDef process fill:#14243A,stroke:#568BFF,color:#F4F7FB,stroke-width:1.8px
    classDef decision fill:#241D3B,stroke:#A78BFA,color:#F4F7FB,stroke-width:2px
    classDef success fill:#102C28,stroke:#4DE2B1,color:#F4F7FB,stroke-width:2px
    classDef warning fill:#342B1A,stroke:#FFCA70,color:#F4F7FB,stroke-width:1.8px
    classDef danger fill:#351C28,stroke:#FF647C,color:#F4F7FB,stroke-width:2px
    classDef active stroke:#35DCFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeBlue stroke:#568BFF,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeMint stroke:#4DE2B1,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeViolet stroke:#A78BFA,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef activeAmber stroke:#FFCA70,stroke-width:2.6px,stroke-dasharray:8\,5,stroke-dashoffset:900,animation:dash 24s linear infinite
    classDef inactive stroke:#536176,stroke-width:1.6px
    class A,D process
    class B decision
    class C,E danger
    class F,G warning
    class e31 activeBlue
    %% No, stop, and takeover paths are static: interruption is not task success.
    class e32,e33,e34,e35,e36 inactive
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

The visual library contains **121 tracked image files and 98 unique artworks**. The 23 SVG files under `app/src/main/assets/svg/` are byte-identical runtime mirrors of the canonical files in `assets/`; each artwork is displayed only once. All 60 Android persona renders and all 38 root brand/publishing files are accounted for below or in their relevant sections.

### Android persona artwork — all 60 unique renders

These are the original in-app persona resources bundled under `app/src/main/assets/`. Each render appears once; the gallery is grouped by persona and state to keep the source library auditable.

#### Aero

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_happy.webp" alt="Aero — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_hero.webp" alt="Aero — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_hero_happy.webp" alt="Aero — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_hero_listen.webp" alt="Aero — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_hero_think.webp" alt="Aero — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_hero_wave.webp" alt="Aero — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_idle.webp" alt="Aero — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_listen.webp" alt="Aero — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_think.webp" alt="Aero — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aero/aero_wave.webp" alt="Aero — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

#### Aura

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_happy.webp" alt="Aura — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_hero.webp" alt="Aura — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_hero_happy.webp" alt="Aura — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_hero_listen.webp" alt="Aura — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_hero_think.webp" alt="Aura — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_hero_wave.webp" alt="Aura — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_idle.webp" alt="Aura — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_listen.webp" alt="Aura — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_think.webp" alt="Aura — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/aura/aura_wave.webp" alt="Aura — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

#### Lumi

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_happy.webp" alt="Lumi — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_hero.webp" alt="Lumi — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_hero_happy.webp" alt="Lumi — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_hero_listen.webp" alt="Lumi — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_hero_think.webp" alt="Lumi — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_hero_wave.webp" alt="Lumi — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_idle.webp" alt="Lumi — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_listen.webp" alt="Lumi — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_think.webp" alt="Lumi — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/lumi/lumi_wave.webp" alt="Lumi — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

#### Nova

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_happy.webp" alt="Nova — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_hero.webp" alt="Nova — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_hero_happy.webp" alt="Nova — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_hero_listen.webp" alt="Nova — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_hero_think.webp" alt="Nova — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_hero_wave.webp" alt="Nova — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_idle.webp" alt="Nova — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_listen.webp" alt="Nova — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_think.webp" alt="Nova — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/nova/nova_wave.webp" alt="Nova — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

#### Pulse

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_happy.webp" alt="Pulse — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_hero.webp" alt="Pulse — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_hero_happy.webp" alt="Pulse — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_hero_listen.webp" alt="Pulse — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_hero_think.webp" alt="Pulse — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_hero_wave.webp" alt="Pulse — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_idle.webp" alt="Pulse — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_listen.webp" alt="Pulse — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_think.webp" alt="Pulse — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/pulse/pulse_wave.webp" alt="Pulse — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

#### Winged Visor

<table>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_happy.webp" alt="Winged Visor — Happy" width="112"><br><sub>Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_hero.webp" alt="Winged Visor — Hero" width="112"><br><sub>Hero</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_hero_happy.webp" alt="Winged Visor — Hero · Happy" width="112"><br><sub>Hero · Happy</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_hero_listen.webp" alt="Winged Visor — Hero · Listening" width="112"><br><sub>Hero · Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_hero_think.webp" alt="Winged Visor — Hero · Thinking" width="112"><br><sub>Hero · Thinking</sub></td>
</tr>
<tr>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_hero_wave.webp" alt="Winged Visor — Hero · Wave" width="112"><br><sub>Hero · Wave</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_idle.webp" alt="Winged Visor — Idle" width="112"><br><sub>Idle</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_listen.webp" alt="Winged Visor — Listening" width="112"><br><sub>Listening</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_think.webp" alt="Winged Visor — Thinking" width="112"><br><sub>Thinking</sub></td>
  <td align="center" valign="top"><img src="app/src/main/assets/winged_visor/winged_visor_wave.webp" alt="Winged Visor — Wave" width="112"><br><sub>Wave</sub></td>
</tr>
</table>

> The 23 SVG runtime mirrors in `app/src/main/assets/svg/` are byte-for-byte copies of canonical root artwork; they are intentionally not displayed a second time. The Android app continues to use its bundled copies at runtime.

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
