# AntiGem on Android, macOS, Windows and Linux

**19 December 2026 • [15 history, navigation and workspace switching](15.md#source-handoff) added • [Evidence pending](PROGRESS.md)**

Keep one implementation of portable features and preserve native Android performance. The plan now covers **75 phases** across two guides. The existing 00–43 identifiers stay stable. DL00–DL30 insert Device Link work where it is needed. Follow the index in order.

[Device Link guide](../device_link_guide/README.md) · [Architecture](../device_link_guide/ARCHITECTURE.md) · [Headless VPS](../device_link_guide/SERVER.md) · [Migration](../device_link_guide/MIGRATION.md)

The first linked service is a scoped project list in DL09. The first desktop chat is [10](10.md). Standalone startup follows in [21](21.md), multi-device sessions in [22](22.md) and quick sharing in DL12. Desktop distribution comes after the Android comparison. A milestone is not full parity.

## One phase at a time

1. Read [PROGRESS](PROGRESS.md), [scope](SCOPE.md), [architecture](ARCHITECTURE.md), [phone policy](ANDROID.md), the selected phase and the repository [instructions](../../AGENTS.md). Paths such as data/agent are relative to app/src/main/java/ai/antigem unless marked otherwise. The [source map](SOURCES.md) links the planning snapshot.
2. Start with 00. For a request such as “implement phase 05”, work on that phase only. The previous link gives the default order. Read prior handoffs and determine actual dependencies before changing code. Do not start the next phase automatically. Large phases have separately recordable steps. If asked for one step, stop at that step.
3. Preserve existing work, uncommitted changes and known defects. Read [project notes](../../notes.md) and open guide logs. Keep diffs narrow. Make each move reversible without destructive repository operations. A path or name in the guide is a starting point. Re-read the live implementation before moving it.
4. Follow the [verification permissions](#verification-permissions) below. Evidence checklists grant no additional permissions. Record actual results and mark missing evidence pending. Never claim a pass from inspection alone.
5. Keep the working Android path available until parity is demonstrated. New desktop-only work need not wait for unrelated phone measurements. Never accept a replacement of a phone hot path without the applicable reference and candidate evidence. Pending evidence follows the work to final acceptance.
6. Update the log with changes, evidence, remaining risks and smallest recovery step. End with a concise handoff. No automatic commits, release publication or changes outside the chosen scope.

## Verification permissions

For all phases in this combined roadmap, including Device Link, agents have **standing permission to compile Kotlin and run relevant automated tests** without asking again. This includes Gradle tasks such as `compileKotlin`, `compileDebugKotlin`, `test` and `testDebugUnitTest`, plus their required prerequisites. Record what ran and any failures in [PROGRESS](PROGRESS.md).

**The user handles installation.** Skip any task that installs an app or test APK, including connected Android tests that deploy one automatically. Full builds, packaging, lint, app launches, emulator use and other verification commands still require an explicit request in the current prompt under [AGENTS.md](../../AGENTS.md).

## Non-negotiable boundaries

- Add pkg/devicelink to the existing Go bridge. Deliver one agy_ide_bridge executable per target. Keep agent implementations and the browser native-host contract stable. Kotlin owns OS interaction and UI. Headless servers need no Kotlin process.
- Device Link replaces SSH as the app transport and retires VS Code pairing at release. Preserve user data and standalone SSH terminal profiles. Keep all agent, hub and private control endpoints private. No second Device Link executable.
- One desktop JVM implementation with OS integrations. No desktop embedded browser, WebView, Chromium, web editor or Mini Apps runtime. Browser automation goes through the installed user extension. Ordinary links open externally.
- The Android application retains its native features outside the explicit connection replacement, including its browser and Mini Apps. Android is allowed to keep specialized implementations permanently.
- No time or code-sharing percentage is a completion criterion. The final state is defined by [scope](SCOPE.md), [Android evidence](ANDROID.md) and [four-platform acceptance](RELEASE.md).

## Phase index

### Reference and scope

- [00 · Android baseline and scope](00.md)
- [DL00 · Scope, peer identity and migration inventory](../device_link_guide/DL00.md)

### Shared Kotlin foundations

- [01 · Isolated desktop build](01.md)
- [02 · Localization and generated text](02.md)
- [03 · Protocol generation](03.md)
- [04 · Chat models and agent identities](04.md)
- [05 · Trajectory processing and inline media](05.md)
- [06 · Profiles, preferences and secrets](06.md)
- [07 · Bridge and hub transport](07.md)
- [08 · Session state, drafts and durable queues](08.md)

### Go runtime, trust and peer connections

- [DL01 · One executable and three operating modes](../device_link_guide/DL01.md)
- [DL02 · Private Kotlin and Go integration](../device_link_guide/DL02.md)
- [DL03 · Identity, pairing and recovery](../device_link_guide/DL03.md)
- [DL04 · QUIC sessions and encrypted fallback](../device_link_guide/DL04.md)
- [DL05 · Discovery and connection recovery](../device_link_guide/DL05.md)
- [DL06 · Host permissions and revocation](../device_link_guide/DL06.md)
- [DL07 · Concurrent devices and traffic scheduling](../device_link_guide/DL07.md)
- [DL08 · Headless VPS operation](../device_link_guide/DL08.md)
- [DL09 · Agent and workspace routing](../device_link_guide/DL09.md)

### First desktop conversation and shared UI

- [09 · Desktop shell and attach mode](09.md)
- [10 · First real Codex turn](10.md)
- [11 · Shared theme and UI foundations](11.md)
- [12 · Windowed chat feed](12.md)
- [13 · Markdown, media and browser-free fallbacks](13.md)
- [14 · Composer and interactions](14.md)
- [15 · History, navigation and workspace switching](15.md)

### Agent integrations and local ownership

- [16 · Antigravity and cloud sessions](16.md)
- [17 · Claude Code](17.md)
- [18 · OpenCode](18.md)
- [19 · DeepSeek Harness](19.md)
- [20 · Local inference](20.md)
- [21 · Local bridge ownership](21.md)

### Device dashboard and remote workspaces

- [DL10 · Device dashboard and hosting controls](../device_link_guide/DL10.md)
- [22 · Linked devices and headless servers](22.md)

### Settings, tools and files

- [23 · Accounts, providers and model controls](23.md)
- [24 · Settings, search and localization tools](24.md)
- [25 · MCP, plugins, skills and commands](25.md)
- [26 · External browser extension](26.md)
- [27 · Projects, files and attachments](27.md)

### Sharing, notifications and remote input

- [DL11 · Resumable transfer engine](../device_link_guide/DL11.md)
- [DL12 · Send, receive and shared inbox](../device_link_guide/DL12.md)
- [DL13 · Clipboard and link sharing](../device_link_guide/DL13.md)
- [DL14 · Notifications, replies and focus](../device_link_guide/DL14.md)
- [DL15 · Wireless trackpad and keyboard](../device_link_guide/DL15.md)

### IDE, developer tools and remaining app features

- [28 · IDE and editor](28.md)
- [29 · Git, diffs and checkpoints](29.md)
- [30 · Terminal](30.md)
- [31 · Run and output](31.md)
- [32 · Notes, memory and context](32.md)
- [33 · Teams](33.md)
- [34 · Jarvis, audio and voice](34.md)
- [35 · Private Space](35.md)
- [36 · Pets and motion](36.md)
- [37 · Desktop lifecycle and attention](37.md)
- [38 · Feature reconciliation and diagnostics](38.md)

### Control, handoff and developer workflows

- [DL16 · Device status, power and find device](../device_link_guide/DL16.md)
- [DL17 · Media and presentation remote](../device_link_guide/DL17.md)
- [DL18 · Workspace and conversation handoff](../device_link_guide/DL18.md)
- [DL19 · Developer workflows and remote jobs](../device_link_guide/DL19.md)

### Media and displays

- [DL20 · Capture from another device](../device_link_guide/DL20.md)
- [DL21 · Real-time media transport](../device_link_guide/DL21.md)
- [DL22 · Screen viewing and interactive assistance](../device_link_guide/DL22.md)
- [DL23 · Webcam, microphone and audio routing](../device_link_guide/DL23.md)
- [DL24 · Shared input and secondary displays](../device_link_guide/DL24.md)

### Synchronization, automation and remote networks

- [DL25 · Folder synchronization and cross-device drag](../device_link_guide/DL25.md)
- [DL26 · User-defined automation](../device_link_guide/DL26.md)
- [DL27 · Internet reachability and relay](../device_link_guide/DL27.md)

### Assurance and retiring the old connection flows

- [DL28 · Privacy, failure and performance review](../device_link_guide/DL28.md)
- [DL29 · Replace legacy connection flows](../device_link_guide/DL29.md)

### Phone decision and packaging

- [39 · Android performance decision](39.md)
- [40 · macOS distribution](40.md)
- [41 · Windows distribution](41.md)
- [42 · Linux distribution](42.md)

### Interoperability and final acceptance

- [DL30 · Cutover and final interoperability](../device_link_guide/DL30.md)
- [43 · Final acceptance and maintenance](43.md)

## Working references

- [Build boundaries and dependency decisions](ARCHITECTURE.md)
- [Platform and tool responsibilities](SCOPE.md)
- [Kotlin directory and file inventory](SOURCES.md)
- [Settings destinations and agent pages](SETTINGS.md)
- [Phone measurements and recovery](ANDROID.md)
- [Platform acceptance and packaging](RELEASE.md)
- [Progress and handoff template](PROGRESS.md)
