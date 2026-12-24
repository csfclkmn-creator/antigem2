# 10 · Existing bugs found during the study

Found while reading the code for this plan (commit `f6f82e52`). None is caused by this plan. "Fold into" = the phase
that touches the same code (decision D3). Each needs a check on the phone before fixing; "suspected" ones were found by
reading only.

| ID | Agent | Bug | Where | Severity | Status | Fold into |
|---|---|---|---|---|---|---|
| B1 | Claude Code | Reopening a chat whose process has been live long enough to overflow the bridge buffer may skip lines: history stops at `HistoryOffset` (file size when the process started), the buffer drops its oldest lines when full but `historyOffset` does not move, and the app starts at `buffer_start_seq − 1` so its gap check cannot fire | `bridge/pkg/claude/manager.go:450-459,549-566`; `app/…/data/agent/claude/ClaudeChatBackend.kt:1326,1552` | H (missing messages) | suspected (probe P6) | 3.4 |
| B2 | Codex | Shadows (whole transcripts of chats left while running) are not capped when made by `switchTo`; a shadow whose turn-end event never comes stays forever | `CodexChatBackend.kt:976,1714-1719,1905` | M (memory) | found by reading | 2.2 |
| B3 | Antigravity | Memory sync downloads the whole trajectory at full verbosity (and converts it with a second engine) when the chat is still loading 2.5 s after it opened — exactly the big chats; also for every background Antigravity chat that finishes a turn | `app/…/data/memory/MemorySync.kt:56-79,118-130` | M (open time, memory, data) | found by reading | 2.5 |
| B4 | Antigravity | The backend prewarms with `isDark = true` always; in light theme it and the screen's prewarm flip `slot.warmed` and fill the text cache with dark-theme strings | `AgyChatBackend.kt:1480`; `ChatFeedCache.kt:317-348` | L (wasted work) | found by reading | 1.7 / 2.5 |
| B5 | Antigravity | Each compaction checkpoint is loaded with `GetCascadeTrajectorySteps(step_offset)` at full verbosity: everything from that step to the end, decoded to keep one step. K compactions = K big downloads per open | `AgyChatBackend.kt:313-320,1447`; `AgyConversationService.kt:281-291` | M (open time) | found by reading | 3.5 (use `/api/agy/step`) |
| B6 | all | The HTML preview tab of a code block makes a `WebView` with no `onRelease` / `destroy` | `app/…/ui/components/CodeBlock.kt:441` | M (leak per preview opened) | found by reading | any phase (small, separate) |
| B7 | all | `ChatWebViewCache` debug logging marked "temporary" is always on and builds strings on every compose / attach / resize | `ChatWebViewCache.kt:251-273` | L | found by reading | 1.x |
| B8 | Local | After each answer / save / edit / compaction, the sidebar reload reads and decodes **every** local chat file | `LocalChatStore.kt:61-63`; `LocalChatBackend.kt:137-141,426-427,653-658` | M (slow on many / long chats) | found by reading | 2.6 |
| B9 | DeepSeek Harness | "Show earlier messages" can leave the list at the top of the newly loaded turns instead of where the user was, when the older turns are from the same day (the day divider's key moves) | `ChatFeedCache.kt:395-399`; `DshChatUi.kt:724-753` | M (jump) | suspected | 1.4 |
| B10 | OpenCode | Sessions list JSON (up to 500 sessions) parsed on the main thread | `OpenCodeChatBackend.kt:508-524` | L–M (jank) | found by reading | 2.3 |
| B11 | Claude Code | A prompt's attachments sent from the app keep their base64 for the chat's life (the CLI's echo with file refs is skipped as already seen) | `ClaudeChatBackend.kt:354`; `ClaudeTranscript.kt:222,444` | M (memory with pictures) | found by reading | 2.1 (store as files like the others) |
| B12 | DeepSeek Harness | `read_image` results keep inline base64 in memory instead of a file | `DshTranscript.kt:877-878` | M (memory with pictures) | found by reading | 2.4 |
| B13 | OpenCode | Older than 2 000 items (10 pages) is never loaded and there is no way to see it | `OpenCodeChatBackend.kt:637-658` | M (missing history) | found by reading | 3.1 (paging removes the limit) |
| B14 | Codex | Older than 120 turns is never loaded and there is no way to see it | `CodexChatBackend.kt:813,825` | M (missing history) | found by reading | 3.2 |
