# AntiGem UI design guide

**Keep the work visible.** AntiGem is a coding tool for a small screen. A user should be able to read a diff, check which agent and workspace are active, change a model, and stop a running task without losing their place.

This guide describes the proposed direction for chat and future Android screens. The illustration is a browser prototype with sample sessions, models and quotas. Measurements are design targets. The Android app remains the source of truth for capabilities, permissions and provider behavior.

![Proposed Liquid Glass treatment for New chat, the model picker and Sessions](resources/ui-design-liquid.jpg)

### Android controls

Open **Settings → Appearance → Modern UI tweaks**. Each preference is local to the device and takes effect immediately. The browser image above illustrates the intended appearance. The Android implementation uses the active theme and real provider capabilities.

| Preference | Default | Alternatives |
| --- | --- | --- |
| Chat surfaces | Liquid Glass | Frosted, Solid |
| New chat agent picker | Compact | Icon row |
| Sidebar filter icons | Color icons | Monochrome icons |
| Sidebar agent labels | Monochrome icons | Color icons, Short names, Titles only |
| New chat artwork | On | Off. An active wallpaper also hides the artwork. |

The [Android material](../app/src/main/java/ai/antigem/ui/components/ChatGlass.kt) uses a theme surface, a neutral rim and a narrow highlight. It never captures or warps the chat behind the controls. [ModernUi](../app/src/main/java/ai/antigem/theme/ModernUi.kt) keeps the same layout and choices on every supported device. Android versions below API 29 and devices reporting low RAM use fewer wave paths, a static highlight and no extra glass shadow.

## 1. How to make design decisions

When two goals compete, prioritize correct actions and readable content, then efficiency, then decoration.

1. **Preserve capability.** Inventory the actions, states, shortcuts and recovery paths before moving controls. Compare the number of taps for common tasks. Keep Stop, approval decisions and active permissions visible.
2. **Reduce visual noise first.** Align titles, remove repeated labels and outlines, and group related actions. More whitespace is useful only when the same amount of work still fits comfortably.
3. **Show current state first.** Show one selected agent on New chat. Show all available agents when the user chooses to switch. Show quota remaining beside the model and detailed reset windows inside the picker.
4. **Keep positions stable.** A new token, quota refresh or network warning should not move Send under a finger. Preserve the draft, selection, scroll position, workspace and open filters when a temporary surface closes.
5. **Make the empty state work without artwork.** Center the prompt and keep the agent selector within thumb reach above the composer. Treat the diamond and waves as optional. Let provider logos identify choices. Once the conversation starts, give that space back to the work.
6. **Design for daily use.** Judge a change with a keyboard open, a long title, an active tool call and a crowded session history. An empty screenshot covers only one state.

### Where a new control belongs

| User need | Placement | AntiGem example |
| --- | --- | --- |
| Act immediately or prevent a mistake | Persistent control near the affected content | Stop, reject a command, inspect a permission change |
| Check or change a frequent value | Short value with a direct tap target | Model and quota, thinking level, workspace |
| Choose one of many items | Current choice opens a searchable sheet or list | Agent, project, provider, model |
| See details about one item | Tap the status or use a labeled row action | Context usage, reset time, subagents |
| Manage infrequent actions | Discoverable overflow menu, optional long press | Archive, rename, group by workspace |
| Change a lasting preference | Relevant Settings section with search support | Appearance, default agent, accessibility |

Before adding a permanent chip, ask whether an existing selector can show the value or whether the control applies only in one state. Never make an undiscoverable gesture the only way to perform an action.

## 2. Materials and Liquid Glass

Use depth to distinguish movable controls from the work beneath them. [Apple's materials guidance](https://developer.apple.com/design/human-interface-guidelines/materials) inspires the optical treatment. Keep Android navigation, Back behavior, system insets, keyboard handling and accessibility conventions.

| Material | Where to use it | How to draw it |
| --- | --- | --- |
| Solid | Messages, diffs, terminal output, editor, tables, long lists, permission text and errors | Stable theme background and text. Use subtle separators where alignment alone is insufficient. |
| Frosted | Floating controls with reduced transparency | Nearly opaque theme surface with a static edge. |
| Liquid | Composer, New chat agent selector and workspace control | Let the theme and wallpaper supply the color. Use a narrow reflection at the top and a neutral outline. |
| Floating glass | Screen switcher, chat menus and text selection toolbar | Give controls that move over code a more opaque fill. Use the same edge and highlight as the composer. Honor the user's Frosted or Solid choice. |
| Dense overlay | Session drawer and pickers | Use an opaque backing. A wallpaper can show at reduced strength over the drawer backing. Keep the rows flat. |

### Drawing a liquid surface

1. Start with the same bounds, shape, padding, semantics and touch targets as the solid control. Switching materials must leave layout unchanged.
2. Start with the theme card color. On a flat background, the composer should have no colored patches. Reserve accent colors for actions and status. Over wallpaper, tune the fill for a readable draft and icons.
3. On light themes use a fine dark edge and soft shadow so the control stays visible on white. On dark themes use a brighter upper edge and a faint lower edge.
4. Keep the reflection within a few dp of the top edge. Move it on press or drag and keep the control still at rest. Avoid permanent shimmer, large glows and nested glass buttons.
5. Draw labels, icons, selections, caret and focus indicators last. They must stay sharp and stationary. Never refract a code line, system prompt or live editor.
6. For chat pickers use `ChatPickerSheet`. Pass the shape and fill to Material's sheet surface. An outer clip or background stays at the window origin while the options slide up. A short sheet can disappear entirely. Test a one-row result and tap it after the sheet settles.

**Fallback order**

Use Liquid where measured performance and contrast allow it, Frosted for reduced effects, and Solid for opaque surfaces. Keep the same hierarchy in all three modes.

For Compose, share the material drawing code across surfaces. Isolate decorative layers from content. Cache stable geometry and wallpaper samples by size and theme. Avoid capturing the entire activity, allocating a bitmap per frame, blurring each list item, or redrawing the effect for every streamed token. The app supports API 24, so keep the basic treatment independent of newer graphics APIs. Profile keyboard animation, long list scrolling and streaming on physical devices before enabling live effects by default.

## 3. Color, typography and geometry

Use [AppColors and ThemeManager](../app/src/main/java/ai/antigem/theme/ThemeManager.kt) or `MaterialTheme.colorScheme`. The following dark colors are reference swatches for the prototype. Resolve actual colors from the active theme, including user-created themes.

| Role | Dark example | Usage |
| --- | --- | --- |
| Background | `#0C0D12` | `AppColors.background` behind the work |
| Raised surface | `#191B24` | `surface` or `card` for panels, `border` for boundaries |
| Primary text | `#F2F4FC` | `onBackground` or the matching on-surface color |
| Secondary text | `#A4A9BB` | `textSecondary` for time, hints and metadata |
| Interaction accent | `#B6C6FF` | `primary` for selection, focus and active actions |
| Healthy state | `#81E5BE` | `success` with a label or icon for completed work and available quota |
| Warning and failure | Theme colors | `warning` and `danger` with explicit wording and recovery actions |
| Code and diffs | Theme colors | `codeBg`, `codeText`, syntax roles and visible +/− markers |

- Use one dominant accent per surface. Keep full-color logos in the agent chooser. Use quieter marks for repeated metadata. Reserve red for actual danger or failure. A permissive execution mode needs a clear name and explanation even when its existing theme color is green.
- Respect [theme art and wallpaper preferences](../app/src/main/java/ai/antigem/theme/ThemeExtras.kt). If the user supplies a wallpaper, suppress competing art and add a protective tint where lettering overlaps it.
- Use the app typeface, regular body text, medium control labels and semibold headings. Reserve monospace for code, commands, paths and aligned numeric data. Respect [app and Android text scaling](../app/src/main/java/ai/antigem/theme/AppFontScale.kt) and the independent chat text preference.
- Start with 4 dp spacing increments. Use 4–8 dp within a group, 12–16 dp outside it and 16–24 dp between major sections. Prefer alignment and spacing over a card around each row.
- Start with 10–14 dp corners on fields and selections, 14–18 dp on code and message surfaces, 24–26 dp on the composer and 24–28 dp on sheet tops. Reserve fully rounded ends for compact selectors and circular actions.
- Use consistent outline icons, usually 16–20 dp, with an accessible action name. Keep the visible glyph smaller than its touch target.

### Density reference

The reference phone rendered 1240 × 2772 pixels at 476 dpi, approximately 417 × 932 dp. The browser study used one CSS pixel per reference dp. Validate the native layout with actual fonts, insets and keyboard. These values describe the default scale and should grow when text or accessibility needs require it.

| Element | Starting point | Constraint |
| --- | --- | --- |
| Chat header | 56 dp high, 15 sp title, 12 sp workspace | Preserve configured shortcuts and show the full name on demand |
| Empty headline | 22 sp / 28 sp line height | Yield space to the agent selector and keyboard first |
| Composer | 108 dp resting height including the 48 dp action row, 15 sp / 21 sp input | Original screenshot was about 122 dp. Grow with the draft and attachments. |
| Control strip | 44 dp visual height, 12 sp labels | Keep the active preset and thinking value readable |
| Model row | 56 dp minimum, 13.5–14 sp name, 12 sp detail | Wrap long or translated details |
| Session drawer | About 82% of a compact screen | Keep enough of the chat visible for dismissal |
| Session row | 13.5 sp title, 11 sp age, 14 dp agent mark | Prototype fits 15 complete rows at 42.5 dp each. Use this count to compare layouts. Size touch targets separately. |

[Android recommends 48 dp touch targets](https://developer.android.com/develop/ui/compose/accessibility/api-defaults). Expand hit areas into available padding without overlap. Adjacent full-width rows cannot share that padding. Give them more height where needed, even if fewer rows fit. Keep glyphs and text compact. Do not shrink fonts to match a row count.

## 4. Chat and session behavior

### New chat and agent selection

- Keep the session drawer button, chat title, workspace and New chat shortcut in the header. Honor existing user-selected shortcuts. Ellipsize the title before displacing an action.
- Center a short localized prompt. Hide artwork when disabled or when a wallpaper is active. Show the selected agent's logo and disclose that it can change. If there is no alternative, show identity without a false dropdown.
- Place the compact agent picker or optional icon row above the control chips. Keep the chips directly above the draft field. Show startup, sign-in and error notices above the picker so changes in their height leave the controls in place. The picker follows the composer when the keyboard opens and makes room for the expanded editor.
- Tap to open the agent sheet. List only enabled choices, including Teams, Jarvis and on-device options when available. Show readiness, connection or setup needs in words and mark the current selection. Preserve each entry's existing destination.
- A hold-and-slide strip may accelerate switching for frequent users. Highlight the pending agent, commit on release, and allow cancellation. The ordinary tap path must work with TalkBack and keyboard input.
- Switching agents on a fresh draft should preserve compatible text, workspace and attachments. Explain incompatibilities before discarding anything. Keep an existing conversation attached to its original agent. Hide empty-state art as soon as the conversation begins.

### Composer and active chat

| Area | Keep available | Behavior |
| --- | --- | --- |
| Above the field | Permission preset, thinking, context usage, browser and prompt navigation | Use short labels and thin dividers. Show supported controls when relevant. Let secondary controls scroll horizontally if needed. |
| Draft | Multiline editing, paste, slash commands, expanded editor, attachments and upload progress | Keep text selection stable. Let long drafts scroll internally. Show removable attachments and failed uploads near the draft. |
| Bottom row | Attach, current model and quota, live call, dictation, voice note, Send or Stop | Keep the final action anchored. Distinguish live call, transcription and audio attachment. Respect agent capabilities and queue behavior. |
| During a run | Working state, approvals, Stop, queued messages and recovery | Keep Stop reachable while typing. Clearly label whether a new message will send now or enter the queue. |
| Offline or unavailable | Reason and applicable next action | Preserve the draft. Offer reconnect, sign in, retry or a compatible model as appropriate. |

Use a compact user bubble and a readable assistant column. Group tool steps into an expandable summary with status and file counts. Surface failed steps and approval requests immediately. Keep paths, diff signs, copy controls and horizontal code scrolling available. Respect the user's scroll position during streaming and provide a jump-to-latest action.

### Floating controls and context menus

- Keep the screen switcher in its chosen position and orientation. Apply the same material to its collapsed pill, expanded panel and edge handle. Preserve the lock indicator, scale, drag, tap and long-press gestures.
- Long-pressing message text selects a word. Keep Copy, Play and Select all beside the selection and out of the way of its handles. Allow horizontal scrolling for long translations and larger fonts. Leave a margin at both screen edges.
- Long-pressing a session highlights its row and opens a menu directly below it, or above it when space is tight. Keep the list undimmed and the title visible. Limit the menu to the available space and scroll its actions. Show the agent or team type at the top, neutral trailing icons and a separate Delete action in the error color. A tap outside or Back dismisses the menu. Reserve a dialog for confirmation.
- Reuse the same rows in the chat header and sidebar menus. Preserve the menu anchor for a single shortcut such as Add to Home Screen. Let the platform handle dismissal and keyboard navigation.

### Model switching

1. Open the picker from the model name. Keep the active model, remaining quota and thinking value visible from chat when known. Give truncated names a full accessible label.
2. Put search, quota refresh and group editing near the top. Keep search accessible while the list scrolls. Distinguish loading, stale data, no configured models and no search results.
3. Show one thinking selector for the selected family. Generate choices from provider data. Hide it for a fixed-level model. Preserve the current level when supported. For Antigravity, prefer the server default, then Medium, then the first available variant when a fallback is necessary. Show the resulting change before commitment.
4. Group families by provider or quota pool as the backend requires. Show available quota windows, remaining percentages and reset times once per group. Keep provider filters, custom group assignments and window preferences. Omit unknown values instead of inventing a percentage.
5. Mark the active family with a check and subtle fill. Preserve run-time switching restrictions and tell the user when they can change models. Back should dismiss predictably and return focus to the trigger.

### Sessions sidebar

- Use the three-line menu button to open Sessions. Give Search, New chat and overflow the same unfilled icon treatment. Offer one-tap workspace grouping when the title and actions fit. On smaller screens put grouping in the overflow menu with archives and exit.
- Place All and the enabled agent filters directly on the sidebar background. Mark the active filter with a short 16 × 2 dp underline inside its existing touch target. Default to provider colors and offer monochrome independently of session labels.
- Keep the footer flat in every material mode. Separate its fixed actions from the scrolling chat list with one faint inset hairline. Leave both icon rows free of cards, outlines and shadows.
- Keep date headings quieter than chat titles. Use the secondary text color at 80% opacity and preserve the existing heading size and spacing.
- Use one unframed account icon beside Settings, themes, mini apps and PC connection. In Accounts, open the current agent first. Keep each agent's identity and status visible. Expand one row at a time for details, sign-in, saved accounts and provider settings. Confirm sign-out.
- Align titles to one leading edge, including team members, groups and team chats. In All, put the identity beside the timestamp. Use a small monochrome Teams emblem by default and member faces in color mode. Keep member names in titles. Hide repeated icons in a single filter or with Titles only. Expose the agent in accessibility descriptions and session actions.
- Prioritize unread, running, pinned, cloud, team and subagent states over decorative marks. Keep team names, member identity and subagent expansion where they disambiguate a chat. Preserve rename, archive, share and delete actions where supported.
- Support swipe and a visible drawer button. Preserve search and list position while inspecting a session. Restore focus on dismissal. Keep rows behind a modal out of focus traversal.

## 5. Applying the guide to future screens

| Screen | Primary content | Good use of glass | Keep solid and stable |
| --- | --- | --- | --- |
| Editor and files | Source, paths, selection and changes | Floating search or navigation controls | Code, line numbers, file rows, diff and selection |
| Terminal and logs | Output, prompt and running process | Compact session switcher | Terminal grid, cursor, ANSI colors and error text |
| Browser and previews | Page or rendered output | Collapsible navigation bar | Page content and permission decisions |
| Settings and management | Current values, dependencies and explanations | A single floating header if useful | Grouped rows, text fields and validation messages |
| Teams and accounts | Identity, scope and activity | Account or team switcher | Membership, access levels and destructive actions |
| Dialogs and approvals | Consequence, scope and action | Dimmed backdrop and subtle outer edge | Command, target files, warnings, confirm and cancel |

For new Settings controls, follow [SettingsSearchApi.kt](../app/src/main/java/ai/antigem/ui/settings/search/SettingsSearchApi.kt). Tag each eligible row at its definition with `SearchableSetting` or `Modifier.searchableSetting`, the correct literal section and the same plain `L.…` title shown on screen. Supply the subpage key where required. Skip user-data rows and navigation-only rows. Leave the index to `generateSettingsIndex`.

### Motion, layout and accessibility

- Use brief press feedback, about 100–150 ms, and 180–260 ms for sheets and drawer transitions as starting points. Keep motion interruptible. Follow reduced-motion preferences and avoid decorative animation during streaming.
- At narrow widths, remove optional ornament first, shorten secondary metadata, then scroll related controls. Preserve essential values and the primary action. With the keyboard open, collapse art before reducing editing space. On wide screens, allow a persistent sidebar and a bounded reading column.
- Localize visible strings and accessibility descriptions through the app's existing localization system. Use start/end alignment, test right-to-left layouts and keep code direction appropriate. Never rely on color alone for status.
- Check contrast on the final composite above light, dark and busy backgrounds. Aim for [at least 4.5:1 for normal text](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html). Strengthen the underlying surface before adding shadows to letters.
- Reuse [Compose accessibility helpers](../app/src/main/java/ai/antigem/ui/components/A11y.kt). Announce expanded, selected, disabled and checked states. Offer visible alternatives for gestures, open sheets fully under TalkBack where supported, and return focus after dismissal.

## 6. Implementation map and review

| Responsibility | Current starting point |
| --- | --- |
| Screen composition, empty state and active feed | [ChatScreen.kt](../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt) |
| New chat agent choices | [AgentPicker.kt](../app/src/main/java/ai/antigem/ui/components/AgentPicker.kt) |
| Input, audio, queued messages and attachments | [ChatInputBar.kt](../app/src/main/java/ai/antigem/ui/components/ChatInputBar.kt) |
| Antigravity controls and permissions | [AgyChatControls.kt](../app/src/main/java/ai/antigem/ui/chat/AgyChatControls.kt) |
| Model families, variants and quotas | [ModelSelectorBottomSheet.kt](../app/src/main/java/ai/antigem/ui/models/ModelSelectorBottomSheet.kt) and the provider-specific pickers |
| Session rows, filtering and actions | [ChatHistoryDrawer.kt](../app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt) |
| Account access and provider profiles | [AccountsUi.kt](../app/src/main/java/ai/antigem/ui/agents/AccountsUi.kt) |
| Menus and text selection | [ChatMenu.kt](../app/src/main/java/ai/antigem/ui/components/ChatMenu.kt) and [FeedSelectionLayer.kt](../app/src/main/java/ai/antigem/ui/components/feedselect/FeedSelectionLayer.kt) |
| Floating navigation | [FloatingSwitcherWidget.kt](../app/src/main/java/ai/antigem/ui/components/FloatingSwitcherWidget.kt) |

### Before accepting a redesign

- [ ] Compare the same task before and after. Record visible rows or code lines, composer height, taps and any lost actions. Explain extra steps, such as opening the agent chooser.
- [ ] Check 320, 360, 393 and 417 dp widths, landscape, split screen, a hardware keyboard and the on-screen keyboard. Check default and enlarged text.
- [ ] Exercise short and long drafts, pasted files, recording, a queued message, a running tool, approval, cancellation, offline recovery and a failed upload.
- [ ] Test an agent with fewer capabilities, long names, unavailable models, missing quotas, quota refresh, provider filtering and switching between compatible and incompatible variants.
- [ ] Test mixed agents, a single filter, pinned and archived sessions, unread results, team chats, subagents and a long search result.
- [ ] Change filter colors independently of session labels. Test a long account name, a pending sign-in, a canceled sign-out, and the last item of a scrollable context menu.
- [ ] Compare dark, light, custom wallpaper, frosted, liquid and solid treatments. Verify TalkBack order, keyboard focus, Back, contrast and non-overlapping targets.
- [ ] On a physical device, compare scrolling, typing, keyboard transitions and streaming with effects on and off. If effects introduce dropped frames or input lag, simplify the material before reducing functionality.
- [ ] Update this guide and its reference image when a shared pattern changes. Clearly separate proposed behavior from verified native behavior.
