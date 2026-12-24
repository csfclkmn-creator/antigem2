# 8.6–8.7 · Connections and Terminal

[Phase 8](../08-settings.md) · [Shared setup experience](setup.md) · [Next · Agents and extensions](agents.md)

## 8.6 · Connections

One compact **Running on** card names the active phone environment, remote server or connected PC. Include a scope sentence like “This is where your agents and projects run.” Show the last known state when available. Avoid a network scan to paint the card. Below it, **Where agents run**, **Connect to PC** and **GitHub** have distinct purposes. **Device access** is a shortcut to ADB, Shizuku and root. **Terminal connection** links to the terminal’s own preference.

### Where agents run

Start in [ServersSettingsScreen.kt](../../../app/src/main/java/ai/antigem/ui/settings/ServersSettingsScreen.kt) and `SettingsDialog.leave`. Preserve `SERVERS` requests and the `PcServersNotice` takeover. When a PC controls the runtime, show the PC’s name and a route to manage it. Never let a disabled local form appear to change the PC.

- **Location** — a single choice between this phone’s available environments and a remote server. Each row has an icon, plain reason to choose it and a status. Mark **In use** separately from an unsaved selection. Display which agent tools, projects and terminal defaults are affected. Keep the current Apply and restart/reopen behavior.
- **Profiles** — saved local and server configurations, active/draft badge, load into draft, Save as, Update and Delete. Make secret inclusion an explicit opt-in with the existing warning. Preserve overwrite confirmation. Loading a profile must not silently commit it.
- **Shared edit session** — all server configuration children edit the same draft. Save validates the complete plan and takes the user to the first invalid field. Keep a review summary for location changes and preserve the plain-HTTP warning. Confirm exit through Manage, Back, Close, search and external requests. Keep active operations against the saved target unless an action explicitly tests draft values.

| Server destination | Presentation and behavior |
| --- | --- |
| **Addresses** | Separate IDE Bridge and AGY Hub or tunnel endpoints. Show effective route, app-facing address, bind address and listening port where relevant. Keep Test bridge and Test hub independent with useful cause and retry beside each. |
| **SSH access** | Host, port, user, password or key file/paste, passphrase and Test SSH. Mask credentials. Show host verification separately. Keep Forget host key deliberate and explain the next connection. |
| **Server control** | Saved target and current state above start/restart/stop, existing install controls and Server log. Explain when a restart interrupts replies. The log preserves scroll and refresh. A failed request cannot mark a server running. |
| **Port forwards** | Named list with server → phone mapping, waiting/active/error, copy address, add and remove. Show validated range and conflicts inline. Explain availability while SSH or server mode is pending. |
| **Security** | Separate app connection token, proxy access header, and phone tools key. Preserve generation, copy, reset, optional proxy example and the warning about repairing existing MCP connections. Show secrets only on request. Keep credentials out of breadcrumbs, saved screenshots of previews and diagnostic exports. |
| **Advanced paths** | Binary locations conditional on phone, chroot or server. Preserve Bridge, Hub and supported agent overrides, remote folders, advanced paths/ports and target-specific reset behavior. Clearly mark changes requiring Save or restart. |

### This phone → AntiGem environment

Use `TermuxRuntimeCard` and `LocalToolsInstallDialog.kt`. Show Current environment, location and readiness. A new install opens **Choose source** with the existing supported automatic download, local ZIP, minimal base and Ubuntu path. Put architecture, compatibility, package/release and destination under Details. Highlight missing prerequisites next to the source.

Use [the common setup flow](setup.md#85a--one-installation-experience) for downloading/importing, unpacking, configuring permissions and checking the environment. Keep log visibility, selected file, source change, cancel, retry, existing cleanup and supported background behavior. A successful handoff returns to the requesting tool. A local ZIP error must preserve the option to choose another file. The full app wipe belongs to [Data & recovery](system.md), reachable from the existing local environment entry with its exact warning and eligibility.

### This phone → Ubuntu

Keep `UBUNTU_CHROOT`, `ChrootRuntimeCard`, `ChrootBuildScreen.kt`, `ChrootSetupScreen.kt`, `ChrootSettingsScreens.kt` and `ChrootFoldersEditor.kt`. Show a small installation picker with the active instance, unselected instances and Add or find. All management screens retain the specific instance ID/path through rotation and external pickers.

| Setup stage | User decision |
| --- | --- |
| **Availability** | Explain the supported build and rooted-phone requirement. Preserve alternate build information, download state, Android install handoff, permission, release link and failure paths. Make access checks user-initiated. |
| **Use existing or create** | Present root, mount tools, namespace and available-space checks. Offer found installations with adoption details. Separate a fresh installation, adoption and restoring a backup. |
| **Source & location** | Existing prebuilt and official releases, custom URL and checksum, local archive or backup. Keep source validation. Explain persistent vs app storage vs custom folder, naming, exact destination and conflicts. |
| **User & access** | Username, password and sudo choices with the existing constraints. A restored account keeps the appropriate original settings. Fold storage mounts, removable media, USB access, DNS, namespace and optional packages into separate editors. |
| **Review & run** | Location, selected source, user and mounts, warnings, install/adopt action. Use visible stages and log, background where supported, Cancel, Retry or Change options. Keep install success separate from choosing that environment for use. |

**Manage selected Ubuntu** opens a status card with installation name, lifecycle, bridge state and free space when known. Present related tasks in these pages.

- **Session** — start, stop, restart bridge, terminal, clearly labeled root shell and Refresh. **When AntiGem exits** preserves the existing lifecycle choice.
- **Storage & mounts** — size breakdown, remeasure, cache cleanup and mounted paths. Show namespaces and unmount impact. **Shared folders** shows device → Ubuntu mapping, read-only state, presets or browse, target validation and removal. Separate Android storage, USB volumes and USB devices. Explain dependencies when read-only is selected.
- **Network & isolation** — automatic/custom DNS and mount namespace. Surface only applicable choices. Show when a complete stop is needed for saved changes to take effect.
- **Packages & account** — package list input with validation, install, update/upgrade, output, password change and sudo rules. Put credentials in an isolated form.
- **Backup & restore** — existing formats, destination picker, progress, restore into the correct target and clean export. Explain what clean export omits. Link from Data & recovery to the selected instance.
- **Maintenance** — processes, age, individual termination, repair and phone/kernel/source information. **Forget** preserves files. **Delete** checks active use, mounted paths and scope, then retains typed confirmation. Show the selected target on every confirmation.

`TERMUX_ONLY` remains a contextual notice. Respect the current local Ubuntu guards on Termux support, Termux:API, GitHub and backups. Keep X11 reachable in Ubuntu. Avoid an empty destination or a false message that the task succeeded. Do not switch runtimes behind the user’s back.

### Connect to PC

Use `pc/ConnectPcScreen.kt`, including the drawer’s quick sheet, unreachable prompt and server notice. `CONNECT_PC` opens the current status and paired computers. A row shows name, OS, last use, active vs reachable status and a menu for rename/remove. Connect, return to phone/server, turn off and restart confirmations keep current behavior.

1. **Add a PC** shows prerequisites and the existing desktop-side instructions. Discovery starts on this page. Support manual address entry and retry if discovery fails.
2. **Pair** shows the chosen computer and a single code field. Handle invalid/expired code, cancellation and return from the other device. Never save or announce code contents in logs.
3. **Finish** separates Paired, Connected and Needs attention. Preserve Connect now/Later and the case where pairing saved a PC but SSH needs repair. Offer terminal on PC where supported. An offline active PC shows Retry, Keep waiting and existing alternatives without changing other server settings.

### GitHub

Use `GitHubScreen.kt`. Name the exact run location in the first card. Keep GitHub CLI identity separate from an agent provider or Antigravity Cloud connection.

- **Setup** — CLI present/missing, phone install or applicable server guidance, visible output. Browser flow with one-time code, copy/open, pending approval, cancel and fallback token sign-in. Mask the token.
- **Account** — profile, account details, scopes, storage location, protocol, CLI version, refresh and sign-out confirmation naming the location.
- **Git identity** — setup Git, current name/email, privacy-friendly email when available, validation and Save. Avoid suggesting an authenticated account automatically sets commit identity.
- **Repositories** — lazy list, search, reload, pagination, private/fork/archive indicators and empty/error states. Detail offers Clone and open, view on GitHub and copy URL. Preserve the existing Settings dismissal into the opened project.

## 8.7 · Terminal

Use `TerminalSubScreen`, `ExtraKeysEditor.kt` and the existing terminal preferences. The first card is a tiny synthetic shell transcript with the actual chosen typeface, size, colors and cursor. It must never start a session. Keep **Open terminal** as an explicit action. Show where new tabs will open.

| Destination | Contents |
| --- | --- |
| **Connection** | Current runtime and link to Where agents run. Preserve direct SSH enablement, host, port, user, password, Test and Save. Explain remote overrides and chroot/local behavior. Avoid showing an editable field ignored by the current mode. |
| **Text & cursor** | Font size, file picker, validation, current custom face, reset, cursor options and use-app-theme toggle. Preserve terminal-specific palette behavior. Show an accessible sample with letters, numbers and punctuation. |
| **Sessions & history** | Scrollback buffer including unlimited and its cost, floating session pill and supported session behavior. No terminal data appears in the example. |
| **Keyboard & shortcuts** | Live key-strip sample, extra-key editor, session shortcuts and character-based input with compatibility hint. Preserve current editing formats. |
| **Gestures** | Miniature drawer edge illustrating active swipe area, available zones and hint. Explain system gesture conflicts. Link to the separate launcher icon on Home screen. |
| **Linux integrations** | Termux support where applicable and Linux desktop in supported runtimes. Link to Device access and environment setup without duplicating them. |

**Extra keys editor.** A compact keyboard preview selects one key or row. Keep add, reorder, move, delete and the minimum key rule. Key detail has categories, custom text or macro, optional label and swipe-up behavior. Session shortcut assignment shows the exact conflict before saving. Keep Termux import with parse errors, copy/export and confirmed reset. Provide button alternatives to drag. Preserve the draft through the picker and keyboard.

**Termux support** (`TERMUX_SUPPORT` → `TERMUX_API`). Separate handler choice from installation status. Compare the built-in handler with the AntiGem companion and explain what changes. Show terminal package and companion availability separately with existing Install or Get app actions and real output. Maintain the existing restoration of the selected handler after package changes.

**Linux desktop** (`X11_DESKTOP`). A desktop-shaped readiness card leads to app compatibility, runtime-specific companion, desktop selection and Start/Open/Stop. Preserve build mismatch guidance, install/update, XFCE and LXQt choices, optional browser, progress, repair and manual instructions. If a desktop closes unexpectedly, show the existing help and Device access link. Skip companion steps the active Ubuntu environment does not need. Back returns to the calling runtime or Terminal.

**Exit.** Preserve a server draft across its child forms, a failing connection test and a canceled exit. Follow PC pairing and an unavailable host without losing the original profile. Compare phone, chroot and server destinations. Change terminal text and keys without spawning a session from the preview. Reopen the same Ubuntu instance and return from an external file picker.
