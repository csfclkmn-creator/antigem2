# 01 · Findings: what the code does today

Studied at commit `f6f82e52`. Paths use the legend of [00-README.md](00-README.md). "O(n)" means work that grows with
the number of messages (or parts / events / steps) in the chat.

## 1. Shared screen code (every agent goes through it)

### Opening a chat

- The backend first sets its message list to `emptyList()` and `isLoadingConversation = true`. Every agent does this;
  none shows anything from a cache.
- When messages arrive, `ChatScreen:1267-1288` builds the rows off the main thread: `FeedSnapshot.build` →
  `ChatFeedCache.buildFeedItems` (`ChatFeedCache:355-466`), which loops over **all** messages and parses each one
  that has no cached slot (`slotOf`, `ChatFeedCache:236-253` → `parse` → `parseMarkdownBlocks`).
- Until that build is done the skeleton shows: `feedNotReady = feedSnapshot == null && messages.isNotEmpty()`
  (`ChatScreen:1300`, used at `:2554-2556` → `ConversationLoadingSkeleton` at `:2680`).
- The instant path `ChatFeedCache.allParsed` (`ChatFeedCache:475-483`) only works when every message is the **same
  object** as when it was parsed. After a reload every backend makes new objects, so it is false on almost every open.
- So a 900-message chat = 900 full markdown parses before the first row.

### The markdown parser (`Markdown:3297-3801`)

- For **each line** it builds new `Regex` objects: linked image (`:3600`), video (`:3624`), image (`:3632`), image
  path (`:3655`), header (`:3675`), task (`:3682-3683`), alert (`:3705`, `:3731-3732`, `:3748`), numbered
  (`:3761-3762`), and the thought duration (`:3352`). A `Regex` build compiles a pattern every time.
- For each tool marker it filters the whole result list again (`handledIds`, `:3397`) → O(blocks²) for a reply with
  many tool calls.
- `resolveFootnotes(rawText)` runs on every message even without footnotes (`:3304`).

### Parsed rows in memory (`ChatFeedCache`)

- The open chat keeps one parsed slot per message for its whole life, with no cap (only pruned when slots exceed
  messages + 32, `:458-464`). Each slot holds the `ChatMessage` itself plus its `MarkdownBlock`s (a second copy of the
  text).
- Up to `MAX_CHATS = 3` chats keep their slots (`:176`), counted by chats, not by size. Only `onTrimMemory` trims
  (`AntiGemApplication.kt:67-90` → `trimToCurrent`); `ChatFeedCache.clear()` has no callers.
- When identity misses, `slotOf` hashes `content` and **deep-hashes `toolCalls`** (`:240-244`): for new strings that is
  O(text + all tool outputs) per message.
- `prewarm` (last 12 messages, `:317-348`) is called by the screen (`ChatScreen:1511-1515`) and by the Antigravity
  backend once per stream frame without merging (`AgyChatBackend.kt:1480`); the backend always passes `isDark = true`,
  so in light theme the two calls flip `slot.warmed` back and forth.

### Every update

- Every new message list → a full `buildFeedItems` (O(n) loop, a new list and a `seenKeys` set) → `StepGroups.apply`
  in composition on the main thread (`ChatScreen:1302-1304`, `ChatFeedCache:118-168`, O(rows) + `associateBy`).
- The streaming message is parsed again in full whenever its text changes (`parseStreaming`, `ChatFeedCache:306-310`).
- Dividers: `dayKey` makes a `Calendar` for **every user message** on every build (`:396`, `:510-513`); `dayLabel`
  makes a `SimpleDateFormat` per divider (`:519-526`).
- Updates are paced to one per 250 ms only while the newest message is off screen (`pacedMessages`,
  `ChatScreen:183-234`). At the bottom, every update rebuilds everything.

### Scroll position

- `ConversationScrollCache` saves the first visible **index** (`ChatFeedCache:569-589`, saved from many places in
  `ChatScreen`). Once rows can be inserted above, an index points at the wrong row.

### What is already bounded (no change needed)

- `MarkdownTextCache` 8 MB LRU (`Markdown:2536-2590`), `CodeBlockCache` 16 MB LRU (`app/…/ui/components/CodeBlock.kt:740`).
- Coil memory cache: a share of the heap (`AntiGemApplication.kt:53-59`).
- `ChatWebViewCache`: ≤ 12 parked web views (6 on small phones), ≤ 3 pinned rows, all dropped on low memory
  (`app/…/ui/components/ChatWebViewCache.kt`). Its `heights` map grows by one int per block (tiny).
- `data:image` decoding is done per composed row (bounded by the rows on screen).

## 2. Per agent

### Claude Code (`app/…/data/agent/claude/`, `bridge/pkg/claude/`)

**Open** (`ClaudeChatBackend.selectConversation`, `:292-302`):
- Main thread: `showConversation(loading = true)` → `_messages = emptyList()` (`:1304`), loading on (`:1306`).
- One call: `GET /api/claude/sessions/{id}/history?media=refs` (`ClaudeBridgeClient.kt:83-92`). **No limit, no
  cursor.** Whole main chain in one response, decoded into one `List<JsonObject>` (`ClaudeProtocol.kt:379-386`), then
  each entry decoded a second time into typed events (`ClaudeTranscript.kt:281-313`).
- Live process: history stops at `HistoryOffset`; the rest is replayed over the WebSocket from the bridge buffer,
  which holds **every token delta** since the process started (≤ 20 000 lines / 64 MB, `bridge/pkg/claude/manager.go:27-29`).
- The bridge sends **raw transcript lines** (`bridge/pkg/claude/handlers.go:168-201`, `transcripts.go:347-472`): full
  `tool_use` inputs, duplicated `toolUseResult` data, thinking with signatures, usage on every row. Only base64 images
  are replaced by file refs (`history_media.go`). The response has `size_bytes`, which Kotlin ignores.

**Memory** (`ClaudeTranscript.kt:158-160`): `turns`, `tools`, `seenUuids` for the chat's life, no cap. Tool output kept
in full (`:117`, `:729`; `toolOutput()` at `:1216-1248` keeps a Read's file, Bash output, a Write's whole file as "+"
lines). Thinking held 3× (builder, `content` inside markers, `thoughtText`). Prompts sent from the app keep their
`base64` images for the chat's life (`ClaudeChatBackend.kt:354`). **`detach()` does not clear `_messages` or the
transcript**: the last Claude chat stays in memory while another agent's chat is open (`:485-491`, `:1675-1692`).

**Per update:** `toChatMessages()` maps all turns (finished turns reuse their object — good), but the **active turn is
rebuilt in full** on every emit (`ClaudeTranscript.kt:865-923`: every part `toString()` + join; every tool → new
`ToolCall` compared with `==`). `stream_event` emits at most every 40 ms; **every other line type emits at once with no
throttle** (`ClaudeChatBackend.kt:1529`, `:1587`).

**Other copies:** Jarvis and Teams make their own `ClaudeChatBackend`s (`JarvisDriver.kt:23,91`, `JarvisTasks.kt:156`,
`EngineRunner.kt:140`).

### Codex (`app/…/data/agent/codex/`, `bridge/pkg/codex/`)

**Open** (`CodexChatBackend.selectConversation`, `:746-778`): `_messages = emptyList()` (`:758`); then, one after
another: `thread/read`, **up to 4 pages** of `thread/turns/list {limit: 30, itemsView: "full", sortDirection: "desc"}`
(`:797-813`), `turns-meta` (all turns), `thread/queue/list`. Nothing shows until all are done. JSON is parsed on the
single worker (`CodexBridgeClient.kt:125`). The bridge relays `thread/turns/list` unchanged
(`bridge/pkg/codex/providers.go:490,659-690`). Older than 120 turns: never loaded (`olderNotLoaded`, `:825`), only the
prompt navigator mentions it.

**Memory:** `CodexTranscript.turns` → `Turn.items`, each `Item` keeps the **raw item JSON** plus parsed copies
(`CodexTranscript.kt:35-47,225-243`): command output 3× (`json.aggregatedOutput`, `item.output`, `ToolCall.output`),
reasoning ~4×, diffs 2×, MCP results in full. `MAX_OUTPUT = 200_000` only caps live deltas (`:353,748`), not history.
**Shadows:** a chat left while running is moved with its whole transcript into `shadows` (`CodexChatBackend.kt:220,976`);
`switchTo` ignores `MAX_SHADOWS = 12` (`:1905`, only checked at `:1714`).

**Per update:** fingerprint walk over all items (`CodexTranscript.kt:534-556`); the running turn is rebuilt with new
`ToolCall`s and `item.output.toString()` copies (up to 200 KB per command, `:686`) — no reuse of unchanged cards.
**After every reply** a `reload(latestOnly = true)` downloads the newest 30 full turns again (`CodexChatBackend.kt:1736-1741`)
and `mergeHistory` gives them new objects → the screen must re-hash up to 30 messages. `isTurnActive` /
`activeTurnId` scan all turns several times per event (`CodexTranscript.kt:87,90`).

### OpenCode (`app/…/data/agent/opencode/`, `bridge/pkg/opencode/`)

**Open** (`OpenCodeChatBackend.selectConversation`, `:592-610`): `_messages = emptyList()` (`:602`); `reload` (`:620-682`)
reads `GET /session/{id}/message?limit=200&order=desc` then follows `cursor` **up to 10 pages one after another**
(`:623`, `:646`, `:637-640`), then 4 more calls one after another (`/session/active`, `/session/{id}`, permissions,
forms, `:648-651`), then converts everything (`OpenCodeTranscript.loadHistory`, `:193`, `:252-343`), then one emit
(`:681`). All pages' JSON trees are in memory at once. The bridge is a plain reverse proxy
(`bridge/pkg/opencode/manager.go:485-489,555-586`); OpenCode accepts `limit` ≤ 200 with `order` and `cursor`.

**Memory** (`OpenCodeTranscript.kt:46-81,153`): every `Part` keeps its text builder, the full tool input JSON, the
**uncapped** tool output, diffs, images; the output is copied again into `ToolCall.output` (`:985-1001`); text and
reasoning live 2–3×. No cap on messages.

**Per update** (80 ms throttle, `:1269-1286`): `toChatMessages` (`:718-775`) walks every part of every message for
fingerprints; **`toolKeys = messages.values.flatMap { … }.toSet()` over all parts on every emit** (`:888`); the
trailing reply's tool cards are rebuilt with a full output copy and compared with `==` (`:940-946`). **After every
turn** `reload(latestOnly = true)` re-downloads the newest 200 messages and `mergeHistory` replaces them with new
objects and re-sorts the map (`:225-250`, `:1238-1249`) → up to 200 messages get new identities. Same on app foreground
and SSE reconnect. `findTool` copies the map reversed per permission event (`:667-672`).

### DeepSeek Harness (`app/…/data/agent/dsh/`, `bridge/pkg/dsh/`)

**Open** (`DshChatBackend.selectConversation`, `:660-690`): `_messages = emptyList()` (`:674`); one call
`GET /api/dsh/transcript?session=ID&tail=40` (`:693-710`, `TAIL_TURNS = 40` turns, **no byte cap**). Also starts the
dsh process, which reading does not need (`:689`). Older pages: the "Show earlier messages" chip
(`app/…/ui/dsh/DshChatUi.kt:724-753`) → `before_seq` (`DshChatBackend.kt:713-737`).

**Bridge** (`bridge/pkg/dsh/sessions.go:427-504`): **every page request decompresses and scans the whole zstd log**,
copies every kept event, then slices the tail. Events that are never shown (`working-directory`,
`compact-checkpoint`) are still sent.

**Memory:** `DshTranscript.events: TreeMap<Long, JsonObject>` keeps **every raw event JSON** for the chat's life
(`DshTranscript.kt:52`), plus `argsCache` (a second parsed copy of every tool call's arguments, `:380`), plus built
messages. `read_image` results keep their base64 in memory (`:877-878`). WS frames go into an unbounded channel
(`DshBridgeClient.kt:497`).

**Per update** (`toChatMessages`, `:386-558`): pass 1 walks all events and **re-joins every tool output in the chat into
a new string every 80 ms** (`:393-420`, `textOf` at `:399`) — the worst per-update cost found. Pass 2 walks all
events again. The reuse fingerprint includes a chat-wide count `children.values.sumOf { it.size }` (`:533`), so one
new subagent event invalidates every reply. The live reply's tool cards are always new objects.

**Chip caveat:** the first row is usually the day divider `divider_day_<day>`; if the older turns are from the same
day, that key moves to the new top and the list stays at the top of the new turns (a jump). Not tested at runtime.

### Antigravity (`app/…/data/agent/agy/`, `app/…/domain/chat/TrajectoryEngine.kt`, `bridge/pkg/handlers/agy_step.go`)

**Open** (`AgyChatBackend.selectConversation`, `:1271-1315`): engine reset, `_messages = emptyList()` (`:1293`),
loading on; `startPersistentStream` (`:1371-1591`) opens `StreamAgentStateUpdates` **straight to the hub** (gRPC or
the hub WebSocket; the bridge is not in this path). The request sets only `conversation_id`, `subscriber_id`,
`trajectory_verbosity = PROD_UI` — **not** `initial_steps_page_bounds` / `disable_rehydration`, which exist in the
proto (`app/src/main/proto/LanguageServerService.proto:11551-11555`). So **the first frame is the whole history**
(`TrajectoryEngine.ingestInitialFullSync`, `:586-643`).

Also on open:
- each compaction checkpoint → `getCheckpoint` = `GetCascadeTrajectorySteps(step_offset = index)` at **full
  verbosity**, which returns every step from that index to the end (`AgyChatBackend.kt:313-320,1447`,
  `AgyConversationService.kt:281-291`). K compactions = K big downloads.
- **Memory sync** (`app/…/data/memory/MemorySync.kt:64-71,118-130`): 2.5 s after a chat becomes current, if
  `vm.messages` is still empty (a big chat still loading), it downloads the **whole trajectory at full verbosity**
  and converts it with a second engine.
- watchdog rehydrate, hub back online, retry, foreground with a dead stream → the full history again
  (`AgyChatBackend.kt:1491-1523,744-750,1152-1166,1177-1197`).

**Memory:** the whole chat in `ChatSessionStore.messages` + `completedTurns`; text 3–4× (turn blocks, `content`,
`thoughtText`, parsed rows); `ToolCall.output` in full (`TrajectoryEngine.kt:1644-1886`); raw `Step`s of the running
turn, of **every image step** (`toolImageCache`, `:86,2001,2059`) and of **every card the user opened**
(`fullSteps`, `:164`), never evicted within a chat. **`detach()` keeps the engine and messages** after switching to
another agent's chat (`AgyChatBackend.kt:3110-3124`).

**Per frame (no backend throttle):** `getTurns()` runs twice (`TrajectoryEngine.kt:565-566` for a `_turns` flow
nobody collects, and `:988`); turns with a checkpoint or an approval are rebuilt every frame (`:1029-1049`); the
running turn is rebuilt from all its blocks with O(k²) lookups (`:957,1106,1112,1147`); `pendingApprovals` maps all
messages on Main (`AgyChatBackend.kt:92-99`); `prefetchChatImages` scans the whole chat when it has < 8 images
(`:1741-1784`); prewarm launched per frame.

### On-device / Local (`app/…/data/agent/local/`)

**Open** (`LocalChatBackend.selectConversation`, `:201-229`): reads and decodes the whole chat file
(`LocalChatStore.kt:65-67`). Text only, so lighter than the others.

**Per update:** a ticker **on the main thread** every 80 ms (`LocalChatBackend.kt:511-519`) copies the whole answer and
**rebuilds every `ChatMessage` of the chat** (`emit`, `:661-665`, new attachments with random ids) — no identity
reuse. After each answer / save / edit / compaction, `reloadList()` → `chats.list()` **reads and decodes every local
chat file** just to build the sidebar (`LocalChatStore.kt:61-63`).

## 3. Why long chats crash

For a chat used for hours, all of these add up:
1. the backend's structures grow without limit (raw JSON + parsed copies + messages), each tool output kept 2–3×;
2. the screen keeps a parsed slot (with a reference to the message) for every message;
3. each streaming update makes garbage proportional to the chat (DeepSeek Harness re-joins every tool output, OpenCode
   walks every part, Local rebuilds every message, Claude / Codex / Antigravity rebuild the whole running turn);
4. after each reply, Codex and OpenCode download and rebuild 30–200 messages with new identities, and the screen
   re-hashes them;
5. the last chat of another agent (Claude, Antigravity) and Codex shadows stay in memory.

On an old phone with a 256–512 MB heap, the heap fills and the garbage collector runs constantly (slower and slower)
until an allocation fails.

## 4. Good patterns already in the repo (reuse them)

| Pattern | Where | Use for |
|---|---|---|
| Tail + `before_seq` paging | DeepSeek Harness: `DshChatBackend.kt:693-737`, `bridge/pkg/dsh/sessions.go` | the page model for every agent |
| Cursor paging from newest | OpenCode `limit/order/cursor`, Codex `thread/turns/list` `nextCursor` | first page only, older on demand |
| Details only when a card opens | Antigravity `ToolCall.detailPending` + `ToolDetailRequests` (`app/…/domain/model/Models.kt:58-77`) | full tool output for every agent |
| Same object for an unchanged message | Claude `Turn.cached` (`ClaudeTranscript.kt:838-863`), Antigravity `messageCache`, Codex / OpenCode fingerprints | the identity rule (design rule 5) |
| Reuse an unchanged tool card | Claude `stableCall` (`ClaudeTranscript.kt:930-965`), OpenCode `stableToolCall` | Codex, DeepSeek Harness |
| Pictures as files, not base64 | `app/…/data/media/InlineMediaStore.kt` | keep images out of messages |
| Budgets + low-memory hooks | `ChatWebViewCache`, `MarkdownTextCache`, `CodeBlockCache` | new caches (details, kept tails) |
| Read steps and skip the rest | `bridge/pkg/handlers/agy_step.go` (`pickAgySteps`) | Antigravity older pages / checkpoints |
