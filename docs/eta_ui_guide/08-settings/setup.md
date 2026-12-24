# 8.5 · Device tools and installation

[Phase 8](../08-settings.md) · [Shared shell](foundation.md) · [Next · Connections and Terminal](runtime.md)

**Goal.** The user can answer three questions from the first screen. What does this tool do? Is it ready here? What do I do next?

Device tools has two labeled groups. **Use this phone** contains Device access (ADB, Shizuku, root) and Android automation. **Development** contains REA, Android development and Network interceptor. Use familiar icons, one short purpose line and a small state label when a current local state exists. Do not initialize five managers on entry. Link to Terminal and Linux setup from prerequisites. Keep the empty Utilities route out of the list.

## 8.5a · One installation experience

Reuse this presentation in REA, Android development, ADB tools, X11, Ubuntu, local tools, agent CLIs, plugin installs and progress-heavy imports. Each backend remains responsible for its own operations, validation, cancellation and process lifetime.

| Stage | Main card | Additional information |
| --- | --- | --- |
| **Overview** | Tool icon, task in plain language, location, current state, one next action | Installed version and last known result. If a dependency is absent, link to it and preserve the return step. |
| **Choose** | Name what the user wants to accomplish. Present recommended options with existing defaults. | Installed, required, automatically added and optional items are distinct. Show affected environment, source, known size and limitations before starting. |
| **Review** | Summarize changes and label the action with the actual verb and target. | Only show Restart, elevated access, network usage, replacements or deletion warnings when relevant. A source change invalidates the old plan. |
| **Running** | Current step and progress above visible output. Show count or bytes if supplied. | A compact list shows completed and upcoming steps. Allow collapse or full-screen output without losing the job. |
| **Waiting** | Name the exact Android permission, external app, user input or reconnect needed. | Return action, Cancel where supported and help for a blocked handoff. Never infer approval from opening another app. |
| **Ready** | Confirm the working target and show its next useful action, e.g. Connect an agent. | Keep optional integrations, update, repair, previous output and removal in Manage. Do not start the next operation by surprise. |
| **Interrupted / failed** | Name the failed step in plain language and one corrective action. | Preserve completed steps and choices. Show exit reason, output and a retry path after re-reading state. Unknown or timed out is distinct from definitely stopped. |

**Interaction.** Use a slim step indicator with text, not a wall of expanded cards. On a phone, show the current task, then its output, then secondary details. Prior steps are compact and reviewable. On wide screens keep the task list beside the current detail when room permits. Permit experienced users to open a named step directly. A prerequisite explanation must be actionable. Optional extras never block the basic completion state.

### Output is part of the operation

```text
  ( ‹ )       Installing REA       ( ⌕ )
  ╭───────────────────────────────────╮
  │ This phone · Ubuntu               │
  │ Installing components    3 of 6   │
  │ ✓ Setup files    ✓ Environment    │
  │ ● Current component               │
  ╰───────────────────────────────────╯
  ╭───────────────────────────────────╮
  │  >_ Setup terminal        Expand  │
  │                                   │
  │  Live output from this session    │
  │  …                                │
  │                         ↓ Latest  │
  ╰───────────────────────────────────╯
    Hide output                  Stop
```

The numbers illustrate layout. Use actual manager events. Preserve enough vertical space for useful output on small screens. Offer full screen and allow the step summary to collapse above the keyboard.

- **Interactive terminal.** Attach to the real PTY once. Reuse `LocalTerminalContent` and the current terminal font, palette, selection and input controls. Keep the keyboard down until requested. Show environment and privilege prominently, especially for a root session. Keep the viewport opaque and sharp. Expand by transferring the existing attachment, never starting a second shell. Hide and Back leave the job alone where supported. Stop uses the manager’s existing stop action.
- **Read-only output.** When the manager emits log lines, use the same frame with **Installation log**, monospace, selectable text, pause follow, Jump to latest, expand and a bounded history. Never show a prompt or a keyboard for a log. For a file download with only bytes and stage information, show that information directly. No fake command text, synthetic progress or silent spinner over an empty screen.
- **Continuity.** Open output when an operation starts. Respect a deliberate collapse throughout the batch. Keep a compact running row with current stage and **View output** on return. Do not let scroll, rotation, closing Settings or pressing the same install button start a duplicate task. Only offer background operation if the current manager supports it. Explain when the app must remain open. Preserve existing wake-lock and keep-screen-on ownership.
- **Updates.** Buffer bursts before publishing small UI changes. Append visible text by stable sequence and cap memory. Stop following when the reader scrolls up. Announce stage changes and failures, never every line. Keep expensive formatting off the slide and isolate live output recomposition from the shell.
- **Recovery.** Reattach by live job and target. If the process is gone, reconcile installed state first. Offer a new attempt only when safe. Stop requests show “Stopping” until acknowledged. Keep Retry, Change options and Copy sanitized error separate. Redact keys, account data, paths where sensitive, tokens and pairing codes from exported diagnostics. Never auto-share output.

## 8.5b · REA

Use [ReaScreen.kt](../../../app/src/main/java/ai/antigem/ui/settings/ReaScreen.kt), `ReaGroupsScreen.kt`, `ReaTerminalDialog.kt`, [ReaManager.kt](../../../app/src/main/java/ai/antigem/data/rea/ReaManager.kt), `ReaSetupTerminal.kt` and the agents’ REA preset callbacks. REA already opens a real setup shell for installs and removals. Its setup downloads, health check and tool refresh have different output paths. Show their real status in the common frame. Preserve the current per-job terminal opening rule and reattachment.

### Overview and guided setup

1. **REA** — “Set up Android app analysis tools for your agents.” The first card shows the actual phone environment and one of Checking, Set up, Continue setup, View progress, Review issue or Manage. A ready install can still need an agent connection. Show those as two separate facts. Avoid treating a missing optional tool as a broken install.
2. **Environment** — show whether the selected local environment is available and where files will go. Distinguish a managed Ubuntu container from the phone’s selected Ubuntu chroot. If missing, open the relevant Linux setup and return here. Explain that a server-backed agent may run elsewhere before offering the connection.
3. **Setup files** — show current source and version. Keep Check for update, Get files, Download again and change/reset source. Put fork and branch editing under Source. Show source validation, download state and mismatch errors here. If the existing install action fetches files automatically, include that as a step in the review.
4. **Choose components** — default to the manager’s current selection. Use a compact recommended set with an expandable breakdown. Reflect actual dependency planning, installed versions and missing prerequisites. Group environment/base tools, Java, Node, REA and its launcher, APK tooling, then optional native, device and format-specific components. Keep all current options, select all, clear and individual reinstall. Review shows which dependencies were added and why.
5. **Install** — pin the live step label above the terminal. Retain selected items, completed items, source and environment. Recalculate the remaining plan after a failure or stop. Show the terminal again from a collapsed running row. If a setup file fails before a PTY exists, show the download failure directly.
6. **Check installation** — give the existing health check its own result card with timestamp, status, concise failure and expandable raw output. Link back to the relevant component. Keep the existing check and use-in-chat examples available without sending anything automatically.
7. **Connect an agent** — show enabled, supported agents and their current connection status where known. Open the chosen agent’s existing MCP preset editor with REA preselected. If entered from that editor, return to the same draft. Make the run location clear. A manual alternative stays available for other integrations. Explicit Save, then present whether the server must restart. Never interpret a successful installation as an account connection.

### Manage REA

| Page | Design |
| --- | --- |
| **Agent connection** | Separate name and agent identity from tool exposure. Show On demand vs Direct with a plain explanation of context cost. Select allowed groups, optional direct groups and full output schemas. Show estimated cost only when known, removed-group warnings, name collisions, existing configuration and restart requirements. Preserve existing environment fields. |
| **Tool groups** (`REA_GROUPS`) | Summary of coverage, installed catalog version or missing catalog, Refresh and New group. Built-in, custom and ungrouped lists. Show unknown tools without discarding them. Group detail has name, description, search, All / In group / Not in group / No group filters, membership in other groups and bulk changes for shown items. Explain which server configurations are affected. Preserve rename, reset one, delete and confirmed reset all. |
| **Optional integrations** | Separate Skill for agents, Phone access and Websites. Skill shows source, version, install/update and a link to the owning plugin. Phone access links to the existing prerequisite and returns. Website analysis and browser connection remain distinct choices with scope, state, recent activity, existing warning and effect on already configured servers. |
| **Advanced** | Source, manual setup, copyable instructions for the selected environment, component repair, previous output and health checks. Keep novice setup free of the long manual text. |
| **Remove** | Separate removal of REA from deletion of its managed container. List what stays and what is lost. Never offer deletion of a managed container as deletion of the active chroot. Keep confirmations, busy gating and existing restrictions. |

While this page is covered, suspend the screen’s current periodic status refresh. Refresh on return to reconcile external changes. A single selected runtime owns the displayed terminal. Do not send input to a prior environment after switching.

## 8.5c · Device access

`ADB_CONNECT` becomes **Device access**. Keep “ADB Connect” discoverable. Use `AdbConnectScreen.kt`, `DeviceAccess.kt`, `AdbConnectManager.kt`, `AdbPairingService.kt`, `RootShell.kt` and `ShizukuShell.kt`. Start with “How should AntiGem reach this phone?” and three selectable method rows. Each gives one short prerequisite and current availability. Open only the chosen method. Explain that Android automation uses the selected method. Preserve the existing selection rule and supported permissions.

### Wireless ADB

```text
  Wireless ADB
  ╭─────────────────────────────────────╮
  │ ✓ Tools installed                   │
  │ ✓ Wireless debugging on             │
  │ ● Pair this phone                   │
  │   Android will show a pairing code. │
  │   [ Start pairing ]                 │
  │   Enter details manually            │
  │ ○ Connect                           │
  ╰─────────────────────────────────────╯
  Connection preferences              ›
  Devices & diagnostics               ›
```

| Step | Current action and return state |
| --- | --- |
| **Tools** | Check for installed, missing or broken tools and the current runtime. Show version or cause. Offer supported Install or Repair, visible progress and real install log. Preserve chroot-specific status. |
| **Wireless debugging** | Show OS support, developer options and current radio state. Offer the existing Android handoff appropriate to the missing prerequisite. Explain the next screen before switching apps. Re-read actual state on resume. Keep unsupported guidance separate. |
| **Pair** | Explain notification access when needed. Show the existing notification-based path and **Enter manually**. Model Idle, Searching, dialog found, In progress, Paired and Failed. Keep Stop and Pair again. Keep pairing port and code together. Clear expired values and never retain a code in logs or restored UI. |
| **Connect** | Paired means remembered. Connected means available now. Distinguish the connection port from the pairing port. Keep host/IP, automatic discovery with blank port, manual fallback, progress, Cancel, Disconnect and current device. Preserve existing manual paths for a known device. Do not force pairing on each reconnect. |
| **Connected** | Replace the guide with device identity, connection state and next action. Show current devices with individual disconnect, refresh, terminal help and return to the calling feature. Losing connection returns to the relevant step. |
| **Preferences** | Separate automatic reconnect from turning wireless debugging on automatically. Show the latter’s permission status, in-progress grant, loss of access and the conditional idle-off interval. Never silently enable either option. |

### Other methods

- **Shizuku** — show missing app, disabled app, service stopped, unsupported version, permission needed or ready. Link to the relevant existing install/start/authorization handoff. Once ready, offer the existing test result and terminal help. Show which user identity is active.
- **Root** — explain the elevated scope before the request. Preserve unknown, pending, denied, missing and granted states. Show the existing user-initiated check and result. No permission prompt from a list scroll, search preview or prefetch.
- **Returning** — preserve the originating feature and selected method through system UI. A stale permission callback must never advance a different method. Keep currently supported manual and cancellation paths available.

## 8.5d · Android automation

Give `ANDROID_AUTOMATION` its own readiness card. Explain what granting control permits, with a clear route to revoke it. Separate **Accessibility service** (required), **Screenshots** (platform capability), **Shell access** (optional link to Device access) and **Connect an agent** (the supported MCP destinations). Distinguish permission granted from service actually running. Preserve restricted-setting guidance, App info, Android version limitations and the existing handoff to turn it off. On resume focus the first incomplete required step. Never mark an optional permission as a blocker.

## 8.5e · Android development

Start in `AndroidDevScreen.kt` and `AndroidDevManager.kt`. Use the same setup shell as REA.

- **What will you build?** Offer the existing Kotlin/Java/Compose, Flutter and React Native choices. Show installed status by framework, location, setup source and known space requirements. Expand **Parts and dependencies** for the current base/container, Java, SDK platforms, launcher, Flutter components, Node, NDK and ADB choices. Use the manager’s dependency calculation.
- **Install & repair** — visible progress and log, stop where supported, individual reinstall, change source, retry and update. **Check tools** gives a readable version list and full output. Present the existing sample-build action separately from setup. No automatic builds from opening a page.
- **Try a project** — group current sample choices, state, output, install-on-phone handoff and launch actions. Present the existing agent skill, example prompts, manual setup and optional Device access separately.
- **Free space** — distinguish cache cleanup, framework removal and full tool removal. Show affected folders and project preservation using current backend behavior. Require the existing confirmations.

## 8.5f · Network interceptor

Follow `NetcapSettingsScreen.kt` and `NetcapCertSection.kt`. Preserve opt-in behavior. Its disabled overview explains the feature and download requirement. Opening Settings must not download the engine or start a capture.

- **Engine & status** — feature switch, installed state, progress, errors, active session and the existing explicit controls. Keep Start and Stop visible on the active page. Label any platform consent step.
- **Scope** — separate app picker with search, optional system list, selected count and review. Load app names only on demand. Keep existing supported method choices and availability. Preserve scope and permission confirmations.
- **Privacy & permissions** — keep agent start permission and secret visibility independent and explicit. Explain risks before sensitive changes. Avoid including captured traffic or secrets in previews or search.
- **Certificate** — status and the existing applicability, consent, trust, review and removal flows grouped by environment. Keep advanced technical material behind deliberate navigation. Show revocation and restart implications.
- **Shortcuts & advanced** — floating window on leave, overlay permission, launcher icon, development server list, proxy configuration and existing diagnostic detail. Keep this separate from Developer options → Diagnostics, which concerns AntiGem’s own telemetry.

**8.5 exit.** Follow a first setup, partially completed setup, external permission return, missed pairing attempt, connected device, stopped job, unavailable prerequisite, missing source and successful recovery. Closing output and reopening must preserve the original job. Inspect at large type, with the keyboard up, on a narrow floating window and while another chat is active. No operation runs merely from opening the flow.
