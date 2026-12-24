# 03 · Phase 0: measure and probe

**Goal:** know where the time and the memory go for each agent on the same big chats, and find out which agent APIs
can do what the design needs. No user-visible change. Everything added here is debug-only and stays useful for
checking every later phase.

**Risk:** low (logs behind `BuildConfig.DEBUG`; probes behind a debug switch).

## 0.1 Timing logs (debug only)

One log tag, `CHAT_PERF`, one line per stage with the chat id, the agent and the milliseconds since the tap. A small
helper object (`app/…/ui/chat/ChatPerf.kt`, new) keeps the tap time per chat id; it does nothing in release builds.

| Stage | Where |
|---|---|
| tap | `ChatViewModel.selectConversation` (`ChatViewModel.kt:478`) |
| request sent / response received (+ bytes) | each backend's history call: Claude `ClaudeBridgeClient.kt:83-116`; Codex `CodexChatBackend.kt:787-840`; OpenCode `OpenCodeChatBackend.kt:620-682`; dsh `DshChatBackend.kt:693-710`; Antigravity first stream frame `AgyChatBackend.kt:1423-1440`; Local `LocalChatStore.kt:65-67` |
| decode done | after `parseToJsonElement` / `decodeFromString` / proto decode in the same places |
| converted (+ message count) | after `loadHistory` / `applyHistory` / `ingestInitialFullSync` / `toChatMessages` |
| first emit | the backend's `_messages.value = …` that ends loading |
| rows built (+ messages, rows, parses done, ms) | `FeedSnapshot.build` (`ChatFeedCache:553-558`) |
| first frame with rows | `ChatScreen`, a `SideEffect` the first time `feedItems` is non-empty for this chat |

Plus, while streaming, a running summary every 10 s: emits per second, average ms of `toChatMessages`, average ms of
`buildFeedItems`, parses per second.

## 0.2 Memory baseline

On the phone (`ai.antidev`), for each agent's big chat:
1. App started, no chat open: `adb shell dumpsys meminfo ai.antidev` → Java heap, native heap, total PSS.
2. Big chat opened and settled: same.
3. Scrolled to the top and back to the bottom twice: same.
4. **Soak:** a long agent task streaming in that chat for 30–60 min, `dumpsys meminfo` every 60 s into a CSV (script
   in [11-testing.md](11-testing.md#memory-soak-script)).
5. One heap dump after the soak (`adb shell am dumpheap ai.antidev /data/local/tmp/chat.hprof`, pull, open in Android
   Studio) → the top 10 retainers by retained size. Expected suspects: `String` (tool outputs), `JsonObject` /
   `JsonPrimitive` trees, `MarkdownBlock`, `ChatMessage`, `ToolCall`, `AnnotatedString`.

## 0.3 Test chats

One big chat per agent (≥ 800 messages or ≥ 2 MB of history, with many tool calls), kept for every later phase:

| Agent | How to get one |
|---|---|
| OpenCode | the 899-message session from the issue (or any long one) |
| Claude Code | a long session in `~/.claude/projects/…`; a copy of a big JSONL under a new session id works for reading |
| Codex | a long rollout under `~/.codex/sessions/…` |
| DeepSeek Harness | a long session (its log in the dsh sessions folder) |
| Antigravity | a long cascade with at least one compaction (checkpoint) and some pictures |
| Local | a long on-device chat (text only; lowest priority) |

Write each chat's id and size into PROGRESS.md so every phase measures the same chats.

## 0.4 Probes (feasibility, decide Phase 3 details)

| # | Question | How | Decides |
|---|---|---|---|
| P1 | Does the Antigravity hub honour `initial_steps_page_bounds` in `StreamAgentStateUpdatesRequest`? | Debug switch in `AgyChatService.kt:257-267`: set `initial_steps_page_bounds = Slice(stepCount - 100, stepCount)` (`stepCount` comes from the conversation list). Log the first frame's size, its step indices and `page_bounds`. Then check that live frames still arrive and a new prompt still works. | Antigravity plan A vs B ([06](06-phase3-windowed-backends.md#35-antigravity)) |
| P2 | Does `disable_rehydration = true` stop the full re-sends mid-run, without losing updates? | Same switch; run a long task, watch for frames whose step indices start at 0. | whether the watchdog / reconnect paths can avoid full history |
| P3 | Codex `thread/turns/list`: values of `itemsView` besides `"full"`, and what they leave out | the app-server's schema (`codex app-server generate-json-schema` or its source), then one call by curl through `/api/codex/rpc` | whether the bridge must cut outputs itself (Phase 4) |
| P4 | OpenCode: `GET /session/{id}/message?limit=30&order=desc` returns the newest 30 and a working cursor; `GET /session/{id}/message/{messageID}` returns one full message | curl through `/api/opencode/x/…` | OpenCode first page (Phase 3) and details (Phase 4) |
| P5 | DeepSeek Harness log: one zstd stream or one frame per append? | read `bridge/pkg/dsh/sessions.go` writer side + inspect a log with `zstd -l` | how the bridge index is built (Phase 3) |
| P6 | Claude: reopening a chat whose process has run long enough to overflow the bridge buffer | open, run a long task with lots of streaming, close, reopen; compare with the JSONL | confirms bug B1 ([10-bugs-found.md](10-bugs-found.md)) |
| P7 | Opening time with gzip: does `opencode serve` / the bridge compress responses? | `curl -sI -H 'Accept-Encoding: gzip'` | whether to add gzip in the bridge (cheap win for remote bridges) |

## Done when

- PROGRESS.md has, per agent: bytes fetched, ms per stage (tap → first frame), heap after open, heap curve of the soak,
  top heap retainers.
- P1–P7 answered.
- The sizes in [02-design.md § Sizes](02-design.md#3-sizes) confirmed or changed (D5).
