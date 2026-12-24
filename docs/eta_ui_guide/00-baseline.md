# Phase 0 · Baseline and compatibility findings

[Plan](README.md) · [Live tracker](PROGRESS.md) · [Debug sample](../../scripts/eta-ui-probe)

**15 December 2026.** AntiGem UI baseline `b57fddc7`, unchanged in `588f065e`. Reference [Eta 0fbbd4b](https://github.com/Mangi-11/Eta/tree/0fbbd4b0b1a3559815bbc3f2cb830db529775e95) and Miuix `0.9.5-rc06`. The debug fixture is separate from both applications. It exercises compatibility before changing the shipping UI.

## Reproduce the build

From the repository root with JDK 21 and the Android SDK platform `platforms;android-37.2` available, run the following command.

```sh
./gradlew -p scripts/eta-ui-probe assembleDebug lintDebug
```

The output is `scripts/eta-ui-probe/build/outputs/apk/debug/EtaUiProbe-debug.apk`. The launcher name is **AntiGem UI Probe** and its package is `ai.antigem.uiprobe`. It has no network permission, agent connection, account access or shared AntiGem data. Use sample text only. The theme button is a test control in the future sidebar position. The options menu switches rendering and jumps through the sample. The arrow adds a note locally. This fixture does not implement an agent or the rest of the redesign.

| Test | Result |
| --- | --- |
| AntiGem’s compile SDK 37.1 | AAR metadata check failed. UI, symbols, material, blur, glass, squircle and core all require 37.2. |
| SDK 37.2 with Kotlin 2.3.20 | Kotlin compile failed. The compiler can read up to 2.4 metadata. Miuix and its selected standard library carry 2.5.0. |
| SDK 37.2 and Kotlin 2.5.0 | The probe compiles and packages using AntiGem’s AGP 9.5.1, Gradle 9.6.1 and Compose BOM 2026.11.01. Resolved AndroidX UI and Foundation 1.13.0, Material 3 1.5.0. No metadata bypass. |
| Manifest | API 24 minimum and target 28 retained. The only override is `top.yukonga.miuix.kmp.blur`. Verify old Android at runtime before integration. |

**Additional AntiGem check.** In a temporary source copy, changing only the catalog Kotlin version, compile SDK minor, five direct Miuix dependencies and the blur manifest override passed `:app:checkDebugAarMetadata`, `:app:processDebugMainManifest` and `:app:generateSettingsIndex`. The merged app manifest kept min 24 and target 28. This compile-only check excluded `:app:preBuild` and native asset packaging. I stopped `:app:compileDebugKotlin` during code generation after repeated full garbage collections left the 4 GiB Kotlin heap over 99% occupied. The full app build remains unverified. Before migrating production code, repeat the compile with more compiler memory on a suitable machine and check the complete debug build. The standalone APK cannot establish full-app compatibility.

[Probe settings](../../scripts/eta-ui-probe/settings.gradle.kts) import the shared catalog and override Kotlin locally. [Probe build](../../scripts/eta-ui-probe/build.gradle.kts) disables release variants and mirrors the main app’s target 28 lint exception. Keep runtime API checks enabled. [ProbeActivity](../../scripts/eta-ui-probe/src/main/kotlin/ai/antigem/uiprobe/ProbeActivity.kt) uses original sample text and layout with public Miuix controls and the numerical measurements in this guide. See [Eta’s header](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt), [blur bands](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/TopBarBackdrop.kt) and [composer](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/chat/AgentChatInputBar.kt) for the reference behavior. No Eta assets or agent code were added.

## Current geometry and behavior

The following are source measurements at the default settings. Pixel measurements on the same phone remain a separate check. The repository’s [new chat](../readme/screens/agent_picker.webp) and [running chat](../readme/screens/chat_agent_working.webp) illustrate the old layout. Their decorative device frames make them unsuitable for pixel calibration.

| Surface | Current Android behavior to compare |
| --- | --- |
| [Chat frame](../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt) | 52 dp Material header above a weighted feed, followed by a separate footer. List padding 8 dp top and 12 dp bottom. The header line fades over 180 ms. |
| Title, project and shortcuts | Title aligned to start. Project capped at 150 dp. Segmented dot 8 or 10 dp within a 20 dp slot. Shortcut icons 19 dp inside 34 dp buttons. Unsaved header preference defaults to New chat. |
| [Jump button](../../app/src/main/java/ai/antigem/data/preferences/JumpButtonSetting.kt) | 38 dp circle at end by default, 12 dp above the footer and 16 dp from the side. Preserve explicit offsets, side and opacity. |
| [Composer](../../app/src/main/java/ai/antigem/ui/components/ChatInputBar.kt) | One-line **120 dp calculated minimum** excluding queue, agent strips, IME and outer margins. Material 3 1.5.0 field minimum 56 dp + 48 dp action row + 4 dp bottom pad + 6 dp inner padding on each vertical edge. Match or exceed the observed height at equal scale. |
| Composer detail | Radius 26 dp. Outer margins 12 dp horizontally, 2 dp above, 6 dp below. Current text 15/21 sp. Expand at line three, scroll after six. Actions 48 dp, or 40 dp below 380 dp width when TalkBack is off. |
| [History](../../app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt) | Modal drawer requesting 82% width, 24 dp end corners. Search and grouping at top, quick actions at bottom. Current chat, subagent and workspace expansion retained. |

### Action inventory for later comparisons

- **Before sending.** The title may change as the chat initializes. A project tap picks a workspace, the dot opens agent status, and the fresh-chat picker changes agent. Preserve the draft on the existing handoff paths. Sign-in and offline notices retain their own actions.
- **Active chat.** The project row opens status only when available. The dot retains per-agent labels. A long press on the eligible title offers a home shortcut. Preserve the screen-awake explanation, telemetry, command-running indicator and the existing actions for each conversation.
- **Header variants.** With no saved shortcuts, record the default New chat action. For a customized header check More, IDE, terminal, browser, notes, files and run where enabled. Back returns from a nested conversation. In a floating window keep minimize and full screen. Read-only sessions have a note instead of an editor and no edit or retry.
- **Agent differences.** Antigravity keeps permissions, context, thinking, cloud project, voice notes and live call. Claude retains subagents and its control strip. OpenCode, Codex, DeepSeek Harness and local models each use their own provider controls and availability checks. Keep DeepSeek’s edit restriction, dictation eligibility, slash commands, team handoff and Jarvis actions.
- **While running.** Preserve stop confirmation, queue actions, disabled send reasons, upload progress, pending decisions, draft selection and manual scroll position. Keep Markdown, code, tool and step keys stable across streaming, history loading and returning to the conversation.

## Physical comparison still needed

A connected CPH2487 reported Android 16 (API 36), 1240 × 2772, effective 476 dpi, system font scale 0.90 and animation scale 0.5. AntiGem and AntiGem Dev reported 2.0.9-beta.7 and Eta reported 4.0.1. Keep these system settings identical across samples. Set both apps’ own scaling to 100% for the comparison. Record any overrides. Leave personal content out of captures.

The initial read-only check found no fresh `CHAT_PERF` first-frame or streaming sample for AntiGem Dev. Existing system-wide app counters include unrelated sessions. Do not treat them as controlled chat measurements.

With a chat visible and one physical device connected, the AI can run the [read-only measurement helper](../../scripts/eta-ui-probe/measure.py) during a manual test. It subtracts frame histograms across the interval, reports heap and PSS, and extracts numeric debug counters without printing chat IDs or text. It does not launch apps or reset statistics. The histogram gives bucketed timings, not a GPU trace. Repeat for each workload and record which interaction was performed.

```sh
python3 scripts/eta-ui-probe/measure.py ai.antidev --seconds 30
python3 scripts/eta-ui-probe/measure.py ai.antigem.uiprobe --seconds 30
```

1. Use a synthetic test thread with a long answer, a code block and enough rows to page. Capture the initial and customized header, one-line composer, mid-scroll, last row, keyboard, menu and history in both classic modes. Measure the capsule without the safe area and divide pixels by the effective density (476 / 160 on the observed configuration).
2. On AntiGem Dev, open the thread, reopen it, scroll up to fetch older rows and return to latest. Type three lines. Repeat while a reply streams for 30 seconds. Note the visible row before and after each interruption. Use [ChatPerf](../../app/src/main/java/ai/antigem/ui/chat/ChatPerf.kt) and [the existing measurement guide](../chat_fixes/11-testing.md) to record timing and memory. Keep identifiers out of shared notes.
3. Compare against [Phase 7](07-verification.md) on the same hardware and thermal conditions. A sample-app frame time cannot stand in for AntiGem’s real history load.

| Measurement | AntiGem Dev | Eta or probe where applicable |
| --- | --- | --- |
| First frame cold / reopened and parses | Pending | AntiGem counters only |
| One-line capsule in pixels and dp | Pending | Pending |
| Scroll and stream median / p95 frame time, missed frames | Pending | Pending |
| Java heap and total PSS before / after | Pending | Pending |
| Draft, row anchor, keyboard and overlay behavior | Pending | Pending |
| API 24–32 basic rendering | Pending | Probe only. Eta requires API 34. |
