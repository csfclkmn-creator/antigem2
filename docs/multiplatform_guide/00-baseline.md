# Phase 00 · Reference record · 18 December 2026

[Phase](00.md) · [Ledger](PROGRESS.md) · [Comparison protocol](ANDROID.md) · [Scope](SCOPE.md)

**Evidence pending.** The source reference is fixed. No current phone run, candidate, noise band or acceptance decision exists. Keep the original Android implementation available. Independent desktop work can proceed when requested.

## Input and available hardware

- Reference source `926c37d2048529cce14180f97a3fe8c05e22bf2b`. No staged, unstaged or reported untracked changes before this documentation pass. This identifies source only. No installed APK or running bridge has been tied to this revision.
- [ReleaseConfig](../../buildSrc/src/main/kotlin/ai/antigem/build/ReleaseConfig.kt) selects the highest code in [version.json](../../version.json), **3.0.0-alpha.2 (171)**, ahead of stable 169 and beta 168. [Android app](../../app/build.gradle.kts) targets API 28, minimum 24. Default ARM filters include arm64-v8a and armeabi-v7a. x86_64 is separate.
- Without overrides, ARM debug uses `ai.antidev`, x86_64 debug uses `ai.antigem` and this alpha release uses `ai.antialp`. Release enables minification and resource shrinking. Preserve the distinction between debug attribution and optimized behavior. Never assume x86 debug is isolated from stable data.
- **Available workspace host** — iMac18,1, Intel Core i5-7360U, 8 GiB, macOS 13.7.8. No desktop runtime or packaging evidence. Apple silicon, Windows, Linux desktop, a second installation for same-platform pairing and a headless VPS are unconfirmed. Record CPU, OS and supported hardware separately at [acceptance](RELEASE.md).
- **Historical phone only** — [16 December physical run](../eta_ui_guide/07-verification.md#results--2026-12-16), OnePlus CPH2487, Android 16/API 36, portrait 1240 × 2772, 476 dpi override, reported 120 Hz, en-IN, Gboard, gestures, system font 0.90, animator 0.5×. Dev 168, exact APK revision unknown. Current availability, constrained-memory and older API coverage are pending.

For each new run, assign a device and build ID. Record actual package, channel, version, overrides, build kind, R8/shrinking, compilation profile, ABI, Netcap delivery and chroot choice. Record phone model, OS, RAM, display and input settings above, app font, theme, motion, glass, charging and thermal state. Use an alias for the private test profile and record local/remote mode, server generation, bridge and agent versions, model, fixture revision and cache state. **All these run-specific fields remain uncollected.** Keep credentials, live chat IDs and user content out of the record.

## Android behavior to preserve

| Source owner | Reference behavior | Cases |
|---|---|---|
| [AntiGemApplication](../../app/src/main/java/ai/antigem/AntiGemApplication.kt) | Choose the WebView data directory before startup. The crash process exits initialization early. Load connection preferences, appearance and language before normal use. Unaccepted non-debug alpha defers background features, including hub transport, media, update workers and Mini App scheduling. Separate first consent from routine launch. | A1, A5, A9, A10 |
| [MainActivity](../../app/src/main/java/ai/antigem/MainActivity.kt) | Apply app font scale, defer main setup until consent, reuse the process ChatViewModelHolder and distinguish fresh launch, recreation and new intents. Check actual drafts and routing after restore even if a view-state exception was caught. | A1, A4, A10 |
| AntiGemApplication.onTrimMemory | Trim the feed to the current chat. UI hidden saves the open tail. Low memory trims retained tails and text/code caches more aggressively. Compare warm in-memory return, process restart with disk tail and uncached history separately. | A2, A3, A9 |
| [ChatPerf](../../app/src/main/java/ai/antigem/ui/chat/ChatPerf.kt) | Debug CHAT_PERF tracks one open at a time. Separate transfer, decode, conversion, emit and rows from the next frame callback. Preserve bytes vs character counts. Ten-second stream summaries cover builds, parses and Java heap. An empty/error open can expire after 60 seconds without a row frame. Measure first usable UI independently. | A1–A4, A9 |

## Pre-existing issues and limits

**Eta UI** — [progress and physical results](../eta_ui_guide/PROGRESS.md). Model-search selection loss and header overlap with blur off have source fixes awaiting retest. Long replies, slow composer loading, sidebar slide and cold versus prepared Settings gear still need coverage. N09 twice returned to a Teams conversation instead of the empty caller. Retest its fix with empty, draft plus attachment and saved callers, including floating navigation. Wider 8.0B/8.1, 8.2–8.11, alpha choices, Teams and recent tool menus including Browser contrast remain open. Carry forward the recorded compile follow-ups and phone gaps. Use A3, A4, A6 and A10.

**Chat and memory** — [7 December log](../chat_fixes/PROGRESS.md), [measurement plan](../chat_fixes/03-phase0-measure.md) and [memory follow-up](../chat_fixes/OOM_PROGRESS.md). Earlier Codex cold/reopen was 1176/674 ms. Those opens precede later paging, tail, feed and Settings changes. Local had no long-chat reference. Some later paging and reply paths have individual phone observations. They do not cover the current matrix.

- Antigravity P1 recorded bounded initial steps. P2 after disconnect and Claude P6 buffer continuity remain open. Distinguish a legacy PC bridge missing Claude page-size hints from a client regression. Revisit the reported DeepSeek earlier-message loader, sending during load, approvals, error handling and Jarvis reads.
- Retained-memory soak, heap attribution, missing Codex replay inputs and live client/bridge compatibility remain gaps. A single oversized memory turn can fail sync. Preserve the last saved history. Historical Go allocation totals cannot establish phone retention. Use A2–A5 and A9.

**Termux X11** — [external issue](../../notes.md) owned by antigem/termux-x11. A missing Parcelable CREATOR for ViewPager SavedState can surface in AntiGem's shared process during restore. Keep that signature separate from MainActivity failures. Record other crashes and lost state independently under A10.

## Reference sheet

These are reserved fixture labels, not captured payloads. **Night train** uses the existing [fixed answer](../../app/src/androidTest/assets/eta-comparison.md) at the input revision for layout only. Before sampling, freeze each synthetic input with its ID, content digest, counts, byte sizes, event timing and cache conditions. Use isolated test data. Do not reset app data, change the default server, replace an installation or copy production chats.

| Case, fixture, device and build pending | Reference samples | Reference variation | Candidate samples | Delta | Result and next comparison |
|---|---|---|---|---|---|
| A1 Empty · zero messages, cold launch, resume, recreation | — | — | — | — | Pending · 01–08, 11, 24, 37 |
| A2 Long · paged history per backend, cold, disk and retained tail | — | — | — | — | Pending · 03–10, 12, 16–20 |
| A3 Long · scroll, prepend, trim, select and expand | — | — | — | — | Pending · 11–19, 23 |
| A4 Stream · fixed event replay with typing, paste, approval and queue | — | — | — | — | Pending · 05–20, 25, 32 |
| A5 Mixed · tools, oversized image, math, HTML, video and Mini App return | — | — | — | — | Pending · 05, 11–14, 27 |
| A6 Night train · keyboard, drawer, Settings, effects and pet | — | — | — | — | Pending · 11–15, 24, 36 |
| A7 Project · large file, diff, PTY output and Run | — | — | — | — | Pending · 27–31 |
| A8 Offline · pinned Local model, two turns, cancel, compact and unload | — | — | — | — | Pending · 20, 37 |
| A9 Stream + Long · switching, background, return and idle | — | — | — | — | Pending · 07–20, 22, 33–37 |
| A10 Restore · seeded drafts, locale, vault, links and service recovery | — | — | — | — | Pending · 02, 06, 15, 24, 33–38 |
| A11 Package · per channel, ABI and delivery option | — | — | — | — | Pending · every build boundary, 39 |

Use the [workload metrics](ANDROID.md#workload-matrix) per device. Repeat reference first, retain raw samples, median and range, then agree case-specific limits before interpreting an alternating comparison. Start with at least five matched short runs and collect frame distributions separately. For A9 sample at start, 5, 15 and 30 minutes, closure and after 10 minutes idle. Separate app, bridge and renderer costs.

**Transport gap** — preserve matched legacy SSH cold/warm access, tunnel overhead, remote-only 32-bit access and per-ABI size at 00/DL00. All pending. Compare Link disabled first, then enabled by feature under [Device Link acceptance](../device_link_guide/ACCEPTANCE.md). Repeat at 39 and revisit package changes at DL30. Unexplained loss of access blocks cutover.

## Scope owners

Ownership is by implementation phase. [Scope](SCOPE.md) defines the shared behavior and platform split. Android retains native effects and integrations in `app`. Each desktop owner covers macOS, Windows and Linux and records any hardware gap. These assignments confer no parity or exclusion beyond the guide.

| Surface | Accountable phase and boundary |
|---|---|
| Launch, onboarding, profiles and lifecycle | 06–10, 21–23, 37 own entry, local ownership, accounts, notifications and incoming links. Android retains startup, installation and recovery. |
| CHAT | 08–15 own sessions, feed, rendering, composer, history and queues. 23 owns providers. Android keeps gestures, URI grants, speech and glass. |
| Agents | 10 Codex, 16 Antigravity and cloud, 17 Claude Code, 18 OpenCode, 19 DeepSeek Harness, 20 Local. Each owns installation or availability, settings, capability filtering and backend failures. |
| IDE, FILES, Git and checkpoints | 27–29 own projects, transfers, attachments, editor, diffs and GitHub workflows. Android retains Sora, providers and share grants. |
| TERMINAL and RUN | 30 owns PTY, terminal_mcp and standalone SSH profiles. 31 owns jobs and output. Phone JNI, Termux and foreground services stay local. |
| BROWSER and active content | 26 owns browser_mcp through the external extension, independently of web search. 13 and 28 own readable source, copy and export for unsupported content. No desktop browser route, embedded editor, terminal, login, help, preview or error WebView. Use explicit external links only. |
| NOTES and PRIVATE_SPACE | 32 owns notes_mcp, tasks, context and memory. 35 owns vault state and OS key protection. |
| NETWORK | 38 owns compatible inspection, requests and diagnostics. Android owns Netcap, VPN, root and certificates. System-wide desktop capture is excluded. |
| TEAMS | 33 owns members, chats, routines, tasks and scoped team_mcp through TeamCore. |
| Settings, appearance and extensions | 11 owns theme_mcp, fonts and themes. 24 owns language_mcp, navigation, search and localization. 25 owns plugins, MCP, skill repositories and command expansion. 38 reconciles [destinations](SETTINGS.md) and permissions. |
| Jarvis, voice and pets | 34 owns supported in-window jarvis_mcp and audio. 36 owns pet_mcp, collection and motion. Android keeps calls, wake services, overlays and accessibility automation. No unrestricted desktop automation. |
| Mini Apps and Android tools | 13, 25 and 38 enforce transcript-only desktop handling, no Mini Apps runtime, SDK, installer, developer tool or Settings. Android owns mini_app_developer_mcp, android_automation_mcp and the WebView implementations of google_flow_mcp and custom_plugin_developer_mcp. |
| Phone environment and system surfaces | Android retains bootstrap, PRoot, X11, chroot, phone REA and development setup, Shizuku, ADB pairing, root, DeviceAdmin, VScreen, tiles, widgets, shortcuts, bubbles, APK management and documents provider. 38 audits desktop exclusions across routes, search, help, defaults and tool invocation. |
| Maintenance | 24, 38–43 own backups, help, changelog, support, error reporting, updates, deletion, recovery and package acceptance. Android keeps phone storage and reset. |
| Device Link and servers | DL00–10 own trust, transport, permissions, peers, VPS and routing within one Go bridge. DL11–19 own sharing, notifications, controls, handoff and jobs. DL20–27 own capture, media, displays, sync, automation and reachability. DL28–30 own assurance, retirement and interoperability. Preserve legacy app access until cutover and standalone SSH thereafter. |
