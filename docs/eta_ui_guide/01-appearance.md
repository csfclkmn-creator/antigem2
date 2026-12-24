# Phase 1 · Appearance and typography

[Plan](README.md) · [Next · Glass and interactions](02-glass-and-interactions.md)

**Goal.** Use Eta’s exact default colors and type sizes. Get the opaque version right first. A screenshot taken with blur disabled makes a wrong gray or an extra line of text easy to spot.

Read [AgentAppTheme](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppTheme.kt), [AppearanceSettings](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/data/model/AppearanceSettings.kt), [appearance controls](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/AppearanceSettingsScreen.kt), [MarkdownStyle](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownStyle.kt) and [EtaFonts](https://github.com/Mangi-11/Eta/blob/0fbbd4b0b1a3559815bbc3f2cb830db529775e95/app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaFonts.kt). For the defaults behind those calls use `Colors.kt` and `TextStyles.kt` from the [pinned Miuix UI sources](https://repo.maven.apache.org/maven2/top/yukonga/miuix/kmp/miuix-ui-android/0.9.5-rc06/miuix-ui-android-0.9.5-rc06-sources.jar).

## 1. Replace the color source

1. At [GeminiTheme](../../app/src/main/java/ai/antigem/theme/Theme.kt), keep window handling, system dark-mode detection, language, RTL, clipboard and text configuration. Resolve one persisted appearance state before the first frame. New installs follow System, with Monet off, Tonal Spot, System accent, pure black off and scale 1.00.
2. Map System, Light and Dark to Miuix’s matching `ColorSchemeMode`. Use `MonetSystem`, `MonetLight` or `MonetDark` when dynamic color is on. Use `ThemeColorSpec.Spec2025`. Keep the system mode live across configuration changes.
3. Provide the resolved Miuix scheme at the root. Bridge it into Material 3 and [AppColors](../../app/src/main/java/ai/antigem/theme/Color.kt) from the **same** value for migrated surfaces. Map surface, text, outline, accent, containers and error by role. Keep semantic success, warning, diff and agent identity colors distinguishable. Use the temporary compatibility layer below for remaining consumers. Retain the terminal’s existing color adapter without redesigning it.
4. Inside the chat and history host, apply Eta’s `resolveHomeChatColors` once. Supply that result to both Miuix and Material children, including popup hosts. Resolve the window background and system icon contrast before the transition. A menu must never pick up the base scheme while its anchor uses the chat scheme.
5. Derive cached brushes and text styles from the actual color values. Miuix can mutate a color object in place. Recheck a live switch with a code block, popup and drawer on screen.

### Classic scheme after the chat override

| Role | Light | Dark |
| --- | --- | --- |
| Reading canvas · `surface` | `#F7F7F7` | `#141414` |
| `background` | `#FFFFFF` | `#141414` |
| History pane · `surfaceVariant` | `#F3F3F3` | `#1C1C1C` |
| Cards and code · `surfaceContainer` | `#FFFFFF` | `#242424` |
| User bubble · `surfaceContainerHigh` | `#F0F0F0` | `#292929` |
| `onSurface` | `#000000` | `#F2F2F2` |
| Summary / action ink | Black at `0x99` / `0x66` alpha | `#F2F2F2` at 65% / 48% |
| Primary | `#3482FF` | `#277AF7` |
| Outline / divider | `#D9D9D9` / `#E0E0E0` | `#404040` / `#393939` |

Use the library scheme for all other values. The classic dark override applies when Monet is off and base surface luminance is at most 0.004. Miuix’s base black surface otherwise makes the chat too dark. The light chat canvas is a shade darker than the white cards. Compare flat patches outside shadows and glass.

## 2. Implement all Eta color variants

1. Offer Monet as one switch. Show the palette, accent and pure black choices together when enabled. Remember their values while hidden.
2. Support all ten styles in Eta order — Tonal Spot, Neutral, Vibrant, Expressive, Rainbow, Fruit Salad, Monochrome, Fidelity, Content and CMF. Persist stable keys so reordering labels cannot change a saved choice.
3. System accent with Tonal Spot passes no explicit seed. With other styles use the platform dynamic primary for the resolved mode. For explicit accents use the following **seed** colors. Let Miuix generate the final roles.

| Blue | Purple | Pink | Red | Orange | Yellow | Green | Teal |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `#4285F4` | `#7C4DFF` | `#E91E63` | `#EA4335` | `#FF5722` | `#FBBC04` | `#34A853` | `#00BCD4` |

4. In light Monet, take the pane color from `surfaceContainer`. In dark Monet, keep the generated canvas and interpolate halfway from it to `surfaceContainer` for the pane. In **dark Monet with pure black enabled**, set background and surface to black and interpolate 75% from black toward `surfaceContainer` for the pane. Use Compose color interpolation. Pure black has no effect in classic or light mode.
5. Use the platform palette only where available. On older systems verify the pinned library’s fallback. If no system seed is available, use Eta’s Blue seed for generation. This is a compatibility choice for AntiGem.

## 3. Deprecate now and remove after the last consumer moves

**The final app uses Eta Light, Eta Dark, System and the Eta variants above.** Retire the legacy picker, custom palette engine and wallpaper renderer. The two fallback palettes below exist only to keep unfinished screens usable in internal builds.

| Stage | What the user sees | What the old code does |
| --- | --- | --- |
| A · Introduce Eta | Chat and history use Eta immediately. Unmigrated screens still open. | Freeze new legacy theme work. Keep old reads and working links while building the replacement. |
| B · Connect existing controls | The current Themes route and quick panel show Eta controls using the existing layout. System, Light and Dark update every window. | Route selections to one appearance state. Keep just two internal defaults for missing legacy roles. |
| C · Retire old choices | Only Eta and its variants can be selected. Wallpaper controls disappear. | Stop loading custom presets, fonts and wallpaper. Keep adapters for active callers. |
| D · After the rest of the app migrates | All screens use the same appearance system. | Remove the adapters, both temporary defaults and unused legacy resources after the checks below. |

1. **Bridge reads before pruning.** [ThemeManager](../../app/src/main/java/ai/antigem/theme/ThemeManager.kt) currently resolves separate IDs. Preserve the public reads used by existing screens, including current name, darkness, color roles and scheme. Translate the new scheme first. For roles still missing, use [BuiltInThemes](../../app/src/main/java/ai/antigem/theme/AppTheme.kt) defaults `antigem_light` and `discord` according to resolved darkness. Keep them out of the Eta picker. Never let fallback colors enter the chat palette.
2. **Make upgrades repeatable.** Preserve Light, Dark or System, independent text sizes and agent preferences. Initialize Eta’s classic mode once when no Eta selection exists. Store a migration version only after the new preferences are saved. Old custom, deleted or unknown IDs must resolve safely on restore. Keep old IDs and user-owned files dormant for rollback. Never delete user pictures or theme files.
3. **Hand off the controls atomically.** Keep the existing [Settings route](../../app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt), [ThemeGallery](../../app/src/main/java/ai/antigem/ui/settings/ThemeGallery.kt) and [ThemeQuickPanel](../../app/src/main/java/ai/antigem/ui/settings/ThemeQuickPanel.kt) reachable. Wire them to the same Eta selections and summary before pulling the old choices. Verify switching both ways with the drawer open. No empty gallery, stale title or second theme writer. Check [ThemeMcp](../../app/src/main/java/ai/antigem/theme/ThemeMcp.kt) and restore entry points. Map supported choices and report retired operations clearly.
4. **Remove wallpaper from the rendering path.** In stage A, detach wallpaper, custom font, transparency and bitmap-cache branches from chat and history. In C, after the old controls are disconnected, stop startup loads in [AntiGemApplication](../../app/src/main/java/ai/antigem/AntiGemApplication.kt) and make remaining [ThemeExtras](../../app/src/main/java/ai/antigem/theme/ThemeExtras.kt) and [ChatWallpaper](../../app/src/main/java/ai/antigem/theme/ChatWallpaper.kt) callers return safe opaque defaults. Verify zero wallpaper decodes. A future wallpaper feature would be a separate decision.
5. **Keep independent controls.** Preserve [ModernUi](../../app/src/main/java/ai/antigem/theme/ModernUi.kt) preferences for agent picker, markers and filters. [8.alpha](08-settings/alpha.md) retires welcome art and separates menu motion from blur. Map surface preferences to the [single effects switch](02-glass-and-interactions.md). The old picture blur value must never drive live blur.
6. **Defer physical deletion.** After the later Settings and app migrations, audit active references to the old manager, built-ins, theme tools, wallpaper, gallery, quick panel, terminal colors, settings search, backup and deep links. Require working replacements and no callers dependent on a fallback ID before deleting code or packaged assets. Retest fresh launch and upgrade with an unknown ID. This last step is outside the chat milestone.

## 4. Match the type on the same device

Use Miuix’s default system family and weight unless specified. Its `body1`, `body2`, `footnote1` and `footnote2` are 16, 14, 13 and 11 sp. Values below are **size / line height in sp**. “Inherit” means use the original Miuix style without inventing a line height.

| Element | Size / line | Detail |
| --- | --- | --- |
| Conversation title | 15.5 / 19 | SemiBold |
| Project line in the model subtitle slot | 11.5 / 14 | Regular |
| User text | 16 / 23 | Body 1 |
| Assistant answer | 16 / 25 | Letter spacing 0.1 sp |
| Thinking | 13.5 / 21 | Letter spacing 0 |
| Headings H1, H2, H3, H4–H6 | 20 / 28, 18 / 26, 16.5 / 24, 16 / 24 | Bold, H1 tracking −0.2 sp and H2 −0.1 sp |
| Thinking headings | 14 / 21 | Bold |
| Fenced code in answer / thinking | 13 / 20, 12 / 18 | JetBrains Mono, no ligatures |
| Table in answer / thinking | 14 / 21, 13 / 19 | Inherit body family |
| Work summary | 13.5 / inherit | Body 2 |
| Editor and hint | 16 / 22 | Body 1 |
| Effort chip | 12.5 / 16 | Footnote 1 |
| History title / subtitle | 15.5 / inherit, 12 / inherit | Medium when selected, otherwise Normal |
| History section label | 13 / inherit | Medium |

1. Reproduce Eta’s centered line-height alignment with no trimming on prose, code, bubbles and editor. Use the same non-ligature JetBrains Mono regular and bold faces with their license and system fallback for missing glyphs. Compare code containing `!=`, `->`, wide characters and emoji.
2. Leave Android’s density and font scale intact at 100%. Eta’s optional 80–110% density preference changes both dp and sp. AntiGem’s existing text preferences are independent. Keep default density at 1.00 and avoid introducing another multiplier.
3. Keep [AppFontScale](../../app/src/main/java/ai/antigem/theme/AppFontScale.kt) for header, editor, menus, sidebar and dialogs. In the message subtree keep [ChatScreen](../../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt)’s existing calculation — effective activity font scale divided by the applied app factor, multiplied by the chat factor. Apply it once. Test a popup in a separate window. Respect explicit saved sizes after an upgrade.
4. Localize controls with existing strings where possible. Tag every new appearance control at its declaration per [AGENTS.md](../../AGENTS.md) with `SettingsSection.APPEARANCE` and its plain `L.…` title. Remove stale search results alongside retired controls. Keep the rest of Settings as it is.

**Exit check.** Compare the table’s resolved colors and type against Eta in both modes. Switch mode without reopening chat, reload with a legacy wallpaper, restore twice and test non-default app and chat sizes independently. No theme flash, wallpaper work, duplicate scaling or lost preferences.

[Next · Glass and interactions →](02-glass-and-interactions.md)
