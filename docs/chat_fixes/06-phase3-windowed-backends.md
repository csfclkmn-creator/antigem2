# 06 · Phase 3: windowed backends

**Goal:** every backend opens a chat with its newest page only, shows it at once, loads older pages when the screen
asks (`loadOlder`), drops old pages when told (`trimBefore`), and keeps a small kept tail of recently left chats. Open
time and memory stop depending on the chat's size.

**Risk:** **high.** It touches every backend and everything that reads `messages`. Do one agent at a time, in the order
below, each phone-tested with the regression checklist ([11-testing.md](11-testing.md#regression-checklist)) before the
next.

Order (easiest and most used first): 3.0 contract → 3.1 OpenCode → 3.2 Codex → 3.3 DeepSeek Harness → 3.4 Claude Code
→ 3.5 Antigravity → 3.6 Local → 3.7 kept tails → 3.8 trim → 3.9 consumers.

---

## 3.0 Contract

- Add `HistoryState`, `history`, `loadOlder`, `trimBefore`, `loadAllMessages` to `AgentChatBackend`
  ([02-design.md § 4](02-design.md#4-the-backend-contract)), with defaults (everything loaded). Nothing changes until a
  backend overrides them.
- `ChatViewModel.history = byAgent(…)` like `messages` (`ChatViewModel.kt:1187`).
- The screen's `FeedWindowLoader` (Phase 1) calls `loadOlder()` when the row window reached the first loaded message and
  `history.hasOlder`; shows `older_loader`'s spinner / error from `history`.
- Do **3.9 (consumers)** for the places that matter before the first backend returns a real window.

## 3.1 OpenCode

**Today:** up to 10 pages of 200 + 4 calls, one after another, then one emit
([01-findings.md](01-findings.md#opencode-appdataagentopencode-bridgepkgopencode)).

**Change** (`OpenCodeChatBackend.kt:592-682`, `OpenCodeTranscript.kt`):
1. Open: `GET /session/{id}/message?limit=OPEN_LIMIT&order=desc` (OPEN_LIMIT ≈ 30–40, rounded so the page starts at a
   `user` message: if the oldest item of the page is not a `user` message, drop items up to the first `user` one and
   remember the cursor of that point — or ask a few more; decided with probe P4).
2. `transcript.loadHistory(page)` and **emit at once**; `isLoadingConversation = false`.
3. Then, in parallel: `/session/active`, `/session/{id}`, permissions, forms — each applied when it arrives.
4. `loadOlder()`: next page with the saved `cursor` (`limit` ≈ 40, same prompt rounding), `transcript.loadOlder(items)`
   adds the messages at the front of the map (a new `LinkedHashMap` with the older ones first, existing `Msg` objects
   unchanged), emit.
5. `hasOlder` = the response has a `cursor.next`. Replaces `olderNotLoaded` and the 10-page / 2000-item limit (the whole
   chat is now reachable by scrolling).
6. `trimBefore(id)`: remove `Msg`s before that user message; remember the cursor for "older than the new first message"
   (re-request with the first remaining message as the boundary; if OpenCode's cursor cannot be built from an id, keep
   the cursor of each loaded page in a small list so a trimmed page can be re-fetched).
7. Regenerate / edit (`:1159,:1172`) reload only the newest page, not 10.

**Risk.** The cursor format is OpenCode's; it must not be invented — only reuse cursors OpenCode returned (step 6).
Live events for a message outside the window (`message.part.updated` for a trimmed message) must be ignored, not
create a half message.

## 3.2 Codex

**Today:** `thread/read` + 4 pages of 30 turns + `turns-meta` + queue, one after another, then one emit.

**Change** (`CodexChatBackend.kt:746-840`, `CodexTranscript.kt`):
1. Open: `thread/read`, then **one** `thread/turns/list {limit: OPEN_TURNS ≈ 8–10, itemsView, sortDirection: "desc"}`;
   load and **emit at once**. (`itemsView` per probe P3.)
2. Then in parallel: `turns-meta`, `thread/queue/list`.
3. `loadOlder()`: `thread/turns/list` with the saved `nextCursor` (≈ 10 turns), add the turns at the front.
4. `hasOlder` = `nextCursor` present (replaces `olderNotLoaded` and the 4-page limit).
5. `trimBefore`: drop turns before that turn; keep the list of page cursors so trimmed pages can be loaded again.
6. `turns-meta` covers all turns (`bridge/pkg/codex/turnmeta.go:135-163`): fine for now; if Phase 0 shows it big for
   huge chats, add `?from_turn=` later.

**Risk.** A turn split across pages cannot happen (Codex pages by turn). Shadows (2.2) must hold only the running turn.

## 3.3 DeepSeek Harness

**Today:** already a 40-turn tail + `before_seq`; but the bridge decompresses the whole log per page, and pages have no
byte cap.

**Change, bridge** (`bridge/pkg/dsh/sessions.go:427-526`, `handlers.go:478-502`):
1. A per-session index kept in memory (LRU of 2–3 sessions): for the decoded log, the byte position of each
   `turn/start` and the seq numbers. Valid while the file's size and mtime match; when the file only grew, continue
   decoding from the last position if the log format allows it (probe P5: one zstd frame per append → yes; a single
   stream → keep the decoder's state or re-decode, but only once per change, not once per page).
2. `tail` / `before_seq` pages read from the index, not the whole log.
3. A `max_bytes` parameter (default ≈ 400 KB): fewer turns when they are big (always at least one whole turn).
4. Drop the events the app never shows (`working-directory`, `compact-checkpoint`) from pages, like the live filter.

**Change, app** (`DshChatBackend.kt:693-737`):
1. Open with the tail (turns ≈ 15 + `max_bytes`), emit at once; start the dsh process later (2.4).
2. `loadOlder()` = today's `loadOlderHistory` (`:713-737`), plus recomputing what the early return skips today
   (`turnOpen`, local prompt confirmation) when needed.
3. `trimBefore`: remove events before the boundary seq from `events` / `argsCache` / built messages; `firstSeq` moves.
4. The chip `DshEarlierTurnsChip` (`app/…/ui/dsh/DshChatUi.kt:724-753`, placed at `ChatScreen:3118`) is removed: the
   shared prefetch replaces it.

**Risk.** The bridge index must never return a page that starts in the middle of a turn. Test: pages of a 2 000-turn
log concatenated equal the whole transcript.

## 3.4 Claude Code

**Today:** the whole main chain in one response; no paging on the bridge.

**Change, bridge** (`bridge/pkg/claude/handlers.go:168-201`, `transcripts.go:347-472`):
1. `GET /api/claude/sessions/{id}/history?media=refs&tail_turns=N&max_bytes=M` → the last N turns of the main chain
   (a turn starts at a **real prompt** line: `type: "user"` whose content is not only `tool_result` blocks; meta /
   command-output user lines follow the same rule the Kotlin converter uses to show a prompt — copy that rule, do not
   invent one).
2. `…&before=<uuid>` → the N turns before that line.
3. Response gets `has_more` and `first_uuid`. `planHistory` already walks the chain with line offsets, so slicing is
   cheap; cache the plan per (file, size, mtime) so `before` pages don't re-scan.
4. Compaction: the chain walk follows `logicalParentUuid` across the compact boundary (`transcripts.go:387-392`); a
   page that reaches a compact boundary includes the summary line as the first item of the next older page boundary.
5. No `tail_turns` → old behaviour (export / Jarvis `full=1` unchanged).

**Change, app** (`ClaudeChatBackend.kt:1284-1391`, `ClaudeTranscript.kt:281-313`):
1. Open with `tail_turns ≈ 10` + `max_bytes`; emit after `finishHistory()`.
2. `loadOlder()`: `before = first loaded uuid`; `ClaudeTranscript.applyOlderHistory(entries)` builds those turns into a
   separate list, then puts them in front of `turns`; `seenUuids` / `tools` get the new entries. Tool uses and their
   results are in the same turn, so a page never has a result without its call.
3. Live chat: unchanged (history up to `HistoryOffset` + WebSocket replay). If Phase 0 shows the replay is a big part of
   opening a live chat, a follow-up step: the bridge sends `since=` only from the first line after the history tail,
   and squashes `stream_event` deltas of messages that already have their final `assistant` line.
4. `trimBefore`: drop turns before that prompt, and drop their uuids from `seenUuids` and their entries from `tools`
   too: when the page loads again by `before`, its lines must not be skipped as "already seen". `seenUuids` holds only
   the uuids of loaded turns.

**Risk.** The prompt rule (step 1) is the classic place for a subtle bug: a Claude `user` line can be a prompt, a tool
result, a slash command echo, a meta line or a compact summary. Test with the Phase 0 Claude chat: the turns from pages
concatenated equal the turns from a full load (unit test on the bridge with the JSONL fixture + one on the Kotlin side).

## 3.5 Antigravity

Depends on probes P1 / P2 ([03-phase0-measure.md](03-phase0-measure.md#04-probes-feasibility-decide-phase-3-details)).

**Plan A — the hub honours `initial_steps_page_bounds`:**
1. Open the stream with `initial_steps_page_bounds = Slice(start, stepCount)` where `start` = `stepCount − OPEN_STEPS`
   (≈ 150), rounded down to a user-input step after the first frame tells where turns start (if the slice starts mid
   turn, the first partial turn is dropped from display and loaded with the next older page).
2. `TrajectoryEngine.ingestInitialFullSync` accepts a first frame that does not start at step 0 (today any frame whose
   indices start at 0 is treated as a full sync, `TrajectoryEngine.kt:441,450-451` — the rule becomes "the first frame
   of this stream").
3. Older pages: a new bridge endpoint `GET /api/agy/steps?cascade=&from=&to=&verbosity=PROD_UI` that extends
   `bridge/pkg/handlers/agy_step.go`: it already streams `GetCascadeTrajectorySteps(step_offset)` and skips steps
   without holding them; it stops reading after `to`. The app converts the steps with the engine's direct ingest
   (`ingestStepsDirect`) into turns placed before the loaded ones.
4. `disable_rehydration` if P2 says it is safe; the watchdog / reconnect paths reopen the stream with the same page
   bounds instead of the full history.
5. Checkpoints (`AgyChatBackend.kt:313-320,1447`): fetch through `/api/agy/step?cascade=&index=` (reads one step, skips
   the rest) instead of the hub's offset-to-end read; only for checkpoints inside the window (bug B5).

**Plan B — the hub ignores page bounds:** the first frame stays whole (the decode peak stays), but
`ingestInitialFullSync` converts only the newest `OPEN_STEPS` turns and **drops the raw steps of the rest** at once;
older pages come from `/api/agy/steps` as in A.3. Memory after open is bounded; open time improves (less conversion),
the download does not.

**Plan C (only if A fails and B is not enough):** the bridge proxies the stream, cuts the first frame to the tail and
forwards live frames. This puts the bridge into Antigravity's live path (today the phone talks to the hub directly) —
bigger change, separate decision.

**Risk.** Antigravity's engine has many paths that patch earlier turns (`updateEarlierTurnStep`, task results, full
steps, checkpoint details). Each must handle "that turn is not loaded" (ignore; correct when loaded). Test with a chat
that has subagents, background tasks, compactions and pictures.

## 3.6 On-device (Local)

The chat file is local and text only: no paging. Phase 1's row window covers parsing; Phase 2.6 covers per-update
cost. `history` stays at the default. Revisit only if Phase 0 shows very large local chats.

## 3.7 Kept tails (instant re-open)

- In each backend: when a chat is left (`selectConversation` of another chat, `detach`), keep its newest page's
  messages in an LRU of `KEPT_TAILS` (shared helper `KeptTails<ChatMessage>` in `app/…/data/agent/`).
- `selectConversation(id)`: if a kept tail exists, emit it at once (no `emptyList()`, loading flag stays true for the
  status only), then load the newest page and merge: same id + equal content → keep the kept object.
- `ChatFeedCache` keeps the parsed rows of kept tails within its budget, so re-open = rows in the same frame.
- Removed on chat delete; cleared in `onTrimMemory` before anything of the open chat.

**Risk.** A kept tail of a chat changed elsewhere (another device, rewind) shows old content for the moment the page
takes. The merge must also **remove** messages the fresh page no longer has (rewind / edit).

## 3.8 Trim

- The screen decides (it knows the scroll position): every few seconds while at the bottom and not dragging, if the
  window has more than `WINDOW_CAP` messages → choose the prompt that keeps `WINDOW_TRIM_TO`, move `rowTopId` there,
  call `backend.trimBefore(promptId)`.
- The backend refuses when anything at or before the cut is pending (approval, question, running tool, streaming).
- Trimmed pages come back through `loadOlder` when scrolled to.

## 3.9 Consumers of `messages` that expect the whole chat

Each one is changed when the first backend returns a real window (3.1). Found with
`grep -rn "messages\.value"` (2026-12-07):

| Where | Today | Change |
|---|---|---|
| `ChatViewModel.kt:749`, `:871` (`hasEarlier` = any user message) | a window may have no prompt only if it is empty — but kept tails / trims change it | `hasEarlier = messages.isNotEmpty() \|\| history.hasOlder` (a chat with anything has an earlier prompt) — check `AgentMemory.wants` / `GlobalContext.wrap` meaning first |
| `ChatViewModel.kt:887` (`restartIfFirst`: is this the chat's first prompt?) | first prompt of the list | only when `!history.hasOlder` (the window starts at the chat's start); otherwise it is not the first |
| `ChatViewModel.kt:222` (`isFreshChat`) | empty list | unchanged (a window of an existing chat is never empty) |
| `JarvisMcp.kt:1258` (`get_chat` → `message_count`) | size of the list | `history.total ?: size` (+ "more" flag) |
| `JarvisMcp.kt:1271`, `JarvisController.readChat` (`:1958`), `MemorySync.messagesOf` (`MemorySync.kt:118`) | the open chat's list | `loadAllMessages(id)` when `history.hasOlder`, else the list |
| `JarvisController.kt:486-489,525-531,604,1402-1405,2282`; `JarvisTasks.kt:412,571-613`; `JarvisDriver.kt:171-176` | Jarvis' own backends' lists (tasks it started) | fine for "last reply" / "find this call" (the newest part is always loaded); check each for "whole chat" use |
| `data/teams/engine/EngineSessions.kt:62-102`, `data/teams/TeamTurns.kt:268`, `ui/teams/TeamChatMenu.kt:75,90` | member sessions' lists | same check: newest-part uses are fine; "whole history" uses → `loadAllMessages` |
| `ui/chat/AgyChatControls.kt:276` | non-empty check | unchanged |
| Export / share / copy chat | (find the call sites: `grep -rn "export\|share" app/…/ui/chat`) | `loadAllMessages` |
| Checkpoints lookup (`ChatViewModel.kt:1201-1245`) | user messages of the list | fine: checkpoints of loaded prompts; loaded pages add theirs |

## Done when

Per agent, on the phone with its Phase 0 big chat:
- tap → first rows ≤ 300 ms (G1), `CHAT_PERF` recorded;
- scroll to the very top loads every page, with no jump and no spinner in normal scrolling; content equals the old
  full load (spot-check 3 places);
- streaming at the bottom for 30 min: heap flat (G3), the window trims;
- regression checklist passes (edit, rewind, fork, retry, approval, question, compaction, subagent, Jarvis read chat,
  export).
