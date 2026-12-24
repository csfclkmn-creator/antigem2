# Phase 8 · Settings redesign

[Plan](README.md) · [Previous · Verification](07-verification.md) · [Tracker](PROGRESS.md) · [Architecture](08-settings/architecture.md) · [Navigation and Back](08-settings/navigation.md)

**Design plan, 16 December 2026.** Rebuild the layout and navigation of Settings from the history gear down to the last editor, picker, permission prompt and installation result. Keep the underlying agents, saved data, service contracts and user decisions. The examples below describe the proposed UI. No Android implementation or performance result is implied.

Someone changing chat text should see it change in a sample message. Someone setting up a phone should see what is ready, what to do next and what happened if a step failed. Someone who knows the name of a tool should be able to search once and land directly on it.

## Decisions

- Apply the [Settings design rules](08-settings/design.md) on every page. [8.alpha](08-settings/alpha.md) supersedes earlier Appearance and Chat layouts. Keep the same title-only navigation, unboxed icons and grouped card colors at every depth.
- Refactor each feature as it moves. Follow the [8.0A ownership and cleanup rules](08-settings/architecture.md#completion-rule-for-every-slice) in every subphase. Reduce `SettingsDialog.kt` to a thin compatibility entry point or retire it.
- **All user-facing Settings text must use AntiGem’s i18n system.** Whenever you encounter hardcoded text during Phase 8, migrate it in the same change, including text left behind by earlier work. Follow the [localization rules](08-settings/architecture.md#settings-localization) for every page and shared component.
- Follow the [8.0B navigation contract](08-settings/navigation.md) in both windows. Back follows the actual caller through Settings and standalone pages. Only the active branch handles it. This supersedes forced Chat returns and static-parent Back on cross-links.
- Follow Eta’s phone Settings header. Glass back chevron at the start, **Search** at the end, large title below. Scroll to bring the title to the center between the controls. Content softens behind them when glass is available. Use one header per page, including deeply nested pages.
- No permanent search field, entrance cascade, artificial delay or reveal on scroll. Present the visible choices immediately. Use Eta’s opaque page push with a slight displacement of the previous screen. This supersedes the Phase 6 Settings fade and the earlier concept’s row/group experiment **for Phase 8**. Ordinary chat and drawer behavior stays as agreed.
- Give each task a named place, even when it needs only two settings. Put frequent actions on the first useful screen. Use a page for a separate task or draft, an anchored choice for a small decision and a sheet for short contextual work.
- Give each destination a recognizable first card. A live example earns its space when it answers “what will change?” A readiness card earns its space when it answers “what should I do next?” On a simple list the first group itself is enough.
- Use one visual system for all settings, including agent pages. Keep source logos as identity marks. Use app theme roles for the rest. Keep the actual terminal’s chosen palette inside its viewport.
- Retain every existing entry point, availability rule, confirmation, unsaved edit guard, accessibility affordance and search destination. Keep old section IDs routable. Move where a control is found without changing its meaning, storage or security default.

## Home at a glance

Group headings are labels and cost no extra tap. The main page shows titles only. Keep supporting text in search results and use localized titles throughout.

| Group | Row | Search context | Visual cue |
| --- | --- | --- | --- |
| Featured | **Theme** | Theme & colors | Palette and day or night landscape |
| Personalize | **Appearance** | Theme, text size, glass and pets | Adjustment sliders |
| | **Chat & navigation** | Messages, sidebar and floating controls | Two dialogue shapes |
| | **Notifications & alerts** | Chat alerts, sound and vibration | Bell |
| | **Languages** | App language, AI replies and translations | Translate |
| | **Home screen** | Widgets, shortcuts and launcher icons | Grid |
| AI | **Agents** | Choose agents, accounts, models and tools | Agent symbol |
| | **Jarvis** | Voice, tasks and approvals | Waveform |
| | **Teams** | Team chats, schedules and limits | People |
| Workspace | **Terminal** | SSH, keys, text and gestures | Prompt |
| | **Connections** | Where agents run, PCs and GitHub | Connected screens |
| | **Device tools** | ADB, Android automation, REA and development | Phone with tools |
| | **Extensions** | Chat commands, app plugins and agent tools | Puzzle piece |
| App | **Data & recovery** | Files, backups, checkpoints and protection | Folder with shield |
| | **About & help** | Updates, troubleshooting and support | Information |
| | **Developer options** | Diagnostics, logs and runtime | Only after unlock |

Theme opens Theme & colors directly. Appearance remains the first row in Personalize. Keep the tinted landscape and announce the resolved mode to screen readers. Home uses 16 dp outer margins and corners. Use 24 dp unboxed line icons, a 16 dp gap, 16 sp medium titles and a slim mirrored chevron. Align separators with the title 56 dp from the card edge. Grouped rows have a 52 dp minimum height and grow with the text. Use charcoal cards on pure black and retain theme surfaces elsewhere. At large font scales remove decorative art before shortening important labels.

### First opening and scroll

```text
  At the top                         Scrolled

    ( ‹ )                   ( ⌕ )      ( ‹ )      Settings       ( ⌕ )
                                      ··· content under glass ········
    Settings                           ╭─────────────────────────────╮
    ╭────────────────────────────╮     │ ◇  Agents                 › │
    │ ◉  Theme      [landscape] ›│     │    ─────────────────────── │
    ╰────────────────────────────╯     │ ◇  Jarvis                 › │
    Personalize                        │    ─────────────────────── │
    ╭────────────────────────────╮     │ ◇  Teams                  › │
    │ ◉  Appearance            › │     ╰─────────────────────────────╯
    │    ─────────────────────── │     Workspace
    │ ◌  Chat & navigation     › │     ╭─────────────────────────────╮
    │    ─────────────────────── │     │ >_ Terminal               › │
    │ ♧  Notifications & alerts ›│     │    ─────────────────────── │
```

Symbols show placement only. Use Miuix symbols and the shared AntiGem icon adapters in production. A short page stays expanded on a phone. A wide layout uses a compact title and a constrained reading width. Search is available from both states.

## Subphases and handoff

Implement one slice at a time. The links are the working specifications, including nested pages, empty states and completion criteria. Each slice includes the sheets, dialogs, error states and direct links for the controls it moves. Cover both rendering paths from the first slice. Record old and new code ownership, retired branches and the applicable [return cases](08-settings/navigation.md#return-cases) before marking any slice complete.

| Step | Work | First observable outcome |
| --- | --- | --- |
| [8.0 · Inventory and baseline](08-settings/foundation.md#80--keep-the-route-contract) | Record entry points, conditional rows, drafts and transition costs | Old routes can be followed through the migration |
| [8.0A · Architecture and refactoring](08-settings/architecture.md) | Isolate the launch boundary, split the host by responsibility and assign each feature’s migration | A feature can move independently while old callers and search keep working |
| [8.0B · App history and Back](08-settings/navigation.md) | Shared navigation rules for main and floating windows, actual caller history and exclusive Back ownership | Every covered branch is inert and the expected return paths are documented and exercised |
| [8.1 · Shell and components](08-settings/foundation.md#81--build-one-settings-shell) | Collapsing glass, page motion, rows, forms and overlays | One nested page and its Back gesture feel like part of chat |
| [8.2 · Home, search and navigation](08-settings/foundation.md#82--home-search-and-navigation) | New groups, icon search, stable targets and legacy destinations | Selecting a deep result and returning preserves context |
| [8.3 · Appearance](08-settings/personal.md#83--appearance) | Theme, typography, effects and pets | Every appearance adjustment has a meaningful sample |
| [8.4 · Conversations and personal tools](08-settings/personal.md#84--chat-navigation-and-notifications) | Chat, sidebar, navigation, notifications, language and home screen | Users find chat behavior outside Appearance |
| [8.alpha · One choice at a time](08-settings/alpha.md) | Shared [design rules](08-settings/design.md), Appearance and Chat & navigation refinements | Nested cards match home, previews explain individual choices and solid menus can animate |
| [8.5 · Installation and device tools](08-settings/setup.md) | Shared installation UI, REA, device access, automation, Android tools and network settings | A newcomer can complete one setup, recover and return to its caller |
| [8.6 · Connections](08-settings/runtime.md#86--connections) | Phone, Ubuntu, servers, profiles, PC pairing and GitHub | Runtime choice and connection status are explicit |
| [8.7 · Terminal](08-settings/runtime.md#87--terminal) | Interactive previews, keyboard editor, Termux integrations and X11 | Local, remote and desktop controls stay distinct |
| [8.8 · Agents](08-settings/agents.md#88--agents-and-shared-context) | Agent enablement, context, memory, EGM and every agent’s own pages | Provider, permissions and accounts have a clear scope |
| [8.9 · Extensions](08-settings/agents.md#89--extensions-and-agent-tools) | MCP, skills, plugins, repositories and commands | App plugins and per-agent tools are easy to tell apart |
| [8.10 · Jarvis and Teams](08-settings/assistants.md) | Voice, task and team settings | Shared defaults and assistant-specific decisions are distinct |
| [8.11 · Data, app and support](08-settings/system.md) | Storage, backup, recovery, updates, support and developer pages | Risky operations explain impact and recovery |
| [8.12 · Integration and acceptance](08-settings/acceptance.md) | Reachability, performance, accessibility and compatibility | Account for every route and record actual device results |

**Rollout.** Complete the inventory, architecture and navigation work before migrating the shell. Then wrap an existing destination and replace its body. Until a child is ready, adapt its existing content to the new owner. Never ship a dead link, duplicate handler, duplicate header, placeholder page or two controls writing the same preference independently. Migrate the shared installation presentation before connecting more installers. A regression in one body should be recoverable without reverting saved preferences.

**Scope.** The visual redesign covers Settings and its child surfaces. The navigation work also covers the main and floating hosts, retained panes, switcher, overview, Teams links and in-page Back handling identified in 8.0B. Preserve standalone screen designs, existing security and data behavior, Android permission flows and agent backends. Existing Phase 7 retests remain open.

## Can a new user find it?

| What someone wants | Expected route | Another way in |
| --- | --- | --- |
| Make replies larger | Appearance → Text size → Chat text | Search “bigger messages” |
| Stop showing token counts | Chat & navigation → Message details | Search “tokens” |
| Move the jump arrow | Chat & navigation → Jump to bottom | Live preview on that page |
| Stop chat vibration | Notifications → Vibration | Agents links to Notifications |
| Configure one provider | Agents → Codex → Providers | Search “Codex provider” |
| Set up REA for Claude | Device tools → REA → Connect an agent → Claude Code | Claude Code → MCP servers → REA opens the same setup if missing |
| Pair this phone | Device tools → Device access → Wireless ADB | Android automation and REA return here for optional access |
| Change the local Linux environment | Connections → Where agents run → This phone | Terminal → Connection links to the same choice |
| Restore one project | Data & recovery → Backups → Projects → Restore | Search “restore project” |
| Report an app problem | About & help → Troubleshoot | A failed setup can link to the relevant diagnostic |

See [the route and source map](08-settings/acceptance.md#coverage-map) for migration ownership. Follow the [tracker](PROGRESS.md) for current status.
