# Reopening Claude Code chats · issue #388

The old history boundary and a dropped replay prefix can leave the latest turn out of view. The cause of the original report remains unconfirmed.

Android requests `live_turn=1` on the existing history endpoint. The bridge captures the file extent, turn, process identity and first unseen sequence under the session lock. It releases the lock before scanning and paging. Android merges overlapping UUIDs and resumes the current message and block at `since=state.next_seq`. A new process, an exit while detached or an unavailable sequence requires a new snapshot. Older bridges omit `process_id` and use the existing replay path.

## Checks for an authorized run

Use the same chat on the same bridge. Record the Claude PID and `process_id` before switching away. Check for duplicate prompts, replies and tool cards after each return.

1. **Before the first token** — Delay the model response after the bridge writes the prompt. Switch chats and return before any output. Expect one prompt and a working indicator. Repeat during a partial reply and a pending approval. Approve once and check that the same PID continues. Queue another message and check that it stays queued until the CLI starts or echoes it.
2. **Finish during reopen** — Hold the WebSocket upgrade after the history snapshot. Let the turn finish, then release the upgrade. Expect one complete reply and no working indicator. Repeat with a delayed transcript flush, then with the process exiting before attach. Reopen again after the flush and compare with the saved transcript.
3. **Replay overflow** — Hold the connection while more than 2,048 events or 1 MiB of framed output arrive. Confirm `buffer_start_seq` exceeds the requested cursor. Release the connection and expect a new history request, followed by continuous text from the fresh cursor. Repeat with a replacement process whose sequence numbers overlap. Confirm no prompt is resent.
4. **Peak Android RAM** — On the same device and build configuration, record Android Studio Memory Profiler's Java and native peaks and sample total PSS with `adb shell dumpsys meminfo <package>`. Start with a long chat containing a multi-MiB tool result. Record idle, first open, ten chat switches, **Load older**, first tool expansion and settled memory separately. Compare with a baseline run on the same fixture. Check that the initial request still targets 500,000 bytes of whole turns, the result is a preview on both transports, and only opening its card requests the full row. Check for growth across switches and inspect retained objects if memory keeps rising.

## Bounds and limitations

The bridge keeps up to 32 turn records, preferring to evict finished turns. Each holds a prompt preview, 96 KiB of recent rows, a 32 KiB partial block, up to 128 KiB of exact approval requests, a bounded result and up to 64 KiB of queued prompt bodies. One predecessor covers the handoff until the new prompt is on disk. Oversized approvals are never restored with cut input. A cache eviction can leave only the saved transcript and busy state.

Replay holds up to eight sessions, each limited to 1 MiB and 2,048 frames. Pending socket writes share a 16 MiB budget. Android backpressures the reader and uses the existing 12 MiB decompressed response limit for pages and individual tool details. A missing or oversized detail leaves the preview in place. These limits cover specific buffers. Peak process memory must be measured separately.

Regression cases are in `agy_ide_bridge/pkg/claude/live_test.go` and `ClaudeLiveTurnTest.kt`. Runtime checks and RAM measurements are pending.
