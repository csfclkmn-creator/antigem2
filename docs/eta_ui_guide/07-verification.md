# Phase 7 · Verify the chat pass

[Plan](README.md) · [Previous · Sidebar](06-sidebar.md) · [Next · Settings redesign](08-settings.md)

**Status · Awaiting retest.** The first physical run found selection loss on model search and overlapping header text with blur off. Both have source fixes pending a new build. See [results](#results--2026-12-16) and the [progress log](PROGRESS.md). Chat sign-off is an internal milestone. Public release waits for the rest of the application.

## 1. Build a repeatable comparison

1. Use the same physical Android 14+ phone for Eta and AntiGem. Record device, OS, refresh rate, window size, locale, display density, font scale, keyboard, navigation mode, app revisions and Miuix version. Compare identical synthetic content at the same scroll offset and keyboard height.
2. Start with classic Light and Dark, 100% text settings, default display size and blur off. Check measured dp, sp, line breaks and resolved colors before testing effects. Compare equivalent roles, such as project versus model subtitle. Use the same title and subtitle strings for width tests where possible.
3. Capture the same frames with blur on. Use a numbered list with alternating dark and bright lines. Stop with one line behind the header, then the input, then the history dock. Behind the chat controls the background detail should soften while the title, draft and caret stay sharp. History, its dock and its menus should stay solid with blur on or off. Capture the start, midpoint and end of a menu transition and drawer drag.
4. Compare typography and solid patches at native resolution. A full-screen pixel diff will flag intentional differences. Mask status bar time, cursor blink and live content. Account for project/status replacing model, taller composer, agent-specific controls and customized shortcuts. Investigate every other visible discrepancy.
5. Repeat the unsupported path on a physical API 24 device if available, an Android 12 device and a supported device with effects disabled. Include Android 13 for the first supported shader path. Eta itself requires Android 14. Use AntiGem’s solid reference on older systems.

### Fixed comparison frames

Use the [night train answer](../../app/src/androidTest/assets/eta-comparison.md) as literal assistant Markdown in both apps. Set the title to **Night train**, project or model subtitle to **Timetable** and draft to **Which stop comes next?** Preserve the combining accent in the second spelling of café. If the reference app cannot load this exact answer, mark wrapping and spacing untested. A generated paraphrase cannot establish parity.

[ChatComparisonTest](../../app/src/androidTest/java/ai/antigem/ui/chat/ChatComparisonTest.kt) renders that file using the AntiGem parser, keyed answer blocks, chat frame, header and composer. It uses the installed app’s appearance and effects preferences. Start with Monet off. Repeat with effects off and on. For optional PNGs on API 26+, pass the AndroidJUnitRunner argument `etaCaptures=true` for this class. The files are in the debug app’s private `cache/eta-comparison/`. Copy them out between runs because the same names are reused. Names include the requested light or dark case and the **actual** basic or glass path. A basic capture on an unsupported device gives no evidence for glass.

| Frame | What to match |
| --- | --- |
| `start` | First heading below the header, repeated paragraph line endings, list indents and script shaping |
| `signals` | Signal 09 at the first clear list position, striped lines behind the top and bottom controls |
| `menu` | Same list position with More open. Compare the trigger and attachment point, allowing for different actions. |
| `end` | Final sentence above the composer and the unchanged one-line draft |

These images cover the Compose root of a static answer. Use the actual apps for system bars, keyboard, drag and transition frames, history, live actions and performance. The test host omits the account, provider connection, reply footer and live selection layer.

## 2. Test fixtures and expected results

Use a fixed transcript or debug fixture for layout comparisons. A fresh model response is variable. For live behavior repeat the relevant rows with each available agent.

| Fixture | Interaction | Pass condition |
| --- | --- | --- |
| Empty, connecting, signed out, offline, retry | Open a project and switch agents | Correct primary action. Agent picker, notices and editor never overlap. |
| Long title and project, cloud and outside workspace | Tap label, dot, Back and More. Long-press title. | Correct semantics, ellipsis and destination. Only eligible shortcuts appear. |
| Repeated prose, H1–H6, bold, lists, inline code, quotes and tables | Compare at rest and after reload | Same wrapping, heading hierarchy, table movement and paragraph rhythm as the reference. |
| Mixed scripts, emoji, combining marks and RTL | Stream, select across rows and copy | No broken clusters, duplicate text, missing glyphs or mirrored code. |
| Large code block, diff, command output and nested tools | Expand while streaming and scroll sideways | Stable item key and viewport. Output loads on demand. No sidebar steal. |
| Approval, question, error, summary and checkpoint | Fold nearby steps, answer, cancel retry | Pending actions remain visible and fire once. Confirmations retain their meaning. |
| Images, audio, video, math, Mermaid and interactive page | Open, scroll, return and rotate | Correct preview and actions. No blank sample, duplicate player or lost state. |
| Drafts of 1, 3, 6 and 20 lines | Toggle keyboard, expand, collapse and switch chats | One-line height retains AntiGem baseline. Selection, undo, composing text and draft stay with the right chat. |
| Attachment-only message, failed upload, offline send, queue and recording | Paste, remove, retry, cancel and stop | No accidental send, orphaned attachment, hidden Stop or duplicate request. |
| Effort Off/On, three efforts, 8 simple models, 9 models and grouped quotas | Change choice at top and bottom with keyboard open | Binary effort toggles, longer effort lists replace sliders. Both model counts open the same searchable dropdown. Check selection, quota and draft focus after closing. |
| Pinned, archived, workspace, team, Jarvis and child sessions | Open by swipe, activate Search from partway down, filter, clear, then close. Long-press the last row and cancel delete. | Material drawer over a stationary chat. Only selection, New chat and fork snap closed. Search stays inactive until tapped. The dock follows the keyboard, the list holds its offset until filtering, and closing restores the previous view. Delete remains reachable and cancellation leaves the active chat unchanged. |
| Long history with a live tail | Load older pages, jump to prompt, go to latest, reopen | No reparse of unchanged history, false auto-follow or jump when earlier messages arrive. |

## 3. Exercise configuration and migration

- [ ] Fresh install follows System. Force Light and Dark, then switch back. Compare every classic color role in [Phase 1](01-appearance.md).
- [ ] Test the ten palette styles, System and eight explicit accents using parameterized resolver checks. Inspect representative dynamic pairs on the same phone. Pure black only applies to dark Monet.
- [ ] Restore with default, custom, missing and malformed legacy IDs and a saved picture. Migrate twice. Retain explicit mode, text sizes and dormant user files. After stage C, no wallpaper decodes or old choices reappear.
- [ ] During migration open the existing Themes route, quick panel, settings search, tools and terminal. Check fallback colors and readable controls. After handoff verify every entry reports the same active selection. Keep fallback deletion pending until the full app has moved.
- [ ] Change app text size alone, then chat size alone, then Android font size. Check both chat windows, anchored menus and sheets. Reset to defaults and compare line breaks again.
- [ ] Try a narrow window, landscape cutout, three-button navigation, gesture navigation and split-screen across 600 and 840 dp. Open the keyboard in chat and history separately. Confirm no double bottom gap.
- [ ] Use TalkBack, D-pad, keyboard Escape, reduced animations and system haptics off. Verify focus order, current selection, labels, visible focus and action count. Check an interrupted swipe and a dismissed popup never leave invisible controls.
- [ ] Change blur with the keyboard visible, while streaming and with the drawer open. Check cold launch and return from background. Confirm there is no shader initialization on unsupported devices.

## 4. Add regression coverage

The app selects AndroidX’s JUnit runner for instrumentation. Run these cases with both rendering preferences on a physical phone. The host hides covered semantics, so take the row bounds before opening an overlay and compare with the scroll viewport in the same root.

| Instrumentation source | Expected coverage |
| --- | --- |
| [ChatMenuTest](../../app/src/androidTest/java/ai/antigem/ui/components/ChatMenuTest.kt) and [resize](../../app/src/androidTest/java/ai/antigem/ui/components/ChatMenuResizeTest.kt) | Moving anchor, simulated keyboard inset, stale window size, one tap, final item reachable, outside dismissal, Escape and restored focus |
| [ChatPickerSheetTest](../../app/src/androidTest/java/ai/antigem/ui/components/ChatPickerSheetTest.kt) | Real touches on short content and the final row of a long sheet |
| [ModelPickerDropdownTest](../../app/src/androidTest/java/ai/antigem/ui/components/ModelPickerDropdownTest.kt) | 8, 9 and 100 models, selected row, pinned search, filtering, usage, single selection and draft focus |
| [NewChatAgentPickerTest](../../app/src/androidTest/java/ai/antigem/ui/components/NewChatAgentPickerTest.kt) | Startup, offline and expanded input, 1/2/3/6/20 lines and independent Send and Stop at different text scales |
| [HistoryOverlayTest](../../app/src/androidTest/java/ai/antigem/ui/drawer/HistoryOverlayTest.kt) | Swipes, RTL, immediate chat dismissal with the clock paused, explicit search activation and original list offset after filtering |
| [EtaMigrationTest](../../app/src/androidTest/java/ai/antigem/theme/EtaMigrationTest.kt) | Two restores against a disposable preference file, checking version and preservation of dormant entries |

JVM cases cover [classic roles and migration](../../app/src/test/java/ai/antigem/theme/EtaAppearanceTest.kt), [90 palette and accent combinations](../../app/src/test/java/ai/antigem/theme/EtaPaletteTest.kt), [shader gating and independent scales](../../app/src/test/java/ai/antigem/theme/ChatRenderingTest.kt), [Markdown gaps](../../app/src/test/java/ai/antigem/ui/components/MarkdownGapTest.kt), [model height limits and grouping](../../app/src/test/java/ai/antigem/ui/models/ModelPickerTest.kt) and [history filtering](../../app/src/test/java/ai/antigem/ui/drawer/HistoryPaneTest.kt). Real shader initialization, dynamic colors, keyboard animation, visual clipping and TalkBack still require the device checks. Run the Settings index generator after appearance controls change. Include [the existing chat tests and memory soak](../chat_fixes/11-testing.md) for history and playback regressions.

## 5. Measure the cost and close the phase

1. Repeat each Phase 0 run at least three times under comparable thermal conditions. Compare baseline, updated basic rendering and updated glass on the same phone. Separate cold opens from warm reopens.
2. Use [ChatPerf](../../app/src/main/java/ai/antigem/ui/chat/ChatPerf.kt) for tap-to-first-rows, row parsing and memory. Use Android frame tracing for median and p95 frame times, missed frames and GPU work. Record the display deadline, for example 16.7 ms at 60 Hz or 8.3 ms at 120 Hz.
3. Run a 30-second stream while typing and scrolling, three long flings, ten drawer open/close cycles and ten popup open/dismiss cycles. Check that layer allocations settle after idle. With blur off, require zero glass capture and blur work. With it on, history should never sample and dismissed overlays should stop sampling.
4. Investigate repeatable regressions against the same-device baseline. Start with duplicate capture, layers hidden behind menus, full-feed recomposition and unnecessary remeasurement. Retain basic rendering as the fallback for an affected device. Never remove history limits or shorten responses to make an effect seem faster.
5. Record the result per case. If a capability was unavailable, write “untested” and the device or fixture still needed. Keep failures open until corrected.

### Recording runs

For each session record the device and build details in §1, the thermal state, the saved blur preference and whether a live backdrop was available. Keep each trial separate. The [measurement helper](../../scripts/eta-ui-probe/measure.py) example below assumes an observed 120 Hz refresh rate and an existing local output directory. Run only on explicit request.

```sh
python3 scripts/eta-ui-probe/measure.py ai.antidev --seconds 30 --hz 120 \
  --mode basic --workload stream --record output/eta-ui/basic-stream-1.json
```

Modes are `baseline`, `basic` and `glass`. Workloads are `cold`, `warm`, `paging`, `stream`, `flings`, `drawer` and `menu`. For a cold chat open, restart the debug app and let agents become ready **before** starting the interval. Tap the test conversation at the prompt. A process restart during sampling invalidates the frame counters. Record the first observed key, pixel offset and draft separately.

Each new JSON file stores interval frame and optional GPU histograms as median and p95 estimates, janky frames, the supplied refresh deadline, available memory readings and numeric debug counters. Missing GPU data or an empty event list means unmeasured. Stream summaries can span an interval boundary. Use Android frame traces for precise deadlines, missed frames, allocations and shader work. The [helper cases](../../scripts/eta-ui-probe/test_measure.py) use synthetic counters and logs only.

### Results · 2026-12-16

**Physical ADB run, 14:32–14:53 local time.** OnePlus CPH2487, Android 16 (API 36), portrait 1240 × 2772, 476 dpi override, 120 Hz reported, English (India), Gboard, gestures, system font 0.90, animator scale 0.5×. Thermal status 0 when sampled. AntiGem Dev `ai.antidev` 2.0.9-beta.7 (168), installed 14:24:26, and Eta 4.0.1 (2026121301). Exact APK source revisions unknown. No separate test APK registered. All observations precede the two source fixes below.

| Case | Expected and observed | Result |
| --- | --- | --- |
| Header and editor at native size | Both apps’ left button spanned x=36–166, y=163–293 inclusive, about 44 dp. Both dark canvases sampled `#141414`. Both composer bottoms ended at y=2735. AntiGem measured 358 px (120.3 dp) versus Eta’s 262 px (88.1 dp), the intended extra typing room. AntiGem kept 358 px in basic and glass, including glass with Gboard open. | Pass for measured geometry only |
| Sidebar | Button and interior swipe opened the solid drawer. The extreme left edge invoked Android Back. No automatic search focus. The visible list pixels matched before and after opening Search, at the top and partway down. Filtering and Advanced Search showed the same count. Closing after filtering restored the original rows and offset. | Pass at rest, transition timing unmeasured |
| Appearance | Settings search for “blur” reached the switch. Classic light and dark toggled through history. The chat at the tail retained identical pixels in the central 1010 × 1760 region with blur on and off. Light canvas sampled `#F7F7F7`. | Pass for tested roles and location |
| Basic header | Scrolled messages must leave title and project legible. With blur off, a prompt showed through the title in both themes and a tool row overlapped the project. With blur on, text softened behind the controls. | **Fail** · `ChatBackdrop.kt` changed, pending retest |
| Editor and model menu | Three wrapped lines enabled expansion. Expanding and collapsing kept the draft. Search showed eight choices, subscription limits and selection. Filtering reduced it to two. Outside dismissal returned focus and the keyboard, but a typed letter appended after the selected word instead of replacing it. Reproduced twice with blur on and once off. | **Fail** · `ComposerEditor.kt` changed, pending retest |
| Work and replies | Expanded and collapsed work, jumped to latest, inspected counts in both modes and dismissed the dropdown. Paused playback, opened the reader, changed speed to 1.25× and back, resumed to sentence two, collapsed and stopped. | Pass for UI state. Audio quality untested |
| Loading | Twelve sampled scanlines per rendering path during a warm switch showed a stable editor interior. The slow shimmer state was not established and coarse sampling can miss a flash. | Inconclusive |

**Timing.** Local numeric evidence is under `output/eta-ui/phase7-e9eBNx/` in `{basic,glass}-{drawer,menu,flings,warm}-{1,2,3}.json` and two `*-framestats.csv` files. Three trials per cell on the same installed debug app. Frame and GPU columns give medians of the three per-run histogram statistics in ms. Jank uses the sum of Android’s reported janky frames divided by total frames across those trials. Rendering paths generate different frame counts and transition durations. These ratios alone cannot establish smoother interaction.

| Workload per trial | Basic median / p95 | Glass median / p95 | GPU p95 basic / glass | Janky frames basic / glass |
| --- | --- | --- | --- | --- |
| 10 drawer open and Back cycles | 10 / 24 | 10 / 28 | 5 / 5 | 57 of 2756 / 31 of 3120 |
| 10 More open and Back cycles | 10 / 28 | 14 / 29 | 7 / 11 | 74 of 1342 / 16 of 4098 |
| 3 alternating flings, expanded tools | 9 / 26 | 12 / 32 | 4 / 5 | 15 of 1364 / 13 of 1376 |
| 2 warm switches via history | 11 / 57 | 11 / 65 | 6 / 5 | 18 of 516 / 18 of 562 |

The 12 warm opens reported zero parses in each `rows built` event. First-frame ranges were 115–140 ms basic and 133–162 ms glass. Both chats had four messages. The periodic stream counters can include work before the trial. No reply was requested. In a separate three-cycle sample, median intended-vsync to completion on More opening was 10.6 ms basic and 16.2 ms glass. Drawer opening was 11.2 and 11.5 ms respectively. Frame intervals were about 8.34 ms, but the device’s reported deadline field grew across consecutive frames. Do not infer zero missed frames from the CSV. Compare with a frame timeline trace before changing rendering or attributing a regression to glass.

| Cases | Evidence still needed | Result |
| --- | --- | --- |
| JVM, helper and Compose cases in §4–5 | Compilation, unit results and physical instrumentation report. The helper ran on live counters. Its synthetic tests remain unrun. | Partial |
| Matched frames and typography | Identical synthetic transcript and confirmed app revisions in both classic themes and rendering paths | Partial |
| Remaining §2 fixtures and §3 configuration checks | Other agents, media, upgrade, enlarged text, dynamic colors, rotation, narrow and wide windows, accessibility and floating chat | Untested |
| Earlier fixes | Slow shimmer, in-motion sidebar and keyboard frames, long replies and selection retest | Partial |
| Platform fallback | Physical API 24, 31/32 and 33 devices, cold starts, enabled and disabled effects traces | Untested |
| Cost, paging and memory | Baseline `b57fddc7`, cold, long paged history, streaming, allocation and frame traces, memory soak | Partial |

Append one row per observed case with device, revision, mode, fixture, expected and actual outcome, evidence path and pass or fail. Keep incomplete rows open.

**Phase complete when** the matched surfaces pass visual comparison, differences are documented, behavior survives both rendering paths and there are no unresolved input, accessibility, history or performance regressions. The final removal of the two fallback themes belongs to the full-app handoff.

[Return to the phase index](README.md)
