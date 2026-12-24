# AntiGem Device Link

**18 December 2026 • [DL09 agent and workspace routing](DL09.md#source-handoff) • [Evidence pending](../multiplatform_guide/PROGRESS.md)**

One installation can share files and control a trusted computer without an agent account. A computer can also work with the phone's projects while the phone follows a desktop agent. A Linux VPS serves authorized workspaces using the same bridge program without a desktop UI.

[Combined roadmap](../multiplatform_guide/README.md#phase-index) · [Single progress ledger](../multiplatform_guide/PROGRESS.md) · [Start with 00](../multiplatform_guide/00.md)

## What changes

| Before | Target |
|---|---|
| Phone connects to a PC managed by the VS Code extension | Each authorized phone or desktop can be a host and a client at the same time |
| SSH carries forwarded services | QUIC carries authenticated operations with an optional TLS/TCP fallback |
| Active server implicitly selects the machine | Each workspace, queued operation, grant and draft has an explicit owner |
| Remote setup requires separate service details | One Device Link endpoint and negotiated capabilities |
| File explorer copies between sources | Keep Explorer and add sender, receive inbox, resume, native sharing, drops and opt-in folder synchronization |
| Agent environment needed for normal local bridge startup | Dedicated lightweight mode in the same binary, usable without starting an agent |
| Raw server and hub connection settings | Pair with the integrated bridge, including on headless installations |

## Design documents

- [Architecture and process ownership](ARCHITECTURE.md) — Go package, Kotlin boundaries, launch roles, size and ABI risks.
- [Wire behavior](PROTOCOL.md) — streams, reliability, congestion, reconnection and idempotency.
- [Trust and consent](TRUST.md) — pairing, permissions, human versus tool access, revocation and sensitive resources.
- [User journeys](EXPERIENCE.md) — day-to-day use, defaults, platform limitations and fallbacks.
- [Server operation](SERVER.md) — headless enrollment, local-only and internet paths, updates and recovery.
- [Transition inventory](MIGRATION.md) — existing responsibilities, VS Code retirement and SSH replacement.
- [Acceptance matrix](ACCEPTANCE.md) — device pairs, adverse cases and phone performance.

## Phase sequence

Follow the [combined index](../multiplatform_guide/README.md#phase-index) in order, one phase per request. This local list shows where the DL phases belong. New names, CLI options and UI controls are proposals. The [standing verification permissions](../multiplatform_guide/README.md#verification-permissions) cover Kotlin compilation and automated tests. The user handles installs. Actual pairing requires explicit authorization.

### After 00, before 01

- [DL00 · Scope, peer identity and migration inventory](DL00.md)

### After 08, before 09

- [DL01 · One executable and three operating modes](DL01.md)
- [DL02 · Private Kotlin and Go integration](DL02.md)
- [DL03 · Identity, pairing and recovery](DL03.md)
- [DL04 · QUIC sessions and encrypted fallback](DL04.md)
- [DL05 · Discovery and connection recovery](DL05.md)
- [DL06 · Host permissions and revocation](DL06.md)
- [DL07 · Concurrent devices and traffic scheduling](DL07.md)
- [DL08 · Headless VPS operation](DL08.md)
- [DL09 · Agent and workspace routing](DL09.md)

### After 21, before 22

- [DL10 · Device dashboard and hosting controls](DL10.md)

### After 27, before 28

- [DL11 · Resumable transfer engine](DL11.md)
- [DL12 · Send, receive and shared inbox](DL12.md)
- [DL13 · Clipboard and link sharing](DL13.md)
- [DL14 · Notifications, replies and focus](DL14.md)
- [DL15 · Wireless trackpad and keyboard](DL15.md)

### After 38, before 39

- [DL16 · Device status, power and find device](DL16.md)
- [DL17 · Media and presentation remote](DL17.md)
- [DL18 · Workspace and conversation handoff](DL18.md)
- [DL19 · Developer workflows and remote jobs](DL19.md)
- [DL20 · Capture from another device](DL20.md)
- [DL21 · Real-time media transport](DL21.md)
- [DL22 · Screen viewing and interactive assistance](DL22.md)
- [DL23 · Webcam, microphone and audio routing](DL23.md)
- [DL24 · Shared input and secondary displays](DL24.md)
- [DL25 · Folder synchronization and cross-device drag](DL25.md)
- [DL26 · User-defined automation](DL26.md)
- [DL27 · Internet reachability and relay](DL27.md)
- [DL28 · Privacy, failure and performance review](DL28.md)
- [DL29 · Replace legacy connection flows](DL29.md)

### After 42, before 43

- [DL30 · Cutover and final interoperability](DL30.md)

## Ownership and completion

Use the [repository instructions](../../AGENTS.md) throughout. Evidence checklists grant no additional permissions. Leave unknowns pending and follow [Android performance rules](../multiplatform_guide/ANDROID.md) at every phase.

Each feature lands with a named operation, capability, owner, platform adapter, consent and refusal path, teardown, product UI and evidence. A hidden button, mock session, placeholder or unsupported flag alone cannot close a capability. Time-limited or optional permissions are part of the product design. Unavailable hardware or OS limits must be documented per target rather than generalized.

Out of scope for this planning change are application edits, releasing binaries, removing the VS Code repository and changing anyone's device configuration. The planned release replaces the old connection experience. Desktop browser automation continues through the separate browser extension.
