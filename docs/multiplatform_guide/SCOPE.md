# Product scope and ownership

[Guide](README.md) · [Source files](SOURCES.md) · [Settings ledger](SETTINGS.md)

**User decisions** — native Android performance first, macOS/Windows/Linux desktop clients, Device Link in the same Go bridge executable, extension-only desktop browser automation, no embedded browser and no Mini Apps on desktop.

**Planning assumptions** — portable features remain in scope. Phone hardware, Android system services and phone environment management stay with Android. Paired devices connect both ways. The new release replaces legacy PC pairing and SSH app transport. System-wide desktop packet capture and unrestricted accessibility automation remain outside scope. Record any scope correction in PROGRESS and update the owning phase. Never count a missing portable feature as a platform exclusion just because it is hard.

## Linked devices and servers

The [Device Link index](../device_link_guide/README.md) is part of the required product scope. DL00–DL10 establish Go transport, local IPC, permissions, standalone VPS operation and multi-host ownership. DL11–DL19 cover transfer, sharing, clipboard, notifications, input, media control and handoff. DL20–DL27 include capture, media, additional displays, synchronization, automation and off-LAN connectivity. DL28–DL30 cover measured acceptance, retirement and packaged interoperability. Optional user activation does not remove a feature from the implementation plan.

## Screens and workflows

| Route or workflow | Shared responsibility | Android owner retained | Desktop outcome | Phase |
|---|---|---|---|---|
| Launch and onboarding | selected profiles, availability, consent | Application, MainActivity, recovery, phone installation | attach, local and remote entry, diagnostics | 06–10, 21–23, 37 |
| CHAT | feed, models, send, stream, tools, question, queue, history, cost, context, export | gestures, content URIs, permission launches, speech and glass | native Compose workspace, keyboard and selection | 08–20 |
| IDE | documents, tree, tabs, diff and source control | Sora and native viewers | JVM or Compose editor, external links and source previews | 27–29 |
| TERMINAL | streams, sessions, resize, linked PTY and independent SSH terminals | JNI, Termux, extra keys, tmux and phone shell | terminal frontend for existing PTY contract | 30 |
| BROWSER | URL intent and explicit automation requests only | entire built-in browser, debugging, extension manager | no route, history or browser tab. Use external extension | 26 |
| NOTES | notes, tasks, storage semantics and tools | app files and phone interactions | scoped local notes and tools | 32 |
| FILES | project operations, remote browse, transfer, artifact handling | providers, incoming shares and Android grants | local and remote file sources | 27 |
| RUN | configuration, sessions and logs | foreground service, phone shell | working jobs, status and external preview | 31 |
| PRIVATE_SPACE | encrypted format, vault commands and lock rules | Android hardware keys, clipboard and protection | independent vault with supported OS protections | 35 |
| NETWORK | request composition, inspection, rules supported by existing endpoint and diagnostics | Netcap VPN/root, certificates, tiles and consent | compatible inspector and request tools. No assumed OS-wide interception | 38 |
| TEAMS | members, chats, tasks, tools, memory, safety, growth and routines | Android DB, services and attention | desktop store and lifecycle | 33 |
| Settings | navigation, controls, search, caller history and localization | Android activation and permissions | searchable supported subset and desktop controls | 24, 38 |
| Jarvis, audio and voice | assistant state, confirmations, tasks and supported speech | wake services, accessibility, calls, tiles, bubbles | in-window assistant, explicit supported audio controls | 34 |
| Pets, appearance and personalization | art, settings, motion and collection | native text, outside-app permission, overlays | in-window pet and desktop drawing adapter | 11, 36 |
| Mini Apps | preserve any transcript text only | installer, editor, runtime, SDK, signing, background and all integrations | absent, including Settings and tool routes | 13, 25, 38 |
| Maintenance | supported backups, language edits, help, changelog, diagnostics | APK updater, phone storage and reset | independent data root, updates and recovery | 24, 38–43 |

Desktop must also account for notifications, incoming links, project checkpoints, agent installations, skill repositories, GitHub, cloud, command expansion, permissions, custom fonts and themes, error reporting, support and user-directed data deletion. Use the [Settings destination list](SETTINGS.md) as a second inventory. Do not infer product behavior from menu presence alone.

## Agent contract

Every enabled agent needs a real availability state, model selection, settings, send, error, cancel and reopen path. Support fork, paging, tool detail, permissions, questions, retry, checkpoints, upload and queues according to existing capabilities. Hide unavailable commands in all menus, shortcuts and tool handlers. Preserve existing IDs and agent-specific exceptions. Register supported linked operations, permissions and failure cases per backend in the phase that introduces it.

| Agent | Particular failure cases | Phase |
|---|---|---|
| Codex | thread adoption, effort mapping, incomplete turns, unavailable provider | 10 |
| Antigravity | hub restart, initial trajectory, partial step merge, cloud account changes | 16 |
| Claude Code | streamed transcript, tool-result boundaries, subagents, socket reconnection | 17 |
| OpenCode | part metadata, permissions, ordered events and paged histories | 18 |
| DeepSeek Harness | large tail, cursor overlap, details and provider changes | 19 |
| Local | offline model, KV reuse, compaction, image retention, no implicit cloud or tools | 20 |

## Tool routing

The embedded AndroidLocalBridgeServer is coupled to browser, terminal, input and Context. Do not move it wholesale. Supply handlers only after the owning feature is available. Capability filtering must cover enumeration, invocation, help, deep links, saved settings, agent defaults and search.

| Current tool | Desktop path |
|---|---|
| browser_mcp | installed external extension and native host, 26 |
| terminal_mcp | consented desktop terminal sessions, 30 |
| notes_mcp | profile repository, 32 |
| jarvis_mcp | only supported desktop tasks, 34 |
| theme_mcp and language_mcp | shared settings with local authorization, 11 and 24 |
| pet_mcp | supported collection and in-window actions, 36 |
| team_mcp | separate existing TeamCore route, preserve its scoped authorization, 33 |
| google_flow_mcp and custom_plugin_developer_mcp | keep Android WebView runtime tools on phone. External browser tools must be independently supported before exposure |
| android_automation_mcp and mini_app_developer_mcp | Android only |

## Desktop exclusions and fallback rules

- Exclude Android Termux bootstrap, PRoot, X11, chroot, phone-targeted REA setup, phone Android development setup, Shizuku, ADB pairing services, root access, DeviceAdmin, accessibility automation, VScreen, tiles, widgets, launcher shortcuts, phone bubbles, APK update/install and Android documents provider. Keep their Android functions, routes and tests intact.
- Never embed HTML in a desktop browser component. Interactive HTML, multi-file sites, Mermaid and STEM without a safe native renderer show readable source. Preserve copy, export and accessibility. A system browser can open a user-selected external link. Never open agent-supplied active content automatically.
- Apply the same exclusion to cloud previews, auth, help, IDE HTML, YouTube, extension configuration, third-party login and error pages. No web-based editor or terminal hidden behind another component.
- Keep desktop external web search separate from automation. Ensure no implicit access to tabs outside the user-authorized browser session.
- A cross-platform app may offer desktop features only on supported hardware. A missing implementation on supported hardware is open work. Document the exact reason for each target restriction.
