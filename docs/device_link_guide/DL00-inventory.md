# DL00 · Who owns a connection and its data?

[Phase](DL00.md) · [Android reference](../multiplatform_guide/00-baseline.md) · [Cutover](MIGRATION.md) · [Progress](../multiplatform_guide/PROGRESS.md)

**18 December 2026 · Source inventory complete, measurements pending.** Input `4aeac34da39dab23e1719f21826c85e70d7f152c`, clean before this record. This is a read-only design for later phases. It describes possible configurations from source. No personal settings, keys, device records or live sessions were read. No routing, persistence or defaults changed.

## Current routes and their successors

Read the **effective** connection and the **saved** configuration separately. [AuthPreferences](../../app/src/main/java/ai/antigem/data/preferences/AuthPreferences.kt) combines `auth_prefs` DataStore with the synchronous `anti_gem_sync_prefs` mirror. [PcConnect](../../app/src/main/java/ai/antigem/data/pc/PcConnect.kt) can mask both. A loopback URL can lead to another machine. A custom non-loopback URL can exist outside Remote mode. Neither the mode bit nor the URL establishes ownership.

| Current path and controlling code | Transition and owner |
|---|---|
| Phone, Termux · [LocalServerManager](../../app/src/main/java/ai/antigem/data/local/LocalServerManager.kt) unpacks the Android bridge, resolves the configured command, owns a PTY and observes exit. Agent selection gates startup. | Keep the local fast path, scripts, custom binaries and explicit export. DL01 adds optional Link in the same executable. No new work when off. Local inference remains phone-owned even with a server selected. |
| Rooted Ubuntu · selected chroot, user, Linux asset or custom command, separate ports. A process may survive an app switch. | Same phone installation, distinct environment and workspace namespace per installation of Ubuntu. DL01/02 must drain and transfer runtime ownership before enabling another listener. Disconnection cannot kill an unrelated process. |
| Remote with SSH tunnel · [RemoteServerManager](../../app/src/main/java/ai/antigem/data/remote/RemoteServerManager.kt) maintains an SSH control session, forwards bridge and hub loopback ports and publishes status through LocalServerManager. | DL04/07/09 use authenticated sessions and named agent, project and subscription operations. Keep HTTP, WebSocket, SSE and hub RPC private to the host. Retire automatic forwards in DL29. |
| Direct server · bridge and hub reached via configured URLs, open ports or proxy, with optional edge header. SSH still handles control, reverse routes and shell. | DL08/09 enroll the actual owner. DL27 covers approved remote reachability. Do not reuse proxy credentials, assume both URLs belong to one host or fall back to public agent ports. Unmatched split endpoints need review. |
| Paired PC · [legacy protocol](../connect-to-pc-protocol.md), discovery or manual address, code exchange, SSH host pin, phone key and token. Override forces remote+tunnel, selects SSH login and loopback URLs and tracks shell permission. Stop only disconnects the VS Code-owned bridge. | DL03/05/10 pair afresh, select a workspace and request separate grants in each direction. DL29 retires the override and VS Code dependency. Preserve PC-owned work and old phone settings. No inherited shell grant. |
| Server setup · SSH probes, command and path discovery, SFTP upload, private token files, tmux start/stop/restart, health and logs. A reachable service can already be running. | DL08/21 distinguish operator-managed service, app-owned child and attach-only service. Installation, signed update, supervision and recovery belong to the owner. No remote admin API, automatic overwrite, shutdown or raw log access from pairing. |
| User forwards · `port_forwards_json` contains server port, local port, name and enabled flag. Enabled entries can run in either server mode. | Preserve the list for review. Explicitly retire generic tunneling. Show each unsupported mapping before cutover. A preview or developer job requires an independently supported operation in 31/DL19. |
| Phone callbacks · reverse SSH points server loopback at [AndroidLocalBridgeServer](../../app/src/main/java/ai/antigem/data/remote/AndroidLocalBridgeServer.kt) for MCP, browser and terminal. Plugin host uses a separate forward and phone tools key. | DL02/06/09 bind callbacks to a specific online companion, actor, capability and generation. Deny unavailable callbacks, including on headless hosts. Keep local in-process tools. 25/26 own supported plugin and external browser routes. No forwarding the REST/MCP server. |
| ADB · [AdbTunnel](../../app/src/main/java/ai/antigem/data/remote/AdbTunnel.kt) reverses connect and temporary pairing ports. AdbConnectManager can run commands through the SSH control session. | Keep Android-local ADB. Remote pairing/tunnel has no automatic replacement. DL19/29 must disclose the gap and decide supported named actions with device consent. No generic device access. |
| Terminal · LocalTerminalManager opens SSH sessions and manages tmux. SshSessionManager also serves FileToolExecutor. [SshSessionFactory](../../app/src/main/java/ai/antigem/data/ssh/SshSessionFactory.kt) can inherit current credentials and PC host-key algorithms. | 30 preserves independent SSH logins, pins, keys and sessions. Resolve their explicit profile before removing shared defaults. Route linked PTY and file operations separately through 30/27 and DL09/19. Never convert terminal credentials to Link trust. |
| GitHubManager streams remote CLI login and operations through the control session. RunManager owns PTYs, tmux names and job state. | 23/29/31 and DL19 need scoped account, Git and job operations. Keep interactive login with its owner. No general shell grant from a repository selection. Reconcile live jobs before retry. |
| Standalone browser extension and native host, separate from PC pairing | 26 retains native messaging and per-user IPC. Detect stale VS Code registration and offer repair. Keep Android browser and Mini Apps local. |
| Profiles, setup, help, diagnostics, Settings search, links and tool defaults | 06/24/DL10/29 preserve old destinations as safe redirects where needed. Explain upgrade, refusal, orphaned settings and recovery. Remove retired actions everywhere at cutover. |

### Endpoint inventory

Source defaults only. [Build variants](../../app/build.gradle.kts), [Go entry](../../agy_ide_bridge/main.go), [config](../../agy_ide_bridge/pkg/config/config.go) and user overrides can select different endpoints.

| Context | Bridge / hub | Android MCP / plugin host |
|---|---|---|
| Go defaults and legacy saved Android URLs | 1234 / 1235, legacy Android defaults migrate to the variant | — |
| Stable-ID release | 1236 / 1237 | 8767 / 8867 |
| Debug | 1238 / 1239 | 8768 / 8868 |
| Side-by-side release, including current alpha by default | 1240 / 1241 | 8769 / 8869 |
| Ubuntu chroot | Variant bridge and hub +100 | Phone callbacks as above |
| PC override | Advertised values, fallback 1244 / 1245 | Pairing UI defaults to 1250, discovery `_antigem-pc._tcp` |

- MCP can bind an alternate or ephemeral port. Reverse forwarding uses the default on the server and actual bound port on the phone. Plugin host uses default MCP +100. Preserve LocalPorts and MiniAppPermissions exclusions, including moved listeners, REA/CDP 9222 and ephemeral CloudPreviewServer. Keep agent internals and native-host sockets private.
- Stored SSH login flows default to loopback 8022. Use the actual selected login, PC or server setting. ADB reverse defaults are 15555/15556, with discovered device ports or TCP 5555 where applicable. Custom forward, listen and bind values require per-profile review. None reserves a Link port.

## Identity contract for phases 04–08

Use structured fields, with opaque IDs scoped as below. The host owns its resources regardless of who dialed. A reference locates data. Authorization still requires the [host checks](TRUST.md) on every action.

| ID | Scope and lifetime |
|---|---|
| Installation | One private installation identity per app data root or headless service instance. Allocate once at migration, persist outside ordinary backups, bind to protected identity material at enrollment. Survives ordinary restart and rename. A clone, reinstall or lost key requires recovery or fresh enrollment. |
| Peer | Local relationship ID pointing to a verified remote installation and identity binding. Separate grants, revocation and expiry by direction and actor. Addresses, discovery, old PC IDs, SSH pins, names and ports are hints only. |
| Profile | Stable local configuration ID, separate from display name and peer. Bind to the selected resource owner and environment. Two profiles may access one installation. Endpoint IDs represent replaceable routes only. |
| Workspace | Host-issued opaque ID within owner and environment. Resolve the permitted root there. A path, drive letter, URI, project title or working directory is display or lookup data only. Use an explicit projectless scope when supported. |
| Account | Owner-scoped provider and opaque account ID. Distinguish signed-out and accountless Local from unknown identity. No email, token or cloud project ID as account authority. |
| Agent | Preserve AgentKind as backend type. Identify the actual configured agent within owner, environment, profile and account. A model change alone does not create another host. |
| Conversation | Native thread ID inside the workspace, agent and account scope. Keep provisional draft IDs distinct until adoption. Preserve the original thread on fork and a scoped alias on move. |
| Generation and operation | Increment connection generation on rebinding. Reject stale events and callbacks. Keep durable operation ID across reconnect for status reconciliation. Never key durable history by a transient socket or generation. |

For a client record, carry **local profile + resource owner installation + environment + workspace + account + agent + conversation**, omitting only fields irrelevant to that resource. Keep peer and session context alongside requests. The host resolves its own authorized resources independently of client profile IDs.

**Old local records.** Reserve `self` as an installation-relative alias resolved once to the persistent local installation ID. Keep Termux, each chroot and offline Local distinct. Bind only proven local records. The string `local` alone cannot distinguish previous environments. Leave unknowns in a read-only legacy collection with their original keys. Never mint an identity just by reading an old profile.

| Example, all IDs illustrative | Resource owner | What stays separate |
|---|---|---|
| Phone P opens PC A's `demo`, thread 7 | A / workspace W / Codex / 7 | P's profile for A. A checks P's read grant. |
| A opens P's `demo` on the same session initiated by P | P / workspace W / Codex / 7 | A's profile for P. P checks a separate grant. Redialing from A changes neither owner. |
| P opens PC B's `demo` with the same path, W, account label, thread and tunnel URL | B / workspace W / Codex / 7 | B has its own binding, queue, cache and grants. A's pending approval cannot follow the switch. |

These are design cases for L05. No pairing or runtime isolation has been demonstrated.

## State that currently assumes one machine

Paths below start at the [Android source root](../../app/src/main/java/ai/antigem) unless linked elsewhere. The destination column describes future ownership. Preserve existing Android readers and keys during extraction.

| Current state and key | Destination scope and migration rule |
|---|---|
| [ServerDraft](../../app/src/main/java/ai/antigem/ui/settings/connections/ServerDraft.kt), ServerProfiles, ServerApply and ServerProbes. `profiles_json` matches remote flag and name. Local records can hold environment, Ubuntu root and executable paths. Remote records can hold tunnel, login, edge, binaries, install root, listen/bind and optional secrets. | 06 assigns separate profile IDs to saved and inactive records. Inventory effective override, underlying saved values, unsaved edits and revision independently. Preserve original secret stores and never include secret fields in a migration report. Keep conflict checks and explicit selection. |
| PcConnect enabled flag, `pc_paired_json`, `pc_active_id`, legacy phone ID and client key pair. AuthPreferences current bridge HTTP/WS, hub, SSH, security token and edge header. `anti_gem_ssh_hosts` pins host:port. | 06 preserves legacy settings locally. DL03 creates independent trust. 07 resolves endpoints and credentials once per generation. A PC mask must never overwrite the saved login. Keep SSH pins solely for SSH. |
| LocalServerManager, LocalEnvironmentManager, StoragePaths, ChrootManager, BridgeStartup, RemoteServerManager control session, supervisor, pending operations, tunnels, log and shared status | 06/07 bind process ownership to installation, environment and profile. Scope health, control, cancellation and log access to generation. Keep app lifecycle, Termux paths and unpack locks local. |
| [AgyBridgeService](../../app/src/main/java/ai/antigem/data/remote/AgyBridgeService.kt) pools, active socket, hub/auth readiness, login and account events. AgyHubClient, AgyCsrfManager, AgyOkHttpClient, HubTransport and service instances for auth, chat, conversation, model, project, MCP, audio and plugin. | 07 keeps local pool policies. Scope endpoint, CSRF, transport selection, subscriptions, retries, BridgeInfo, proxy decisions and inspector attribution to owner/profile/generation. Share only stateless infrastructure. Never replay a login event into another account. |
| AndroidLocalBridgeServer, LocalServerAuth, McpDeviceId, BrowserExtensionManager, BrowserSessionManager, LocalTerminalBridge, AdbTunnel and AdbConnectManager | Installation owns listeners, secrets, OS permission and local effects. DL02/06 issue companion-specific callback handles. Cancel on disconnect or revocation. The phone tools key never authenticates a peer. |
| [AgentPreferences](../../app/src/main/java/ai/antigem/data/agent/AgentPreferences.kt) · `agent_prefs` enabled flags, first choice, AGY telemetry and bridge flags | Keep phone launch choices local, including default AGY and nonempty selection. 04/06 separate profile visibility from host availability and host launch policy. No remote reconfiguration from a picker. |
| AGY · AuthPreferences preferred model ID/key/name, enabled models, project, subscription and OAuth state. AgyAccounts, AgyCloud, AgyWebAccess, HubMediaResolver and CloudPreviewServer | 06/16/23 scope model and quota caches, login, cloud projects, previews and media to owner/profile/account. Keep local browser state local. |
| Claude · `claude_code_prefs` permission mode, voice language, New Chat agent, initialize cache and provider picker | 06/17 keep language local, New Chat choice profile-scoped, provider and initialization data agent/account-scoped. Invalidate stale capabilities. |
| Codex · `codex_prefs` model, effort, permission mode and provider picker | 06/10 scope to configured agent/account. Keep thread adoption and pending RPCs with the original conversation. |
| OpenCode · `opencode_prefs` model, agent, permission mode, hidden providers/models, variants and timeout. OpenCodeAuth | 06/18 split profile display choices from account/provider selections, login attempts and generation-bound events. |
| DeepSeek Harness · `dsh_prefs` model, effort and provider picker | 06/19 scope to agent/account. Bind page cursors, session details and live state to conversation. |
| Local · `local_agent_prefs` model and generation/compaction settings | 06/20 keep artifacts, model execution, KV state and offline sessions on the owning device. Never move to the currently selected remote bridge. |
| ChatViewModelHolder, [ChatSessionStore](../../app/src/main/java/ai/antigem/data/agent/ChatSessionStore.kt), backend clients, selected project, conversation drafts, shared New Chat ID, attachment jobs, prompts, tool dialogs and [ToolDetailRequests](../../chat-models/src/main/java/ai/antigem/domain/model/ChatModels.kt) handler | 04/08 keep the Android process holder. Bind each store, backend, request, event collector and draft to its full owner. Route detail by originating turn. Preserve one subscription across rotation. Windows own selection, never the running turn. |
| PinnedChats stores IDs in `pinned_chats`. HiddenChats, ChatCompletionMonitor, AgentTeamLinks, TeamCore and JarvisController use chat membership and alert state. | 08/15/33/34 scope pins, visibility, member links, notifications and completion deduplication to conversation and owning team or assistant. Keep Teams and Jarvis independent of app queue callbacks. |
| ChatFeedCache conversation slots, StepGroups timing, ChatTails memory and `files/chat_tails/<agent>/<chat>.json`, expansion and preview caches | 05/08 namespace by conversation and message/step. Rebuild ambiguous derived rows rather than displaying another host's tail. Preserve original disk data and Android trim behavior. |
| [InlineMediaStore](../../chat-engine/src/main/java/ai/antigem/data/media/InlineMediaStore.kt), ChatAttachment path, localUri, URL and Base64, AttachedFiles hidden paths, picker uploads under `~/.antigem/uploads` | 05/08/27 keep local bytes and URI grants installation-private. Track upload source, destination owner, workspace, transfer and attachment IDs separately. Validate access before reuse or deletion. A path in a transcript grants nothing. |
| [HostFileUri](../../app/src/main/java/ai/antigem/data/remote/HostFileUri.kt), Conversation.workspaceUri, AgyProjectService, project settings, cloud project IDs, SlashCommandsCache, CustomSlashCommands, PromptExpansion | 04–07 resolve file links and folderKey only within a host filesystem, preserving Windows drive/UNC and case rules. Key project lists, commands, history grouping and settings by owner/workspace, with account and agent where relevant. No matching by basename. |
| PhoneSource, BridgeSource, FileExplorerApi, CrossTransfer, ExplorerNav and ExplorerPrefs favorites (side/path), last paths, tabs and recent folders. IncomingShare, IncomingUriGuard, AntiGemFileProvider and AntiGemDocumentsProvider | 06/27 replace the single bridge side with an explicit owner and granted root. Preserve picker/window context and both transfer endpoints. Android `content://` stays with the granting installation. Stage bytes for another host. Re-request expired permission. |
| IdeDaemonManager `termux_ide_prefs` active_proj_name/path, IdeApiClient, GitApiClient, dirty tabs, recent files, ProjectCheckpoints project map and byKey lookups | 06/08/27–29 bind project, document, branch and checkpoint to owner/workspace, then conversation and turn for restore. Preserve dirty buffers. Never restore or delete by turn ID alone. |
| LocalTerminalManager, SshSessionManager, RunManager, GitHubManager, terminal launchers, tmux and jobs | 07/30/31 bind session ID, PTY, working folder, actor, login and output to execution owner. Window detach does not imply job termination. |
| NotesRepository, GlobalContext, AgentMemory, backups, TeamCore, JarvisManagers, schedules and delegated tasks | 06/08/32–34 preserve local stores and explicit sharing choices. Scope reads, sync cursors, exports and background effects by profile, workspace, actor and conversation as applicable. Never infer remote access from local context. |

### Queue and cutover hazards

1. [ChatViewModel.queueKey](../../app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt) builds `QueueKey(agent, chat, server)`. Local inference or Remote off gives `local`, remote AGY uses the hub URL and other remote agents use bridge HTTP. Two PCs behind identical loopback forwards can produce exactly the same key. [MessageQueueManager.rekey](../../app/src/main/java/ai/antigem/data/agent/queue/MessageQueueManager.kt) looks for a single old agent/chat match. Preserve the server field as a hint, never as proof.
2. [AndroidQueueStorage](../../app/src/main/java/ai/antigem/data/agent/queue/AndroidQueueStorage.kt) uses `message_queue/settings` and `noBackupFilesDir/message-queue/index.json` with `<item-id>-<index>.b64` sidecars. **Do not call QueueFiles.load for read-only inventory.** With persistence off it deletes the directory. Preserve no-backup semantics, order, paused items, interrupted turn IDs and attachment references. Do not turn volatile payloads into persistent records.
3. At 08/DL29 stage a separate versioned mapping for proven records. Hold unresolved, corrupt, missing-media or unacknowledged items without sending. Reconcile with the original host, confirm ambiguous mappings with the user and require explicit resume. Move a provisional draft, files, queue and selection exactly once on adoption. Ignore late completion or approval from the previous generation.
4. Before switching, preserve edits and notes, suspend transfers, record live job owners and cancel stale callbacks. Activate one validated generation atomically. On interruption retain the last committed selection, new work and latest revocations. Never restore old trust from a backup. No automatic SSH fallback after retirement.

## Remote-only phone decision

The ARM APK admits armeabi-v7a for server access while its bundled Android bridge targets arm64. **Plan an ABI-specific 32-bit Android build of the same integrated executable in lightweight client mode.** Select by runnable ABI and OS, deliver privately without Termux, chroot or agent bootstrap, and start only on demand. Do not ship a second daemon or assume arm64 works on a 32-bit OS.

DL01/02 must establish toolchain, dependency, loader, execution location, minimum API, protected key access and packaging feasibility. DL09/28/30 must demonstrate enrollment, remote chat, reconnect, transfer, idle and upgrade on physical remote-only hardware. If unavailable, retain current access during development and block DL29 cutover until a compatible delivery path is demonstrated. No support claim from installability alone.

## Reference workloads and missing evidence

Use [00 conditions and sampling](../multiplatform_guide/00-baseline.md) and [Link measurements](ACCEPTANCE.md#phone-cost-matrix). These fixture specifications are proposals. No fixture files or measurements were created.

| Reference variant | Raw executable / xz / APK / installed copies | Process count / cold start / warm return |
|---|---|---|
| ARM64 Android, no chroot | Pending | Pending |
| ARM64 with Linux chroot asset, each runtime separately | Pending | Pending |
| x86_64 Android plus Linux asset | Pending | Pending |
| ARM APK on 32-bit Android, remote only | Package and installed bytes pending, no runnable bundled arm64 bridge | Pending, include SSH and PC access |
| PC-owned bridge and operator-managed server | Host binary and deployed footprint pending, no host APK | Pending, separate attach from launch |

Separate debug, stable and side-by-side channels, Netcap bundled vs downloaded, local vs remote and actual ABI. Record app and bridge revisions, CPU/OS, profile alias, role, route, permissions, network, sample counts and raw evidence per direction. Keep hot and cold runs separate. Build comments are estimates only.

- **Transfer T1** — freeze two 256 MiB files, one repeated byte and one fixed pseudorandom fixture. Record digests before reuse. Transfer each direction on the same LAN using existing Explorer where possible, then QUIC and enabled TLS fallback separately. Record verified bytes/s, elapsed time, CPU/GiB, peak PSS, failures and post-stop retention.
- **Mixed M1** — replay the same long history and five-minute synthetic stream at 10 events/s. Start T1 at 30 seconds, type once per second, scroll every 10 seconds, present an approval at 60 seconds and interrupt at 240 seconds. Record actual overlap, input-to-visible latency, frame overruns, drops, approval and stop latency. Report unsupported legacy actions separately.
- **Idle I1** — matched 30-minute screen-off intervals for original local and legacy connected modes, then Link off, on-demand after disconnect, paired idle, lightweight and full roles. Match charging, thermal state and network. Sample start, 5, 15, 30 minutes and 10 minutes after stop. Separate bridge, app and child processes, listeners, threads, wakeups, CPU, PSS, bytes, reconnects and battery.

A1/A2/A4/A9/A11 and L01/L05/L06/L07/L10/L13/L15 remain pending, including both initiator directions and simultaneous owners. No tolerances set. The smallest recovery today is to leave routing and storage untouched and revise only this mapping.
