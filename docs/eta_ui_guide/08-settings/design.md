# Settings design rules

[Phase 8](../08-settings.md) · [8.alpha screen plan](alpha.md) · [Shell](foundation.md) · [Search](../../../AGENTS.md) · [Back](navigation.md)

**Applies to every Settings destination, at every depth, from 8.alpha onward.** Use this when adding or migrating a page, embedded editor, picker or dialog. It replaces earlier guidance for tinted tiles, descriptive navigation lists and page-specific card colors. Existing screens have yet to migrate. The references are [Settings home](../../../app/src/main/java/ai/antigem/ui/settings/home/SettingsHome.kt) for lists and [Theme & colors](../../../app/src/main/java/ai/antigem/ui/settings/appearance/ThemesPage.kt) for visual choices.

## Decide what a tap does

| Tap result | What to draw inside the card |
| --- | --- |
| Opens a subsection, another Settings page or a linked destination | Plain outline icon, localized title, slim mirrored chevron. **Title only.** No second line, hint, live summary, trailing value, progress badge, switch or separate button. Name the destination clearly. Put the details on arrival. |
| Changes a binary setting | One toggleable row, title and switch. Use a checkbox for membership in a set. The whole row and indicator share one handler and one spoken state. |
| Picks a value on this page | Title, current value and down indicator. Show checked alternatives in an anchored menu or sheet. Show two or three visual alternatives directly when their differences are easier to see, as in Theme. |
| Changes a number | Label, formatted value and the shared slider. Provide exact adjustment without requiring a precise drag. Keep units and default clear. |
| Reorders an enabled item | One membership row plus a distinct drag handle with Move up/down actions. Drag must never toggle. Keep position and selection evident without color. |
| Executes an action | Verb and object. Use an in-card text action for Reset, Edit, Import or Retry. Reserve a filled primary action for a consequential next step such as Apply. Show progress in its place. Confirm destructive operations with scope and consequence. |
| Displays a record or actual state | Names, sizes, versions, availability, progress, errors and required warnings belong to the relevant record or control. Keep secondary details behind a disclosure. Distinguish data from a directory link. |

A card groups choices that answer one question. Short, unclickable group headings may sit on the page. Put **all** content controls inside the shared card, including one-off actions, checkboxes, small filters, bottom actions and empty-state actions. A pinned action uses the same card inset above system and keyboard insets. A sheet or dialog is already a containing surface. Avoid additional frames within it. Keep the common header and system navigation in their existing slots.

**Copy.** Remove instructions that restate a title or describe where a link leads. Make a short exception next to a control when the user needs a dependency, cost, permission, data loss warning or restart consequence to decide. Keep search hints, paths, accessibility names and useful state announcements. Localize every static string through `L`, including preview examples, units, actions and errors.

## Match home exactly

| Property | Shared rule |
| --- | --- |
| Page | Base Settings scheme, `surface` canvas. Keep the existing single collapsing header, Back, Search, insets and wide layout. Use 16 dp horizontal gutters once, 12 dp between groups, 16 dp outer card corners. |
| Card | Resolve once using the home rule. **Dark and `surface == Color.Black` → `#1B1B1B`**, otherwise `surfaceContainer`. Use the same fill for navigation, controls, previews, reorder rows and action groups. No elevation tint, border stacks, gradients, ad hoc opacity or per-page substitutes. |
| Navigation | 16 dp inner start, 24 dp icon, 16 dp gap, 16 sp medium title with 21 sp line height. Minimum 52 dp row. Use home’s trailing chevron and 16 dp end padding. Grow for wrapped labels. |
| Icons | Use [home symbols](../../../app/src/main/java/ai/antigem/ui/settings/home/SettingsHomeIcons.kt) or matching rounded 1.7 dp outlines. No tiles, discs, emoji substitutes or colored icon backgrounds, including icon pickers. Use the home blue, green, amber, orange or violet foreground families with the existing light/dark variants. Use neutral ink for secondary tools. Keep identity marks unboxed. Preserve the shared Back and Search button treatment from home. |
| Separator | Home’s 0.5 dp line, `onSurface` at 20%, 16 dp end inset. Start at the first text column, 56 dp with a leading icon, 16 dp for plain controls. Mirror logical insets. No separator before the first or after the last visible row. |
| Controls | Use the same title type and text inset. Grow to fit a 48 dp minimum touch target, accessible values and wrapped labels. Plain controls need no decorative icon. Use `onSurface` and `onSurfaceVariant` for text, `primary` and its paired foreground for interaction, semantic roles for warnings and errors. No page-local button palettes. |
| Selection | Checkmark, radio, thumb, outline or explicit text plus selected semantics. Keep card fill stable. Show focus independently of selection. Color samples, pet artwork and depicted app content can carry their own colors **within** a sample. |

A navigation card has **one silhouette**. In a long lazy list, let each row paint its part with first, middle, last or single corners. Derive corners and separators after applying visibility rules. Never put each sibling in a smaller outlined card. Reuse the same layout in short groups. Give one component ownership of each inset and gap.

### About & help and developer tools

Preserve the [8.11](system.md) donation illustration and release artwork inside the shared card shape. The moving border and hearts belong to Support AntiGem. Keep the colored release summary on What’s new. About & help has a single title-only link to that page.

Use compact type for read-only technical details in App information, Diagnostics and Runtime. Pair a 12.5 sp label with a monospace value, letting the value flow below when needed. Group related readings under a 14 sp heading. Developer controls can use 14 sp titles and 12 sp hints while keeping a minimum 48 dp touch target. Keep standard sizing for navigation links.

## Preview the decision

- **Directory.** Lead with the list. Appearance starts immediately with its five destinations. Keep unrelated demos, fake chat chrome and introductory paragraphs out. The two Chat navigation directories have a small layout key below their links as specified in [8.alpha](alpha.md#chat--navigation).
- **Setting.** Place one bounded, labeled **Preview** next to the relevant controls. Draw only what changes. Keep its size stable during interaction and let it reflow with larger text. Long editors may use a compact version while adjusting. Never cover the focused row, trap vertical scrolling or jump the page after each edit.
- **Read-only sample.** Give it one useful accessibility description. No focusable fake fields, links, chevrons, send buttons, real names, account data or private history. Never start a service, prompt, permission, download, navigation or network call from a sample.
- **Actual choice.** Label a selectable example with the value it sets, show the selected mark and use radio semantics. No duplicate Preview heading when the options themselves are labeled examples. For a simulation provide an explicit action such as **Try menu** or **Try fade** and an equivalent accessible control. Keep all simulation state local.
- **Accuracy.** Reuse the real formatting, sizing and visibility rules with synthetic inputs. Keep Settings chrome in the base scheme. Restrict chat, terminal and editor schemes to their own sample bounds. On unsupported hardware show the genuine fallback. Stop work when covered or offscreen.

## Implementation and review

1. Reuse [SettingsRows](../../../app/src/main/java/ai/antigem/ui/settings/SettingsRows.kt), [SettingsCards](../../../app/src/main/java/ai/antigem/ui/settings/components/SettingsCards.kt), [SettingsChoices](../../../app/src/main/java/ai/antigem/ui/settings/components/SettingsChoices.kt) and [SettingsForm](../../../app/src/main/java/ai/antigem/ui/settings/components/SettingsForm.kt). Consolidate home and nested defaults there per [8.alpha](alpha.md). Avoid copying the black override or hardcoding a page palette. Scope adaptations to Settings when a feature also appears in a drawer or standalone screen.
2. Split unrelated tasks into named destinations. Keep a setting and the control it depends on together. Keep one preference owner, one header, one active scroll owner and one Back handler per active branch. Restore the caller’s draft, scroll, focus and search.
3. Tag static controls at their real destination using [the search contract](foundation.md#index-contract). Leave pure navigation and user data untagged. A hidden setting routes to its prerequisite with a reason. Preserve old recents and avoid duplicate results.
4. For each migration, review the first screen, last row, disabled, loading, empty and failure states. Can someone tell which taps navigate, what is selected, and whether a change needs Apply? Compare against home in light, dark, pure black and Monet, at large text size, in RTL, and in a narrow floating window. Include keyboard and TalkBack. Record actual evidence separately from plans. Follow repository authorization rules before running checks.
