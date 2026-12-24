# 05 · Phase 2: stop per-update work that grows with the chat

**Goal:** a streaming update costs the message that changed, not the chat; unchanged messages keep the same object on
every emit; a chat that is left frees its memory. These are small changes inside each backend; none changes what is
loaded or how a chat looks.

**Gain:** long chats stop getting slower as they grow; much less garbage, so fewer GC pauses and fewer crashes on old
phones. Works before Phase 3.

**Risk:** low–medium per item: each is local to one backend, but a wrong "unchanged" check shows stale content (a card
that does not update). Every item below says what must still update.

**General rule for all items:** "reuse" means returning the previous object only when everything the screen shows from
it is equal. When unsure, rebuild (correct but slower) — never reuse on a guess.

---

## 2.1 Claude Code

| Problem | Change | Must still update |
|---|---|---|
| The running turn is rebuilt in full on every emit (`ClaudeTranscript.kt:865-923`) | Cache each part's string with the part's own version: a text / thinking part whose builder did not grow keeps its last `toString()`; join only when one changed. Tool cards already go through `stableCall` (`:930-965`) | the growing text, a tool's status / output / approval |
| Every non-`stream_event` line emits at once (`ClaudeChatBackend.kt:1529,1587`) | Those lines use `scheduleEmit()` (40 ms) too, **except** permission requests, questions, `result` (turn end), errors and `bridge_state`, which stay `emitNow()` | approvals and questions appear at once |
| `detach()` keeps the whole chat (`ClaudeChatBackend.kt:485-491,1675-1692`) | On detach: keep the newest page as a kept tail (design § 7; before Phase 3, just the last ~30 messages), clear the transcript and `_messages` | coming back shows the kept tail, then reloads |

## 2.2 Codex

| Problem | Change | Must still update |
|---|---|---|
| Running turn's cards are always new `ToolCall`s with an output copy (`CodexTranscript.kt:474-480,686`) | A `stableCall`-like step: keep the previous `ToolCall` per item id; rebuild only when the item's version (bumped on each delta / status change) moved | live command output, status, approvals |
| After every reply, `reload(latestOnly)` re-downloads 30 turns and `mergeHistory` makes new objects (`CodexChatBackend.kt:1736-1741`, `CodexTranscript.kt:123-141`) | Ask for **1 page of 2 turns** after a reply (the finished turn and possibly a queued one) instead of 30; in `mergeHistory`, keep the existing `Turn` / `Item` (and so the built message) when the incoming item's content is equal | a turn whose final text differs from the streamed one (the merge must still replace it) |
| `isTurnActive` / `activeTurnId` scan all turns several times per event (`CodexTranscript.kt:87,90`) | Track the active turn id in a field, set on `turn/started`, cleared on `turn/completed` | — |
| Shadows ignore `MAX_SHADOWS` in `switchTo` (`CodexChatBackend.kt:976`) (bug B2) | Check the cap there too; a shadow keeps only what it needs to finish the turn (not the whole history) | a background chat still finishes and notifies |

## 2.3 OpenCode

| Problem | Change | Must still update |
|---|---|---|
| `toolKeys = messages.values.flatMap { … }.toSet()` on every emit (`OpenCodeTranscript.kt:888`) | Keep the set as a field, updated when a part is added / removed | — |
| Fingerprint walk over all parts of all messages per emit (`:723-728,781-821`) | Each `Msg` keeps a version bumped by `apply` when any of its parts changes; settled messages are reused when their version did not move (no walk) | a part changed by a late event (permission answered, title) |
| After every turn, `reload(latestOnly)` re-downloads 200 messages and `mergeHistory` replaces them with new objects (`:225-250,1238-1249`) | After a turn: `limit=5&order=desc` (the newest few). `mergeHistory` keeps the existing `Msg`/`Part` (so the same `ChatMessage`) when the incoming content is equal; re-sort only when an id is new | final text / tool states that differ from what streamed |
| `findTool` copies the map reversed per permission event (`:667-672`) | Index tool parts by call id (map kept in step with parts) | — |

## 2.4 DeepSeek Harness

| Problem | Change | Must still update |
|---|---|---|
| Pass 1 of `toChatMessages` re-joins **every tool output in the chat** into a new `ToolResult` every 80 ms (`DshTranscript.kt:393-420`) | Cache `ToolResult` per event (keyed by the event object's identity / seq); build it once when the event is stored | a result event replaced by a newer one with the same seq |
| Reuse fingerprint includes the chat-wide `children.values.sumOf { it.size }` (`:533`) | Use only the children of **that** reply | a reply whose own subagent list changed |
| Live reply's cards always new (`:759-774`) | Reuse the previous `ToolCall` per tool id when nothing about it changed (the `stableCall` model) | live tool output / status |
| `lastSeq` walks all keys (`:95`) | `events.lastKey()` (TreeMap) | — |
| Opening starts the dsh process (`DshChatBackend.kt:689`) | Start it on the first send instead (or after the first page is shown) | a chat with a running turn still attaches to its live events |

## 2.5 Antigravity

| Problem | Change | Must still update |
|---|---|---|
| `getTurns()` twice per frame; `_turns` has no collectors (`TrajectoryEngine.kt:565-566,988`) | Remove the call in `ingestAgentStateUpdate` and the `_turns` flow (after checking with grep that nothing reads it) | — |
| Checkpoint turns and approval turns rebuilt every frame (`:1029-1049`) | Cache their messages like other turns, keyed by the turn object + checkpoint details version; approval turns keyed by the approval state | an approval being answered; checkpoint details arriving |
| O(k²) lookups in the running turn (`:957,1106,1112,1147`) | Sets of step indices instead of `none { }` / `any { }` scans | — |
| `prefetchChatImages` scans the whole chat when it has < 8 images (`AgyChatBackend.kt:1741-1784`) | Run it only when the message list grew (new messages), and scan only the new messages | pictures of new replies prefetched |
| `ChatFeedCache.prewarm` per frame, always dark (`AgyChatBackend.kt:1480`) (bug B4) | Remove it (the screen prewarms) or pass the real theme and merge calls | — |
| `pendingApprovals` maps all messages on Main per frame (`AgyChatBackend.kt:92-99`) | Compute in the engine while building (it knows which turns have approvals); off Main | the approval bar |
| `detach()` keeps engine + messages (`AgyChatBackend.kt:3110-3124`) | As Claude 2.1: keep a kept tail, reset the engine | coming back works (it reloads anyway today) |
| `fullSteps`, `toolImageCache` grow for the chat's life (`TrajectoryEngine.kt:86,164`) | LRU caps (e.g. 20 full steps, 30 image steps); an evicted opened card falls back to `detailPending` and is fetched again when opened | an opened card's details |
| Memory sync downloads the whole trajectory if the chat is still loading 2.5 s after opening (`MemorySync.kt:64-71,118-130`) (bug B3) | Wait for `isLoadingConversation == false` (with a timeout), then use the loaded messages; never start a full-verbosity download for the chat on screen | memory history still synced |

## 2.6 On-device (Local)

| Problem | Change | Must still update |
|---|---|---|
| Ticker on the main thread rebuilds every `ChatMessage` every 80 ms (`LocalChatBackend.kt:511-519,661-665`) | Ticker on `Dispatchers.Default`; `emit` reuses the `ChatMessage` built for each unchanged `LocalMessage` (map by identity) and attachments with stable ids; only the live message is new | the streaming answer |
| `reloadList()` decodes every chat file after each answer (`LocalChatStore.kt:61-63`) (bug B8) | Keep a small index file (`id, title, updatedAt, agent fields`) updated on save; the list reads only the index (built once from the files if missing) | sidebar title / order after an answer |

## 2.7 The screen side of updates

- `StepGroups.apply` runs in composition on Main (`ChatScreen:1302-1304`): move it into the off-main build (it is part
  of `FeedSnapshot`), keyed by the expanded-pill set so opening a pill stays instant (rebuild only that step in
  composition when only `expandedStepGroups` changed).
- `slotOf` fallback hashing (`ChatFeedCache:240-244`): after 2.1–2.6 identity should hit for unchanged messages; keep
  the fallback but log (debug) when it runs for a message whose id was already parsed, to catch backends that still
  make new objects.

## Done when

- Phase 0's streaming summary shows `toChatMessages` and `buildFeedItems` time flat between message 50 and message 800
  of each test chat (soak test).
- The soak's heap curve is flat (only the window grows, slowly) instead of climbing with every reply.
- The debug "identity miss" log is quiet during normal streaming.
- Each "must still update" column checked once on the phone.
