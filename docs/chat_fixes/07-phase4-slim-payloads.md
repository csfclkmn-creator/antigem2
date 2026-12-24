# 07 · Phase 4: previews instead of full tool output, details on demand

**Goal:** big fields (tool output, diffs, file contents, MCP results, raw JSON) are not kept in messages. Pages and live
events carry a preview and the full size; the full text is fetched when a card is opened or copied, and kept in a
small cache. Raw JSON is dropped after conversion.

**Gain:** the largest memory saving for agent-heavy chats (tool output dominates in every agent's study), and smaller
pages (faster open on remote bridges).

**Risk:** medium–high. What a card shows must stay the same; everything that needs the full text must get it.

---

## 4.0 Shared

**Preview format** (same for every agent, made by the bridge where possible):
- a text field longer than `PREVIEW_HEAD + PREVIEW_TAIL` (4 KB + 1 KB) is cut to its first 4 KB and last 1 KB with a
  marker line between them (`… 1.2 MB more …`), cut on a line boundary when one is near and never inside a UTF-8 /
  surrogate pair;
- the item gets `"antigem_full_size": <bytes>` (bridge) → Kotlin `ToolCall.fullSize` (new field in
  `app/…/domain/model/Models.kt`) and `detailPending = true` (exists, `Models.kt:58-62`).

**Never cut** (a closed card shows them): command line, status, exit code, file path, diff **stats**, todo / plan list,
question / choices JSON (`ask_choices`), image refs, error text up to its existing caps (`Markdown:1577-1578`), subagent
link ids.

**Card** (`AgentToolCallCard`): when `detailPending`, shows the preview and "Full output (1.2 MB)"; opening the full
view or tapping Copy calls `ToolDetailRequests.request(toolCall)` (`Models.kt:70-77`) and shows a small spinner until
the text arrives. Very large text keeps today's handling for long output (code block async highlight above
`CodeBlockCache.ASYNC_HIGHLIGHT_CHARS`).

**Details cache:** `ToolDetails` (new, `app/…/data/agent/ToolDetails.kt`): LRU of `DETAILS_CACHE` (4 MB) keyed by
`(agent, chatId, toolId)`; trimmed in `onTrimMemory`. The full text is **not** written back into the message (that would
undo the saving).

**Consumers that need full text** (must use details or `loadAllMessages`, never the preview):
- Copy output / "view raw" in the card;
- export / share chat;
- Jarvis tools that read tool results (`JarvisTasks.kt:412`, `JarvisController.kt:2282`, `JarvisMcp` read chat);
- Teams engine reading a member's results (`data/teams/engine/EngineSessions.kt`);
- memory sync (`MemorySync`) — check whether it sends tool outputs at all; if yes, from `loadAllMessages`;
- feed text selection "select all" inside a tool card (copies what is shown: the preview, with the marker — acceptable,
  or fetch on copy).

`loadAllMessages` for these consumers asks the bridge **without** previews (a `full=1` flag on each endpoint), so they
keep today's behaviour exactly.

## 4.1 Claude Code

- **Bridge** (`bridge/pkg/claude/handlers.go` `writeHistory`, `history_media.go` as the model of a line rewrite): for
  lines with big `tool_result` content or `toolUseResult` fields, cut them to previews and add the size. First, list
  exactly which fields `ClaudeTranscript.toolOutput()` (`ClaudeTranscript.kt:1216-1248`) and the card read for each
  tool (Read, Bash, Edit, MultiEdit, Write, Grep, Glob, WebFetch, WebSearch, Agent/Task, TodoWrite, NotebookEdit, MCP)
  and keep the ones a closed card shows. Also drop thinking `signature` fields (never shown) and duplicate
  `toolUseResult` data that Kotlin does not read.
- **Live lines** (WebSocket from the CLI's stream-json): same cut in the bridge before forwarding (the bridge already
  touches lines for `media=refs`).
- **Details:** `GET /api/claude/sessions/{id}/tool-output?tool_use_id=X` → the bridge finds the line through the cached
  history plan and returns the full result text.
- **App:** `ClaudeTranscript` maps the size marker to `fullSize` + `detailPending`; the backend implements the details
  request.

## 4.2 Codex

- **Bridge:** `rewriteResult` (`bridge/pkg/codex/providers.go:490,659-690`) learns `thread/turns/list`: cut
  `aggregatedOutput`, `changes[].diff` and MCP `result` contents. Reasoning stays whole (it is shown in full when
  opened); revisit only if Phase 0 shows it dominant. Live `item/*` notifications with big outputs get the same cut
  (the bridge relays the event stream, `handlers.go:216-240`).
- **Details:** `GET /api/codex/item-output?thread=&turn=&item=` → the bridge reads the rollout file (it already parses
  rollouts in `turnmeta.go`) and returns the item's full output / diff.
- **App:** `CodexTranscript` drops `Item.json` after parsing (keeps only what it reads later: check every
  `item.json[…]` use first) and caps history outputs like live ones.

## 4.3 OpenCode

- **Bridge:** the reverse proxy (`bridge/pkg/opencode/manager.go:555-586`) gets a `ModifyResponse` only for
  `GET /session/{id}/message` (list) and the SSE `message.part.updated` events: cut `state.output`, `state.metadata`
  big fields (`files[].patch`, outputs), and replace user `files[].data` base64 with a bridge media URL (the app
  already stores them as files, `InlineMediaStore`). Requests with `full=1` pass through unchanged.
- **Details:** OpenCode's own `GET /session/{id}/message/{messageID}` (probe P4) through the proxy with `full=1`, pick
  the part by id.
- **App:** `Part.toolInput` slimmed after the card is built (keep only the fields the card shows, Claude's
  `slimInput` model, `ClaudeTranscript.kt:1038-1042`); `toolOutput` holds the preview only.

## 4.4 DeepSeek Harness

- **Bridge** (`bridge/pkg/dsh/sessions.go`): in pages and live events, cut `tool/result` content, `meta.lines` arrays
  (read results), grep `files[].matches`, edit `diffs` beyond the counts a card shows; inline image `data` →
  media URL.
- **Details:** `GET /api/dsh/event?session=&seq=` → one event in full (through the 3.3 index).
- **App:** `DshTranscript` keeps raw event JSON only for the running turn and turns that can still change; settled
  turns keep their built messages, not their events (needs care: `toChatMessages` reads events for every pass —
  restructure so settled turns are not re-read, Phase 2.4 helps); `argsCache` only for the running turn.

## 4.5 Antigravity

- The hub path is direct (no bridge), and `PROD_UI` already leaves out some heavy data (edit diffs, viewed files,
  some pictures: `TrajectoryEngine.kt:158-163,221-227`) and fetches it with `loadFullStep` when a card opens.
- **App:** in `TrajectoryEngine`, outputs above the preview size become previews with `detailPending` (the full step is
  already fetchable through `/api/agy/step`, `AgyConversationService.kt:266-275`); `fullSteps` / `toolImageCache` are
  capped (2.5).

## 4.6 Rollout per agent

One agent at a time (same order as Phase 3). For each: bridge change + unit test (preview cut on fixtures, `full=1`
unchanged), app change, phone check that every tool card looks the same closed and the same when opened as before.

## Done when

- For each agent's test chat: page bytes and heap after open recorded before/after (expect a large drop for
  agent-heavy chats).
- Every tool type's card checked closed and opened (list in [11-testing.md](11-testing.md#tool-cards)).
- Copy output, export, Jarvis read chat and a Teams member result give the full text.
