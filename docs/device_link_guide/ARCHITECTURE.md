# One executable, shared networking, native controls

[Device Link](README.md) · [Protocol](PROTOCOL.md) · [Runtime phase](DL01.md)

The new package belongs inside the existing Go module at agy_ide_bridge/pkg/devicelink. Build it into agy_ide_bridge for each platform and CPU. Do not add a separate Link program, second embedded Go runtime or separate Kotlin QUIC stack. A JVM process still runs desktop UI. Android keeps its app process. Agents, system media components, browser-launched native hosts and existing optional tools may have their own processes.

```mermaid
flowchart TB
    KA[Android Kotlin UI and device APIs] <-->|private IPC| A
    KD[Desktop Kotlin UI and device APIs] <-->|private IPC| D
    subgraph Phone
        A[Bridge with Device Link] --> AP[Local agents if enabled]
    end
    subgraph Computer
        D[Bridge with Device Link] --> DP[Local agents if enabled]
    end
    subgraph VPS
        V[Same bridge in headless mode] --> VP[Authorized projects and agents]
    end
    A <-->|one paired session| D
    A <-->|separate paired session| V
    D <-->|separate paired session| V
```

Each edge has two independent permission directions. Nothing routes from phone to VPS through a PC by implication. Local app requests keep their existing fast path. A remote request arrives at the owning Go registry, which authorizes and dispatches a named operation to a service or an available platform adapter. The registry never forwards arbitrary TCP destinations.

## Runtime roles

| Proposed invocation or state | Initialize | Avoid |
|---|---|---|
| Existing ordinary bridge, Link off | Current configured local agents and services | Link discovery, listeners, peer dialing, timers and callbacks |
| Full runtime with Device Link enabled | Same process plus selected Link features | Extra Link executable or service per peer |
| Proposed --link-only | Private IPC, minimum secure state and requested Link connections | Interactive CLI resolution, hub, agent patching, agent installers, full HTTP handlers, models, terminal startup and full Termux setup |
| Proposed --headless with Link enabled by explicit configuration | Host policy, operator controls, configured agents, workspaces and listener | Kotlin, UI assumptions, interactive prompts, camera, clipboard and unsolicited discovery |
| Existing --native-host or Chrome extension origin | Chrome framing and the existing per-user IPC client only | Banner, Link setup, stdout logs and hub |
| Existing relocate-debs and maintenance operations | Existing short-lived behavior only | Network activation or service side effects |

See [DL01](DL01.md#source-handoff) for implemented options and lifecycle control. The table also includes later capabilities. The [DL02 adapter](DL02.md#source-handoff) uses inherited pipes for authenticated local state and provider streams. Use [DL03](DL03.md#source-handoff) for enrollment and [DL04](DL04.md#source-handoff) for authenticated sessions. The [DL09 registry](DL09.md#source-handoff) offers separately authorized metadata, manager running state, project names and project updates. Remote agent execution and hardware callbacks remain unavailable. Prefer one running owner per user, installation and profile. For local-only to full transitions enable Link dynamically. For link-only to full transitions initialize the additional runtime in place where practical. If Android switches execution environment, pause, drain and hand over state before reconnect. Never copy a live session key between uncontrolled processes. Represent ownership, generation and readiness explicitly. A stale socket or process ID alone proves neither ownership nor health.

## Responsibilities

| Go package responsibility | Kotlin responsibility |
|---|---|
| Network listeners, peer transport, stream limits, retry and session generation | UI state, user-visible control, OS connectivity callbacks and background policy |
| Pairing state, peer authentication, host-side operation policy and revocation | Trusted consent surface, OS key-provider adapter and explicit actor identity |
| Resumable byte pipelines and transfer journal | URI grants, desktop chooser, notification progress, reveal and safe open |
| Agent service adapters, subscription routing and durable operation status | Native chat presentation, errors and existing local clients |
| Transport of input, clipboard and status events | OS input injection where permitted, accessibility consent, clipboard and system callbacks |
| Media authorization and signaling | Native capture, codec, rendering and optional OS device integrations |
| Operator control for a server with no UI | No GUI dependency on a VPS |

Use a narrow internal package API. Suggested responsibilities are transport, identity, session, capability registry, scheduling, transfers, platform IPC and host adapters. Keep service registration at the composition root to avoid package cycles. Never import agent packages into transport. Use shared protocol fixtures for Kotlin and Go.

## Existing code to study before changes

| Existing entry | Constraint |
|---|---|
| [Go entry](../../agy_ide_bridge/main.go) | Preserve early native host and relocation branches. Route link-only before interactive agent discovery, token display and run logging. Headless startup cannot depend on stdin. Include Link in graceful shutdown. |
| [Configuration](../../agy_ide_bridge/pkg/config/config.go) | Existing Bind defaults to loopback and can be overridden. Separate LinkBind from the agent listener. Refuse accidental wildcard exposure in linked configurations. |
| [Go module](../../agy_ide_bridge/go.mod) | Plan a pinned QUIC dependency and record toolchain, license and architecture support. Inspect every imported package's init cost. Link-only is a runtime mode, so code can still contribute to binary size. |
| [Existing security](../../agy_ide_bridge/pkg/security/security.go) and HTTP mux | Local API token and response guard are different from peer authentication. Current diagnostics can include query and payload content. Do not channel private peer data through general request/error logs. |
| [File handlers](../../agy_ide_bridge/pkg/handlers/fs_explorer.go) and [terminal](../../agy_ide_bridge/pkg/term/term.go) | Reuse scoped services where possible. Host-side authorization must happen before any file or terminal access. |
| [Native host](../../agy_ide_bridge/pkg/nativehost/nativehost.go) | Chrome invokes this mode separately. Migrate registered host location and peer ownership without requiring VS Code. No cross-use of its endpoint for device control. |
| [Android packaging](../../app/build.gradle.kts) and [launcher](../../app/src/main/java/ai/antigem/data/local/LocalServerManager.kt) | Preserve compressed assets, version sync and channel IDs. Avoid extracting unrelated scripts or copying a binary to public Downloads just to start lightweight sharing. |
| [App ownership](../../app/src/main/java/ai/antigem/AntiGemApplication.kt) | Honor Android process guards and startup order. Off means no new service initialization. |
| [Client state](../../app/src/main/java/ai/antigem/data/remote/AgyBridgeService.kt) | Replace machine-global assumptions in linked paths while preserving existing local client pools. |

## The remote-only Android gap

The existing ARM APK supports some 32-bit devices in remote mode even though its local bridge asset is arm64. A design depending on a local Go transport must address that gap. Inventory actual device ABIs first. Evaluate a matching 32-bit build of the **same program**, delivered by ABI-specific packaging or an approved feature delivery path and restricted to supported modes. Establish minimum OS, execution location, loader and crypto support. If that is infeasible, record an explicit compatibility decision before DL29. Do not claim remote support merely because an APK installs.

Also evaluate app-private execution on Android, current and future target SDK limits, x86_64 cgo and NDK settings, chroot Linux binary selection, executable permissions, process isolation and the absence of a preconfigured local environment. The bridge must work when a user only selects file sharing. Do not silently start two Link listeners across Android and chroot.

## Size decision

One executable avoids a second standalone distribution and can share Go runtime and dependency code. It does not guarantee a smaller total package, negligible startup cost or zero resident overhead. Measure compressed APK assets and installed copies per ABI and chroot variant, including TLS, QUIC, optional codecs and desktop runtime modules. Preserve the user's single-executable constraint even if an alternative benchmark appears attractive.
