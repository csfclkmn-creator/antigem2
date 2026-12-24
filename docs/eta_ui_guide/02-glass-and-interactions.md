# Phase 2 · Glass, menus and touch feedback

**8.alpha update.** [Glass & motion](08-settings/alpha.md) moves the one global switch to a dedicated page, adds strength and makes menu animation independent of capture on capable phones. Follow its fallback matrix for menu motion. The previous art preference becomes dormant.

[Plan](README.md) · [Previous · Appearance](01-appearance.md) · [Next · Chat frame](03-chat-frame.md)

**Goal.** Scrolling content moves behind sharp controls. A single switch removes the expensive rendering work everywhere it is used. The same menu opens from the same button on an older phone.

Reference [GlassBackdrop](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/GlassBackdrop.kt), [TopBarBackdrop](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/TopBarBackdrop.kt), [TopLayer](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/TopLayer.kt), [AgentAppTheme](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppTheme.kt), [GlassSpinnerPreference](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/GlassSpinnerPreference.kt) and [Miuix glass](https://compose-miuix-ui.github.io/miuix/guide/glass). Start from [ChatGlass](../../app/src/main/java/ai/antigem/ui/components/ChatGlass.kt), [ChatMenu](../../app/src/main/java/ai/antigem/ui/components/ChatMenu.kt) and [BouncyOverscroll](../../app/src/main/java/ai/antigem/ui/components/BouncyOverscroll.kt).

## 1. One global “Blur effects” control

Eta’s `progressiveBlurEnabled` gates its edge bands. AntiGem’s switch has a wider job. It must also disable sampling behind individual buttons, the editor, popup transitions, sheets, dialogs and both ends of the history pane.

1. Save one app-wide boolean in the appearance preferences. Expose it in the existing Appearance section with a short explanation that disabling blur can improve scrolling. Tag it for Settings search. Use the same state in every chat window and overlay, including after activity recreation.
2. On first migration only, map Liquid to on where supported and Frosted or Solid to off. Default to off on devices reporting low RAM, with manual opt-in on supported devices. Keep the picker, art and marker preferences independent. Avoid competing controls for the same behavior.
3. Resolve **requested** separately from **available**. Use live glass only with the switch on, Android API 33+, runtime shader support and hardware acceleration. On unsupported devices show an unavailable explanation. Preserve the saved choice if the current window temporarily cannot draw effects.
4. Preserve AntiGem’s minimum API 24. The pinned glass AAR declares 24 and its transitive blur AAR declares 33. Follow the [library compatibility instructions](https://compose-miuix-ui.github.io/miuix/guide/glass) for the narrowly scoped `tools:overrideLibrary="top.yukonga.miuix.kmp.blur"` declaration. Verify the merged manifest. The override resolves the packaging conflict only. Isolate all shader creation and calls behind the capability check, including initializers, previews and popups. Block adoption of this version if a cold launch fails on the minimum API.
5. Change mode in place. Switch the backing paint, detach capture layers, invalidate stale samples and cancel their observers. Preserve popup selection, list anchor, editor focus, keyboard and application state. The basic path must work without creating a backdrop, compiling a shader or polling a frame clock.

| Surface | Supported and on | Unsupported or off |
| --- | --- | --- |
| Chat header, history header and dock | Progressive blur and tinted fade | Eta’s themed gradient band with a readable control backing |
| Composer, floating controls | Thin glass, stroke, shadow | Opaque themed container with fine rim and the same outline |
| Menus and sheets | Live scene sample and anchored motion | Solid panel, same placement, scale and fade without blur |
| Messages and editor contents | Sharp native content | Identical content and dimensions |

## 2. Separate the drawing layers

1. **Page.** Draw an opaque chat canvas and the scrolling list. Record that content once for the header, composer and jump button where their coordinate spaces allow. Give the sidebar an independent source. A background from one pane must never leak into the other.
2. **Controls.** Draw the bar’s blurred band first and float its buttons over that band. Apply effects only to the sampled backing. Draw labels, caret, selection handles, status dots and icons afterward. Keep shadow outsets outside clips. Never apply `Modifier.blur` to the list or the whole editor.
3. **Scene.** For a menu, record the finished page, including its controls, below the overlay host. Keep the host out of its own source. Reuse Eta’s `DemandSceneBackdrop` pattern. Start sampling on demand, paint the correct surface while coordinates attach and stop after idle. Eta uses a 350 ms idle threshold checked every 250 ms while active. Stop immediately on blur-off or disposal.
4. **Bounds.** Track window coordinates on layout, keyboard changes, rotation and pane movement. Clip a sample to the right pane and current window. Discard detached coordinates. Embedded Android views or videos may have no useful sample. Fall back to an opaque backing locally instead of copying the screen.
5. **Work budget.** No full-window bitmap snapshots, per-message blur layers or active scene capture while all menus are closed. Only keep a page sample while visible controls need it. Switch off sampling under a fully covered route.

### Match Eta’s chat header and sidebar bands

Use `progressiveTextureBlur` with a rectangular shape, 32 dp maximum radius, curve 0.25 and 20 dp overhang. Blend the relevant surface tint at 20%. Overlay the following alpha stops on the sampled result. The positions run from the top down.

| Band | Position → opacity |
| --- | --- |
| Top | 0 → 50%, 0.25 → 44%, 0.50 → 32%, 0.75 → 16%, 0.90 → 5%, 1 → 0% |
| Bottom of history | 0 → 0%, 0.10 → 5%, 0.25 → 16%, 0.50 → 32%, 0.75 → 44%, 1 → 50% |

The fade is spatial. Moving text supplies the movement. Do not vary the blur radius with fling speed. The [chat footer](05-composer.md) has its own gradient and glass capsule.

## 3. Make options open from the tap

1. Wrap each trigger with a remembered anchor keyed to the control and conversation. Measure its window bounds, corner radius and icon or selected value. Place one overlay host above chat and history in each window. Keep the popup in the same window as its trigger.
2. For More, model, effort, attachment and history actions use `GlassTransformPopup`. Pass a copy of the trigger’s visual content, hide the original visually during handoff and expand into the measured panel. For a value row, use the dropdown variant with separate row and value bounds. Its position and size move on separate springs as corners grow from 4 to 24 dp.
3. Measure the menu against available space above and below the anchor, excluding cutouts, navigation and the keyboard. Constrain height and scroll internally. Keep a selected item visible. Fall back to a sheet if labels or actions will not fit. Never dismiss a keyboard merely to make room for a short menu.
4. Draw checkmarks for current choices, preserve disabled reasons and use destructive colors sparingly. Trigger the existing callback once. Keep the overlay mounted through the reverse animation. Cancel safely if its conversation vanishes. Repeated taps must never stack copies.
5. Handle outside tap, Android Back, keyboard Escape, D-pad and focus restoration. Hide the covered content from accessibility while modal. An interrupted back gesture returns to the current selection. Keep a plain, focusable menu for basic mode if the library still applies transition blur with a null backdrop.
6. Respect system motion preferences. With animations disabled, use the final geometry immediately, restore focus and still perform dismissal cleanup. A disabled animation must never leave an invisible tap target.

## 4. Coordinate motion and haptics

| Event | Feedback |
| --- | --- |
| Value dropdown opens, choice accepted | `ContextClick` on open, `Confirm` on selection |
| Long press on a message or session | One `LongPress` when the menu appears |
| Successful copy | `Confirm` after the copy succeeds |
| Binary effort change | `TextHandleMove` once |
| User fling hits a list edge | One light `TextHandleMove`, rearm after moving away |
| User flips a supported switch | `ToggleOn` or `ToggleOff` |

Use Compose’s platform haptic feedback. Respect system settings. Let a control with built-in feedback own the event. Avoid direct vibrator calls, per-token vibration, repeated edge buzzing and feedback during programmatic scrolling. Use one overscroll owner per list. If retaining AntiGem’s bounce, verify the nested scroll connection receives the remaining fling velocity before adding a boundary cue.

**Exit check.** Scroll a numbered list under every band. The digits fade progressively and the controls stay sharp. Toggle blur during a stream and with a menu open. In basic mode a trace shows no glass capture or blur effects, and all anchors, keyboard navigation and focus return still work.

[Next · Chat frame →](03-chat-frame.md)
