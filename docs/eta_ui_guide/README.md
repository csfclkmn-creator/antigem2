# Bringing Eta’s design to AntiGem chat and Settings

**Implementation plan · Android · [Chat and history](#work-in-this-order) · [Settings redesign](08-settings.md) · [Settings design rules](08-settings/design.md) · [8.alpha](08-settings/alpha.md)**

Open the same conversation on the same phone in both apps. At default text size, the answer should wrap at the same words. As you scroll, the same amount of text should soften behind the header. Tap a control and the choices should grow out of it. You should still be able to pick an AntiGem project, review a diff and stop an agent without relearning the app.

[Eta by Mangi-11](https://github.com/Mangi-11/Eta/tree/0fbbd4b0b1a3559815bbc3f2cb830db529775e95) is the visual and interaction reference. This plan uses revision `0fbbd4b` and [Miuix](https://github.com/compose-miuix-ui/miuix) `0.9.5-rc06`. The [coding chat screenshot](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/docs/Screenshots/vibe_coding.jpg) illustrates the effect. Use the pinned source for measurements and behavior. Older screenshots show different controls.

AntiGem baseline `b57fddc7`. The [previous design guide](../ui_design.md) describes the earlier glass treatment and preferences. This plan supersedes those visual choices for chat and history. It describes future work. No phase has shipped as part of this document.

## What stays where

| Area | Match Eta | Keep from AntiGem |
| --- | --- | --- |
| Header | Floating circular controls, centered title, smaller second line, progressive blur | Project and agent status dot on the second line. Model stays in the composer. |
| Navigation | Sidebar symbol, More menu, New Message symbol and transitions | Existing back stack, new-chat callback, shortcuts, floating window controls |
| Feed | Bubble silhouette, readable open answers, type, spacing, work summaries, action row | Incremental rendering, history window, selection, code tools, approvals, embedded content |
| Footer | Glass shape, edge, shadow, fade into the canvas, action motion | Taller editor, model and quota, queue, voice and agent-specific controls |
| History | Selected row, header and search dock geometry | Overlay over a stationary chat, solid surfaces, titles by default, agent and folder menus, subagents, Teams, Jarvis, deep search and account actions |
| Appearance | Classic light and dark, Monet palettes and accents, pure black option | Android text scaling, app and chat preferences, language and accessibility |

**Theme decision.** Deprecate the entire old theme system. Eta is the only long-term appearance system. During development, keep the two existing defaults as private fallbacks for screens still using the old APIs. Keep Settings and its theme links operational throughout the [handoff](01-appearance.md). Retire the fallbacks once the last consumer has migrated. Wallpaper is out of the new design.

**Boundary.** Phases 0–7 cover chat, history and their appearance controls. [Phase 8](08-settings.md) extends the design to Settings, its nested pages, editors, setup flows and dialogs. [8.0A](08-settings/architecture.md) requires refactoring throughout that migration. [8.0B](08-settings/navigation.md) covers navigation in both windows, including standalone pages and their Back handlers. Keep AntiGem’s agents, storage, permissions and rendering engines. Scope shared styling changes to the intended callers.

**Release boundary.** These phases are internal milestones. Finishing the chat pass does not trigger a public release. Wait for the remaining app surfaces and final theme cleanup.

**Dependencies through Phase 7.** The app and probe share `libs.bundles.eta.chat` from [the catalog](../../gradle/libs.versions.toml). Use its Miuix UI, core, symbols, squircle, material, blur and glass APIs for the remaining surfaces and AndroidX Navigation Event for pane Back handling. Keep AntiGem’s existing Markdown, math, media, navigation and test infrastructure. The remaining phases need no planned Gradle edits. Group any newly discovered requirements before changing the classpath.

## AI workflow and phone testing

**Start every session by reading [PROGRESS.md](PROGRESS.md).** If it is missing, create it from the phase list below. Resume the first unfinished phase. If it is awaiting a phone test, check for the user’s response before doing more work.

1. **Track the work.** Mark the phase in progress. Update the tracker after each phase and before pausing or handing off. Record what changed, the files involved, checks run and their results, anything still unverified and the next action.
2. **Prepare the phone test.** Run the checks you can perform yourself. Use the phase’s exit check to write a short, numbered checklist for the user. Explain what changed, where to go on their phone, what to tap or swipe and what they should see or feel after each step. Mention any device-specific fallback.
3. **Wait for confirmation.** Save the checklist in the tracker, mark the phase **Awaiting phone test** and send it to the user in chat. Ask whether everything worked. Stop here until the user confirms. A successful build or silence does not count as confirmation.
4. **Handle the result.** If anything fails, record the issue, return to **In progress**, fix it and ask the user to repeat the affected checks. Once the user confirms, record their result, mark the phase **Complete** and continue to the next phase.
5. **Skip only when there is nothing to test on a phone.** For example, a documentation-only phase can proceed after its checks pass. Record **Phone test N/A** with the reason, mark the phase complete and continue without waiting. An unavailable device or unfinished feature is still untested.

For example, after implementing the blur switch, the AI could send this check.

> Please test the new blur control on your phone.
> 1. Turn on **Appearance → Blur effects** and scroll a long chat. On a supported Android 13+ phone, messages should soften behind the header while the title stays sharp.
> 2. Turn blur off and return to the chat. The header should stay readable without live blur, and your reading position should be unchanged.
> 3. On Android 12 or earlier, check that the switch explains why blur is unavailable and the basic header stays readable.
>
> Did the checks for your phone pass? If anything looked wrong, tell me which step and what happened.

## Work in this order

Each phase ends with a check. Keep the previous rendering path available during development until the last phase passes. Record measurements and exceptions with the change that introduces them.

| Phase | Deliverable | Ready when |
| --- | --- | --- |
| [0 · Baseline](#phase-0--capture-the-baseline) | Reproducible comparisons and integration check | The current actions, geometry and frame cost are recorded |
| [1 · Appearance and type](01-appearance.md) | Eta colors, typography, migration and preferences | Both apps match at defaults and upgrades retain explicit preferences |
| [2 · Glass and interactions](02-glass-and-interactions.md) | Shared rendering, fallback, popups and feedback | Turning blur off stops all sampling immediately |
| [3 · Chat frame and header](03-chat-frame.md) | Underlapping feed, centered project control, navigation | First and last rows, menus and back gestures work with the keyboard |
| [4 · Message rendering](04-messages.md) | Chat contents, work, tools and actions | Streaming, selection and history behave like the baseline |
| [5 · Composer and footer](05-composer.md) | Taller glass input, conditional controls and pickers | Drafts, uploads, queue and stop work at every editor height |
| [6 · Sidebar](06-sidebar.md) | Sliding history, search, filters and row actions | Every session and shortcut remains reachable |
| [7 · Verification](07-verification.md) | Side-by-side review and performance checks | Visual, behavioral and fallback cases pass on physical devices |
| [8 · Settings redesign](08-settings.md) | Feature refactoring, caller history, shared glass header, reorganized tasks, search, live previews and guided setup | Legacy code is accounted for, destinations remain reachable and the navigation, accessibility and performance cases have device evidence |

## Phase 0 — Capture the baseline

See [the baseline record](00-baseline.md) for the isolated debug build, current control measurements and remaining phone checks.

1. **Pin both sides.** Use the separate, Git-ignored checkout at `.references/Eta/` described in [AGENTS.md](../../AGENTS.md). Read [Eta’s dependency versions](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/gradle/libs.versions.toml), [AntiGem’s catalog](../../gradle/libs.versions.toml) and [Android configuration](../../app/build.gradle.kts). Keep the reference revision with the captures. Recheck values if changing library versions.
2. **Record comparable screens.** Use a physical Android 14+ phone supported by both apps. Match orientation, language, navigation mode, display size, Android font scale and system animation speed. Start at 100% app and chat text size, default density and classic colors. Capture light and dark at rest, halfway through scrolling, at the bottom, with the keyboard open, with a menu open and with history revealed. Use synthetic conversations. See the [fixture list](07-verification.md).
3. **Measure AntiGem’s differences before editing.** Record the one-line composer surface height excluding system bars, action sizes, editor line count, and jump button position. Save the current default header and a customized one. Inventory the conditional actions for each enabled agent, new and running chats, read-only chats and the floating window. Preserve each action’s callback, visibility rule and accessible label.
4. **Check the library in isolation.** Eta uses Kotlin 2.5.0. AntiGem pins 2.3.20. Resolve a debug build with the exact Miuix Android modules for UI, icons, material, glass and blur. Inspect Kotlin metadata, Compose dependency resolution, compiler compatibility and the merged manifest. Use [Phase 2](02-glass-and-interactions.md) for the API 24 constraint. Verify a small header, popup and input before introducing them into the feed. Keep navigation and preferences on the existing app APIs where possible. Document any necessary toolchain change separately.
5. **Measure current behavior.** Capture the [chat performance counters](../../app/src/main/java/ai/antigem/ui/chat/ChatPerf.kt), frame times and memory for the same scroll, history load, typing and streaming runs in Phase 7. Record the state of the draft, visible message key and scroll offset before each interruption.
6. **Track provenance.** When adapting Eta source, record the upstream file, revision, author, modification and date. Keep applicable GPLv3 notices and corresponding source with distribution. Retain Miuix’s Apache 2.0 notices and check individual font and icon licenses. Keep AntiGem branding. This plan requires no Eta runtime, account or service code.

**Exit check.** A reviewer can repeat the comparisons, identify intentional differences from the table above and verify the chosen dependencies on both the enhanced and basic rendering paths.

[Begin Phase 1 →](01-appearance.md)
