# Phase 6 · Conversation sidebar

[Plan](README.md) · [Previous · Composer](05-composer.md) · [Next · Verification](07-verification.md)

**Goal.** History uses AntiGem’s pre-Eta Material drawer over a stationary, full-width chat. Selecting a chat dismisses it immediately. A solid header and search dock frame a scrolling list. The current session stands out even when agent markers are hidden.

**User decisions, 2026-12-16.** Keep the original Material opening, drag, fling and dismissal behavior on phones and wide windows. Use an instant close when switching chats. Show a plus for New chat and keep Exit App in the bottom overflow. Keep history blur-free in both chat effects modes. Start with titles only unless the user saved another marker mode. Replace the always-visible agent icons with text dropdowns for agents and projects. These decisions supersede the history blur and filter strip in the earlier phases.

Read Eta’s [ConversationSidePaneScaffold](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/pane/ConversationSidePaneScaffold.kt), [motion calculation](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/pane/ConversationPaneMotion.kt), [chrome](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/pane/ConversationPaneChrome.kt) and [panel](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/pane/ConversationPanePanel.kt). AntiGem owns the contents through [ChatHistoryDrawer](../../app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt), [ChatHistoryFilters](../../app/src/main/java/ai/antigem/ui/drawer/ChatHistoryFilters.kt) and [ChatScreen](../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt).

## 1. Separate the history list from the drawer mechanism

1. Keep the current search query, agent filters, workspace groups, pinned IDs, archived state, expanded subagents, list position and callbacks above the moving surface. Retain the current list data, ordering and keys. Use one source of truth for open, closed, dragging and settling.
2. Keep AntiGem’s original modal drawer geometry and gestures with the Phase 6 search and accessibility hooks. Never place two horizontally draggable drawers around the feed.
3. Keep the list composed across ordinary open/close cycles where affordable. Never capture a history backdrop. Keep the sheet measured for the first part of a swipe. Suspend shimmer and hidden interaction targets when closed. Preserve focus restoration and the menu-tip anchor. Opening the separate artifacts panel or floating terminal must keep the covered content out of TalkBack traversal.
4. Prepare history while the drawer is closed. Keep sorting, hierarchy construction, folder normalization, filters and Teams database reads off the UI thread. Publish rows and their navigation index together. A title-only change should reuse all other session rows. Opening an unchanged drawer on the same day should reuse the prepared list.

## 2. Preserve AntiGem’s original drawer motion

1. Follow `ChatScreen.kt` and `ChatHistoryDrawer.kt` at AntiGem revision `b57fddc7`. Use `rememberDrawerState`, `ModalNavigationDrawer` and `ModalDrawerSheet`. Request 82% of the available width with 24 dp rounded end corners. Keep the chat stationary.
2. Use Material’s own scrim, drag thresholds, fling and settling behavior. Open with `drawer.open()` and dismiss with `drawer.close()`. Keep the original two-frame rotation correction for changes in screen width. Avoid a second drag recognizer or custom spring.
3. Snap closed for chat selection, New chat and forks so the drawer does not animate over the newly loading chat. Keep menu and search dismissal ahead of the drawer on Back. Preserve horizontal content gestures and text selection.
4. The sidebar gear uses AntiGem’s pre-Eta Settings slide and fade. As Settings enters, move the page containing the open drawer a quarter width in the opposite direction and dim it up to 15%, following the Mini Apps page push. Share slide progress in both directions. Preserve the drawer’s scroll position and filters. Back from a Settings subpage keeps its existing destination. Back at the Settings root or Done returns to history.
5. Once the open drawer and list settle, prepare the first Settings view on an idle UI queue. Leave it unplaced and out of Back, touch and accessibility handling. An immediate tap must proceed without waiting. Keep status refreshes and search indexing out of the slide. Compose homepage cards lazily, preserving their existing order, appearance and scroll state.

## 3. Lay out the history pane

| Region | Placement |
| --- | --- |
| Header | Safe top inset, 56 dp row, 16 dp side padding. AntiGem label at start and New chat at end. Use the 22 dp outlined AddComment glyph in a solid 40 dp circle with a 48 dp touch slot. |
| Shortcuts | 12 dp side margin, 16 dp card corners, 48 dp rows, 22 dp symbols and 13 dp icon-to-label gap. Use existing destinations. |
| Filters | Use **All chats** for agents, Jarvis, Teams, grouping and archive. **All projects** filters by workspace folder independently. Scroll the shortcuts and both labels with the sessions. |
| Sessions | Pinned first, then existing date sections or collapsible workspace groups. Preserve current project, active thread and nested subagents. |
| Bottom dock | Solid search capsule and compact action buttons above bottom safe area. Keep Settings and an overflow for secondary actions. |

1. Use `surfaceVariant` for the pane. Use `background` for raised blocks in light mode and `surfaceContainer` for them in dark mode. Keep the pane, controls and menus solid. Never sample the chat behind history.
2. Use a 12 dp list margin. Give the first section 18 dp above it, later sections 20 dp and all labels 6 dp below. Use 13 sp Medium for labels. Give rows a 46 dp minimum height, 14 dp rounded corners, 2 dp separation and 12 dp horizontal content padding. Let extra labels grow the row.
3. Use 15.5 sp Normal for titles and Medium for the selected session. Hide routine metadata in Titles only. Use 12 sp secondary text with a 2 dp gap for optional project and time details or a pending decision or failure. Avoid repeating the project in every row when already grouped by workspace. Keep a concise accessible summary with full names.
4. For the current chat use the raised card color in light mode and white at 9% opacity over the pane in dark mode. A 6 dp active-run dot with 8 dp separation indicates work independently of selection. Preserve actual waiting and error states. A hidden agent marker must not hide pending decisions.
5. Keep AntiGem’s marker modes, nested indentation, expand/collapse affordances and member identity. Opening a child should reveal its parents and correct group. Preserve “show more” and jump-to-current behavior. Recalculate indices when inserting headers or shortcuts. Prefer session keys to fixed row counts.
6. Use a 20 dp surface-color fade beside the opaque header and dock. Ramp top opacity over the first 24 dp scrolled and bottom opacity over the last 24 dp of content remaining, including after-content padding. A short list fitting between the controls has neither band active. Measure bar heights and reserve their space inside the list.

## 4. Make search and quick actions fit

1. Move the existing inline query into Eta’s bottom search capsule. Keep one query source. Use a 44 dp dock height, 10 dp vertical padding, 8 dp gaps and 44 dp buttons with 20 dp icons. Handle safe corners and keyboard insets only on the revealed pane.
2. Keep collapsed Search as a button. Only explicit activation should focus the editor and request the keyboard. Expand search into the buttons’ space using damping 0.88 and stiffness 360. Fade and slide actions together, disable hidden targets, then show Clear and Close. Keep the field mounted so text selection and keyboard composition survive the animation.
3. Keep the shortcuts, filters, expanded rows and scroll position in place when Search opens. Follow the keyboard animation in the sidebar and retain the instant keyboard behavior for the chat editor. Keep the result count and Advanced Search action in the dock. Filter the current list while typing. Offer **Search message contents** in Advanced Search. Keep the time and workspace filters, result count and jump to the selected conversation. Read transcripts only on request. Show separate states for no history, no matches and loading. Closing search clears the query, releases focus and restores the earlier filter and list position.
4. Keep Settings, appearance quick panel, accounts, Mini Apps and Connect to PC reachable with existing visibility conditions. Use existing shortcut rows or overflow when needed. The appearance shortcut follows [the theme handoff](01-appearance.md). Retain archive, grouping and exit confirmation. Do not import Eta-specific services or create destinations solely to fill a slot.

## 5. Keep actions attached to their row

- A tap closes the overlay immediately before switching chats, keeps the previous draft and switches once. New chat uses the [same action as the header](03-chat-frame.md). Canceling a drag must never select a conversation.
- A long press gives one haptic, keeps the chat closed and opens an anchored menu. Reuse `chatActionGroups`. Preserve pin, rename, share, export, shortcut, agent-specific, archive and delete actions where applicable. Keep confirmations and running-subagent restrictions.
- Near the bottom, position the menu above the row. With a long menu, allow internal scrolling to the final action. If filtering removes its anchor, dismiss it. Run delayed actions against the original ID. Return focus to the originating row or the nearest remaining one after deletion.

**Exit check.** Open and close midway through a stream, search and clear, change grouping, find a pinned child, long-press the last session and cancel deletion. Resize across 840 dp. Confirm the same session, draft and reading position survive and the hidden pane does no rendering work.

[Next · Verification →](07-verification.md)
