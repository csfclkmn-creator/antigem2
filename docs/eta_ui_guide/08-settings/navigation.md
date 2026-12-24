# 8.0B · App history and Back ownership

[Phase 8](../08-settings.md) · [Before · Architecture](architecture.md) · [Next · Settings shell](foundation.md#81--build-one-settings-shell)

**Required before migrating the Settings shell.** Back undoes the most recent visible navigation step in the current window. One committed action has one visible result. Returning from another feature restores the exact visit that launched it. A covered page cannot intercept, save, pop, submit, discard or change selection in response to Back.

## Why this belongs in the redesign

The supplied reports concern AntiGem 2.0.9-beta.7 (168), standalone `a8045999`, vivo V2352GA, Android 16. They describe top-level history, Settings return paths, hidden handlers and nested UI. The offscreen report appears twice. The cases below consolidate the supplied examples and include the referenced Settings stack issue. These are reported behaviors and source findings. Reproduction on the current version remains pending.

| Current source | Risk to address |
| --- | --- |
| [MainActivity.kt](../../../app/src/main/java/ai/antigem/MainActivity.kt) | One `previousViewMode` loses multi-hop history. Browser has a special exclusion. The Chat root fallback can background a chat opened by Teams. |
| [FloatingChatActivity.kt](../../../app/src/main/java/ai/antigem/ui/bubble/FloatingChatActivity.kt) | Some Back paths force Chat. Terminal Settings selects Chat before the request. The floating window needs its own history. |
| [ChatScreen.kt](../../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt), [SettingsDialog.kt](../../../app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt) | Settings is hosted by Chat. Opening Teams or the Ubuntu terminal dismisses Settings. Launch Terminal Now can leave Settings mounted. `LocalSettingsPresented` covers presentation and preparation, but it does not describe the foreground app visit. Static parents also lose the path taken through cross-links. |
| `ui/components/A11y.kt`, `ui/ide/IdeScreen.kt`, `ui/netcap/ApiRequest.kt` and `ApiScreens.kt` | Moving a pane offscreen or hiding its semantics does not unregister its Back handlers. Nested editors, drawers and dialogs can independently own callbacks. |
| `ui/teams/TeamsScreen.kt` and `TeamPage.kt` | External and internal requests share paths. Task links can append to stale routes, direct edit has its own return flag and Needs is observed inside Home. |

## Two levels of history, one active destination

**Window history.** Give each main or floating window one navigation owner. The window owns a stack of visits. A visit is a unique ID plus a typed destination and the minimal identifiers needed to restore it, including a chat ID and agent, a Teams target or a Settings session ID where appropriate. Two visits to Chat can represent different conversations. A retained pane is a rendering optimization. Its identity and its position in the history are separate concerns.

**Local history.** Each visit owns its internal steps. Settings keeps an ordered list of actual visits with section, agent page, entity ID, search state, pending draft references and scroll anchors. Teams keeps its own local route stack. Browser keeps its tab history. Do not push the same child into both levels. Stored `parent` metadata is useful for breadcrumbs and fallback when a caller is missing. It cannot reconstruct the path a user took.

```text
Window         History in Chat → Settings #1 → Teams → Chat (member DM)
Settings #1                      Home → Teams settings
Teams                                          Home → People → Member

Back           Member → People → Teams home → Teams settings → Settings home
Close Settings from Teams settings            → original open history
```

The first Back from that DM reveals the member that opened it. If the user went straight from Teams home to the DM, it reveals Teams home. A Settings session opened directly at a child has that child as its local root.

### Window actions

| Action | Ordered change |
| --- | --- |
| Open a functional page | Push a visit with caller state. Cover the old owner atomically. Route gear buttons, cross-feature buttons, floating switcher, page overview selections, shortcuts, launch requests and Teams handoffs through this path. |
| Select the same active target | Ignore duplicate delivery and repeated taps. A different entity, conversation or explicit deep link is a new intent. An intentional A → B → A remains reversible. |
| Open Settings | Push a Settings visit above the current pane. For history gear, remember open drawer state. For Terminal, Network, Pet and direct agent links, set the requested section as the entry boundary. Do not select Chat as an intermediate destination. |
| Open a Settings child or prerequisite | Push only within that session. A cross-link returns to its actual caller. Return an existing prerequisite result to its waiting draft without creating a navigation loop. |
| Launch another screen from Settings | Suspend that Settings session with its precise route, collapse state, scroll, query, selected instance and non-secret draft. Push the requested functional page. Never invoke `onDismiss` just to make it visible. |
| Back or top-bar arrow | Dispatch the same visible action. Pop the innermost active step, or the current window visit at its local root. Never push a destination while popping. Restore the recorded caller and its focus. |
| Done / Close Settings | After any required leave confirmation, remove only the current Settings session and its children. Return to its invoking visit. Never clear the app history. |
| Explicit replacement | Reserve for deliberate handoffs such as the existing GitHub Clone and open contract, invalidated routes or mandatory restart. Document each exception. Ordinary navigation always preserves the caller. |

Move the Settings host above the individual panes in **both** windows. Keep history-specific measurement, displacement and restoration in a drawer-entry adapter. Only the active host renders interactive Settings. Avoid two simultaneous copies in Chat and at the window root. Make each pending request address one window and visit, consume it once and prevent a stale intent from replaying on recomposition. Preserve the original window when an Android permission page or picker returns. If a cold external launch has no caller, derive a valid root for that window without inventing intermediate visits.

Use the same history implementation with separate instances in main and floating. Restrict targets to each host’s supported pages. Store lightweight IDs and safe UI anchors, retaining expensive UI only where appropriate. Restore safely after recreation. Drop invalid entries if their account, project or entity disappeared and explain the fallback. Preserve Private Space locking and disposal. Never put recovery keys, passwords, unrestricted private content, live views or callbacks into saved history.

## Back dispatch

A foreground window grants Back to one active branch. The focused Android window owns its own input. Within the app, system Back, predictive Back commit, top-bar Back and screen close callbacks use the same resolution rules for the same action. Explicit Save, Done, Stop and Minimize keep their distinct meanings.

1. Let the OS handle its own keyboard or system modal. A visible in-app modal, dialog, sheet, popup, drawer or page overview gets first opportunity. Resolve the deepest child first, including inline panels inside a dialog.
2. Resolve the active page’s temporary state, such as text selection, search, an expanded composer, a scoped list or a file picker. Apply the page-specific order below. Keep current draft guards. A guard consumes the action and holds one pending destination. Cancel stays put. Confirmation rechecks ownership and commits once.
3. Pop one local child, including a Settings result or Teams detail. At a direct-entry boundary return to the calling visit. Respect the active screen’s deliberate root policies, including Browser history and Network capture behavior.
4. Pop one window visit when there is a caller. Only reaching a true root with no remaining handler allows the existing main task background or floating minimize behavior. `AppViewMode.CHAT` alone is insufficient evidence of root.
5. Predictive Back previews the same destination that commit would reveal. Cancellation must leave state, focus, drafts and jobs unchanged. Claim one gesture for the initiating visit. Ignore stale completion callbacks and double delivery after a pop. A closing modal and an outgoing animated page cannot also pop the revealed page.

### Covered screens must be inert

- Derive Back eligibility from foreground window, top visit ID, active local route and overlay ownership. Keep it distinct from draw visibility during animations. Propagate eligibility through both hosts to every pane and nested handler. Combine it with existing predicates, including `LocalSettingsPresented` and any enabled or dirty state.
- Provide a scoped Back owner per retained branch or a centralized registration that routes only to the active branch. For explicit callbacks use a common visibility-aware wrapper. Include predictive handlers and platform dialogs. Never rely on callback registration order, alpha, translations or accessibility modifiers alone.
- Suspend input and Back for prepared, covered and outgoing pages. Prevent hidden tabs, modal windows and pending focus requests from acquiring input. Keep the destination behind a dialog inert until dismissal completes. Active terminal processes and service tasks continue under their existing owners.
- Audit Chat history, artifacts, conversation history, slash and file suggestions, expanded input, team chat, `FeedSelectionLayer` and `ThemeQuickPanel`. On leaving a pane close or suspend its modal drawers, including IDE file tree, using the Terminal drawer as a reference. Preserve remembered history openness and filters for the gear return. If an internal Material drawer handler cannot be gated, close/detach that drawer while covered and restore from the captured state. Do not erase the history visit to remove a handler.
- Pass eligibility into Network’s dirty API request and environment editor, including their save and discard paths. Hidden editors must not mutate drafts. A dialog in a separate window must be dismissed or suspended on loss of ownership without interpreting the change as Save.
- Treat held-back views as a performance choice. Keep scroll and draft state independently of composition. Neither disposing everything nor stacking multiple full interactive chat or terminal views is required.

## Return cases

Each row is required for acceptance. Start with no incidental keyboard, menu or drawer unless specified. For each path with an equivalent arrow, compare it with a fresh system Back run. Repeat applicable cases in the floating window. One Back means one committed gesture.

| ID | Walk | Expected result |
| --- | --- | --- |
| N01 | Chat → IDE → Files → Notes | Back visits Files, IDE, Chat in sequence. Only another root Back can background the task. |
| N02 | Browser → Notes, IDE, Terminal, Files, Teams or Private Space | Both close paths return to the same Browser visit. Once Browser is active, preserve address focus → tab overview → web history → caller as applicable. |
| N03 | Floating Chat → IDE → Terminal or Browser | Back returns to IDE, then floating Chat, then the existing root action. Main-window history is unchanged. |
| N04 | History → Settings → Teams → Open the Teams page | Back from Teams home restores Settings → Teams. Next Back restores Settings home. Close returns to the same open history. |
| N05 | Settings → Connections → selected Ubuntu instance → Open Terminal | First unobstructed Back restores that exact Ubuntu instance, position and pending safe state. |
| N06 | Settings → Terminal → Open terminal | The first unobstructed Back restores the Terminal settings page and its scroll position. |
| N07 | Network settings or certificate action, Pet over another pane → Settings | Back at the requested entry or Done returns to the invoking tab/session and pane. Preserve the caller for both normal and floating entry where supported. |
| N08 | Settings → search → result → child → prerequisite | Reverse through each visit, original results with cursor and offset, then the originating page. Preserve guards, focus and dark/light state. Include duplicate labels across agents. |
| N09 | Teams → People → member DM, or Teams → task → work chat | Back from the pushed Chat returns to the originating Teams route. No task background. Restore the prior Chat identity when returning farther. |
| N10 | Leave Teams on a subpage. From Chat request member, edit, chat, task or Needs. | External detail requests return to Chat without revealing stale Teams pages. Handle Needs at the Teams host, open over a fresh Home when ready and consume once. First Back dismisses Needs, then Home returns to the caller. With no external caller, fall back to Home. |
| N11 | Inside Teams → team → task, then Back | Return to the same team and tab. Use a local task callback from `TeamPage`. Preserve normal local navigation and duplicate-pop protection. |
| N12 | Leave Chat or Settings with a subpage, selection, quick panel, suggestion, team chat or expanded editor. Switch to IDE, Notes, Files or Teams. | Back affects only the active page. Returning restores the suspended state without silently consuming a hidden step. Also exercise open IDE and history drawers. |
| N13 | Leave Network with an unsaved request or environment editor. Switch to another page and press Back. | Return to the editor without a hidden save, discard or prompt. The next explicit leave follows its visible guard. |
| N14 | Notes → search → Back | Clear query and exit search before leaving Notes. Preserve editor-close behavior when an editor is foremost. |
| N15 | Private Space → recovery during setup or after password change, then quick unlock where applicable | Use one guarded action for both Back paths. Respect required acknowledgment. Return to the appropriate setup step or Space settings. Quick unlock follows the existing Finish action. Never bypass recovery protections or leak private state. |
| N16 | Network → Traffic → app/host group → select flows | Clear selection, then clear group scope, then apply the existing root minimize or double-Back policy. An open detail/editor resolves before the list behind it. |
| N17 | Voice call → Voice & Speed, voice picker or Call Log | Close the foremost panel or picker before minimizing or ending the call. Route the dialog dismissal through the same check. |
| N18 | Interrupt entry, cancel predictive Back, rotate, deliver a duplicate callback or switch windows mid-operation | No double pop, duplicate request, stale focus, unintended action or cross-window mutation. Reattach to a live task once. |

**Delivery.** First implement the visit model and Back eligibility in both windows, then migrate Settings launches, exits and cross-feature callbacks. Route the remaining switcher, Teams and nested handlers through the same ownership rules. Keep each change reviewable. Record N01–N18 separately following [the acceptance plan](acceptance.md) with source revision, host, expected return, observed result and any side effects. All reported defects remain pending implementation and device confirmation.
