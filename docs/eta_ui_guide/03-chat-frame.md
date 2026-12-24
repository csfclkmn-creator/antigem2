# Phase 3 · Chat frame, header and navigation

[Plan](README.md) · [Previous · Glass](02-glass-and-interactions.md) · [Next · Messages](04-messages.md)

**Goal.** A full-height conversation scrolls under floating controls. The title stays centered when it changes. Project and agent status sit where Eta normally displays the model.

Compare [AgentAppShell](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt), [AgentModelPicker](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt), [AgentChatBody](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/chat/AgentChatBody.kt) and [AdaptivePageLayout](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptivePageLayout.kt) with [ChatScreen](../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt). Keep the screen’s view model, callbacks and conversation state.

## 1. Change the drawing order without moving the workflow

```text
┌──────────────────────────────────────────┐
│  (sidebar)       Fix build        (⋮)    │
│                ● antigem ⌄               │
│             fading top edge              │
│                                          │
│                        user prompt ╮     │
│                                          │
│   Assistant answer                       │
│   › 3 tools                              │
│   Copy · Read · …                        │
│                                          │
│                   (↓)                    │
│   [agent controls · effort · queue]      │
│   ╭──────────────────────────────────╮   │
│   │ Write a message…                 │   │
│   │                                  │   │
│   │ +  model · quota         mic   ↑ │   │
│   ╰──────────────────────────────────╯   │
└──────────────────────────────────────────┘
```

The diagram shows the default hierarchy. The project chevron only appears when it offers a choice. Keep the user's configured header shortcuts and the current composer controls.

1. Find the current `Scaffold`, the column with `padding(paddingValues)`, the weighted feed box and the sibling `ChatInputBar`. Their boundaries currently leave no messages behind the header or input. Move the feed into a full-size layer and measure the floating header and complete footer separately. Keep the existing list state and a single [FeedSelectionLayer](../../app/src/main/java/ai/antigem/ui/components/feedselect/FeedSelectionLayer.kt).
2. Paint in order — canvas, feed, edge fades, jump and prompt controls, header and footer, contextual menus, then modal content. Register backdrop sources before drawing their consumers. Keep the full-width list available for scrolling.
3. Use list **content padding** for clear space at rest. Top equals measured header including status inset plus 10 dp. Bottom equals total occupied footer height plus 14 dp. On wide screens center content with `max(0, (pane width − 820 dp) / 2)` per side. Keep the backgrounds edge to edge. Count cutouts, navigation bars and the keyboard once. Use the keyboard’s destination inset on both open and close so the composer and feed resize together in one step.
4. Measure the footer including optional queue, attachment, call, project, agent and editor rows. Use current bounds for jump, slash and mention anchors, selection handles and `onBottomAreaTopChanged`. Replace assumptions about the weighted box’s bottom. Do not feed the list’s own size back into the footer measurement.
5. When the keyboard or a card changes height, follow the last message only if already following. Otherwise retain the visible message key and offset. Reconcile existing keyboard movement with the new inset calculation so the feed moves once. Preserve `FollowTail`, history anchors and TalkBack scrolling. Treat a message hidden behind the composer as obscured when deciding whether the user reached the end.
6. Block taps through the solid portions of the bars. Allow drags over the fading edge to scroll. Keep text selection and horizontal code scrolling independent of the sidebar gesture.

## 2. Build the header from three slots

| Slot | Dimensions and behavior |
| --- | --- |
| Frame | Safe top inset, then a 60 dp row. Horizontal padding 12 dp plus applicable side cutouts. Progressive band from [Phase 2](02-glass-and-interactions.md). |
| Start | 40 dp glass circle, 24 dp three-line Menu icon and 48 dp touch slot. Use Back in a nested conversation. |
| Center | 8 dp side clearance. Title 15.5/19 sp SemiBold, then 1 dp gap and project row 11.5/14 sp. |
| End | Keep More last. Show at most one shortcut immediately before it. Use 40 dp circles and 48 dp touch slots with 24 dp icons, except the 22 dp New chat icon. |

1. Measure both action groups. Reserve the larger width on both sides so the title stays centered in the pane. Use one line per label and end ellipsis. Collapse surplus shortcuts into More before reducing the text area. Let the header grow for large fonts. Keep visual sizes and accessible hit areas separate.
2. Reuse `displayedChatTitle` and its transition from draft to real title. Preserve long-press **Add to home screen** under its existing eligibility rules. Keep the title readable and stable while tokens stream.
3. Substitute `displayedProjectName` and `AgentStatusDot` for Eta’s brand mark and model. Use its subtitle geometry — 11 dp leading slot, 4 dp gap, label up to 168 dp, 13 dp chevron when applicable. Keep the existing 8 or 10 dp segmented dot, pending pulse, per-agent description and independent action. Preserve cloud, outside-workspace and select-project labels.
4. Before the first message, tapping the project opens [ProjectPickerBottomSheet](../../app/src/main/java/ai/antigem/ui/components/ProjectPickerBottomSheet.kt). Tapping the dot opens agent status even then. After the chat starts, the row opens status where available. Without a status action make it plain text. Keep the screen-awake explanation reachable while work runs. Never allow a project tap to silently move an active chat.
5. Keep the center actions accessible even if their visual marks are small. Provide distinct semantics for project selection and status. Avoid overlapping touch regions. At narrow widths expose secondary actions in the menu with their full labels.

## 3. Match Eta navigation and New chat

AntiGem defaults to New chat beside More. The sidebar also has a direct New chat button. Both use the outlined AddComment symbol.

1. Start opens history and dismisses the first-setup tip. A nonempty conversation back stack takes priority and shows Back. Preserve existing task and drawer back handling.
2. Open More with an anchored transform. Include New chat there only when it is absent from the header. Route it to the same callback as the sidebar. Clear the conversation back stack and start a fresh draft once. Do not delete the previous draft, interrupt the running agent or carry its attachments into an unrelated conversation.
3. Keep New chat available even with an empty feed. Separate global actions from [chat-specific actions](../../app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt), which require an eligible conversation. Preserve rename, share, export, pin, handoff and delete eligibility and confirmation dialogs.
4. In [AuthPreferences](../../app/src/main/java/ai/antigem/data/preferences/AuthPreferences.kt), default absent and legacy More-only lists to New chat. Retain other saved orders and explicit empty lists. Show the first eligible shortcut directly when space allows and put the rest in More, preserving order. Keep the running indicator and destination checks. An otherwise empty menu opens the Header shortcuts settings through a single link.
5. Retain minimize and open-full-screen in floating chat, telemetry where enabled, the artifacts drawer and Teams navigation. During expanded editing hide the header, keep the feed state alive and restore its position on collapse.

## 4. Cover the other states

- **New chat.** [8.alpha](08-settings/alpha.md#welcome-artwork-retirement) retires the welcome emblem. Keep the prompt, current agent choice and recent projects. Use Eta’s 620 dp empty-content cap and compact treatment below 420 dp available height. Prioritize the keyboard, authentication and project actions.
- **Loading, sign-in, offline and retry.** Retain the correct connection state and action for each agent. Never flash an empty welcome state over restored messages. Place banners inside the measured safe area.
- **Read-only and floating.** Replace missing composer height with the actual read-only note. Measure against the window, including narrow split-screen and landscape cutouts.
- **Return to latest.** Tap to jump instantly to the bottom, even from the oldest message. For the default button use a 40 dp glass circle, 18 dp arrow and 8 dp clearance above the measured footer. Animate button opacity in/out over 160/100 ms and scale from 0.84 to 1 over 180/120 ms. Preserve user jump preferences and [prompt navigation](../../app/src/main/java/ai/antigem/ui/chat/PromptNavigator.kt).

**Exit check.** Scroll from the first row to the last under both bars. Open a project, status, More and history, then navigate into and back from a subagent. Test the keyboard while reading old messages and while following a stream. Neither first nor last row should require a drag to read at rest.

[Next · Message rendering →](04-messages.md)
