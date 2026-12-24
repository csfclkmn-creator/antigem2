# 09 · Risks

Every risk found while planning, what goes wrong for the user, how the plan prevents it, and how it is tested.
"Phase" = where it first matters. Severity: **H** = data loss, crash or a broken feature; **M** = visible glitch;
**L** = small cost.

| ID | Sev | Phase | Risk | What the user would see | Prevention | Test |
|---|---|---|---|---|---|---|
| R1 | H | 3 | Code that assumes `messages` is the whole chat (Jarvis, memory sync, Teams, export, first-prompt checks) | Jarvis says a chat has 30 messages; memory sync sends half a chat; "first message" logic (agent memory, global context) runs on a later prompt | audit table in [06 § 3.9](06-phase3-windowed-backends.md#39-consumers-of-messages-that-expect-the-whole-chat); `loadAllMessages` for whole-chat uses; `history.hasOlder` for "is this the start" | regression checklist items Jarvis / memory / export; unit test of `restartIfFirst` with a window |
| R2 | H | 3 | A live event targets a message not in the window (approval for a trimmed turn, subagent result patching an older turn, OpenCode `findTool`, Antigravity `updateEarlierTurnStep`) | crash, or a half message appearing at the top | never trim pending items; every "find message" path handles "not loaded" (ignore; correct on load) | phone: start a long task, scroll up so older pages load, trim by going back down, answer an approval; subagent finishing while its parent turn is not loaded |
| R3 | H | 4 | A cut field was needed by a closed card | a card shows less than before (no diff stats, no todo list, wrong command) | "never cut" list in [07 § 4.0](07-phase4-slim-payloads.md#40-shared); per-tool field list made from the converter code before cutting | every tool type, closed and open, before/after screenshots ([11 § tool cards](11-testing.md#tool-cards)) |
| R4 | H | 4 | Copy / export / Jarvis gets the preview instead of the full text | copied output ends with "… 1.2 MB more …" | details request on Copy; `full=1` for `loadAllMessages` | copy a big Bash output; export a chat; Jarvis read chat |
| R5 | M | 1 | Rows inserted above move what the user reads (key-anchor lost: divider key moved, `older_loader` first visible) | the chat jumps while scrolling up | prompt-aligned pages; no top day divider while something is above; `requestScrollToItem` when the loader was first visible ([04 § 1.4](04-phase1-ui.md#14-stable-top-row-divider-rule-keeping-the-anchor)) | slow scroll, fast flings, scroll-up while streaming, same-day dsh pages |
| R6 | M | 1 | Step pill split across two pages changes its key | a pill appears / disappears at the top, list jumps | pages start at prompts (a prompt is never a step) | unit test: rows from a window equal the tail of the full rows |
| R7 | M | 1 | The user flings to the top faster than pages load | a "Loading earlier messages" row; then content appears above | prefetch 2 screens ahead; one page ~40 messages; loader row keeps position | fling test on the slowest phone; measure how often the loader is seen |
| R8 | H | 1 | A new captured local in ChatScreen's content lambda (JVM 255 limit) | app crashes at launch (NPE in a synthetic lambda) | holder object replacing captured locals; capture-free helpers; `dexdump` check | `dexdump` count ≤ 250 recorded every time ChatScreen changes |
| R9 | M | 1 | Parser change alters output | a message renders differently (missing image, header as text) | hoist patterns verbatim; parity test on a real corpus | parity unit test |
| R10 | M | 2 | A "reuse unchanged object" check reuses something that changed | a card or text that stops updating (stale status, output) | reuse only on exact equality / version; "must still update" columns in [05](05-phase2-update-costs.md); when unsure, rebuild | phone: live command output, approval answered, final text differing from streamed |
| R11 | M | 3 | Paging cursors built by hand (OpenCode / Codex) | older pages skip or repeat messages | only reuse cursors the agent returned; keep per-page cursors for trimmed pages | pages concatenated = full load (each agent's test chat) |
| R12 | M | 3 | Claude page boundaries at `user` lines that are tool results / meta / command echoes | a turn split: a tool card without its result, or a reply without its prompt | the same prompt rule as the Kotlin converter; bridge fixture test | bridge unit test on a real JSONL; Kotlin: paged turns = full-load turns |
| R13 | M | 3 | Kept tail shown for a chat changed elsewhere (rewind / edit / other device) | old messages visible for ~100 ms, then they change | the merge removes and replaces; tail dropped on delete | rewind a chat in the VS Code extension, open it on the phone |
| R14 | M | 3 | Trimming while the user is reading or a turn is pending | rows vanish above while reading; an approval card vanishes | trim only at the bottom, not dragging, nothing pending at or before the cut | stream 30 min at the bottom, then scroll up / answer approval |
| R15 | M | 1 | Scroll position saved by key not found (trimmed / not loaded) | chat reopens at the bottom instead of where the user was | fallback to the bottom (never a wrong place); `rowTopId` saved with the key | scroll to middle, leave, come back |
| R16 | M | 3 | Antigravity hub ignores page bounds or rehydrates fully mid-run | no open-time gain / a full history frame arrives later and resets the window | probes P1 / P2 before building; plan B / C ([06 § 3.5](06-phase3-windowed-backends.md#35-antigravity)) | probe results in PROGRESS.md |
| R17 | M | 3 | Antigravity patches to earlier turns (task results, checkpoints, full steps) for unloaded turns | a subagent / task result missing or in the wrong turn | each patch path handles "not loaded"; re-applied when the page loads | chat with subagents + background tasks + compactions |
| R18 | L | 3 | `hasEarlier` meaning for agent memory / global context | memory text sent again, or not sent on a real first message | `hasEarlier` = window not empty or `hasOlder`; read `AgentMemory.wants` / `GlobalContext.wrap` before changing | new chat first message gets memory; second message does not; reopened big chat does not |
| R19 | M | 3 | DeepSeek Harness bridge index stale after the log grows | an older page misses the newest events or repeats them | index keyed by size + mtime; grow-only continue; full rebuild when the file shrank | concatenated pages = full transcript after appends |
| R20 | L | 2 | Starting dsh only on first send delays a running turn's live events | a chat with a running turn shows no live progress until something is sent | still start the process / attach when the chat's last turn is open (running) | open a dsh chat while a turn runs |
| R21 | M | 2 | Removing Antigravity's `_turns` flow or the backend prewarm breaks a reader nobody noticed | something reading turns shows nothing | grep for every reader before removing | build + phone check of Antigravity chats |
| R22 | M | 3 | TalkBack | announcements for older pages as if new | the announcer (`ChatTalkBackAnnouncer.kt`) speaks only state changes (running, approval, question, error, compaction), not messages — prepends do not trigger it; keep it that way | TalkBack on: scroll up through pages, nothing announced |
| R23 | M | 1–3 | Feed text selection across rows that get inserted / trimmed | selection jumps or the copy bar is misplaced | selection already ends when its first or last row leaves (`FeedSelection.validate`); index lookups are by key | select text, scroll up so pages load; select at the bottom while trimming happens |
| R24 | L | all | More code paths = more places for a regression to hide | — | one agent per step; regression checklist after each; the `CHAT_PERF` logs stay in debug builds | — |

## Edge cases to keep in mind (no separate risk ID)

- A chat whose newest page is one huge turn (hundreds of tool steps): one page; rows lazy; heavy fields previews.
- A chat with only one turn: `hasOlder = false` from the start; no loader row.
- A chat that is empty on the bridge but has a kept tail (deleted elsewhere): the merge empties it; the existing
  "chat not found" handling shows.
- Compaction summaries in the middle of a chat (Claude `SummaryTurn`, Codex `contextCompaction`, Antigravity
  checkpoints, dsh compaction): they are ordinary messages for paging; a page may start right after one.
- Switching agents while a page loads: every page load checks the chat is still the wanted one before applying (the
  `wantedId` / `attachedId` pattern each backend already has).
- A page load failing (network): `olderError` on the loader row with Retry; nothing else changes.
- Floating chat window (`isInFloatingWindow`): same screen code; check once.
- Jarvis / Teams backends (their own backend instances): they never call `loadOlder`; they read their newest part;
  their memory is bounded by the same cap once trimming applies to them (trim is called by the screen only — decide
  whether hidden backends trim themselves at the same cap; recommended: yes, with the same pending rules).
