# 8.12 · Integration and acceptance

[Phase 8](../08-settings.md) · [Foundation](foundation.md) · [Tracker](../PROGRESS.md)

**Planning status.** This is a future acceptance plan. No tests, builds, installs, device commands or performance measurements are authorized by this document. Follow the current user request and repository instructions. Use the [Phase 7 evidence conventions](../07-verification.md) for future authorized comparisons. A code review can establish wiring, never frame-time results.

## Coverage map

For every destination, include the [shared design review](design.md#implementation-and-review). For Appearance and Chat & navigation, follow the [8.alpha page map and phone cases](alpha.md#future-phone-review) alongside the original route inventory.

The [8.0 source inventory](inventory.md) records the old callers, parents, conditional rows, search anchors, editor and task ownership, and pre-shell transition settings. See the [8.0A migration record](../PROGRESS.md#2026-12-16--phase-80a--settings-launch-and-host) for the current entry points.

The left column uses existing `SettingsSection` identifiers. During each migration pass attach the actual new destination identity, relevant row keys, availability predicate, direct-entry and Back behavior to the implementation record. Keep compatibility aliases resolvable but out of duplicate results. The linked detailed plans cover the nested forms, lists and agent enums.

| Existing destinations | New owner | Critical return case |
| --- | --- | --- |
| `MAIN` | [Home and Search](foundation.md) | History gear returns to the same open drawer. Direct entry returns to its actual host. |
| `APPEARANCE`, `THEMES` | [Appearance](personal.md) | Appearance opens the hub. Themes opens Theme & colors. Route old row links to their new owner. |
| `FLOATING_PILLS`, `STEM_RENDERING`, `MESSAGE_QUEUE` | Chat & navigation | Preserve child section, live preview and editor state. |
| `PETS`, `PET_EDIT`, `PET_STORE` | Appearance → Pets | Keep built-in or pack ID, collection scroll and source. |
| `LANGUAGE`, `LANGUAGE_TEXTS`, `HOME_SCREEN` | Language and Home screen | Keep language ID, text filter, widget/shortcut picker state. |
| `AGENTS`, `GLOBAL_CONTEXT`, `AGENT_MEMORY`, `AGENT_HISTORY`, `EGM` | [Agents](agents.md) | Saved chats returns to Memory. Queue and notifications use canonical links. |
| `ANTIGRAVITY`, `AGY_CLI`, `AGY_CLOUD`, `AGY_VOICE`, `COMMANDS`, `MCP`, `SKILLS_PLUGINS` | Agents → Antigravity | Direct account and approval actions, selected account/project, MCP result and tool setup. |
| `CLAUDE`, `CLAUDE_PAGE`, `OPENCODE`, `OPENCODE_PAGE` | Agents → Claude Code or OpenCode | Preserve every page enum, project and account. |
| `CODEX`, `CODEX_PAGE`, `DSH`, `DSH_PAGE`, `LOCAL` | Agents → chosen agent | Preserve every page enum, provider state and local model choice. |
| `WEBVIEW_EXTENSIONS`, `SLASH_COMMANDS` | Extensions | Keep plugin, repository or command identity. Agent shortcuts use the agent’s editor. |
| `JARVIS`, `JARVIS_AGENT`, `JARVIS_PERSONALITY`, `JARVIS_SETUP`, `JARVIS_WAKE`, `JARVIS_LISTEN` | [Jarvis](assistants.md) | Enabled-only steps, chosen voice agent and recognition prerequisites. |
| `JARVIS_VOICE`, `JARVIS_TASKS`, `JARVIS_APPROVALS`, `JARVIS_SCREEN`, `JARVIS_CHAT`, `TEAMS` | Jarvis and Teams | Voice command, permission return, team rule draft and selected model. |
| `SERVERS`, `UBUNTU_CHROOT`, `CONNECT_PC`, `GITHUB` | [Connections](runtime.md) | Preserve server draft, instance path, PC notice and Clone and open. |
| `TERMINAL`, `TERMUX_SUPPORT`, `TERMUX_API`, `X11_DESKTOP` | Terminal | Respect effective runtime. Restore key editor or desktop caller. |
| `TERMUX_ONLY`, `UTILITIES` | Conditional notice and currently empty compatibility destination | Keep out of ordinary navigation and search when empty. Notice offers the runtime route. |
| `ADB_CONNECT`, `ANDROID_AUTOMATION`, `NETWORK_INTERCEPTOR` | [Device tools](setup.md) | Retain method and permission step. Do not start pairing or capture on navigation. |
| `REA`, `REA_GROUPS`, `ANDROID_DEV` | Device tools | Return from a group, output, permission, prerequisite or agent editor to the live task. |
| `FILE_PICKER`, `BACKUPS`, `DATA_PROTECTION`, `PROJECT_CHECKPOINTS` | [Data & recovery](system.md) | Return to selected target. Preserve guards, Android manager entry and callback ownership. |
| `ABOUT`, `CHANGELOG`, `UPDATES`, `TROUBLESHOOT`, `DONATE` | About & help | Preserve enabled-only support, update, hidden gestures and share handoff. |
| `DEVELOPER`, `DEV_LOGS`, `DEV_RUNTIME`, `DIAGNOSTICS` | Developer options | Removing access removes the visible page, active destination and stale search hits. |

**Outside the enum.** Include the Settings search overlay, per-agent provider and MCP forms, REA preset, permissions and grants, pending edits, log viewers, command and backup dialogs, desktop and runtime setup, installer terminal, local model pages, permission returns, storage manager, app links and setup prompts. Check callers in chat, sidebar, quick panels, onboarding, agent setup, Jarvis and any feature-specific shortcuts. A page count alone cannot detect a missing action.

## Refactoring and navigation sign-off

Apply the [8.0A completion rule](architecture.md#completion-rule-for-every-slice) and [8.0B return cases N01–N18](navigation.md#return-cases) throughout the migration. Record a row for each affected feature and each applicable case in the tracker. Keep source review and device observations separate.

| Record | Required evidence |
| --- | --- |
| Feature migration | Old symbols, new owning files, callers migrated, state and operation owner, removed duplicate code, preserved preferences and search targets, any remaining adapter and removal step |
| Navigation case | Case ID, revision, main or floating window, initial stack, visible child or overlay, action, expected and observed destination, focus, draft and hidden-state side effects |
| Input parity | Repeat with system Back and the equivalent arrow. Include predictive cancellation, interrupted transitions and hidden panes. Record explicit exceptions such as a deliberate Close Settings action. |
| Final cleanup | Thin or retired Settings entry, no replacement monolith, no redundant feature subscriptions or callback forwarding, no obsolete return flags, no hidden Back consumers, no unowned migration branches |

Keep each unexercised case pending. A passing screen capture alone cannot establish navigation or refactoring completion.

## Measure real work

**Desired experience.** Touch feedback and the first moving Settings frame arrive promptly. Visible local rows are present during the slide. The page stays responsive as optional data arrives. Avoid promising zero frame drops on arbitrary hardware. Use the device’s actual frame deadlines. At 60, 90 and 120 Hz a refresh interval is approximately 16.7, 11.1 and 8.3 ms respectively.

Record device, build type, revision, actual refresh rate, thermal state, animation scale, orientation, font scale, active agent, list size and true effects path. Compare the same phone, workload and build type before and after. Include a slower physical phone where available. Record the reported debug/release difference as feedback. Never mix those results in one comparison.

| Case | Start and stop | Failure to look for |
| --- | --- | --- |
| Cold gear | First immediate tap after opening history, through settled page and one second afterward | Synchronous setup, missing first content, delayed first movement |
| Prepared gear | Tap after idle history, same end point | Warming harms scrolling or runs an unintended query |
| Nested push and pop | Open Appearance, Terminal, an agent provider, Device access and REA from their parents | Two heavy pages composed together, late focus or offset reset |
| Fast reversal | Back immediately, mid-slide and at final frame. Reopen at once | Ghost page, double dismissal, blank frame, lost drawer position |
| Long lists | Same visible prefix with a short and a very large synthetic list of models, tools or language entries | Growing first-screen composition count, per-row work for offscreen items |
| Busy surroundings | Repeat with chat streaming, live install output, unavailable service and delayed quota | Frozen controls, overlay redraws, catch-up burst after transition |
| Scroll and glass | Slow collapse, fling, overscroll and return with effects on/off | Title jump, text overlap, double blur, idle sampling or cutoff at status bar |
| Search | Open immediately, type before index readiness, jump deep, Back twice | Unreachable offscreen item, late focus, wrong owner, query loss |
| Repeated use | Cycle through deep branches and return to history | Increasing memory, collectors, attached sessions, nested back handlers or captures |

For each relevant case record **tap → first presented movement**, **tap → usable local control**, **transition length**, frame count and missed deadlines during both the transition and the following second, longest consecutive miss, median/p95 frame time and retained memory. Keep cold trials separate. Compare repeated runs and include denominators. Relate misses to main-thread composition, layout, drawing, I/O, GC, GPU or other work using a frame timeline where available. Histograms from opening history or More alone cannot establish this result.

**Targets for iteration.** Aim for first movement within two refresh intervals, no reproducible stalls or missed deadlines attributable to Settings during motion and no deferred hitch. Exclude deliberate animation duration from claims about input latency. Keep visible work bounded by the viewport as the dataset grows. If a target is missed, record evidence, isolate the expensive surface and repeat the same case. Never hide a stall by delaying rows, lengthening the tween or disabling the user’s glass choice.

## Acceptance checklist

1. **Findability.** Give someone only the task, without the path. Try changing chat text, hiding token counts, moving the jump arrow, finding an agent’s account, choosing its MCP server, connecting a phone, reopening REA output and finding project restore. Record their first choice, wrong turns and words they searched. Adjust names before adding shortcuts.
2. **Visual comparison.** Compare Eta and AntiGem at top, half collapse, compact title, overscroll and Back in both directions. Check the single search icon, large header, center alignment, solid drawer and underlap. Inspect between-page seams, onboarding/shared component regressions and both ends of a short page.
3. **Theme and accessibility.** Cover light, dark, dynamic colors, pure black, effects off/unavailable, reduced motion, enlarged system and app fonts, RTL, long localization, keyboard navigation, TalkBack, landscape, split screen and floating chat. Check one heading, one announcement per toggle, readable focus, reachable output controls and accessible alternatives to drag.
4. **Search and links.** Include all agent enums, direct install links, disabled backend, nested result, language change, dynamic item removed, duplicate labels across agents, hidden conditional control, Jarvis current values, query restoration and a result reached from a dirty editor. Confirm the generated tags and actual UI match in future authorized checks.
5. **Resilience.** Simulate empty, slow, offline, denied, expired and changed-runtime cases. Rotate during form edits, a file picker, pairing and active output. Leave and return. No job, account change, microphone, elevated permission, download, probe with side effects or shell input may originate from a preview or duplicate composition.
6. **Compatibility.** Compare old and new saved values and scopes. Exercise guarded destructive operations only with explicit authorization and suitable disposable data. Otherwise inspect the guard and cancel. Record unperformed cases honestly. Preserve external return paths, protected features and rollback to the original settings owner during migration.
7. **Localization.** Audit all Settings surfaces, including shared components and pages completed before the [i18n rule](architecture.md#settings-localization) was added. Migrate remaining hardcoded UI text. With a translated or pseudo-localized interface, check conditional messages, counts, search results and TalkBack labels. Confirm that protected confirmations and raw values retain their intended wording.

**Finish each slice** by updating [PROGRESS.md](../PROGRESS.md) with source attribution, adaptations, pages migrated, missing actions, authorized checks and results, unresolved targets and a short phone checklist. Keep unmeasured and untested cases open. Phase 8 is complete after migration and device acceptance.
