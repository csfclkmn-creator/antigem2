# 04 · Phase 1: shared screen code

**Goal:** the screen never parses a whole chat before drawing, parsing is several times faster, scrolling up builds
rows ahead of the user without moving anything, and parsed rows have a size cap. No backend changes: every agent gets
this at once.

**Gain:** a chat whose messages are already in memory shows its rows within a frame or two; after a backend delivers
900 messages, the first rows appear after ~30 parses instead of 900; parsed rows of the open chat stop growing with the
chat.

**Risk:** medium. The scroll changes (1.3, 1.4, 1.6) are where a mistake is visible (jumps, wrong position). The
parser change (1.1) must give exactly the same blocks.

Steps in order; each one is a separate change, phone-checked before the next.

---

## 1.1 Faster parser (same output)

**Problem.** `parseMarkdownBlocks` (`Markdown:3297`) compiles 5–7 new `Regex` per line and re-filters its result list
for each tool marker. See [01-findings.md § parser](01-findings.md#the-markdown-parser-markdown3297-3801).

**Change.**
- Move every per-line pattern to a top-level `private val` next to the existing ones (`ERROR_START_REGEX` etc.):
  linked image `:3600`, video `:3624`, image `:3632`, image path `:3655`, header `:3675`, task `:3682-3683`, alert
  `:3705` / `:3731-3732`, the alert body stops at `:3748`, numbered `:3761-3762`, thought duration `:3352`. Same
  pattern strings, same options.
- `handledIds` (`:3397`): keep a `HashSet` of placed tool ids, filled when an `AgentTool` is added, instead of
  `result.filterIsInstance…` per marker. Same for the end-of-parse orphan check (`:3787-3798`).
- `resolveFootnotes` (`:3304`): return the text unchanged when it has no `"[^"` (check what the function itself treats
  as a footnote first and use the same test).
- Cheap pre-checks before a regex where the regex can only match lines starting with a given char (`#`, `!`, `[`, a
  digit, `>`, `-`/`*`) — only when it is obviously equivalent.

**Files.** `app/…/ui/components/MarkdownContent.kt` only.

**Risk.** A pattern copied wrong changes how a message looks. Kotlin `Regex(…)` and a hoisted `val` behave the same,
so the risk is only copy mistakes.

**Check.**
- Parity unit test (JVM, `app/src/test/…`): a corpus of real messages (exported from the Phase 0 test chats, every
  agent, including tool markers, thoughts, tables, alerts, math, mermaid, html_app, details) parsed by the old function
  (copied into the test as `parseMarkdownBlocksOld`) and the new one: the block lists must be equal.
- Micro-benchmark in the same test: total time for the corpus, old vs new (expect several times faster). Record in
  PROGRESS.md.

## 1.2 Cheaper dividers

**Problem.** `dayKey` makes a `Calendar` for every prompt on every build; `dayLabel` makes a `SimpleDateFormat` per
divider (`ChatFeedCache:396,510-526`).

**Change.** `dayKey` from epoch-day arithmetic with the zone offset of that instant
(`(millis + tz.getOffset(millis)) / 86_400_000`), one cached `TimeZone` refreshed when the zone changes. `dayLabel`:
one formatter per (locale, with-year) kept in a small cache; labels cached per day key.

**Risk.** Low. Day boundaries must match the old code (DST days: test a date on each side of a DST change).

**Check.** Unit test: old vs new `dayKey` for a range of timestamps across a year and two DST changes.

## 1.3 Row window

**Problem.** `buildFeedItems` builds rows for all messages (`ChatFeedCache:391`).

**Change.**
- `FeedInput` (`ChatFeedCache:533-539`) gets `rowTopId: String?`; `buildFeedItems` starts at the index of that message
  (one `indexOfFirst` from the end; ids are unique) and does not touch messages before it.
- The screen keeps `rowTopId` per chat. On a chat's first rows: the prompt that leaves ≥ `ROW_WINDOW_START` messages
  (≈ 30) to the end. Coming back to a chat: the saved one (so a user who had scrolled far up gets their rows back).
- Prefetch: a small capture-free composable `FeedWindowLoader` (new file `app/…/ui/chat/FeedWindow.kt`) watches
  `listState.firstVisibleItemIndex` through `snapshotFlow`; when it is ≤ `PREFETCH_ROWS`, it moves `rowTopId` up by
  `OLDER_PAGE` messages (to a prompt) — the build runs off the main thread like today (`ChatScreen:1272-1288`). When
  `rowTopId` is already the first message and `history.hasOlder` (Phase 3), it calls `backend.loadOlder()` instead
  (before Phase 3 `hasOlder` is always false).
- Messages above `rowTopId` are not parsed at all.

**Files.** `ChatFeedCache.kt`, `ChatScreen.kt` (feed input + one call to `FeedWindowLoader`), new `FeedWindow.kt`.

**Risk.** Things that look at "all rows" now see only the row window: the prompt navigator (1.8), the jump-to-top
button (1.8), feed text selection's index (`FeedIndex`, fine: it looks rows up by key), `StepGroups.apply` (fine:
pages start at prompts). Search through `ChatScreen` for every use of `feedItems` / `rowMessages` and list them in the
change description.

**Check.** Unit test: rows built from `rowTopId` equal the tail of the rows built from the whole chat (except the top
divider, see 1.4). Phone: open the big chat, scroll steadily to the top, no spinner seen, no jump.

## 1.4 Stable top row, divider rule, keeping the anchor

**Problem.** Inserting rows above can move what the user is reading: when the first visible row is a divider whose key
moves, or when the user is at the very top.

**Change.**
- New `ChatFeedItem.OlderLoader` (key `older_loader`, content type `OLDER_LOADER`) at row 0 whenever anything is above
  the row window (rows not built yet, or `history.hasOlder`). Shows "Loading earlier messages…", or the error with
  Retry; costs one small row.
- `buildFeedItems` adds no day divider before the first prompt of the row window while something is above it.
- Anchor keeping: in the composition that receives new rows, if the first visible row was `older_loader`, find the row
  that was second before the update and call `listState.requestScrollToItem(itsNewIndex, itsOffset)` (same composition,
  same layout pass — the pattern `FollowTail` uses, `ChatScreen:168-180`).
- Replaces the DeepSeek Harness chip (`DshEarlierTurnsChip`, `ChatScreen:3118`) once Phase 3 gives dsh `loadOlder`;
  until then the chip stays.

**Files.** `ChatFeedCache.kt` (item type, divider rule), `ChatScreen.kt` (one `when` branch for the row), `FeedWindow.kt`.

**Risk.** The highest of this phase. Compose keeps the first visible item by key when rows are inserted before it;
this has to hold with the bouncy overscroll (`rememberBouncyLazyScroll`), `FollowTail`, the keyboard scroll
(`ChatScreen:1410-1434`) and `PromptJumpHold`.

**Check.** Phone: (a) slow scroll to the top of a big chat; (b) fast fling to the top repeatedly; (c) while a reply
streams at the bottom, scroll up to load older pages; (d) the dsh chat whose older turns are from the same day. In all:
the text under the finger does not move when rows arrive.

## 1.5 No skeleton gate

**Problem.** `feedNotReady` (`ChatScreen:1300`) and `instantFeed` / `allParsed` (`:1294-1296`,
`ChatFeedCache:475-483`) show the skeleton until every message is parsed.

**Change.** Remove `allParsed` and `feedNotReady`. With 1.1 + 1.3 the first build is ~30 parses. The skeleton
(`ConversationLoadingSkeleton`, `:2680`) shows only for an existing chat with no rows yet **and** after 150 ms (a
`LaunchedEffect(convKey)` with a delay sets a flag). Keep `instantFeed`'s idea where it is free: if the row window's
messages are all parsed already (a kept tail), build in composition.

**Risk.** A one-frame empty chat area between "messages arrived" and "rows built" on a slow phone; the 150 ms delay
covers it (the previous frame — loading view — stays).

**Check.** Phone: open each test chat 5×, no skeleton flash on chats in memory; the big chat shows rows ≤ 50 ms after
its messages arrived (`CHAT_PERF`).

## 1.6 Scroll memory by row key

**Problem.** `ConversationScrollCache` saves an index (`ChatFeedCache:569-589`); `listState` restores it
(`ChatScreen:1309-1320`).

**Change.** Save `(firstVisibleKey, offset, nearBottom, rowTopId)`. Restore: near bottom → bottom; else set
`rowTopId` back and restore by the key's index in the rows; key not found → bottom. All save call sites in
`ChatScreen` (`:1492`, `:1665`, `:1681`, `:1766`, `:1791`, `:1851`, `:1876`, `:1885`, `:2382`) go through one helper
(fewer captures, see 1.9).

**Risk.** Low–medium: a chat reopened at a wrong place. Covered by the fallback to the bottom.

**Check.** Phone: scroll to the middle of the big chat, open another chat, come back: same text on screen.

## 1.7 Parsed rows with a size budget

**Problem.** The open chat's slots are unbounded; `MAX_CHATS = 3` counts chats, not size (`ChatFeedCache:176-229`).

**Change.**
- Each `Slot` gets an estimated size (text chars × 2 + blocks × overhead), summed per chat and in total.
- Budget `PARSED_ROWS_BUDGET` (~12 MB) for all chats, max 8 chats. Over budget: drop slots of the open chat's messages
  **outside** the row window ± one page, then other chats' slots (least recently shown first). Never drop row-window
  slots of the open chat.
- `prewarm`: one call per message list (the screen's), merged (`conflate`) if a new list comes while one runs; the
  Antigravity backend's own call (`AgyChatBackend.kt:1480`) goes, or passes the real theme (bug B4).

**Risk.** Low: a dropped slot is parsed again when needed (fast after 1.1).

**Check.** Unit test of the eviction order. Phone: scroll through the whole big chat twice; `dumpsys meminfo` Java heap
does not keep climbing between the two passes.

## 1.8 Prompt navigator and jump buttons with a window

**Problem.** The prompt list reads the rows (`PromptNavigator.kt`), the jump-to-top button scrolls to row 0
(`ChatScreen:3105-3113`).

**Change.**
- Prompt list: shows the prompts of the rows, plus a top entry "Load earlier prompts" when anything is above (rows not
  built or `history.hasOlder`). `olderPromptsNotLoaded()` (`PromptNavigator.kt:175-185`) reads `history.hasOlder` for
  every agent instead of its per-agent list.
- Jump to top: scrolls to the top of the loaded rows; prefetch continues from there. "Go to the very first message" is
  decision D4 (later).

**Risk.** Low.

**Check.** Phone: prompt list on the big chat, "Load earlier prompts" adds older prompts; picking one scrolls to it.

## 1.9 The ChatScreen capture limit

`ChatScreen`'s `CompositionLocalProvider` content lambda (from ~`:1681` to `} // End of CompositionLocalProvider`)
captures almost every local and is at the JVM limit of 255 parameter slots. One more captured local compiles but
crashes at launch (NPE in `ChatScreenKt$$ExternalSyntheticLambda…<init>`).

**Rules for this phase:**
- New state (`rowTopId`, `history`, the loader flags) lives in **one holder object** (`FeedWindowState`, remembered per
  chat) that **replaces** locals already captured inside the lambda where possible (`feedItems`, `rowMessages`,
  `listState` reads), so the count goes down, not up.
- New behaviour goes into capture-free helpers (`FeedWindowLoader`, the scroll-save helper) that read
  `ChatViewModelHolder.peek()` when they need the view model (pattern of `app/…/ui/local/LocalChatUi.kt`).
- After the change: build the debug APK (only with the user's OK) and check the lambda with `dexdump`
  (`/usr/local/share/android-commandlinetools/build-tools/36.0.0/dexdump`): the method `ChatScreen$lambda$NNN` must
  show `ins` ≤ 250 (leave headroom). Write the number into PROGRESS.md.

## Done when

- Parity test and divider test pass; benchmark numbers in PROGRESS.md.
- On the phone, for each agent's big chat: rows ≤ 50 ms after the messages arrive; no skeleton flash when re-opening;
  scroll to the top with no spinner in normal scrolling and no jump (checks of 1.4); position kept when coming back
  (1.6); Java heap flat across two full scroll passes (1.7).
- `dexdump` capture count recorded.
