# 8.3–8.4 · Personal settings

[Phase 8](../08-settings.md) · [Shared shell](foundation.md) · [Next · Device tools](setup.md)

## 8.3 · Appearance

**Current target.** [8.alpha](alpha.md#appearance) supersedes the original 8.3 layout. Follow the [shared design rules](design.md) in both branches and every linked page. The original implementation record remains in [Progress](../PROGRESS.md#2026-12-16--83--appearance).

### What the user sees

Open directly to one card containing Theme & colors, Text size, Custom fonts and Glass & motion, then a Pets card. Each destination has a plain icon, title and chevron. Move the examples onto the pages where choices are made. Retire the old conversation mockup, empty-chat selector, artwork setting and chat emblem. Keep the featured home Theme link and the same mode state in the quick panel and onboarding.

- **Theme & colors** retains the paired day and night choices, System, saved accent and conditional Monet choices.
- **Text size** shows App or Chat with one sample and slider at a time. Keep App’s pending Apply and restart separate from the chat release commit.
- **Custom fonts** selects one of four targets before showing its sample, families and file actions. Preserve existing files and independent sizes.
- **Glass & motion** previews strength and anchored menu movement. Keep one global glass switch, independent menu animation and the [capability rules](alpha.md).
- **Pets** keeps the selected pet and Show pet, with title-only links to the collection, store, creation and behavior controls. See the [page-by-page plan](alpha.md#pets-inside-appearance).

### Pets and the store

Use `PetsSettingsScreen.kt`, `PetStoreScreen.kt` and the current built-in and pack edit branches. Keep the existing pet ID including the `pack:` form and preserve collection position.

- **My pets → Pet detail** (`PET_EDIT`). A bounded stage, Use, editable name, supported colors and Reset look. Try actions in place for speech, tap, work and mood states. Indicate which pet is active. Built-in and imported details share the same frame. Imported packs also have source and notes, art style, hue, saturation, brightness, speed, mirror, work animation, per-state own/borrowed mapping, export and confirmed deletion.
- **Behavior → Size & visibility** holds size, opacity and hiding with the keyboard. **Activity** holds wandering, frequency, sleep delay and reactions to agents. **Speech & feedback** holds bubble duration, effects and haptics. Demonstrate one action at a time. A Reset defaults confirmation names its scope.
- **Outside the app** explains overlay access before permission, shows effective status, when to show, and double-tap action. Return to this page after Android Settings. **Power** gives a one-line tradeoff for each existing preset, stillness, custom idle/movement frame rates and the current reason motion is limited.
- **Add a pet** offers pack import with inspection/error summary, the existing AI prompt flow with idea, agent, prerequisites, copy and start actions, and Pet store. **Pet store** (`PET_STORE`) has All / Installed / Updates, source filter, refresh and Add source. Detail shows a bounded preview, author, source, versions, stats, install/update/replace and Use. Keep sharing, repository links and deletion available. A failed source must not hide local pets. Decode visible thumbnails only.

**8.3 exit.** Change the palette from the quick panel, open Appearance, compare both text samples, toggle glass while scrolled, then return to an imported pet after browsing the store. No preview changes the current conversation. Verify accessibility and the unsupported-effects path.

## 8.4 · Chat, navigation and notifications

### Chat & navigation

Follow [8.alpha’s Chat & navigation plan](alpha.md#chat--navigation) and the actual arrangements in [Phase 3](../03-chat-frame.md) and [Phase 6](../06-sidebar.md). Each destination is one title-only link. Keep examples beside the choices that change them.

| Group | Destinations |
| --- | --- |
| Messages | Message details, Agent steps, Links, Math & diagrams, Message queue |
| Layout | Header shortcuts, Agent picker, Sidebar, Jump to bottom, Navigation pills |
| Shortcuts | Text size (Chat), Notifications & alerts, Custom commands |

Retain the queue’s Agents link and the existing controls, search keys and return paths. Separate downloads and agent instructions from the rendering choices. Preserve all header shortcuts and project/agent context when splitting the picker.

### Navigation pills

Start from `FloatingPillsSubScreen` and `SwitcherOverviewSettings.kt`. Follow the [four preview designs](alpha.md#navigation-pills). Keep a small canvas above each editing task. The user can see the consequence without leaving Settings.

1. **Handle & size** — floating vs right-edge style, collapsed symbol, appropriate handle or pill size, orientation and auto-collapse including Never. Show the active style’s controls only.
2. **Pages & order** — available chat, IDE, terminal, browser, notes, files, run, Teams and conditional pages. Preserve configured visibility and ordering. Use drag handles with accessible Move up/down actions. Retain existing required pages and constraints.
3. **Page overview** — enable, open with existing or separate pill, own size, large cards / fit screen / list, keep scroll position and two-finger tap. Show the layout with neutral thumbnails. Never capture real pages.
4. **Position & lock** — keep above the editor, lock position, show lock control, long-press lock and hold duration. Include the existing reset to right center with a clear preview. Avoid hiding the only way to unlock.

### Notifications

Move `attention/ChatAlertsSettings.kt` and the vibration controls from `AgentsSetupUi.kt` into one home destination. A sample “Waiting for you” banner illustrates the choices without dispatching a notification.

- **Chat events** — master, Needs you and Finished. Show when Android notifications are off and provide the existing system handoff.
- **Presentation** — banner, sound and pop-up with their actual availability. Distinguish app preferences from Android channel state.
- **Vibration** — chat finished and attention needed. A small description distinguishes the patterns. Avoid triggering a real event as a preview.
- **Also manage** — Teams quiet hours and Jarvis announcements link to their own pages. Keep separate event owners and permission models.

### Language

`LANGUAGE` opens directly on the installed languages in one card. Start each row with the native name and show direction, progress and selection. Keep search on the download page and language codes in details. Omit codes from both lists. Group **Download more languages** and **Create or import** in the next card. Finish with **AI replies** and its independent choice of agent default, app language or custom language. Use the shared anchored menu for each installed language and the Settings sheet for details.

| Child | Preserve and clarify |
| --- | --- |
| **Download more languages** | Community search, saved/offline catalog, refresh, progress, pack version, authors, update one/all, retry, source and reporting links. Download and switch are distinct decisions. |
| **Language details** | Origin, coverage, outdated count, authors, version, RTL, use, duplicate, view/edit texts, export/template/JSON, share and appropriate remove/delete. Explain when built-in or community content requires a copy. |
| **Texts** (`LANGUAGE_TEXTS`) | Preserve language ID. One query, missing/outdated/translated/all filter, part filter, source and editable translation. Keep placeholder and invalid-text warnings, per-entry save feedback and the return list offset. |
| **Create or import** | Start blank or from a copy. Name, native name, code, variant, description and authors. File or clipboard import with accepted, retained and refused count and Use now/Later. Retain AI translation prompt, clipboard and community submission paths. |

### Home screen

Use `HomeScreenSettings.kt` and the terminal launcher controls currently in Appearance. Keep these pages distinct from the in-app navigation pills.

- **Widgets** — miniature widget, add/status and launcher fallback. **Widget appearance** holds theme/wallpaper color source, solid/glass/clear background and Hide chat names. Use invented titles in the sample.
- **Chat shortcuts** — choose a chat and add an icon. **App icon menu** — recent chats and pinned script entries, with available slots and removal. Show examples of the icon and its long-press menu.
- **Scripts** — pick a script, choose foreground terminal/background behavior, name, add to widget or home, sort, refresh and remove shortcut. Show folder setup, hidden files and the active phone environment. Distinguish removing a shortcut from deleting a file.
- **Terminal icon** — show a separate icon and choose the existing AntiTerm or Termux appearance. Preview both name and icon, read effective launcher state and link from Terminal.
- **Shortcut security** — isolate link-key replacement and explain which existing shortcuts or widgets will need attention. Preserve confirmation. Jarvis, Antigravity voice and network shortcuts link to the owning feature.

**8.4 exit.** Find a former Appearance option by search, reorder a shortcut with TalkBack, change a queue option, return from Android notification settings, reopen a filtered translation and inspect the launcher sample. Check long localized names at enlarged scale. Preserve actual callback behavior and return destinations.
