# 8.0A · Refactor Settings by feature

[Phase 8](../08-settings.md) · [Before · Inventory](foundation.md#80--keep-the-route-contract) · [Next · Navigation and Back](navigation.md)

**Required throughout Phase 8.** Establish the boundaries here. Migrate each feature as its UI is redesigned. Each subphase owns its code cleanup, including its dialogs and launch paths. The final audit checks the result. Avoid a single large rewrite before the first working screen.

## What to split

[SettingsDialog.kt](../../../app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt) spans over 11,000 lines. It owns the section enum, search and Back, top bar, page selection, homepage, preferences, long editors, backups, security and diagnostics. [ChatScreen.kt](../../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt) supplies a large mix of callbacks, data and agent dependencies. Moving the same argument list to a new file would leave these concerns coupled.

Use small Kotlin files with one responsibility. **Aim for 150–400 lines when a feature warrants it.** Smaller files are fine. Split larger files at real state, lifecycle or task boundaries. Explain any substantial exception in the slice log. Avoid splitting one cohesive control into arbitrary fragments to meet a number.

### Target organization

Proposed paths under `app/src/main/java/ai/antigem/`. Keep shared non-Settings code in its existing owning packages. Create each folder when its feature moves.

```text
ui/navigation/                     Shared app history and active Back owner
ui/settings/
  SettingsScreen.kt                Thin host for one Settings visit
  SettingsSection.kt               Existing public section identifiers
  navigation/                      Visit state, routes, guards, legacy entry adapters
  components/                      Scaffold, top bar, cards, rows, switches, sliders
                                   previews, forms, setup progress and output
  home/                            Home groups and lightweight row descriptions
  search/                          Existing index, matching, targets and result UI
  appearance/                      Theme, text, effects, pets and store
  chat/                            Messages, queue, header, sidebar, pills and gestures
  notifications/                   Events, presentation and vibration
  language/                        Language selection, packs and translation editor
  homescreen/                      Widgets, shortcuts, scripts and launcher
  agents/                          Agent list, context, memory, saved chats and EGM
    antigravity/  claude/  codex/  opencode/  deepseek/  local/
  jarvis/  teams/                  Assistant and team settings
  terminal/                        Connection, appearance, keys, Termux and X11
  connections/                     Profiles, server drafts, PC, Ubuntu and GitHub
  device/                          Device tools directory and setup adapters
    adb/  automation/  rea/  androiddev/  network/
  extensions/                      App plugins, repositories and commands
  data/                            File picker, backups, checkpoints and protection
  developer/                       Diagnostics, runtime and log viewer
  about/                           App information, updates, support and troubleshooting
```

Keep `ai.antigem.ui.settings.SettingsSection` at its current package. The search generator imports that exact type. Keep enum names, page IDs, Jarvis keys and direct callers working during moves. Where a screen is also used by Teams, chat, onboarding or a quick panel, extract the common body once and keep thin adapters in its callers. A physical move is unnecessary if a feature already has a clear owner. Never copy shared logic to fill this tree.

## Ownership and data flow

| Owner | Responsible for | Keep out |
| --- | --- | --- |
| App window | [App visit history and active Back ownership](navigation.md), entry/exit, pane visibility and restoration | Settings feature state, per-agent queries and forms |
| Settings host | Active Settings visit, shell, route selection, search and overlay attachment | Backend calls, giant callback lists, page-specific checks and logs |
| Feature entry | Bind the selected route to its existing stores or manager. Observe only what that visit needs. Supply a small UI state plus feature-specific events. | Unrelated page dependencies and subscriptions for hidden screens |
| State holder | Form state, validation, draft lifecycle, loading/error mapping and explicit actions. Use the existing owner when available. | Activity references, composables, duplicate persistence or an app-wide mutable settings object |
| Screen and rows | Render state, accessibility, local interaction state and search tags. Emit typed events. | File reads, account refreshes, service launches and business rules during rendering |
| Existing stores and managers | Authoritative preferences, agent operations, permissions, live tasks and terminal sessions | Navigation history and screen layout |

- Prefer narrow parameters for small controls. For a larger screen, use a feature-specific state and event interface. Never replace the old parameter list with one object containing the entire app or forward the whole chat view model through every row.
- Keep durable values in the current store. Keep non-secret drafts and filters with the visit, even when a lazy row is recycled. Preserve separate state for the same editor in different windows. A long-lived task belongs to its manager. The UI observes and reconnects to it.
- Use shared components for repeated presentation, including errors, confirmation, progress and output. Extract genuinely shared logic once. Preserve differences in agent capabilities, storage formats and confirmations. Introduce no new architecture dependency just to perform the split.
- Preserve existing keys, defaults, APIs, serialized values, runtime restrictions, permission checks, restart rules and scope. Keep static search tags next to the rendered control with literal arguments per [the index contract](foundation.md#index-contract). Shared wrappers must not turn those literals into variables. Do not leave a second generated hit behind during a move.

## Settings localization

Use `L.…` for every piece of text AntiGem writes for Settings, including text users hear through TalkBack. Apply this to new code and fix existing hardcoded text as soon as you encounter it, even in a shared component or a page scheduled for a later slice.

- Cover page titles and breadcrumbs, rows and choices, hints and placeholders, buttons, dialogs, previews, progress, errors, empty states, toasts and accessibility labels. Include conditional states and text assembled outside composables.
- Reuse an existing key when its meaning matches. Otherwise add the user-facing text to [en.json](../../../app/src/main/assets/i18n/en.json) and use the generated `L.…` accessor. Use placeholders for values and plural forms for counts so translators can reorder the whole phrase.
- Preserve user data, command syntax, raw tool output and stored identifiers verbatim. Localize the labels and explanations around them. Keep security-sensitive confirmation keys protected under [ProtectedTexts.kt](../../../app/src/main/java/ai/antigem/i18n/ProtectedTexts.kt).
- Keep the visible row title and its [search tag](foundation.md#index-contract) on the same plain `L.…` key. Keep formatted values outside the tag. Never create a translation key solely for indexing.

## Extraction order

| When | Move out of the old host | Evidence of separation |
| --- | --- | --- |
| 8.0A | Extract `SettingsSection`, route metadata and typed launch parameters. Isolate current host callbacks behind temporary adapters. | Existing callers and index imports remain valid. Identify every remaining dependency by feature. |
| 8.0B | Introduce window history, a Settings visit and scoped Back ownership. Move hosting out of the hidden Chat pane. | Main and floating windows can open Settings without selecting Chat. Preserve the drawer-specific entry animation. |
| 8.1–8.2 | Extract the shell, shared components, home groups, search return state and route resolution. | Migrate a small page end to end. Every remaining legacy body uses one active host, one Back owner and a documented migration path. |
| 8.3–8.4 | Split `ThemesSubScreen`, `AppearanceSubScreen`, `FloatingPillsSubScreen`, jump controls and header customization. | A theme change no longer requires the host to know about terminal icons or message statistics. |
| 8.5–8.7 | Separate setup presentation from manager adapters, REA groups and terminal, ADB methods, server drafts, chroot, SSH, terminal preferences and key editors. | One job survives view changes. Terminal and runtime navigation use the same return contract. |
| 8.8–8.10 | Split account, provider, permissions, MCP, skills, plugin, Jarvis and Teams editors. Remove migrated dependency groups from Chat. | An agent is bound only for its own active feature. Cross-links and agent enum pages remain routable. |
| 8.11–8.12 | Extract backup pickers and runners, reset guards, protection, diagnostics, update and About bodies. Remove unused branches and obsolete adapters. | `SettingsDialog.kt` is gone or a small compatibility entry point. No second monolithic host replaces it. |

## Completion rule for every slice

1. Record the old symbols, new owning files and which callers moved. Include related dialogs, sheets, validation and error paths.
2. Deliver the redesign and extraction together. Separate rendering, state and effects. Remove redundant components, old page branches, unused arguments, stale callbacks and duplicate writes once their callers migrate. Keep intentional compatibility aliases.
3. Account for search, direct links, accessibility, unsaved changes, return-to-caller behavior and hidden Back handlers. Follow the [navigation cases](navigation.md#return-cases) for any affected path.
4. Review the affected Settings UI for [hardcoded text](#settings-localization). Migrate every instance found, including existing labels, messages and accessibility text, before marking the slice complete.
5. Record authorized checks, remaining risks and any temporary adapter with the slice that removes it. Mark unperformed checks pending. A redesigned page still using an unowned copy of the old implementation remains unfinished.

**8.0A exit.** Route identity and the launch boundary are isolated. The migration ledger has an owner for the remaining code. Each subsequent slice can shrink the old host independently.
