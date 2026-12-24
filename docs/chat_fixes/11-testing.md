# 11 · Testing

Three layers: JVM unit tests (fast, run on the Mac when a compile is allowed), short phone tests on the debug app
`ai.antidev`, and one memory soak test per phase that changes memory. Keep phone tests short: the main flow once, then
report; an error on screen is fixed before going on.

## Unit tests (JVM, `app/src/test/…`; bridge: `go test` in `agy_ide_bridge`)

| Test | Phase | Checks |
|---|---|---|
| Parser parity | 1.1 | old vs new `parseMarkdownBlocks` give equal block lists over a corpus of real messages (all agents; tool markers, thoughts, tables, alerts, math, mermaid, html_app, details, footnotes, images, video, YouTube) + timing |
| Day key | 1.2 | old vs new `dayKey` across a year and two DST changes |
| Row window | 1.3 | rows from `rowTopId` = tail of rows from the whole chat (minus the top day divider); no step group crosses `rowTopId` |
| Parsed-row budget | 1.7 | eviction order: open chat outside the window first, then other chats by last shown; row-window slots never evicted |
| Identity | 2.x | per converter: emitting twice with no event in between returns the same objects; one text delta changes only the live message |
| Paging = full | 3.x | per agent fixture: pages from tail to start concatenated equal the full load (ids, order, content) |
| Claude prompt boundary | 3.4 | bridge: pages of a fixture JSONL with tool results, meta lines, slash command echoes, a compaction; no page starts at a non-prompt |
| dsh index | 3.3 | bridge: pages after appends to the log; after a shrink (rewrite) the index rebuilds |
| Trim | 3.8 | trim refuses when a pending item is at or before the cut; after trim + `loadOlder`, content equals before |
| Preview cut | 4.x | bridge: cut at line boundary, never inside a UTF-8 sequence, size marker right; `full=1` unchanged byte for byte |

## Phone tests

Setup once (see the memories / `docs/` notes on phone testing): `ai.antidev` installed by the user, the bridge
deployed, the Phase 0 test chats present. `CHAT_PERF` logs read with
`adb logcat -s CHAT_PERF`.

### Open-time test (each phase, each agent's big chat)

1. Force-stop the app, start it, wait for the agents to be ready.
2. Open the big chat; read `CHAT_PERF` (tap → first frame with rows).
3. Open another chat, then the big chat again (re-open).
4. Record both numbers in PROGRESS.md.

### Scroll test (Phase 1 and 3)

1. In the big chat: slow scroll from the bottom to the very top. Note any "Loading earlier messages" row and any jump.
2. Back to the bottom; three fast flings to the top.
3. Start a reply that streams; scroll up while it streams; come back down.
4. Scroll to the middle, open another chat, come back: same text on screen.

### Memory soak script

Samples the app's memory every 60 s into a CSV while a long agent task streams in the open chat (30–60 min):

```bash
#!/bin/sh
# usage: soak.sh <minutes> <out.csv>
PKG=ai.antidev
MIN=${1:-30}; OUT=${2:-soak.csv}
echo "time,java_kb,native_kb,total_pss_kb" > "$OUT"
i=0
while [ $i -lt "$MIN" ]; do
  M=$(adb shell dumpsys meminfo $PKG)
  J=$(echo "$M" | awk '/Java Heap:/ {print $3; exit}')
  N=$(echo "$M" | awk '/Native Heap:/ {print $3; exit}')
  T=$(echo "$M" | awk '/TOTAL PSS:/ {print $3; exit}')
  echo "$(date +%H:%M:%S),$J,$N,$T" >> "$OUT"
  i=$((i+1)); sleep 60
done
```

Pass: Java heap flat (± GC noise) after the first minutes, instead of climbing with every reply. Plot the CSV in
PROGRESS.md (or note start / end / max).

### Regression checklist

Run once per agent after every Phase 3 / 4 step (and after any Phase 2 item for that agent):

1. Open the big chat; scroll to the top; back down.
2. Send a prompt; the reply streams; tool cards update live; the footer appears at the end.
3. Approval: a tool that asks; approve from the card.
4. Question / choices tool: answer it.
5. Edit the last prompt; rewind / undo; retry a reply; fork the chat.
6. Compaction (`/compact` or the agent's own): the summary appears; scrolling over it works.
7. Subagent / background task (where the agent has them): its card, its result, open the child chat.
8. Pictures: a sent image and a generated / read image still show after re-open.
9. Prompt navigator: list, arrows, "Load earlier prompts".
10. Jarvis: "read chat" on this chat gives the whole chat; Teams member result (if the agent is used by a member).
11. Export / share the chat: whole content.
12. TalkBack on: open the chat, scroll up through pages (nothing announced), reply finishes (announced once).
13. Floating chat window: open the big chat there once.

### Tool cards

Phase 4: for each agent, one example of each tool type, screenshot closed and open, before and after the change:
- Claude: Read, Bash, Edit, MultiEdit, Write, Grep, Glob, WebFetch, WebSearch, Task / Agent, TodoWrite, NotebookEdit,
  an MCP tool, ExitPlanMode, AskUserQuestion.
- Codex: command, file change, MCP call, plan, web search.
- OpenCode: bash, read, edit, write, grep, glob, task, todo, webfetch, an MCP tool.
- DeepSeek Harness: shell, read, write, edit, grep, glob, read_image, question, subagent.
- Antigravity: command, view file, edit, search, browser / read url, generate image, subagent, MCP.

Pass: closed cards identical; open cards show the full text (after a short load).

## What "done" means for the whole work

- G1–G6 from [00-README.md](00-README.md#goals-measured-in-phase-0-checked-at-the-end-of-each-phase) met and recorded
  in PROGRESS.md for all six agents.
- The regression checklist passes for all six agents.
- A 60-minute soak on the oldest test phone: no crash, heap flat.
