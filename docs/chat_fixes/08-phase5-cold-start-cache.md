# 08 · Phase 5 (optional): instant open after an app restart

**Goal:** opening a recent chat right after the app was started (or killed by Android) shows its newest page at once,
before the bridge answers. Useful mostly when the bridge is remote (a PC over the network) or still starting.

**Do it only if** Phase 0 / Phase 3 numbers show that the first page from the bridge takes noticeably long on a cold
start. With a local bridge the newest page should already arrive in ~50–150 ms.

**Risk:** low–medium: a stale view for a moment; storage to keep in check.

## Design

- On leaving a chat and when the app goes to the background, write the chat's kept tail (Phase 3.7) to
  `filesDir/chat_tails/<agent>/<chatId>.json`: the `ChatMessage` list of the newest page, **with previews only**
  (Phase 4), no base64 (pictures are already files).
- At most 8 chats, at most ~2 MB in total; the oldest file goes first. Written off the main thread, atomically
  (temp file + rename).
- On open: if there is no kept tail in memory, read the file (off main, ~ms), emit it, then load the fresh page and
  merge (Phase 3.7 rules: same id + equal content keeps the object; removed messages go).
- Deleted chat → delete its file (every agent's delete path, plus `HiddenChats` / Jarvis / Teams hidden sessions if
  they ever get tails). Logout / account switch / "clear app data" style actions → delete the folder.
- `ChatMessage` is already `@Serializable` (`Models.kt:125-152`).

## Why not cache parsed rows on disk (the issue's point 5)

- After Phase 1, parsing a 30-message page takes roughly 10–20 ms; reading and decoding a serialized `MarkdownBlock`
  graph (with `ToolCall`s, tables, details) is not faster and needs serializers for every block type.
- Parsed rows depend on the parser's version and on settings (step grouping, theme warm-up); a stale disk copy could
  show rows that the current parser would draw differently, and every parser change would need a cache version bump.
- The disk copy of **messages** has none of these problems: the rows are parsed from it like from a fresh page.

## Risks

| Risk | Prevention |
|---|---|
| Shows content of a chat that was rewound / edited elsewhere for a moment | the merge removes and replaces messages as soon as the page arrives |
| Private content in app storage | app-private `filesDir`, same as Local chats (`filesDir/local_chats/`) |
| Grows without limit | count + size caps, LRU |
| Hidden chats (Teams / Jarvis sessions) appear somewhere | tails are only read by `selectConversation`; nothing lists them |

## Done when

Cold start → open each test chat: rows shown before the bridge answers (`CHAT_PERF`: first frame before "response
received"); then the content updates in place with no jump.
