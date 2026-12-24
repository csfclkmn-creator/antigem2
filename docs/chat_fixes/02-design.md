# 02 · Target design

## Words used in these files

| Word | Meaning |
|---|---|
| **prompt** | a message the user sent (role `USER`, not a tool result, not a Jarvis event card) |
| **turn** | a prompt and everything after it up to the next prompt |
| **page** | a run of whole turns, newest first when loading; **a page always starts at a prompt** |
| **newest page** / **tail** | the last page of a chat: what an open shows first |
| **window** | the contiguous run of messages a backend holds for the open chat: from some prompt to the end of the chat |
| **row window** | the part of the window the screen has rows for (Phase 1; can be smaller than the window) |
| **kept tail** | the newest page of a recently visited chat, kept so going back to it is instant |
| **preview** | a cut version of a big field (tool output, diff, file text) plus its full size |
| **details** | the full text behind a preview, fetched when a card is opened |

## 1. Opening a chat

```mermaid
sequenceDiagram
    participant U as User
    participant S as ChatScreen
    participant B as Backend (Kotlin)
    participant G as Bridge / hub
    U->>S: tap chat
    S->>B: selectConversation(id)
    alt kept tail in memory (or on disk, Phase 5)
        B-->>S: kept tail messages (same objects as before)
        S-->>U: rows in the same frame (already parsed)
    end
    B->>G: newest page (≈30 messages, starts at a prompt)
    G-->>B: page (previews for big fields)
    B->>B: convert page (off main)
    B-->>S: messages (unchanged ones keep their object)
    S->>S: parse new messages off main (~10-20 ms)
    S-->>U: rows
    B->>G: live stream / extra calls (in parallel, after the page)
```

Rules:
- The backend never clears the list to `emptyList()` when it has a kept tail of that chat; it shows it, then brings it
  up to date. Messages that did not change keep the **same object** (so parsed rows are reused at no cost).
- Calls that the first rows do not need (OpenCode's 4 extra calls, Codex `turns-meta` and queue, starting the dsh
  process, Antigravity checkpoints) run **after** the first page is shown, in parallel.
- The skeleton shows only when there are no rows yet **and** 150 ms have passed (no flash for fast opens).

## 2. Pages

A page always starts at a prompt, so:
- a step pill (`StepGroups.apply` folds a run of thinking / tool steps) never spans two pages (a prompt is never a step);
- a reply is never split;
- "edit / rewind / fork this prompt" always has the prompt's whole turn loaded.

What "a prompt" is for each agent (the page boundary):

| Agent | Boundary | Careful |
|---|---|---|
| Claude Code | a `user` line that is a real prompt | `tool_result` lines are also `type: "user"`: they are **not** boundaries |
| Codex | a turn (`thread/turns/list` already pages by turn) | — |
| OpenCode | a `user` message | — |
| DeepSeek Harness | a `turn/start` event (the bridge already counts these) | — |
| Antigravity | a user-input step | a page is a step range; round it down to the user-input step before it |
| Local | a `USER` message | all in one file: only the row window applies |

A single huge turn (one autonomous reply with hundreds of tool steps) is still one page. Its rows are drawn lazily
by the list anyway; its parse is one fast call after Phase 1; its heavy fields are previews after Phase 4.

## 3. Sizes

Starting values; Phase 0 numbers decide the final ones (decision D5). Each is one constant.

| Name | Value | What |
|---|---|---|
| `OPEN_PAGE` | whole turns until ≥ 30 messages, max ~400 KB of text | first page on open |
| `OLDER_PAGE` | whole turns until ≥ 40 messages, max ~400 KB | each older page |
| `PREFETCH_ROWS` | ~2 screens (≈ 40 rows) | when the first visible row is this close to the top of the row window, load the next page |
| `ROW_WINDOW_START` | ≥ 30 messages / ~3 screens | rows built on open (Phase 1) |
| `WINDOW_CAP` | 300 messages or ~6 MB of text, whichever first | above this, trim (only at the bottom) |
| `WINDOW_TRIM_TO` | 150 messages | trim down to this (gap between cap and target so trimming is rare) |
| `KEPT_TAILS` | 6 chats × newest page | instant re-open |
| `PARSED_ROWS_BUDGET` | ~12 MB estimated, max 8 chats | parsed slots, all chats together |
| `DETAILS_CACHE` | 4 MB LRU | full tool outputs fetched when a card opened |
| `PREVIEW_HEAD` / `PREVIEW_TAIL` | 4 KB / 1 KB | what a preview keeps of a big field |

Rough memory with these sizes: window ≤ ~6 MB text (UTF-16 ≈ 12 MB worst case, typically far less once tool outputs
are previews) + parsed rows ≤ 12 MB + existing caches (text 8 MB, code 16 MB, Coil share, web views). Independent of
how long the chat is or how long it has been open.

## 4. The backend contract

Added to `app/…/data/agent/AgentChatBackend.kt`, with defaults so each agent can adopt it on its own:

```kotlin
/** What the window of the open chat holds compared with the whole chat. */
@Immutable
data class HistoryState(
    /** Older messages exist that are not loaded (false: the window starts at the chat's first message). */
    val hasOlder: Boolean = false,
    /** An older page is being loaded. */
    val loadingOlder: Boolean = false,
    /** The last older-page load failed (shown in the top row with Retry). */
    val olderError: String? = null,
    /** Messages in the whole chat, when the agent knows (null: unknown). */
    val total: Int? = null
)

interface AgentChatBackend {
    // … existing members …
    val history: StateFlow<HistoryState> get() = NO_HISTORY      // default: everything is loaded
    /** Loads one older page and adds it at the top of [messages]. False: nothing older (or a load is running). */
    suspend fun loadOlder(): Boolean = false
    /** Drops messages before [keepFromId] (a prompt) from memory; they come back with [loadOlder]. */
    fun trimBefore(keepFromId: String) {}
    /** The whole chat, for export / Jarvis / memory sync. Never the window. Default: the window. */
    suspend fun loadAllMessages(id: String): List<ChatMessage> = messages.value
}
```

Rules every backend follows:
- **`messages` is the window.** It always reaches the end of the chat (the newest message is always in it).
- **Same object for an unchanged message**, on every emit, on a page load, on a trim, and when a kept tail is
  reconciled with fresh data.
- `loadOlder` adds only **whole turns** above the first loaded prompt; it never changes messages already loaded.
- `trimBefore` is refused (no-op) when anything at or before the cut is pending: an approval, a question, a running
  tool, a streaming message.
- Live events aimed at a message outside the window (an approval for a trimmed turn, a subagent result that patches an
  older turn) are handled without crashing: they update the backend's own state if it has it, otherwise they are
  ignored and the message is right when that page is loaded again.

`ChatViewModel` exposes `history` through `byAgent(…)` like `messages` (`ChatViewModel.kt:1187`).

## 5. The screen (Phase 1)

### Row window
- `ChatFeedCache.buildFeedItems(messages, fromIndex, …)` builds rows only for `messages[fromIndex..]`. The screen keeps
  the start as a **message id** (`rowTopId`), so it stays right when messages are added above.
- On open, `rowTopId` = the prompt that gives ≥ `ROW_WINDOW_START` messages from the end.
- When the first visible row is within `PREFETCH_ROWS` of the top: if `rowTopId` is not the first loaded message, move
  it up by `OLDER_PAGE` (to a prompt) and build in the background; else, if `history.hasOlder`, call
  `backend.loadOlder()`. Only one load at a time.
- This works for every agent before Phase 3 (all messages are in memory already, only the parsing is spread out) and
  after it (the backend's window grows as pages arrive).

### The top row and dividers (so nothing on screen moves)
- While there is anything above the row window (rows not built yet or `history.hasOlder`), row 0 is a fixed row with
  key `older_loader`. It is a small "Loading earlier messages…" line (with Retry on `olderError`); normally the user
  never sees it because loading starts 2 screens earlier.
- **No day divider at the top of the row window while something is above it.** It is added when the top is the chat's
  real start. (A day divider's key is per day; a page from the same day would move it, and if it was the first visible
  row the list would jump. Dividers below the top are fine: their position never changes.)
- When rows are inserted above, `LazyColumn` keeps the first visible row by its key, so nothing moves — **except** when
  the first visible row is `older_loader` itself (the user flung to the very top faster than loading). In that frame the
  screen calls `listState.requestScrollToItem(index of the row that was second, its offset)` in the same composition as
  the new rows (the way `FollowTail` already does at `ChatScreen:178-179`), so the row the user was looking at stays
  put.

### Skeleton
- `feedNotReady` and the `allParsed` gate go away. Rows for the newest page build in ~10–20 ms after Phase 1's parser
  work, so the screen shows the previous frame until they exist; the skeleton only shows for a chat with no rows after
  150 ms.

### Scroll memory
- `ConversationScrollCache` saves `(row key, offset, nearBottom)` instead of an index. On return: near bottom → bottom;
  otherwise find the key in the rows; not loaded any more → bottom.

### Parsed rows
- One budget for all chats (`PARSED_ROWS_BUDGET`), slots sized by their text. The open chat never loses rows of the row
  window; slots of its messages outside the window are dropped first, then other chats' (least recently shown first).

## 6. Trimming (Phase 3)

- Checked after an emit, at most every few seconds, only when the list is at the bottom (`isAtBottom`) and no drag is
  going on.
- When the window holds more than `WINDOW_CAP`, the screen moves `rowTopId` down to the prompt that keeps
  `WINDOW_TRIM_TO` messages and calls `backend.trimBefore(thatPromptId)`. The removed rows were far above the screen,
  so nothing visible moves (and `pacedMessages` already treats a shorter list as urgent, `ChatScreen:217-219`).
- Scrolling up again loads the trimmed pages through `loadOlder` like any older page.

## 7. Kept tails (instant re-open)

- When a chat is left, its backend keeps its newest page (messages as they are, same objects) in a small LRU of
  `KEPT_TAILS` chats; `ChatFeedCache` keeps their parsed rows within its budget.
- On open, the kept tail is shown at once; the fresh page is merged in: a message whose id and content are unchanged
  keeps the kept object; changed / new / removed ones are updated. A chat deleted, rewound or forked elsewhere just
  shows its kept tail for a moment and then the right content.
- `onTrimMemory`: kept tails go before anything of the open chat.

## 8. Details on demand (Phase 4)

- History pages and live events carry **previews** for big fields: the first `PREVIEW_HEAD` and last `PREVIEW_TAIL`
  bytes, the full size, and a marker. In Kotlin the `ToolCall` gets `output = preview`, `detailPending = true` (the
  field already exists, `Models.kt:58-62`) and a new `fullSize`.
- The card shows the preview with "Full output (1.2 MB)". Opening it (or Copy) calls `ToolDetailRequests.request`
  (exists, `Models.kt:70-77`), which each backend implements with its bridge endpoint. The full text goes into the
  `DETAILS_CACHE` LRU keyed by `(agent, chat, tool id)`, not back into the message.
- Fields a closed card shows (command, status, exit code, diff stats, todo list, question JSON, file path) are **never**
  cut.
- Everything that needs the full text uses `loadAllMessages` or the details call, never the window (list in
  [09-risks.md](09-risks.md) R1, R12).

## 9. Streaming

- A streaming update rebuilds only the changed message; the list emitted is a new list of mostly the same objects.
- Inside the running message, only the parts that changed are rebuilt (unchanged tool cards keep their `ToolCall`
  object; Claude's `stableCall` model).
- Backends throttle emits to 40–80 ms for text; state changes that need the user (approval, question, error, turn end)
  emit at once.
- The screen's per-update work is O(window) with cheap checks (identity hits), plus one parse of the streaming message.

## 10. Where code lives (decision D1, recommendation A)

| Bridge (Go) | Kotlin |
|---|---|
| Page endpoints (tail / before cursor) where the agent has none (Claude; Antigravity older steps) | Converting a page into messages (the existing converters, fed less data) |
| Faster paging where it is slow (DeepSeek Harness log index) | The window, `loadOlder`, `trimBefore`, kept tails |
| Cutting big fields to previews in history and live events | Previews → `ToolCall.detailPending` |
| Details endpoints (full output by tool id) | Details cache, card UI |

Option B (the bridge converts every agent's transcript into one ready message format, Kotlin only draws) would follow
the "logic in the bridge" rule fully, but means rewriting five converters including their live-event handling
(approvals, questions, local prompts, subagents). It can be done later, one agent at a time, on top of this design:
the contract in § 4 does not change.

## 11. Memory budget: where each thing is capped

| Thing | Cap after the plan | Today |
|---|---|---|
| Messages of the open chat | `WINDOW_CAP` (Phase 3) | whole chat |
| Raw JSON / events / steps | dropped after conversion (Phase 4) | kept for the chat's life (Codex, DeepSeek Harness, OpenCode input, Antigravity image / opened steps) |
| Tool outputs in messages | previews (Phase 4) | full, 2–3 copies |
| Full outputs | `DETAILS_CACHE` 4 MB | n/a |
| Parsed rows | `PARSED_ROWS_BUDGET` (Phase 1) | open chat unbounded + 3 chats |
| Other chats | `KEPT_TAILS` newest pages | Claude / Antigravity last chat in full, Codex shadows in full, 3 chats of parsed rows |
| Text / code / images / web views | unchanged (already capped) | capped |
