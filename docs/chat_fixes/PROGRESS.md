# Chat open speed and memory: progress

Where the work stands, measured numbers, and what changed from the plan. Newest first inside each section. Read this
first when picking the work up.

| Phase | State |
|---|---|
| 0 · Measure + probes | in progress: 0.1, 0.3, baseline open times + memory done; P3, P4, P5, P7 answered; left: soak, heap dump, P1, P2, P6 |
| 1 · Shared screen code | done in code 2026-12-07 (1.1–1.6, 1.7 partly); not phone-tested; 1.9 `dexdump` count still to take |
| 2 · Per-update costs | main items done in code 2026-12-07; not phone-tested |
| 3 · Windowed backends | done in code 2026-12-07 for all 5 agents (open on newest part, load older, trim; 3.7 kept tails with Phase 5); not phone-tested |
| 4 · Previews + details | done in code 2026-12-07 for all 5 agents (compiled); not phone-tested |
| 5 · Cold-start cache (optional) | done in code 2026-12-07 (user: do it), together with 3.7; compiled; not phone-tested |

## Decisions (see 00-README.md § Decisions)

| # | Decision | Answer | Date |
|---|---|---|---|
| D1 | where conversion runs | — | — |
| D2 | probe the Antigravity hub on the phone | yes (debug-only switch, off by default) | 2026-12-07 |
| D3 | existing bugs: fold in or separate | — | — |
| D4 | "go to first message" | — | — |
| D5 | sizes | — | — |

## Test chats (Phase 0.3)

The dev app had no chats of any agent (2026-12-07), so the test chats were built on the phone by the agents' own
CLIs (Claude, Codex, OpenCode), through the bridge (dsh, as the app does) and by typing into the app over adb
(Antigravity: the standalone `agy` CLI needs its own login). Same 20 prompts for all (`/tmp/phonescripts/prompts.txt`
on the Mac: each reads 7 of the 135 files one tool call at a time, then summarises). Below the 800-message target
(these are 200–330 messages, 0.9–3 MB); a second round of 20 turns can double them if the numbers need it.

| Agent | Chat id | Messages | History bytes | Notes |
|---|---|---|---|---|
| OpenCode | `ses_db0438f27ffepTywwpg36cM2k3` | 197 (20 user, 156 assistant, 20 idle, 1 compaction) | 888 KB (all pages, v2 API) | built 2026-12-07 with `opencode run -s` on the phone, model `opencode/big-pickle`, 20 turns × 7 file reads in `projects/perftest` (copy of npm's `lib`, 135 files); auto-compaction happened |
| Claude Code | `c64617b9-198d-43a7-862a-03e83846c6bd` | 331 history entries (≈140 `Read` calls) | JSONL 3.1 MB; `/history` answer 1.8 MB (737 ms over adb forward) | `claude -p --model sonnet --resume`, same 20 turns |
| Codex | `01a24fbc-7086-7142-8297-9d9b24f70e05` | 20 turns, 195 items (`commandExecution` reads) | `turns/list` full: 750 KB (560 ms); summary: 56 KB (50 ms) | `codex exec` / `exec resume`, same 20 turns; lists only with `sourceKinds` incl. `exec` |
| DeepSeek Harness | | | | |
| Antigravity | | | | |
| On-device | | | | |

## Measurements

### Open time (tap → first frame with rows, ms)

| Agent | Before (Phase 0): cold / re-open | After 1 | After 2 | After 3 | After 4 | Re-open after 3 |
|---|---|---|---|---|---|---|
| OpenCode | 2027 / 1127 | | | | | |
| Claude Code | 1811 / 927 | | | | | |
| Codex | 1176 / 674 | | | | | |
| DeepSeek Harness | 1580 / 836 | | | | | |
| Antigravity | 1503 / 791 | | | | | |
| On-device | not measured (no long local chat) | | | | | |

Per stage (Phase 0): fetch / decode / convert / rows / first frame — fill per agent below.

**First numbers, 2026-12-07 ~15:00** (debug build on the phone, app process already running, not a cold start; the
dsh test chat was being built in the background; opened by hand in the app). Times are ms since the tap.

| Agent (test chat) | Download | Decode | History applied (convert) | First emit | Rows built (parses, ms) | **First frame** | Heap at frame |
|---|---|---|---|---|---|---|---|
| Claude Code (331 entries) | 1.8 MB, fetch 50 | 475 (streamed, incl. body read) | +943 (≈410 in `applyHistory`) | +948, 41 msgs, 4 ms | +1481, 640 rows, 39 parses, 476 ms | **1629** | 32 MB |
| Codex (20 turns, `full`) | 750 KB, fetch 373 (+ `thread/read` 84 first) | 48 | +572 | +609, 40 msgs, 17 ms | +779, 486 rows, 39 parses, 136 ms | **888** | 33 MB |
| OpenCode (197 msgs) | 887 KB, fetch 271 | 45 | **+2201** (≈1 360 ms in `loadHistory` after the last call) | +2233, 42 msgs, 31 ms | +2643, 527 rows, 40 parses, 364 ms | **2775** | 35 MB |
| Antigravity (a 2-step chat, not the test chat) | first hub frame 22.6 KB at +149 | (in gRPC) | +150 | +150, 2 msgs | +184, 4 rows | **291** | 22 MB |

Seen in these:
- OpenCode spends 1.36 s in `OpenCodeTranscript.loadHistory` for 197 messages, more than all its network calls
  together, and makes 8 calls one after another before it (`message` ×2, `session/active`, `session/{id}`, `command`,
  `skill` 215 KB, `permission` 387 ms, `form`): ≈ 850 ms of serial calls the first rows don't need.
- Claude: `applyHistory` ≈ 410 ms for 331 entries; rows 476 ms (39 parses) — the screen parses every message before
  the first row (Phase 1.1 / 1.3 target).
- Rows for 40 messages take 136–476 ms; the parse is the biggest single screen-side cost.
- Codex also fetches `skills/list` (35 KB, 579 ms) during the open, in parallel.

### Memory (Java heap, MB)

Cells: Java heap / native heap / total PSS in MB (`dumpsys meminfo <pid>`; on this phone `dumpsys meminfo <package>`
prints only the system summary). Cold app 25 s after start; then the test chat opened; then (after a re-open) two
passes of 60 flings up and 60 down (whether a pass reached the very top was not checked).

| Agent | Empty app | After open | After 2 scroll passes | Soak start → end (30 min) | Top retainers |
|---|---|---|---|---|---|
| OpenCode | 17 / 39 / 283 | 20 / 38 / 309 | 25 / 33 / 307 | not run yet | not taken yet |
| Claude Code | 19 / 38 / 282 | 33 / 73 / 339 | 23 / 31 / 306 | not run yet | not taken yet |
| Codex | 17 / 39 / 281 | 25 / 50 / 310 | 25 / 30 / 306 | not run yet | not taken yet |
| DeepSeek Harness | 17 / 39 / 284 | 37 / 39 / 329 | 33 / 33 / 315 | not run yet | not taken yet |
| Antigravity | 17 / 39 / 285 | 26 / 52 / 318 | 25 / 31 / 309 | not run yet | not taken yet |
| On-device | — | — | — | — | — |

### Cold open, per stage (2026-12-07 ~15:40, `phase0/m_<agent>.json`)

Debug build on the phone; app force-stopped and started 25 s before the tap, nothing else running; opened from the
drawer by `phase0/measure.py`. ms since the tap. Re-open = another chat, then this one again (same process).

| Agent | Download (size, fetch + decode) | History applied | Emit (msgs, convert) | Rows built (rows, parses, build) | First frame | Re-open: frame (download done / rows) |
|---|---|---|---|---|---|---|
| Claude Code | 1.8 MB, 41 + 592 (streamed) | +1059 (≈ 416 in `applyHistory`) | +1069, 41, 9 ms | +1512, 640, 33, 288 ms | **1811** | **927** (+333 / parses 0, 26 ms) |
| Codex | 750 KB `turns/list` full, 254 + 111 (after `thread/read` 55; `skills/list` 35 KB alongside) | +500 | +549, 40, 24 ms | +874, 486, 38, 253 ms | **1176** | **674** (+308 / 0, 25 ms) |
| OpenCode | 887 KB, 184 + 174; then 7 more calls one after another (`/skill` 215 KB, 324 ms) | **+1407** (≈ 520 in `loadHistory` after the last call) | +1439, 42, 31 ms | +1765, 527, 40, 257 ms | **2027** | **1127** (+292 / 0, 16 ms) |
| DeepSeek Harness | **2.17 MB** (`tail=40` > 20 turns: the whole chat), 142 + 470 | +635 | +860, 40, **207 ms** | +1326, 701, 40, 372 ms | **1580** | **836** (+437 / 0, 19 ms) |
| Antigravity | first hub frame **535 KB, all 310 steps**, at +777 | +817 | +822, 40, 5 ms | +1234, 615, 39, 315 ms | **1503** | **791** (+454 / 0, 16 ms) |

What the numbers say:
- Every test chat is only **40–42 messages** (20 prompts + 20 replies; each reply holds its turn's tool calls) and
  486–701 rows: the cost is the size of each message (tool output), not the number of messages.
- **Every open downloads and converts the whole chat, also a re-open in the same process.** dsh loads all 2.2 MB because
  `TAIL_TURNS` (40) is more than the chat's 20 turns.
- Cold opens 1.2–2.0 s: rows (parse) 250–370 ms, and **200–300 ms from rows built to the drawn frame** (composing and
  drawing the first screen; also ~200 ms on re-open with nothing to parse). G1 (≤ 300 ms) is missed by 4–7×.
- Re-opens skip the parse (`parses=0`, rows in ~20 ms) but still take 0.7–1.1 s: download and convert again.
- Converting: OpenCode `loadHistory` ≈ 520 ms (1.36 s in the earlier, busier run), Claude `applyHistory` ≈ 416 ms, dsh
  `toChatMessages` 207 ms (103 on re-open), Codex and Antigravity < 30 ms.
- OpenCode makes 8 calls before its first rows; only the first is needed for them. `/skill` (215 KB) alone is 324 ms.
- Memory after open: Java heap +3 to +20 MB, native +0 to +35 MB over the empty app; after two scroll passes 23–33 MB
  Java. No growth in this short run; growth over hours is what the soak (0.2 step 4) checks.
- Scripts and raw results: `docs/chat_fixes/phase0/` (generators, prompts, `measure.py`, `m_*.json`).

### Probes (Phase 0.4)

| # | Result |
|---|---|
| P1 Antigravity page bounds | **Honoured** (2026-12-07, phone, test chat with 310 steps). With `agy_tail=100` the stream asked `Slice(210, 310)`; the first frame held exactly steps 210–309 (`total_length` 310, `page_bounds` 210..310), 371 KB instead of 535 KB for all 310, at +309 ms instead of +454 / +777; first frame on screen at 557 ms (13 messages). The engine took a first frame that does not start at 0 without error and the chat showed the newest replies normally. The frame is still 69 % of the full one for 32 % of the steps: either the newest steps are the biggest or other parts (generator metadata: `initial_generator_metadatas_page_bounds` was not set) still come whole; check in Phase 3. → Plan A for 3.5. |
| P2 Antigravity disable_rehydration | Baseline only (2026-12-07): during a normal 44 s turn (3 file reads, 2–3 frames/s) no frame re-sent the history from step 0, without the flag. So full re-sends come only from the app's own reconnect / watchdog paths (`rehydrateRequested`), not from the hub during a run. Whether `disable_rehydration` keeps updates after a dropped connection is still open (needs a connection cut mid-turn); Phase 3 can avoid the question by reopening a dropped stream with the same page bounds. |
| P3 Codex itemsView | Codex 0.168 schema (`codex app-server generate-json-schema`, offline): `itemsView` = `notLoaded` (items empty) / `summary` ("only a display summary for this turn"; **the default** when omitted) / `full`. Also `thread/items/list {threadId, turnId?, cursor?, limit?, sortDirection?, deferOutput?}` → `{data: [{item, turnId, startedAtMs, completedAtMs}], nextCursor, backwardsCursor}`; its cursor can be an item anchor inside a turn, so one item can be fetched on its own (Phase 4 details). `deferOutput` ("choose which saved outputs to fetch separately by item id") has an empty schema object: experimental, not usable yet. On the phone (2026-12-07, Codex 0.174, 20-turn test chat): `summary` keeps only each turn's `userMessage` and final `agentMessage` (40 items, 56 KB, 50 ms) vs `full` (195 items incl. every `commandExecution` with its output, 750 KB, 560 ms). → the newest page can come as `summary` for instant rows, `full` for the turns on screen, and tool outputs on demand. |
| P4 OpenCode small page + single message | 2026-12-07, OpenCode v2.4.5 on the phone (test chat, ~11 turns in, already one compaction): `GET /session/{id}/message?limit=30&order=desc` → `{data: [30 newest], cursor: {previous, next}}`, 111 KB in 155 ms; the `next` cursor gives the next 30 older ones (148 KB, 102 ms, no overlap). `GET /session/{id}/message/{messageID}` → `{data: <one message>}` (works: Phase 4 details per message). `limit=200` page: 540 KB in 213 ms. **The v2 API returns flat messages** (`{id, time, type: user/assistant/compaction/idle, agent, model, content, finish, cost, tokens}`; no `info` / `parts`): a page boundary can fall inside a turn, so the app rounds each page to the user message before it (fetch until a `user` is reached). A compaction is its own message type (`summary` inside). |
| P5 dsh log framing | `@deepseek-ai/dsh-session-persistence-jsonl` 0.2.2-rc.5 README + `src/zstd.ts`: one checksummed zstd frame with only the header line, then **one independent frame per durable append batch** (one event per row). Append-only, committed events never rewritten; a torn final frame is truncated and its complete records rewritten before the next append; a format migration writes a new `session.vN+1` file next to the old one. → the bridge can keep a per-log index (frame offset → seq range, turn starts) and decode only from the frame of the wanted turn; rebuild the index when the file shrinks or a newer generation appears. Today `ReadTranscript` (`bridge/pkg/dsh/sessions.go:427`) decodes the whole log and copies every event for every `tail` request. |
| P6 Claude buffer gap (bug B1) | |
| P7 gzip | 2026-12-07, phone bridge (`ai.antidev`): no answer is compressed (`/api/claude/sessions`, `/api/dsh/*`, OpenCode through `/api/opencode/x/…`: `Content-Length`, no `Content-Encoding`, even with `Accept-Encoding: gzip`). OkHttp asks for gzip by default and unzips transparently, so a gzip handler in the bridge (for JSON answers above ~8 KB, only when the client is not on loopback) needs no app change. Worth it only for remote bridges (Connect to PC / a server); on the phone's own loopback it would cost CPU for nothing. |

### Other numbers

| What | Value |
|---|---|
| Parser benchmark, old vs new (Phase 1.1) | |
| `dexdump` `ins` of ChatScreen content lambda (Phase 1.9) | |

## Steps

### Phase 0
- [x] 0.1 `CHAT_PERF` timing logs (written 2026-12-07; not compiled yet)
- [ ] 0.2 memory baseline + soak + heap dump (baseline done 2026-12-07; soak and heap dump still to do)
- [x] 0.3 test chats recorded (5 agents; On-device skipped: no long local chat)
- [ ] 0.4 probes P1–P7

### Phase 1
- [ ] 1.1 parser (+ parity test)
- [ ] 1.2 dividers
- [ ] 1.3 row window
- [ ] 1.4 top row, divider rule, anchor
- [ ] 1.5 no skeleton gate
- [ ] 1.6 scroll memory by key
- [ ] 1.7 parsed-row budget, prewarm
- [ ] 1.8 prompt navigator / jump buttons
- [ ] 1.9 capture count checked

### Phase 2
- [ ] 2.1 Claude Code
- [ ] 2.2 Codex
- [ ] 2.3 OpenCode
- [ ] 2.4 DeepSeek Harness
- [ ] 2.5 Antigravity
- [ ] 2.6 On-device
- [ ] 2.7 screen side (StepGroups off main, identity-miss log)

### Phase 3
- [ ] 3.0 contract
- [ ] 3.9 consumers (before the first real window)
- [ ] 3.1 OpenCode
- [ ] 3.2 Codex
- [ ] 3.3 DeepSeek Harness (bridge index + app)
- [ ] 3.4 Claude Code (bridge paging + app)
- [ ] 3.5 Antigravity (plan A / B / C after P1–P2)
- [ ] 3.6 On-device (nothing unless Phase 0 says so)
- [ ] 3.7 kept tails
- [ ] 3.8 trim

### Phase 4
- [ ] 4.0 shared (preview format, `fullSize`, card, details cache)
- [ ] 4.1 Claude Code
- [ ] 4.2 Codex
- [ ] 4.3 OpenCode
- [ ] 4.4 DeepSeek Harness
- [ ] 4.5 Antigravity

### Phase 5 (optional)
- [ ] decided
- [ ] disk tails

## Changes to the plan

### Where to continue (state at the end of 2026-12-07)

**Option 2 (done, compiled):** Codex and OpenCode also load by size: newest whole turns up to ~400 K chars
(`PAGE_CHARS`), asked in growing steps (Codex 3, 6, 12… turns; OpenCode 20, 40, 80… messages); `loadOlder` +400 K;
the Codex refresh after a reply asks 3 turns. Clients got `rpcSized` / `getSized`.

**Phase 4 (previews of big tool outputs, full text when a card is opened):**
- Shared bridge package `agy_ide_bridge/pkg/preview`: `Text` (first 4 KB + last 1 KB with "⋯ N KB more ⋯", never
  inside a UTF-8 character), `Cut` (long strings in a JSON value, with skipped keys), `CutArray` (first 150 + last 20
  entries with a marker), `FullSizeKey` = `antigem_full_size`.
- App: `AgentChatBackend.requestToolDetail(toolCall)`; `ChatViewModel` init sets `ToolDetailRequests.handler` to the
  open chat's backend (Antigravity's own handler moved there: `AgyChatBackend.requestToolDetail` = `loadFullStep`).
  Each backend has `toolPreviews` (constructor, default false); only `ChatViewModel`'s backends pass true, so Jarvis,
  Teams, export and memory sync keep full outputs. A card opened while `detailPending` asks once; the backend puts the
  full result into its transcript and emits.
- **Claude — done, compiled, Go tests pass.** Bridge `history_preview.go`: `/history?…&preview=1` cuts tool_result
  content and `toolUseResult` strings (skips `structuredPatch`, `type`, picture `source`), adds the size;
  `GET /sessions/{id}/tool-result?tool_use_id=X` returns that line whole. App: `ClaudeTranscript.applyFullResult`
  re-applies the line (keeps `lastEventUuid` / skill marker); `ToolState.detailPending`.
- **Codex — done, compiled, Go test passes.** Bridge `turns_preview.go`: `/rpc?preview=1` cuts tool items of
  `thread/turns/list` (commandExecution, fileChange, mcpToolCall, dynamicToolCall; never replies, reasoning, prompts,
  command, paths). App: previews only on full loads (not the refresh after a reply); detail = Codex's own
  `thread/items/list` for the item's turn → `CodexTranscript.applyFullItem`.
- **OpenCode — done, compiled, Go test passes.** Bridge `messages_preview.go`: the proxy, for `GET /session/{id}/message`
  with `antigem_preview=1` (removed before OpenCode sees it), cuts tool parts. App: detail = OpenCode's
  `GET /session/{id}/message/{messageID}` → `OpenCodeTranscript.applyFullMessage`.
- **DeepSeek Harness — done, compiled (2026-12-07), Go test passes.** Bridge `transcript_preview.go`:
  `/transcript?…&preview=1` cuts `tool/result` events (content texts, edit texts; `meta.lines`, `meta.paths`, grep
  `matches` arrays keep first 150 + last 20); `GET /api/dsh/event?session=&seq=` returns one event whole. App:
  `DshBridgeClient.event`, `previews` flag on `transcript()`, `DshTranscript.resultSeqOf` / `replaceEvent`,
  `ToolResult.preview` → `detailPending`, `DshChatBackend.requestToolDetail`.
- **Antigravity — done, compiled (2026-12-07).** No bridge part (the hub stream goes to the app directly), so the cut is
  in the app: `TrajectoryEngine(toolPreviews)`; only `AgyChatBackend` of `ChatViewModel` passes true (export, share,
  Jarvis, Teams, memory sync build their own `TrajectoryEngine()` and keep whole outputs). A finished step (done /
  error / cancelled / interrupted) whose card output is longer than 6 K chars shows its first 4 K + last 1 K chars with
  the line `⋯ 120.3 KB more ⋯` (new text `L.chat.trajectoryEngine.outputCutMore`), `detailPending` = true and its
  key in `slimStepKeys`, so opening the card reads the step whole through the existing `loadFullStep` /
  `applyFullStep` (the full copy is never cut again). Never cut: running steps, pictures (`data:` / `file://` output),
  question cards; a read file with line numbers keeps only its start (numbers stay right). PROD_UI steps without their
  detail (edits, reads) also get the preview of what they show meanwhile. Full copies kept: the last 16 opened
  (`FULL_STEPS_KEPT`, oldest dropped first; trim / leaving the chat resets them anyway). `toolImageCache` holds its
  step weakly (it kept every step with pictures alive, picture bytes and outputs included).
- Checked: the readers that take the open chat's on-screen messages (Jarvis get / read chat, `JarvisController.readChat`
  callers, `JarvisDriver`, memory sync) never use a card's output (texts, tool name / command / status only), so
  previews there change nothing. The Antigravity "terminated command" feedback (`proceedAfterTermination`) now sends
  a cancelled command's preview, not its whole output, when that output is longer than 6 K chars.

**1.5, 1.6, 3.7 + Phase 5 (2026-12-07, user: "do all first, test at the end"; compiled, not phone-tested):**
- **1.5:** the gate itself was already cheap (`allParsed` / the skeleton only look at the row window since 1.3), so
  only the delay is new: `ConversationLoadingSkeleton(appearAfterMs = 150)` draws an empty area for 150 ms first, so
  rows that come within that never flash the skeleton. In the skeleton composable (no new local in ChatScreen's lambda).
- **1.6:** `ConversationScrollPosition` also saves the key of the first visible row; every save site goes through
  `ConversationScrollCache.save(id, listState, atBottom)` (reads the key from `layoutInfo`). Restore
  (`ConversationScrollPosition.indexIn(rows)`): at its end before → the end; else the row with that key, same offset;
  key not among the rows → the end. The window's start was already remembered per chat (`FeedWindow.saved`).
- **3.7 + Phase 5 as one shared helper, not per backend** (changed from the plan): `ui/chat/ChatTails.kt`.
  `ChatViewModel.messages` = `ChatTails.pick(conv, agent messages, loading)`: when a chat is left, its newest part
  (from a prompt ~30 messages before the end, no reply still streaming) is kept in memory (last 6 chats) and written
  to `files/chat_tails/<agent>/<chat>.json` (last 8, ≤ 2 MB in all, ≤ 512 K chars of whole turns per file, the
  newest turn alone up to 1 M; no `rawPayload`, no base64 pictures; temp file + rename; one IO thread). Opening it
  again shows that tail at once (memory; after an app start read from disk, shown only while the agent still loads
  the chat) until the agent's first list for the chat comes; then each unchanged message is shown as the kept object
  (identity map built once by `==`), so its rows are not parsed again. A load that ends without messages (empty chat,
  error) drops the tail. On-device chats are left out. While a tail shows, `hasOlderMessages` is true (Jarvis /
  memory sync read the whole chat themselves; the screen does not ask the agent for older ones yet). A cut tail moves
  the chat's row window to its first message (`FeedWindow.remember` on leave, `FeedWindow.startAt` after a disk read,
  which also updates the window on screen if it has not chosen yet). When the agent's messages take over and the list
  was at its end, the end stays pinned for 2 s (`tailCatchUp` → `FollowTail`), so replies that came meanwhile show.
  `onTrimMemory`: UI hidden → the open chat's tail is written; background / low → memory tails dropped (disk stays).
  Chat delete → `ChatTails.forget` (memory + file). Not cleared on logout / account switch (a tail only shows for a
  chat id that is opened, i.e. in the list).
- Two follow-ups (same day): the screen asks `hasOlderToLoad` (the agent only, never while a tail shows) for its
  loader row / older loads, so a short chat shows no "loading earlier messages" row while it loads (readers keep
  `hasOlderMessages`, true while a tail shows). A prompt sent while the agent still loads the chat (its list then holds
  only that prompt, none of the tail's ids) is shown under the tail until the history comes or the load ends, instead
  of replacing it; that list is not kept as the chat's tail.
- **Phone test 2026-12-07 (user: "it opens then moves a little up and down"):** cause found with a new debug log
  (`CHAT_PERF … list +Nms first=… firstTop=… lastEnd=… end=[index:key:height …]`, every change of the list's layout
  for 6 s after an open; also `follow end`, `anchor scroll`, `tail handover … same content N, changed M | fields`). A
  long prompt's bubble learned that its text is cut (6 lines) only from `onTextLayout`, so its "Show more" toggle came a
  frame later: the prompt row grew 540 → 637 px after the first frame, everything under it moved down, then the end
  pin pulled it back up. Old behaviour (any long prompt row drawn for the first time, also while scrolling), more
  visible now that chats show earlier. Fix: `MessageBubble` places text + toggle with a `Layout` that reads the
  overflow while measuring the text (same layout pass). After it, 5 opens (Codex ×2, OpenCode, Claude, Antigravity /
  dsh): first row and its offset unchanged through the handover, end stays at the bottom.
- **Jump to top removed, anchor fixed (2026-12-07, phone-tested):** one press of the old ↑ button (or a fling to the
  top) loaded every older page one after another: `keepInPlace` anchored the row under the loader, which was the day
  divider (`divider_day_…`, a key per day, not per message); older rows of the same day put it right under the loader
  again, `anchorFor` kept waiting, the list stayed at row 0 and asked for the next page (log: 154 → 322 → 462 → 545
  rows). Fixes: the anchor is the first visible row under the loader that is not a divider (phone: a fling to the top
  now loads one Claude page and puts the prompt back at row 170); the near-top effect asks once per row count
  (`askedAtTotal`, again after `FeedWindow.ASK_AGAIN_MS` = 5 s or after leaving the top part) — a fling scrolled
  through many positions while one page loaded and asked each time (Antigravity's `restreamPage` clears its flag
  before the steps come, so it restarted its stream with +150 steps per position; the screen's own window added 40
  messages per position). User decision: no "jump to top" (paging through every page is not worth it; other chat
  apps have none). `ChatJumpButton` is now ↓ only (`Icons.Default.ArrowDownward`, neutral colour like the Claude app),
  centered above the input, shown whenever the list is not at its end; `isAtTop`, `scrollDirection` state and the
  4-second hide are gone (`L.chat.screen.jumpToTop` is unused now, left in en.json).
- **Card flash (user: rare; left for now):** after an app restart, the first chat opened may flash its reply footer
  (the input/output/cache pill). Seen once in the log for a Claude chat whose disk tail (31 messages) was bigger than
  Claude's page (13): at the handover the footer row was disposed and composed again (`footer in → out → in` around
  `follow end: scroll to 153`, rows 405 → 154), so its `animateItem` fade-in (220 ms) ran again. Its data never went
  away (`tokenUsage` set in every update). Lead for later: the tail-catch-up pin (`requestScrollToItem(rows.size)`)
  in the same pass as a big shrink of the rows; or a tail that is bigger than the agent's page (see (b) below).
- **Blank flash when a chat opens (user, slow motion: "full message, then completely blank, then it appears again";
  every Claude open, maybe other agents):** the rows came from `instantFeed` (built in composition, only when every
  message is parsed as the very same object) or from the background build. The agent's first list after the kept tail
  brought new objects (Claude: `createdAt` of replies), `allParsed` failed, the background build was not done, so for
  a few frames there were no rows: the loading view, since 1.5 an empty area. This was also the card flash (the list
  and its footers left and came back). Fix (`ChatScreen`): the rows a chat showed last (`lastFeed`, per chat) stay
  until newer ones are built, while it has messages; `instantFeed` only from the chat's own messages (right after a
  switch the list can still be the chat left). Debug line `rows kept while newer ones build` marks the case.
- **Claude messages stable between loads:** replies get `createdAt` = their first row's time (else when the reply
  started), not the moment the object was made; prompts and tool cards carry no `stepIndex` (Claude's counter starts at
  the loaded page, so every number shifted with the page size and tool cards always looked changed: rows parsed again
  after every open; the card open/closed memory used `step_N` and could move to another card, now the tool id).
- **Disk copy ≤ 160 K chars** of whole turns (was 512 K): a 31-message Claude copy took 328 ms to parse while Claude's
  own 13-message page came at +447 ms (first frame +1.1 s instead of ~0.6 s).
- **Scroll position no longer remembered (user decision):** a chat always opens at its end. `ConversationScrollCache` /
  `ConversationScrollPosition` and their nine save points are gone (the 1.6 work with them); delete now only forgets the
  row window. The chat screen is never torn down while the app runs, so within one chat (Settings, Files, Pages…)
  nothing changes; only switching chats, Back from a linked chat and a recreated activity land at the end.
- **"Loading again at the top, then it disappears" (user, rare):** every agent reloads with the size it already had
  (Claude `historyBytes`, Codex/OpenCode `charsWanted`, Antigravity `stepsWanted`; dsh only on first open), so a
  reconnect does not drop loaded pages. Likely cause, to confirm on the phone: an agent says older exists when what is
  left shows nothing (Claude lines before the first prompt, a next-page cursor to an empty page, hidden Antigravity
  steps): the loader shows at the real top, the load adds no row, the flag goes false, the loader goes.
- **Messages and "loading" in one update (fix of the blank flash, phone-tested 19 opens, 2026-12-07):** the trace
  showed the agent's "done loading" reaching the view model ~70–200 ms before its messages (two separate byAgent
  flows): `ChatTails.pick` dropped the kept tail ("load ended with nothing"), the screen showed the empty new-chat view,
  then `lastFeed` kept those empty rows. Fixes: `ChatViewModel.screenFeed` makes messages + loading in one combine
  (`messages` / `isLoadingConversation` derive from it; the screen paces the pair, `pacedMessages` on `ScreenFeed`);
  `ChatTails`: "done" without the open chat's messages still counts as loading for `GRACE_MS` (800 ms, recheck via
  `version`), the kept tail stays meanwhile; `lastFeed` never keeps an empty set. Claude handover now "same content 6".
- **Worst cases checked (2026-12-07):** Claude / Codex / dsh pages are whole turns (at least the newest), so a page
  always starts at its prompt; one huge turn loads whole (as before paging). OpenCode can start without its prompt (a
  turn > 400 K chars): replies shown, loader on top, ids are OpenCode's (stable). Antigravity pages are cut at 120 steps
  and usually start mid-reply: the reply's id comes from its prompt's step (`conv_<prompt+1>`, `conv_0` without it),
  so it changed when older steps came; phone log: anchor on `steps_block_…_0_0`, `index=-1`, list stuck at the top.
  Fixes: (1) `TrajectoryEngine.ingestInitialFullSync` leaves out a page's steps before its first prompt (`hiddenBelow`;
  later frames skip them; a page without a prompt keeps everything; histories from step 0 never cut); (2) the anchor
  (`FeedWindowState.keepInPlace` / `anchorFor`) keeps up to 8 visible message rows (no loader, no divider) on **every**
  older-rows request, not only at row 0: the phone showed `LazyList` loses its place when an older page puts > ~100
  rows above (its key lookup covers only the nearest items; 169 → 394 rows jumped from `footer_209` to `footer_65`);
  waits while the first row is at its old index under the loader, else the first row still there goes back, else it
  is dropped (never left waiting); `dropAnchor` when the list leaves the top part; (3) a kept tail over 1 M chars is
  not held in memory (`MEMORY_MAX_CHARS`; its file keeps what fits). Phone: Antigravity slow scroll (prompt row 27 →
  252, same place), fast fling to the real top (one load, put back, stops at `older=false`), Claude (window + 3 pages,
  each put back, 545 rows) and OpenCode (window + 1 page, stops at the top) all fine.
- **Phone test session with real prompts (2026-12-07, debug build, `CHAT_TRACE` on 60 s after a send):**
  1. Claude reply with a tool call (Hello): prompt, `ls -la` card, reply, token card; 17 frames, all on the list.
  2. Prompt sent right while a chat loads: not reachable over adb (each tap 0.3–0.5 s, loads 0.4 s); path checked by
     reading only. Two sends to the 319-step Antigravity chat worked (16 → 18 → 20 messages, list only).
  3. Regenerate (Claude): found a 70 ms empty list (Claude closes and reloads the chat: `messages = 0 (detach)`), old
     behaviour (a skeleton flash before). Fix: `ChatTails.pick` keeps `lastOut` (what the screen last got for the open
     chat) while the agent's list is empty during a reload (loading, or `GRACE_MS` after). After: 8 → 6 → 8, list only.
  4. Long reply (8 file reads, 19 s), leaving mid-reply and coming back: kept copy (9, without the reply still being
     written), then Claude's 10; the "done before messages" race came again and was covered; list only.
  5. Big tool card (`npm.js`, 17.4 KB, history preview after the reload): opened → "Showing 200 of 529 lines" (the
     whole file; a preview would be ~80 lines + marker).
  6. Delete: a new Claude chat ("Greeting reply") got `chat_tails/claude/73a5b348-….json` when left; deleting it
     removed the file, the others stayed. Export Markdown of it before: whole chat (hidden context included).
  7. Antigravity replies had `createdAt` = the moment the object was made (every swap "changed" them: parsed again).
     Fix: `ChatTurn.Assistant.createdAt` = the reply's first step's `metadata.created_at` (`turnTime`), used by
     `assistantMessage`. After: "same content 20, changed 0".
  Not tested: approval cards (Claude in Auto mode asked for none), the error case (would need stopping the phone's
  local server), Jarvis read chat (Jarvis off on this phone).
- **"Loading earlier messages" stuck on a Claude chat over Connect to PC (2026-12-07):** the chat had 3 turns of
  0 / 1.13 / 12.45 MB. Pages are whole turns (at least the newest), and `loadOlder` grew the budget by a fixed
  500 KB from the start (1 MB, 1.5 MB…): the 1.13 MB turn fitted only past 13.6 MB, ~27 requests away, each sending the
  12 MB turn again with nothing new; the screen then waited (no new rows). Codex (and OpenCode) grew their char target
  the same way (a newest turn bigger than the target stopped every reload after its first request). Fix: the bridge's
  paged `/history` also says `page_bytes` and `prev_turn_bytes` (opt-in fields, test added); Claude's next budget =
  page + max(500 KB, turn before) (`nextPageBytes`; old bridge: the old step); Codex / OpenCode want at least
  what the last full load brought + 400 K (`charsLoaded`). Needs the PC's bridge rebuilt (VS Code extension) for
  chats over Connect to PC.
- **Same symptom, Claude chat with a live process (2026-12-07, phone-tested):** a Claude process stays alive after its
  turn ends or Stop (`live: true, busy: false`); the chat's newest part then comes from the bridge buffer (3,660 lines)
  and the file page held 1 row. `rereadPage` returned at once while `processLive || isTurnActive` (a plain re-read
  drops the live part), so every older page was dropped silently and the loader spun forever. Fix: with a live process
  `rereadPage` sets `historyBytes` and calls `loadAndAttach(id, quiet = true)` (bigger page + live part replayed from
  the buffer, as on open; `quiet`: no loading state, which would show the kept tail; a failed read keeps the chat).
- **Older pages stop at a memory limit (2026-12-07, compiled, not phone-tested):** nothing capped scrolling up (the
  20 s trim runs only at the end of the chat); the biggest Claude chats on the PC are 43–80 MB. The chat screen asks
  the agent for an older page only while `FeedWindow.tooMuchLoaded` is false: Java heap in use ≤ half of
  `maxMemory`, and the loaded messages' text (content, thoughts, tool commands and outputs) ≤ 20 M chars. Otherwise
  the loader row shows `chat.feedWindow.tooMuchLoaded` instead of the spinner (`FeedWindowState.olderStopped`; reset
  when rows are built from loaded messages or the window shrinks). Same for all agents; checked once per page.
- The debug traces used for these hunts (`CHAT_TRACE`, `list +Nms …`, `near top`, `keepInPlace`, `anchor …`,
  `tail handover`, `ChatPerf.traceFor` / `tracing`) were removed again before the commit (2026-12-07); the Phase 0
  `CHAT_PERF` open timing stays. To trace again: log the list's `layoutInfo` per change after an open, which branch the
  chat area draws, and `ChatTails.pick` inputs/outputs (what found every bug above).
- Seen in the same logs, not fixed yet: (a) Claude messages never compare equal at the handover (`stepIndex` is
  page-relative; some `createdAt` are the load time), so Claude re-parses them after the handover (off the main thread,
  nothing visible); (b) a big disk tail can make the first frame later than without it: a Claude tail of 31 messages
  took 328 ms to parse while Claude's own 13-message page came at +447 ms → first frame +1096 ms.

**Then:** build + install the debug app (the debug build compiles the bridge from this repo) and test each agent:
open time, scroll to the top and back, streaming, opening a big tool card (full text after a moment), Copy output,
export, Jarvis read chat; re-open a chat (rows at once from the kept tail, no jump when the agent's page arrives, the
same row on screen as when left), force-stop + start + open a recent chat (tail from disk before the bridge answers),
a chat that got replies while away (end follows), delete a chat (its file in `files/chat_tails/` goes). Also take the
1.9 `dexdump` count of ChatScreen's content lambda. Unit test `NumberedLinesTest` written, not run.

### Fixes, 2026-12-07 (user: fix everything first, test at the end; no before/after comparison wanted)

All compiled with `:app:compileDebugKotlin`; bridge: `go build ./...`, `go vet`, `go test ./pkg/claude ./pkg/dsh` pass.
Nothing tested on the phone yet. Unit tests written but not run (running them was not allowed): `NumberedLinesTest`.

**Quick wins**
- dsh: bridge `ReadTranscript` takes a byte budget (`max_bytes`, newest turn always comes; test added); the app asks
  for 400 KB pages (`PAGE_BYTES`) for the open and each older page. (The 20-turn test chat was loaded whole: 2.2 MB.)
- `NumberedLines.strip` (file reads of Claude, OpenCode, Antigravity): a hand scan instead of a regex match per line,
  same result (parity test vs the old regex version in `NumberedLinesTest`).
- OpenCode: session info, permissions and forms are asked at the same time as the messages (they were 4 calls after
  them); `session/active` stays after the messages (the turn-start check needs that order).

**Phase 1 (screen)**
- 1.1 parser: the 13 per-line `Regex(...)` builds of `parseMarkdownBlocks` (and 2 more in inline text / tables) are
  top-level vals (checked: same 13 literals); placed tool ids kept in a set instead of re-scanning the blocks per marker.
- 1.2 dividers: day key by arithmetic; one cached formatter per language/skeleton/zone (locked: rows build on several threads).
- 1.3/1.4 row window (`ui/chat/FeedWindow.kt`): rows only from a prompt ~30 messages before the end; 40 more when the
  list is within 40 rows of the top; `OlderLoader` row on top while anything is above; no day divider for the first
  prompt while rows above are missing; when the loader row itself was on screen, the row under it is put back
  (`requestScrollToItem` in the same composition, like `FollowTail`). The window of each chat is remembered with its
  saved scroll index (cleared together). Prompt list: "older prompts aren't loaded" also while rows above are missing.
- 1.7 partly: parsed slots of messages above the row window are dropped; after 20 s at the end of an idle chat the
  window shrinks back to the newest part (rows dropped are far above the screen).
- The dsh "Show earlier messages" chip is gone: older pages load by themselves as the list nears the top.

**Phase 2 (per update)**
- dsh `toChatMessages`: tool results and exit codes made once per event object (it re-joined every tool output of
  the chat every 80 ms); `lastSeq` scans from the newest key.
- Antigravity: no backend prewarm per frame (always dark theme, bug B4); image prefetch looks at the newest 60
  messages only; `ingestAgentStateUpdate` no longer builds the turns (they were built twice per frame).
- OpenCode: the chat-wide tool-key set only when a question form is pending.
- Claude: `assistant` / `user` lines are shown with the 40 ms batch like stream events (turn end, permissions, status:
  at once).
- On-device: unchanged saved messages keep the same `ChatMessage` object on every 80 ms update.
- Leaving a chat frees it: Claude clears its transcript and messages on detach; Antigravity resets its engine and
  messages (under the engine lock, skipped when a chat was opened or started since).

**Phase 3 (windowed backends)** — contract in `AgentChatBackend`: `hasOlderHistory(id)`, `loadOlder()`, `trimToNewest()`.
The screen calls `loadOlder` when its row window already covers every loaded message and the list nears the top
(the loader row shows while the agent has older), and `trimToNewest` after 20 s at the end of an idle chat.
- Codex: opens with 10 turns (was up to 120); each `loadOlder` +10 (reload); the refresh after a reply asks 10 turns, not 30.
- OpenCode: opens with 60 messages, cut back to start at a prompt (was up to 2 000); `loadOlder` +60; merge after a
  reply as before.
- dsh: 400 KB pages (above); `loadOlder` = the existing older-page load; trim = a fresh transcript with the newest page.
- Antigravity: the stream asks `initial_steps_page_bounds` for the newest 120 steps (end = list's step count +
  100 000, since the list can be behind a running chat); a first frame that does not reach the chat's last step falls
  back to the whole history; `loadOlder` (+150) and trim restream with the engine reset (no empty frame in between).
- Claude: bridge `GET /history?tail_bytes=B[&before_off=O]` → newest whole turns up to B bytes (a turn starts at a
  user line that is not a tool result or meta), `has_more`, `first_off` (Go test added); the app opens with 500 KB;
  `loadOlder` / trim re-read a bigger / the first page, only while no Claude process is live for the chat.
- Whole-chat readers: memory sync, Jarvis get/read chat and `JarvisController.readChat` use the on-screen messages only
  when nothing older is left out; otherwise they read the whole chat as for a chat not on screen. Export already reads
  whole (`loadMessages`, `full=1`).

**Not done**: the soak / heap dump, P6. (Phase 4, 1.5, 1.6, 3.7 and Phase 5 were done later the same day: see "Where
to continue" above.)

- 0.1 (2026-12-07): the helper is `ChatPerf` (`app/…/ui/chat/ChatPerf.kt`). Stages logged once per open: `tap`,
  `request`, `net` (every call while the chat opens: size, fetch ms, decode ms; Claude counts real bytes of the streamed
  history, Codex / OpenCode / dsh log chars of the answer), `response` (Antigravity's first hub frame, size =
  `encodedSize`; gRPC decodes before the app sees it, so fetch + decode are one number), `history applied`, `emit`
  (messages + `toChatMessages` ms), `rows built` (messages, rows, parses, ms), `FIRST FRAME` (rows, Java heap in use; logged on
  the frame callback after the composition that had rows, i.e. after that frame was drawn). While streaming: one
  `stream` line every 10 s (emits/s, average convert ms, row builds, average build ms, parses/s, heap). Antigravity's
  backend prewarm also parses: those parses count in the `stream` line, not in `rows built`.
- P1 / P2 switch (2026-12-07, D2): debug builds read `files/chat_perf_probe` (`key=value` lines; no file = off).
  `agy_tail=100` → the Antigravity stream asks for `initial_steps_page_bounds = Slice(stepCount − 100, stepCount)`
  (`stepCount` from the chat list; skipped when the chat has ≤ 100 steps); `agy_norehydrate=1` → `disable_rehydration`.
  Turn on: `adb shell "run-as ai.antidev sh -c 'printf \"agy_tail=100\nagy_norehydrate=1\n\" > files/chat_perf_probe'"`;
  off: remove the file. Logs: the `response` stage now shows the first frame's `steps / idx / total / bounds` (also
  without the probe, for the baseline), a `probe …` line at stream start, and a `full re-send …` line for any later
  frame whose indices start at 0 (P2). `AgyHubClient` / `AgyChatService.streamAgentStateUpdates` gained the two
  optional parameters (default = today's request).
- Compile check `:app:compileDebugKotlin` passed after 0.1 and after the probe switch (2026-12-07).
