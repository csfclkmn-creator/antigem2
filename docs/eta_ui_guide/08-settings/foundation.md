# 8.0–8.2 · Navigation, glass and responsive pages

[Phase 8](../08-settings.md) · [Next · Personal settings](personal.md)

## 8.0 · Keep the route contract

The [8.0 source inventory](inventory.md) records the pre-extraction paths. After 8.0A start in [SettingsSection.kt](../../../app/src/main/java/ai/antigem/ui/settings/SettingsSection.kt), [navigation](../../../app/src/main/java/ai/antigem/ui/settings/navigation/), [SettingsScreen.kt](../../../app/src/main/java/ai/antigem/ui/settings/SettingsScreen.kt) and [ChatSettingsContent.kt](../../../app/src/main/java/ai/antigem/ui/settings/ChatSettingsContent.kt). [SettingsDialog.kt](../../../app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt) retains the unmigrated bodies. Follow [ChatScreen.kt](../../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt), `ChatSettingsRequests`, `ChatViewModel.requestedSettingsSection`, `JarvisMcp` and `JarvisAppGuide`. A destination can arrive as a string while Settings is already visible. Several agents also pass page enums. Renaming a visible label must never invalidate those calls.

1. Use the [coverage map](acceptance.md#coverage-map) as the migration ledger. For each destination list its owner, current availability predicate, direct callers, parent when entered directly, independent subpages, user data IDs, drafts, confirmation actions, and existing search tags. Record conditional controls even if the current phone cannot show them.
2. Keep public `SettingsSection` values and each agent’s page enum. Add explicit sections or agent page entries for new searchable child pages. Point old calls at the canonical page or its new hub. Make old names that only redirect absent from generated page results. Do not add synonyms as duplicate screens.
3. Replace the single current section plus independent page variables incrementally with a window-local stack of visits. Each visit has a stable destination and relevant parameters, for example agent, provider, project, language, pet or chroot ID. Store scroll key and offset, collapse state, local filters, selected tab and non-secret draft state by visit. Use the same destination definitions for links, titles, parent chains, search breadcrumbs and availability. Reject cyclic parent chains. Review the current eight-hop guards when adding depth.
4. Scope live work to its actual owner. The settings host owns navigation. Pages own disposable queries. Service managers own active installs and sessions. Key jobs by runtime, target and operation. Reentering an in-progress page attaches to the same job. Never restart it because a row entered composition.
5. Preserve existing store keys, validation, values, account isolation, permissions and restart semantics. Keep a draft shared by all children of a multi-page editor. Guard a departure from the editor boundary, including a search result, external route, Back, Done and Manage. Internal navigation must retain the draft. Discard only on explicit choice. A sheet closing must not submit anything.
6. Record the [entry baseline](acceptance.md#measure-real-work) before changing motion when measurement is authorized. The earlier drawer and More timings do not measure this path. A cold, immediate gear tap is a separate case from a prepared tap.

**Exit.** A route table connects old launch names and conditional pages to the new hierarchy. Every planned owner can explain both a normal Back and a direct-link Back. Unknown or now-unavailable targets give a localized explanation and a safe return.

## 8.0A and 8.0B · Before the shell

Follow [the extraction plan](architecture.md) and [the Back contract](navigation.md) in order. The local Settings stack above belongs to one visit in the window history. Derive Back from actual visits. Use parent metadata for breadcrumbs and fallback. Preserve supported launch requests while correcting the forced Chat returns. The window host owns presentation and Back eligibility even when the drawer supplies the transition.

## 8.1 · Build one Settings shell

### What the reference actually does

Pinned [Eta by Mangi-11, revision 0fbbd4b](https://github.com/Mangi-11/Eta/tree/0fbbd4b0b1a3559815bbc3f2cb830db529775e95), GPLv3. Paths below are relative to `.references/Eta/app/src/main/kotlin/io/github/mangi/eta/ui/`. These are reference observations and AntiGem adaptations for 16 December 2026.

| Source | Adopt or adapt |
| --- | --- |
| `screens/settings/SettingsScreen.kt` | Uses `ScaffoldPage`, keyed section headings and cards with 12 dp horizontal and bottom padding. Keep the grouping. Make each costly row individually lazy. |
| `components/ScaffoldPage.kt` | `LazyColumn`, measured top inset, one nested scroll connection, haptic at scroll end, overscroll synchronized with the header, demand-based backdrop and 24 dp bottom spacer plus navigation bar clearance. `PageScaffold` is the custom-content variant. |
| `components/AdaptiveTopAppBar.kt` | `GlassTopAppBar` with `MiuixScrollBehavior` supplied by the scaffold, expandable phone title, compact wide title, themed band brush, shader and appearance gates. |
| `components/TopBarButtons.kt` | `GlassIconButton` with a 28 dp `ChevronBackward` symbol. Actions use the same 28 dp symbol size. Add `Symbol.Search` as AntiGem’s trailing action, following the symbol in `components/pane/ConversationPaneChrome.kt`. |
| `layout/AdaptivePageLayout.kt` | Compact title from 600 dp window width. Center the content up to 840 dp while keeping the scroll surface full width. Use available window bounds in floating or split windows. |
| `components/GlassBackdrop.kt`, `components/TopBarBackdrop.kt`, `app/AgentAppShell.kt` | Use the page’s own capture, idle behavior and shared themed surfaces. The chat’s separate progressive band illustrates the material. Avoid painting a second band over the Settings app bar. |
| `app/AgentAppRoot.kt`, `RootOpaqueSlideTransition` | Incoming page travels a full width. Previous page travels a quarter width in the opposite direction. RTL mirrors both. Opaque layers and a separate dim treatment avoid an alpha change on the old glass layer. No fixed duration is specified in this transition block. |

For AntiGem reuse [ChatCircleButton](../../../app/src/main/java/ai/antigem/ui/components/ChatCircleButton.kt), [ChatBackdrop](../../../app/src/main/java/ai/antigem/ui/components/ChatBackdrop.kt), [ChatGlass](../../../app/src/main/java/ai/antigem/ui/components/ChatGlass.kt), [ChatMenu](../../../app/src/main/java/ai/antigem/ui/components/ChatMenu.kt) and [Phase 2](../02-glass-and-interactions.md) as appropriate. Keep the [Phase 6](../06-sidebar.md) sidebar solid. Use the base app scheme for Settings. The chat sample may use chat-specific overrides.

### Page behavior

| State | Visible result | Implementation rule |
| --- | --- | --- |
| At rest | Back and Search float on a clean surface. Large start-aligned heading below. First card fully clear. | Use the themed glass button backing. No idle full-page capture just to draw circles. No permanent divider, subtitle in the bar or permanent search pill. |
| Dragging | The large heading folds into a compact centered title. The icons stay pinned. | Use a single scroll behavior and its actual offsets. Reserve equal action widths. Never animate heading position with an independent timer. Expose one semantic heading. |
| Scrolled | Text and images pass under the bar and soften continuously to the status inset. Title, clock and controls stay crisp. | Activate top glass when the list can scroll backward, header content offset is below −1 px or overscroll offset is below −1 px, following Eta. Sync `isContentScrolled` to the list. Capture the page once while active or demanded by an overlay. |
| Returning to top | The title grows back in place. The tint clears without a jump. | Restore both list and bar offsets in the same frame. Keep short lists expanded. Account for insets once, including landscape cutouts. |
| Wide, large type or long translation | Wide title stays compact. Long titles keep both actions reachable. | Let row labels wrap, move secondary values below and simplify the preview. For a clipped compact title expose its full name in semantics and expanded content. |
| Glass off or unavailable | Same title path and button geometry, readable solid backing and themed fade. | Use AntiGem’s actual effects and hardware gate before touching shader implementations. Disable all samples immediately. Never blur the list, reduce foreground contrast or show content from the drawer behind Settings. |
| Search, menu or keyboard | A single focused overlay with its own correct background and bottom inset. | Stop sampling covered pages. Use the shared menu and sheet host, close overlays first and restore the exact initiating control. Keep editable text and terminal selection sharp. |

Use the pinned Miuix behavior for title size, collapse range, spring and action diameter. Avoid hardcoded copies of chat’s 60 dp bar or guessed animation curves. Keep a minimum 48 dp interactive target using surrounding space where necessary. Follow the project’s API 24 fallback. Never assume a supported phone implies every window supports blur.

### Common components

Follow the [Settings design rules](design.md) at every depth. From [8.alpha](alpha.md) onward, AntiGem’s title-only home sets the list geometry and colors. The pinned Eta source remains the reference for the shell and interactions.

| Component | Specification |
| --- | --- |
| Page / group | Base surface, 16 dp outer gutter and corners, 12 dp between groups. All controls and links belong in grouped home-color cards, even single actions. Align inset separators with titles. |
| Navigation row | 52 dp minimum, 16 dp inner inset, unboxed 24 dp outline, 16 dp gap, 16 sp medium title and mirrored home chevron. Let the title wrap. No summaries or values. |
| Preview / readiness card | Same fill and grid. A small, labeled example next to the decision, or actual status and one next action. Keep directories clear of unrelated examples. |
| Switch | Entire row toggles once, merged semantics, state and disabled reason. One haptic from the actual interaction. No chevron on a binary choice. A separate Configure row opens related settings. |
| Choice | Current value and disclosure indicator. Short lists use the anchored chat dropdown with a checkmark. Large or searchable lists use a sheet or page. Render a selected state beyond color. |
| Slider / numeric field | Name, current value with unit, meaningful endpoints, reset when supported. Keep the sample visible. Honor existing limits and persistence timing. Preserve edits while dragging, scrolling and rotating. |
| Editor | Persistent labels, contextual examples, inline errors, secret masking, clear Save and Cancel. For long forms pin the commit action above system insets and keyboard. Reserve space in the list for it. Single source of truth for the entire form. |
| Status / progress | Text plus symbol for ready, incomplete, busy, paused, unavailable and failed. Show known quantities only. One short next action. Technical details and expandable logs below. Avoid stacks of colored badges. |
| Collections | Small filter bar and count at the top of the relevant page. Stable identities, explicit Add, tap for detail, row menu for secondary actions, selection mode for bulk work. Distinguish empty, no matches, unavailable and loading. |
| Warnings / removal | Use semantic warning and error tones sparingly. Separate destructive actions at the bottom. Confirm the object, scope and consequences. Retain typed confirmations where required. Avoid pairing two equal-looking primary buttons. |

Use the same typography family, shape scale, edge treatment, bounce, focus ring, haptics, radio controls and anchored menus across agents, Jarvis, Teams and tools. Resolve text, muted text, surface, accent, outline and status colors through the current scheme. Agent logos and authored preview content can retain identity colors. Remove page-local orange/blue/purple button palettes, fixed white cards and absolute black log boxes outside the terminal. Distinguish destructive text from normal actions. Use the existing localized strings when the meaning is unchanged.

### Work during navigation

Start with [HistorySettingsTransition.kt](../../../app/src/main/java/ai/antigem/ui/chat/HistorySettingsTransition.kt), `ChatSettingsOverlay`, `SettingsHomeCache.kt`, `SettingsRows.kt` and `SettingsDialog.kt`. The home `LazyColumn` currently composes whole groups. Its first general group includes nine rows. `SettingsRowGroup` iterates its children eagerly, `SettingsRowList` scrolls a `Column`, and Appearance and Terminal create long scrollable columns. `AnimatedContent` can keep two bodies present. Treat these as profiling leads.

1. Keep drawer idle preparation in the actual presentation slot if it helps. An unplaced page cannot own input, focus, Back or accessibility. Never hold the tap until an idle callback. Keep the history filter, scroll and current chat intact.
2. Push a lightweight opaque destination on the first available frame. Use the same motion for home and descendants. Drive translations and optional background dim from one progress value at the graphics layer. Match the reference’s navigation defaults where available. Retain AntiGem’s separate 15% maximum dim as a starting adaptation if the existing host owns dimming. Never double-dim or fade entire pages. Back can reverse an interrupted push. At zero animation scale commit the final state synchronously.
3. Create the visible local rows and controls immediately. Give headings, rows, previews and footers separate lazy keys and reusable content types. Render the group’s fill, inset separators and first/last corner masks per row. Do not wrap a long group in one lazy item or nest unbounded vertical lists. Keep transient editor state outside recyclable rows.
4. Move runtime, provider, package, disk, permission, language, plugin, SSH and network reads off the transition path. Use background dispatchers for eligible data work. Keep Compose, view attachment and main-thread-only service calls on their owning thread. Avoid synchronous preference reads in ordinary composition. Never start a permission request, install or probe from a preview.
5. After settlement, subscribe only to real visible needs. Replace bulky live home summaries with descriptive text. Scope refreshes to one visit and target. Reserve a stable value slot for a slow response. An unknown value stays unknown until returned. Updating one quota, log line or download must leave unrelated rows and the header alone.
6. Only the active page handles input. Detach covered capture, stop hidden previews and cancel stale queries. Keep jobs and unsaved state separately. Use a bounded number of retained pages. Returning restores state without a cascade. A prepared frame, direction reversal or configuration change must not reissue a service action.
7. Expensive sample content uses a lightweight local approximation of the same dimensions. Upgrade it only when needed. Keep genuine local controls usable during a slow check. Explicitly disable operations that require a validated connection with a short reason.

**Exit.** Compare a short page, a long page and an editable page on both paths. Back mid-slide, reentry during a live update and zero-motion mode leave a single interactive surface. No row animation or post-transition mass insertion.

## 8.2 · Home, search and navigation

Build [the home order](../08-settings.md#home-at-a-glance) from lightweight display data. Separate group headings from destinations. Preserve a one-step exit from nested pages via **Close Settings** in the Back button’s long-press menu and accessibility actions, plus a visible text action at the end of long nested forms where useful. Root Back already exits. Keep the existing Done callback and any unsaved-change prompt. For an editor use Save only when it actually writes changes.

### Search on demand

1. Use a single glass Search button in the trailing slot on home and child pages. Expand from the icon into a focused search field with Back and Clear. Use the current Settings search screen, matching and locale behavior. A local tool filter remains labeled, e.g. “Filter tools”. The top button always searches Settings.
2. Keep query, cursor, selection and results scroll in the window. Do no index work during an idle premeasure or the slide. Permit an immediate request, accept typing and show a quiet pending state until the index is ready. Announce no results only after completion. Rebuild on relevant locale, account availability, feature or dynamic item changes. Drop stale responses.
3. Distinguish results by full localized path, e.g. “Agents › Codex › MCP servers” and “Agents › Claude Code › MCP servers”. Preserve current dynamic language, built-in pet and Antigravity server results. Avoid indexing credentials, transcripts or private form values.
4. Resolve a result to the owning page, entity, optional tab and stable row key. Derive key → index from the same filtered row list that will render. Open the needed disclosure or tab, then position the lazy list before asking the mounted row to scroll clear of the compact bar. Use actual placement and transition completion for highlight and TalkBack focus. Replace reliance on the current fixed delays and four-second expiry. Handle a missing item with its nearest valid parent and an explanation. A query for a hidden option can lead to its enabling switch. Never enable anything automatically.
5. Page result → title focus. Row result → one short tint and focus on the control. Restore focus to the result on Back. Child of result → result → original results → originating page, including its previous draft, scroll and title state. A fresh search replaces the previous search session. Escape and system Back dismiss the foremost keyboard or overlay first. Guard against a stale result stealing focus after another navigation.
6. A direct shortcut opens the requested destination as that Settings visit’s local root. Back there and Close Settings return to the recorded invoking screen. When an existing tool links to a prerequisite, keep its caller on the stack so the user can return to the exact step. Avoid cycles when two pages link to each other.

### Index contract

Consult [SettingsSearchApi.kt](../../../app/src/main/java/ai/antigem/ui/settings/search/SettingsSearchApi.kt), `SettingsSearchData.kt`, `SettingsSearchIndex.kt`, `SettingsSearchScreen.kt` and [AGENTS.md](../../../AGENTS.md). The generated index remains authoritative.

- Tag every new or moved static setting where it is drawn with `SearchableSetting` or `Modifier.searchableSetting`. Use the exact plain `SettingsSection.X` of its real page and the same plain `L.…` title. Keep hint text plain and keywords literal. Values, formatting and placeholders stay outside the tag.
- On Claude Code, OpenCode, Codex and DeepSeek Harness subpages use `CLAUDE_PAGE`, `OPENCODE_PAGE`, `CODEX_PAGE` or `DSH_PAGE` and a literal `page = "ENUM_NAME"` for the actual subpage. A Jarvis key must exist in `JarvisMcp.settings`. Preserve current value display and eligible boolean toggles.
- Pages come from enums. Do not tag navigation-only links or per-user entries. Keep dynamic targets separate. Do not maintain a second search file or add translation strings just for indexing. Localize actual new visible UI normally. Update agent and Jarvis page mappings, `parent`, `chain` and availability together. Keep old aliases in route resolution only.
- Preserve hidden developer and donation gates, backend and enabled-agent checks, PC takeover, runtime restrictions and required data arguments. Use the same rules in home, direct links, shortcuts and results. An unavailable result cannot bypass a guard.

**Exit.** From an offscreen form row, search for a control deep in a different list, open it and return twice. Verify selection, input, offsets, TalkBack focus, glass state and pending edits survive. Repeat with a hidden dependency, duplicate names, an agent turned off and a direct request while Settings is open.
