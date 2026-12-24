# 8.11 · Data, app and support

[Phase 8](../08-settings.md) · [Shared operation UI](setup.md) · [Next · Integration](acceptance.md)

## 8.11a · Data & recovery

The first card answers “What do you want to protect?” with a folder, checkpoint and archive symbol. Make **Backups**, **Project checkpoints**, **File picker** and **Protection** independent rows. Reserve a final group for storage and reset where supported. Use the existing locations and supported runtimes. Show unavailable actions with a reason when a direct link reaches them.

### Backups

Use `BackupsSubScreen`, `ChatBackupsDialog.kt`, `ChatBackups`, `ProjectsBackupRestoreDialog`, `ScriptExecutionDialog` and `CommandExecutionDialog`. Preserve `BACKUPS` eligibility, local environment requirement and server-mode restrictions. In Ubuntu, direct the user to the selected Ubuntu backup flow for supported operations. A generic archive label must never imply that every format can restore every type of data.

| Task | Design and preservation |
| --- | --- |
| **Linux environment → Back up** | Explain the included filesystem and home data, choose destination, retain the existing choice about SSH keys and sign-ins, show the sensitive-data warning and confirm. Keep the actual storage permission path. Link to the supported environment setup/restore path where applicable. |
| **Agent chats → Back up** | Show data availability by supported agent, existing defaults and the real contents including settings, skills, plugins or sign-ins. Use the source agent list, including DeepSeek Harness when applicable. Explain optional encryption, visibility, destination and the consequence of exposing an unencrypted file. Never retain a password in a navigation snapshot. |
| **Agent chats → Restore** | Pick archive, copy/inspect manifest, distinguish invalid, unsupported, missing and encrypted content, request password when needed, choose included agents and explain replacement and retained copies. Confirm once with the selected scope. |
| **Projects → Back up** | Select current workspaces by name and path, support bulk selection and no-open-project state. Compare Git-aware clean packaging and full archive with real exclusions. Show output folder and count. |
| **Projects → Restore** | Inspect manifest before changes. Show source and target paths, collisions, existing-folder backup, in-place overwrite or custom parent choice. Keep the safer existing default, explicit overwrite warning and file picker. |
| **Ubuntu** | Link to [the selected instance](runtime.md#this-phone--ubuntu). Preserve its formats, clean-image operation and mount checks. Explain the difference between a shareable clean image and a full backup. |

Use the same sequence for each applicable action. Choose content → destination or archive → review → real progress → outcome. If an operation needs a stopped server, explain the impact and provide the current stop action. Require the existing follow-up to continue. Validation failures preserve selections. Show actual output through the shared stage/log presentation and a clear success location or recovery action. A canceled picker returns to the same draft. Never display secret arguments in a command summary.

### Checkpoints, files and protection

- **Project checkpoints** (`PROJECT_CHECKPOINTS`). Show a miniature “Before message → Changes → Restore point” example. Separate Off / Selected projects / All Git projects from **Retention** (age, count per chat, space per project and file-size cutoff). **Projects** shows eligible folders, tracking decisions, missing/non-Git cases, size and history. Detail preserves undo-point labels, clean older than, Delete all and optional forget-decision confirmation. Keep restore behavior in its current owner. Explain exclusions and where copies live.
- **System file picker** (`FILE_PICKER`). Use a miniature Android folder list to illustrate visible roots. Keep master exposure, hidden folders, AntiGem home, Ubuntu home, Open in Files and availability explanations. State that this changes how other apps see files. Avoid scanning personal folders for a preview. Return to the correct row after Android UI.
- **Protection** (`DATA_PROTECTION`). Give accidental uninstall protection and the clear-data shield separate detail rows. Explain OS handoff, effect and how to undo. Refresh actual administrator/component state on return, including denial or revocation. Do not change a switch optimistically.
- **Storage manager** (`ManageSpaceActivity.kt`). Preserve Android’s direct system entry and exit. Reuse the shared look where possible without assuming a chat host. Put total footprint and background measurement above temporary cache and safe cleanup. Keep the wipe flow visually separated.
- **Reset AntiGem** (`FactoryResetDialogs` and the separate storage manager confirmation). Surface the current full-app reset only in its supported conditions. Keep each entry’s exact warnings, typed checks, countdown where present and system handoff. State what will be erased and which separately stored resources are outside scope. No one-tap reset, no invocation from search, no automatic activation after rotation. The old environment page may link here.

## 8.11b · About & help

A compact product mark, name and tappable installed version lead into the following pages. The logo and version preserve their existing separate gestures. Avoid live version checks across home and About at the same time.

| Destination | Contents |
| --- | --- |
| **Updates** (`UPDATES`) | Current version, channel, manual Check for updates, progress, latest/available/offline/error and existing release actions. Bring the manual check from About together with beta opt-in warning, developer override, return-to-stable behavior, background checks and interval validation. Preserve actual update handoff. |
| **What’s new** (`CHANGELOG`) | Keep a single link on About & help. Show the colored summary on the timeline page with release count, change count and first release date together. Let them stack in narrow windows or at large text sizes. Keep lazy version and month entries, kind summaries, change notes and origin. Limit decorative work to visible items. |
| **Troubleshoot** (`TROUBLESHOOT`) | Current check or last summary, actionable findings first, then grouped setup, internet/network, bridge, process and agent reports. Preserve existing diagnostic actions, progress, Cancel, Run again, expandable logs and sharing with privacy notice. Keep a working local page when the server is unreachable. |
| **App information** (`ABOUT`) | Group the app mark, version, package ID, build, variant and live IDE Bridge compatibility. Give device model, Android version, API level and native architecture their own compact group. Omit the AGY IDE Bridge Binary export card and its search targets. Keep repository, release and community links. The old About intent opens the About & help hub. |
| **Support AntiGem** (`DONATE`) | Only when enabled. Preserve the steaming momo, drifting hearts, warm moving border, maintainer message and prominent donation button. Keep the illustration still when motion is disabled. Retain Tell a friend, bug reporting, credits and external handoffs. Keep the feature out of results when disabled. |
| **Hidden interactions** | Preserve the seven version taps, feedback and unlock behavior. Keep the distinct five icon taps, gem effect and Gem Vault handoff. Leave hidden paths out of search. Respect reduced motion and return state. |

## 8.11c · Developer options

Keep the conditional root row and all direct-link/search gates. Use the same theme and controls as ordinary settings. As in App information, pair each technical label with its monospace value on one line when space permits. Use compact type for readings and secondary text. Preserve full touch targets and allow long values to wrap.

- **Developer options** (`DEVELOPER`). Master control first. Turning it off leaves the page and removes protected search results. **Updates & display** groups forced beta, performance meter and pseudo-localization. **App actions** separates replay setup, reset notices and restart with their existing confirmations and dismissal behavior.
- **Diagnostics** (`DIAGNOSTICS`). Separate the app’s network inspector, restart requirement, floating network control, open logs, diagnostics HUD and telemetry snapshot. Group JVM threads, active and queued requests, pools, sockets and I/O latency as compact readings. Highlight queues, lag and errors. Give the thread breakdown the full width below the readings. Activate live observers only when appropriate. Put the intentional crash action behind its existing warning, far from ordinary controls. Keep distinct from Device tools → Network interceptor.
- **Logs** (`DEV_LOGS`). Preserve severity, filter, pause/resume, clear, share notice, line count and no-results state. Use a bounded, selectable log viewport with a clear return to latest. Pause following while reading older entries.
- **Runtime** (`DEV_RUNTIME`). Snapshot of app, memory, process and ports with Refresh. Folder measurement is a separate deliberate action with pending and result states. Avoid directory traversal on navigation.

**Exit.** Walk through representative backup previews and cancel before changing data. Confirm an unavailable target explains itself. Use disposable data for any separately authorized destructive scenarios. Verify secure inputs, protected entries, permission return, localized long paths, disabled donation, developer lock and the system storage-manager path. Verify that diagnostics, package scans and update checks do not run to populate Settings home.
