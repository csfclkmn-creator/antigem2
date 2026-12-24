# 8.8–8.9 · Agents, accounts and extensions

[Phase 8](../08-settings.md) · [Shared shell](foundation.md) · [Next · Jarvis and Teams](assistants.md)

## 8.8 · Agents and shared context

### First page

Use `agents/AgentsSetupUi.kt`, `AntigravitySettingsMenu` and the current enabled-agent predicates. **Manage agents** shows the enabled selection and opens the existing chooser. Follow it with one row per enabled agent, then **Shared across agents**. Avoid account probes, provider catalogs and token calculations on the Settings root. For a disabled or unsupported choice give the actual reason at the chooser, including the existing DeepSeek Harness architecture and chroot constraints. Preserve the pending selection, Apply and restart confirmation, local server stop and applying state.

Give each agent a separate card for its logo, name, current location and cached status. Below it, group account, provider and behavior settings together. Start the second group at MCP Servers. Leave a 12 dp gap between groups without headings. Keep the three on-device links together. Move a missing prerequisite to the first position without duplicating it. Separate account sign-in from API readiness. Preserve the selected project and show it near every scoped editor. Identify the agent in the compact title or first group when titles like “Permissions” repeat.

### Shared across agents

| Child | Structure |
| --- | --- |
| **Global context** (`GLOBAL_CONTEXT`) | Preview what is sent. Keep the built-in, read-only environment block with the actual run location and expandable exact text. Separate personal entries with create/edit/delete, title, content, first vs every message and Include Jarvis. Explain the effective scope. |
| **Memory** (`AGENT_MEMORY`) | Master, supported-agent selection, list limit and save-chat-history choice. A separate Manage memories list provides search across memory and past chats. Detail keeps name, description, content, author, always vs relevant, global vs selected project, path and deletion. Disabled memory does not delete stored entries. |
| **Memory → Saved chats** (`AGENT_HISTORY`) | Distinguish agent-visible history from the main conversation list. Filter by title, project or agent. Keep grouping, edited badges, read/edit limits, save feedback, single removal and guarded Remove all. Show bridge unavailable and retry without losing the query. |
| **Design reviews (EGM)** (`EGM`) | A brief example of a planner and reviewer with scope and token-cost note. **Setup** owns release/development source, install/update/reinstall and output. **Review process** holds command enablement, reviewer choices, stop between stages, re-review count and parallelism. **Reports** owns project output folder. **Instructions** separates ordinary and Jarvis roles, per-command templates, edit/reset and the usage guide. Keep variant restrictions and removal confirmation. |
| **Message queue**, **Notifications** | Links to [the conversation settings](personal.md#84--chat-navigation-and-notifications). Keep original source callers and search terms. |

### Standard pattern for account, model and permission pages

- **Account** distinguishes the installed program and running service from authentication. Keep the user’s provider choice, signed-in identity, plan or usage where known, and refresh. Put update/install output in the [shared operation frame](setup.md). Restart, removal and signing out name the affected machine and any interrupted replies.
- **Providers → Provider detail** shows identity, endpoint, credential status and usable models. **Connection** owns endpoint, auth and supported headers. **Models** owns fetch, filtering, multiple selection and manual model IDs. **Model detail** exposes only supported capability, context, output and reasoning fields. **Advanced** owns timeouts, retries or mappings. A test requiring a request says what it sends before activation. Keep errors, latest outcome and Save distinct. Do not infer a default, force a sign-in or replace a stored key when a field is left unchanged.
- **Permissions** names the exact agent, project and activation time above the choice. Translate each level into an outcome sentence. Preserve original behavior, validation and explicit elevated-access confirmations. Never map dissimilar policies to a universal switch.
- **Tools** has direct links to supported MCP, skills and plugins. The links are agent-specific. Avoid an extra menu layer between an agent and a frequently used page.

### Antigravity

Use `ANTIGRAVITY` and keep these current IDs as launch targets. Split the stacked cards from `agents/BridgeUi.kt` and `Agy*Card.kt` by purpose.

| Existing route | New children and actions |
| --- | --- |
| `AGY_CLI` | **CLI & updates** with installed version, current target, install, update check and running output. Preserve bridge-version mismatch, restart/later and CLI update choices. **Google account** with sign-in, cancel and sign-out. **Saved accounts** with save current, switch, last used, add, delete saved copy and warning about active replies or unsaved identity. **Connection & privacy** separates WebSocket restart requirement, telemetry and browser access. Put Uninstall at the end of CLI management. |
| `AGY_CLOUD` | **Cloud agents** switch and availability. **Projects** with list, create, rename, repository picker, refresh, private-repository constraints, delete consequence and New chat here. **Connections** lists GitHub/Drive status, browser handoff, expired connection, reconnect and disconnect. Keep this account separate from Connections → GitHub. |
| `AGY_VOICE` | **Voice calls** shows quick settings tile, home shortcut fallback and floating call window permission. Differentiate Antigravity calls from Jarvis. |
| `COMMANDS` | **Review & execution** for artifact review and security presets. Custom controls expose terminal execution, outside-workspace files, sandbox and file review. **Permission rules** lists filters, allow/ask/deny and add/edit where supported for command, MCP and read/write targets. **Projects** shows inheritance or override per project. **Approval duration** covers current scope choices. Preserve live daemon sync, refresh, unavailable, retry and deletion. |
| `MCP` and `AGY_MCP_CATALOG` | **MCP Servers** shows built-in presets, Custom Plugin MCP and configured servers. **Cascade MCP Catalog** is a sibling for custom servers, installed app plugins and marketplace packages. Expose both through Agent tools as well. |
| `SKILLS_PLUGINS` and `AGY_PLUGINS` | Follow [8.9](#89--extensions-and-agent-tools). Keep installed status, project scope, global scope and the Google plugin store. |

### Claude Code

Keep `CLAUDE` and `CLAUDE_PAGE` with the actual `ClaudeSettingsPage` values in `claude/ClaudeSettingsScreen.kt`. Use `ClaudeProvidersPage.kt` for the provider flow.

| Page | Task grouping |
| --- | --- |
| `ACCOUNT` | CLI install/update and output, sign-in/out, current subscription and plan usage with refresh, short and weekly windows and unsupported usage states. Keep uninstall in CLI management. |
| `DEFAULTS` | **Model & reasoning** for model, effort and thinking. **New chats** for default permission, output style and dictation language. Preserve explicit Save and new-chat scope. |
| `PROVIDERS` | Presets and custom endpoints, response timeout, migration from existing settings, key transmission, provider model list, test, custom list URL and supported filtering. Give field mapping, pagination and raw response their own advanced views. Keep model mapping, background model, thinking budgets, context/output defaults, retries, beta controls, headers/environment and idle-chat restart options. |
| `PERMISSIONS` | Sandbox availability, rules by decision and scope, validation, add/remove, and the current-project requirement. Link to the default mode under Defaults. |
| `MCP`, `PLUGINS`, `SKILLS` | Preserve project/user scopes for MCP. Plugins have Installed, Discover and Marketplaces. Keep catalog refresh, search, install/update/enable/remove and GitHub skill flows. |
| `MEMORY` | **Instructions** for global and project CLAUDE.md, explicit Save. **Project notes** for agent-generated notes and deletion. Distinguish this from shared memory. |
| `ADVANCED` | A dedicated settings JSON editor with reload, validation, Save and unsaved exit handling. Keep technical content out of normal Defaults. |

### OpenCode

Keep `OPENCODE` and `OPENCODE_PAGE`, using `opencode/OpenCodeSettingsScreen.kt`, `OpenCodeProvidersPage.kt` and `OpenCodeMcpPage.kt`.

- `SERVER` — program and server status, install/update check, start, restart and removal. Show the consequences for active replies and current output.
- `DEFAULTS` — approvals and new-chat agent choice. Explain the existing Build and Plan roles. Keep the actual applicability to chats.
- `PROVIDERS` — **Accounts** with connect, switch, rename and disconnect. **Connect a provider** supports provider search, key, browser, timed code and existing server-login paths where available. Preserve alternate sign-in methods and expiry handling. **Models** has per-provider/per-model visibility, filters and bulk choices. **Manual provider** holds protocol, base URL, optional key, timeout, fetch, manual selection and capability details. Preserve free-model access where available.
- `MCP` and `SKILLS` — use the current adapter-specific server forms and supported skill picker. Do not imply support for a separate plugin marketplace.

### Codex

Keep `CODEX` and `CODEX_PAGE`, using `codex/CodexSettingsScreen.kt` and its provider, MCP and plugin files.

- `ACCOUNT` — install/check/update/restart and removal with current target and running-reply warning. Sign in through browser or device code as supported. Preserve pending, cancel, switch back to ChatGPT and sign-out.
- `USAGE` — plan and separate available limit windows with reset time, refresh behavior and signed-out/no-report states. Avoid reporting missing usage as zero.
- `PROVIDERS` — response timeout, supported presets, custom endpoints and existing config import. Preserve import vs switch to ChatGPT, key source including environment reference, model discovery/manual entry, context, output, images, reasoning efforts, default effort, headers, official-client choice, query parameters, retries, stream idle timeout and restart/later behavior.
- `PERMISSIONS` — existing approval options and scope. `MCP`, `PLUGINS` and `SKILLS` — support server state, catalogs, marketplace source and per-action progress where available. Keep these separate from app plugins.

### DeepSeek Harness

Keep `DSH` and `DSH_PAGE`, using `dsh/DshSettingsScreen.kt` and the sibling provider, MCP and plugin pages.

- `SERVER` — supported runtime/version, free space and prerequisites. Separate install/update/repair, start/stop/restart and removal. Show current route, running tasks, uptime, idle timeout, recent log and full output when requested.
- `PROVIDERS` — default model, reasoning effort, output limit, response timeout and title generation. Separate built-in provider key management from custom connection editors. Preserve shared-key explanations, manual IDs, fetch and merge, API type, image/tool capability, header and caching choices, idle timeout, reasoning-level mappings, compatibility and restart consequences.
- `BROWSER` — access status, existing scope, address, login duration, browser handoff and restart information. `PERMISSIONS` — initial mode for new chats with its actual consequences.
- `MCP`, `SKILLS` and `PLUGINS` — keep built-in vs downloadable vs custom plugins, source, version selection, inspection, install/update outcome, failures, job details and restart banner. Preserve existing name and transport validation.

### On-device

`LOCAL` uses `local/LocalChatUi.kt` and `LocalModelsPage.kt`. Split the current scroll into **Runtime**, **Models** and **Chat defaults**. Runtime shows processor compatibility, LiteRT-LM download, size, engine choice, current load, last error, unload and removal. Models keeps gated access token management, custom links, storage/RAM information, progress/cancel, context choices, load and deletion. Reflect actual backend refresh on changes. Defaults separate context and auto-compaction from system prompt, reply length, thinking and advanced sampling (temperature, top-K, top-P). Retain model limits, reset and restart warnings. Chat-only Compact now stays scoped to its chat.

## 8.9 · Extensions and agent tools

The home destination **Extensions** is a directory with three clear routes. **Custom commands** expands text in chat. **App plugins** changes AntiGem. **Agent tools** opens a chooser for an enabled agent and the supported MCP, skills or plugin page. Show which agent will receive a tool before any changes. All paths reach the same editor. Keep the originating list when returning.

### MCP servers

Keep Quick presets visible on arrival for all five supported agents. Use a compact grid with two columns on a typical phone, one on narrow windows or with large type, and more where space allows. Give each preset an outline symbol, name and short hint or checked Added state. The server count jumps to configured servers. Put setup links after the list.

1. **Configured** — current agent and project, refresh/test where supported, connection state, enabled state, transport and known tool count. Loading, signed out, unavailable, no servers and disabled are different states. Open details for discovered tools and errors. Keep edit and confirmed removal on the item.
2. **Add** — preserve supported built-in integrations, app plugin picker, REA, Jarvis, device and browser tools. All five agents offer Custom Plugin MCP in Quick presets. Antigravity also offers the app plugin picker in Cascade MCP Catalog alongside custom server creation and marketplace installs. Other agents keep their own custom server presets. If a prerequisite is missing, go to its real setup flow and return to this draft. Preserve existing device-ID and remote warnings.
3. **Editor** — select supported local command or remote transport. Show only relevant command, arguments, working folder, environment, URL, headers, name and scope. Keep agent-specific fields and storage. Antigravity keeps raw JSON, formatting/validation, catalog and README preview. Claude retains its own scope choices. Keep distinct constraints and apply/restart behavior for Codex, OpenCode and DSH.
4. **Finish** — distinguish saved, starting, enabled for next chat, pending restart, failed and connected. A probe or refresh must never overwrite unsaved changes. Return to the exact server after refresh. Existing dynamic Antigravity server results land on that server.

### Skills and plugins

- **Agent skills** — scope filters, enabled state, source, details and Markdown. GitHub import finds available skills, supports selection and explains collisions, updates and the effect on new chats. Preserve refresh, update, removal and any real folder deletion warning. Respect differences among agents.
- **Agent plugins** — separate Installed, catalog and marketplace management where supported. Keep Antigravity’s Google catalog and GitHub flows. Preserve marketplace add/refresh, details, version, enablement, progress and uninstall where available. `SetupWithAiDialog` keeps its agent, skills/plugin scope, explanation and copyable prompt as a fallback. Copy never sends automatically.
- **App plugins** (`WEBVIEW_EXTENSIONS`) — Installed, Repositories and Add ZIP. Detail shows identity, source, author, current/new version, license, files, skills, tools, approval and requested permissions. Highlight new permissions and website scope on updates. Keep update vs install as new, folder collision handling, reload, ZIP export, source links and separate removal of stored data. Use clear progress for reading, downloading, extracting and starting. Retain the existing MCP picker for enabled plugins.
- **Repositories** — add, validate, refresh, update and remove a source. Move host-your-own guide, Markdown viewer, download and SDK ZIP into **For plugin authors**. Failures in one repository leave installed items usable.
- **Custom commands** (`SLASH_COMMANDS`) — show command name, description and source. Editor shows expansion with a safe sample argument, optional plugin and skill selection, validation and Save. Keep protected built-ins, edit/delete and confirmed Restore defaults distinct.

**Exit.** Enter each enabled agent directly and through search. Compare identical labels under two agents. Open a tool prerequisite from an unsaved server form and return to the same agent and project. Exercise unsupported, signed-out, offline, API-only, empty, large catalog and pending-restart states. An app extension install cannot silently enable an agent integration.
