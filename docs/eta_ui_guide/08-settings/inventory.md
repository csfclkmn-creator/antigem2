# 8.0 · Settings routes before migration

[Progress](../PROGRESS.md) · [Coverage map](acceptance.md#coverage-map) · [Return cases](navigation.md#return-cases) · [Refactoring](architecture.md)

Source baseline on 16 December 2026, before 8.0A. Read paths under [ai/antigem](../../../app/src/main/java/ai/antigem/). This ledger supplements the coverage map with the old entry and state contracts. Add the destination and any moved row IDs to that map as each feature migrates. Keep the enum names and storage keys stable.

## How to follow a route

- The **parent** column is the old arrow and system Back destination for both ordinary and direct entry. H means `MAIN`. The home rows are also the usual callers for H unless specified. Other callers are listed separately. A dash in the last column means no independent static row tag identified. Other entries give existing tag anchors or families by title, with suffixes of the actual `L` keys where useful. Keep every tag in the named body, including its hint, keywords, agent page and Jarvis key. The generated index remains authoritative.
- In 8.0B follow the actual caller on ordinary navigation, including cross-links. At **any direct entry**, Back after resolving local UI exits to the invoking window visit. Done closes the whole Settings visit after guards. Keep the indicated parent for breadcrumbs and fallback. On a search result Back returns to results, then to the original page. A child first returns to its result. Explicit clone and open and mandatory restart are separate handoffs.
- Unless qualified, the page is available ordinarily. A conditional action stays conditional on its own page. The migration owner is the section heading and linked feature plan. Manager jobs survive navigation. Page-local filters, scroll, tabs, editor state and confirmation targets need their own visit identity even when the same screen appears twice. Keep credentials, file contents and callbacks out of saved navigation state.

### Entry sources outside the section switch

| Caller | Target before migration | Return or dependency to preserve |
| --- | --- | --- |
| `ChatScreen` → history gear | H via `ChatSettingsOverlay` | Open drawer, filter, selected chat and scroll. Palette opens `ThemeQuickPanel` separately. |
| Accounts dialog | ANTIGRAVITY, CLAUDE, OPENCODE, CODEX, DSH | Closes drawer. Preserve each agent's own actions and login state. |
| Chat setup, update and account actions | AGY_CLI, Claude ACCOUNT, OpenCode SERVER, Codex ACCOUNT, DSH SERVER, LOCAL | Install actions can already have started a job. Reopening a destination must never repeat it. |
| Permissions strip, slash commands, provider errors | COMMANDS, Claude MCP or DEFAULTS, CODEX or Codex MCP, OpenCode PROVIDERS, DSH or its MCP / PROVIDERS | Preserve exact agent and target, including a second request while Settings is open. |
| PC quick sheet / chat setup, first setup in Main | CONNECT_PC or SERVERS | Keep the invoking setup step. App font restart independently requests APPEARANCE once. |
| Main and floating Terminal gears, chat terminal, Network settings / certificate, pet actions | TERMINAL, NETWORK_INTERCEPTOR, PETS | Several paths force Chat first. N06–N07 require the original session or pane. |
| `HomeLinks.Target.Settings` → `HomeRouter` | `antigem://settings/<section>` uppercased or MAIN | Keep signed link handling and existing string callers. The router requests Chat first. |
| Jarvis launcher, overlay, panel, command center, quick settings | JARVIS, JARVIS_AGENT, JARVIS_SETUP, JARVIS_LISTEN | `JarvisController.requestSettings` closes the panel and requests Chat when attached. |
| `JarvisMcp.openSettings` / `JarvisAppGuide.settingsPages` | Name, title, partial match, then aliases including font, dark_mode and approvals | The old lists exclude CLAUDE_PAGE, TERMUX_ONLY and disabled DONATE. The guide also excludes MAIN. Neither list supplies arbitrary entity IDs. Preserve valid shortcuts and reject unavailable pages at presentation. |
| `ManageSpaceActivity`, Android permission and document pickers | Independent storage / system UI | Keep Android's caller, selected URI and pending operation. Do not replay a permission, destructive action or install on return. |

### [Home and personal settings · 8.1–8.4](personal.md)

| ID | Parent | Current body, extra callers, conditions and state | Search anchors |
| --- | --- | --- | --- |
| MAIN | exit | MainSettingsMenu, hoisted lazy list, search pill and window hints | Search overlay only |
| THEMES | H | ThemesSubScreen, quick panel shares persisted mode | colorTheme |
| APPEARANCE | H | AppearanceSubScreen, ThemeGallery, ModernUiCard. App size restarts, chat size live. Preserve Monet-dependent palette, black and accent, jump dialog, grouping threshold, header order, launcher choices and blur capability | appTextSize, chatTextSize, monet, effects, groupAgentSteps, showMessageStats, jumpToBottomButton, chatHeaderIcons, launcherIconNameStyle |
| FLOATING_PILLS | APPEARANCE | FloatingPillsSubScreen and switcher overview. Order, orientation, lock, handle and position reset | collapsedIcon, customizeIconsOrder, pageOverview, longPressLockDuration |
| STEM_RENDERING | H | StemRenderingScreen, bundle installation, renderer choice and examples | offlineBundle, whatToUse, guideSyntaxAndLiveExamples |
| MESSAGE_QUEUE | AGENTS | MessageQueueSettings, enabled-only timing, persist and pause rules | enable, automatic, delay, persist, pauseError, pauseStop |
| PETS | H | PetsSettingsScreen, floating pet link, list anchor, import / create, device overlay permission and reset | showPet, effects, restoreDefaults, showOutside, importPack |
| PET_EDIT | PETS | PetEditScreen or PackEditScreen, built-in ID or pack ID prefixed with `pack:`. Removal returns to Pets | Dynamic built-ins only |
| PET_STORE | PETS | PetStoreScreen, source, installation and collection state | — |
| LANGUAGE | H | LanguageScreen, installed and downloadable packs, import, create, translation and AI language | appLanguage, newLanguage, getMore, aiReplies, translateWithAi, dynamic language IDs |
| LANGUAGE_TEXTS | LANGUAGE | LanguageTextsScreen, language ID, filter, edit and copy to a new language | Requires an ID |
| HOME_SCREEN | H | HomeScreenSettingsCard, widget, shortcut, script, appearance, privacy and link-key replacement | widgets, shortcuts, scriptsShortcuts, hideChatNames, linkKey |

### [Device tools · 8.5](setup.md) and [Connections and Terminal · 8.6–8.7](runtime.md)

| ID | Parent | Current body, extra callers, conditions and state | Search anchors |
| --- | --- | --- | --- |
| ADB_CONNECT | H | AdbConnectScreen. Automation, X11, REA and Android dev link here. Method, pairing, Shizuku, root and grants | installAdb, pairThisDevice, reconnectAutomatically, allowAntigemRoot |
| ANDROID_AUTOMATION | H | AndroidAutomationScreen, accessibility and capture consent, optional ADB | accessibilityService, screenshots, shellAccessOptional, thenAddTheMcp |
| NETWORK_INTERCEPTOR | H | NetcapSettingsScreen, Network direct link. Capture selection, installer, certificate and access prompts | appsToCapture, allowAgentsStart, showSecrets, certificate, rootTitle |
| REA | H | ReaScreen. MCP presets and groups link here. Manager job, live terminal, access, website setup, remove confirmation | setupFiles, install, toolGroups, checkItWorks, removeRea2 |
| REA_GROUPS | REA | ReaGroupsScreen, also from agent MCP. Group ID, tool selection, refresh and reset | newGroup, refreshTools, resetAllGroupsToTheDefaults |
| ANDROID_DEV | H | AndroidDevScreen, hidden on x86_64. Component selection, task output, ADB and plugin links, removal | setupFiles, install, buildATestApp, freeSpaceRemove |
| SERVERS | H | ServersSubScreen or active-PC notice. Terminal, Termux notice, Troubleshoot and first setup link here. Profile, mode, tunnels, SSH, addresses and paths share an unsaved snapshot. Preserve typed cleartext, key, delete and restart guards | agentsRunOn, saveAsProfile, serverAddresses, sshAccess, securityTokenHeaderObfuscation, portForwardsServerThisPhone, ubuntuChroot, deleteAllAppDataFactoryReset |
| UBUNTU_CHROOT | SERVERS | ChrootManageScreen, chroot build, selected install path or active install. Folders, mounts, packages, exports, root prompts and typed delete. Terminal used to dismiss Settings | sharedFolders, restartBridge, mounts, packages, backupRestore, deleteThisUbuntu |
| CONNECT_PC | H | ConnectPcScreen, setup, quick sheet or Servers notice. Pairing, selected PC and disconnect | connectToPc, addAPc |
| GITHUB | H | GitHubScreen, effective runtime, sign-in, identity and repo. Clone and open activates project and closes Settings | installGithubCli, signInToGithub, account, commitIdentity |
| TERMINAL | H | TerminalSubScreen, gear. Remote forces SSH. Local SSH draft, terminal preferences and ExtraKeysEditor. Launch Terminal Now used to leave Settings mounted | useTerminalViaSsh, fontSize, cursorStyle, scrollbackBuffer, extraKeysAndShortcuts, characterBasedInput |
| TERMUX_SUPPORT | H | TermuxSupportMenu, replaced by X11 on local chroot | — |
| TERMUX_API | TERMUX_SUPPORT | TermuxApiSubScreen, companion / built-in mode, command output | builtIn, antigemsTermuxApiApp |
| X11_DESKTOP | TERMUX_SUPPORT or H on local chroot | X11DesktopScreen, server state, setup and ADB link | termuxX11App, desktop, startTheDesktop, setUpManually |
| TERMUX_ONLY | H | Notice replaces TERMUX_SUPPORT, TERMUX_API, BACKUPS and GITHUB on local chroot. Keep requested title and link to SERVERS | Excluded |
| UTILITIES | H | utilityRows is empty. No home row. Old search can still list the empty page | — |

### [Agents and extensions · 8.8–8.9](agents.md)

Agent roots formerly sit on home. Require enabled membership and the corresponding backend for a backend page. The four page enums have separate search page identities and use the literal enum name on static tags. Keep project, account, provider, model, tool and plugin IDs scoped to the correct agent. Keep JSON and key drafts in their editor. Do not restore secrets into route arguments.

| ID | Parent | Current body, extra callers, conditions and state | Search anchors |
| --- | --- | --- | --- |
| AGENTS | H | AgentsSettingsPage, also Troubleshoot. Enabled set and apply dialog. Notifications move to their own task | chatNotifications, needsYou, finished, banner, soundAndPopUp, vibrate |
| GLOBAL_CONTEXT | AGENTS | GlobalContextScreen, instruction draft | builtInContext, yourContext |
| AGENT_MEMORY | AGENTS | AgentMemoryScreen, agent scope and memory editor | agentMemory, useWith, saveChatHistory, memories |
| AGENT_HISTORY | AGENT_MEMORY | AgentHistoryScreen, saved chat selection and bulk removal | removeAllSavedChats |
| EGM | AGENTS | EgmScreen, installer, reviewers, report folder and removal | install, goldfishReviewers, instructions, removeEgm |
| ANTIGRAVITY | H | AntigravitySettingsMenu, AGY enabled for this branch | — |
| AGY_CLI | ANTIGRAVITY | Agy CLI and account cards, also Troubleshoot and update. Install job, sign-in, account selection, hub, browser and uninstall | antigravityCliAgy, account, savedAccounts, websocketConnection, uninstallAntigravityCli |
| AGY_CLOUD | ANTIGRAVITY | AgyCloudSettingsCard, enabled-only projects and connections | cloudAgents, cloudProjectsRepos, connectionsGithubDrive |
| AGY_VOICE | ANTIGRAVITY | AgyVoiceCallSettingsCard, tile and overlay permission | callFromAnywhere, floatingCallWindow |
| COMMANDS | ANTIGRAVITY | CommandsSubScreen, also chat. Global and project rules, approval scope, grant edit / remove and service error | artifactReviewPolicy, securityPresets, terminalSandboxIsolation, granularPermissionGrants, projectOverridesInheritance, defaultApprovalScope |
| MCP | ANTIGRAVITY | McpSubScreen. Server name, JSON / structured edit, presets, catalog, test, delete and REA links | testRefresh, addServer, browseMcpCatalogMarketplace1Click, quickPresetsTemplates, dynamic names |
| SKILLS_PLUGINS | ANTIGRAVITY | SkillsAndPluginsSubScreen, scope, catalog and install / delete status | store, addSkillsFromGithub, installAPluginFromGithub |
| CLAUDE | H | ClaudeSettingsGroup, account, config, backend and prefs | Enum pages below |
| CLAUDE_PAGE | CLAUDE | ClaudeSettingsScreen. ACCOUNT, DEFAULTS, PROVIDERS, PERMISSIONS, MCP, PLUGINS, SKILLS, MEMORY, ADVANCED | account, defaultModel, addAProvider, addARule, quickPresets, addAMarketplace, instructionsClaudeMd |
| OPENCODE | H | OpenCodeSettingsGroup, backend and connected providers | Enum pages below |
| OPENCODE_PAGE | OPENCODE | OpenCodeSettingsScreen. SERVER, DEFAULTS, PROVIDERS, MCP, SKILLS | restartOpencode, approvals, yourProviders, connect, models, quickPresets |
| CODEX | H | CodexSettingsGroup, account, providers and rate limits | Enum pages below |
| CODEX_PAGE | CODEX | CodexSettingsScreen. ACCOUNT, USAGE, PROVIDERS, PERMISSIONS, MCP, PLUGINS, SKILLS | codexCli, switchToChatgpt, approvals, addAProvider, quickPresets, addAMarketplace |
| DSH | H | DshSettingsGroup, backend and approvals | Enum pages below |
| DSH_PAGE | DSH | DshSettingsScreen. SERVER, PROVIDERS, MCP, PLUGINS, SKILLS, BROWSER, PERMISSIONS | deepseekHarness, stopWhenIdle, customProviders, quickPresets, installAPlugin, responseTimeout |
| LOCAL | H | LocalAgentSettingsScreen, enabled on-device agent, model selection and downloads | chatSettings |
| WEBVIEW_EXTENSIONS | H | WebViewExtensionsScreen, also REA and Android development. Repo and plugin details, import and removal, refresh MCP after changes | repositories, installZip, hostYourOwnRepository, githubRepository |
| SLASH_COMMANDS | H | CustomSlashCommandsScreen, command draft, delete and restore | addCommand, restoreDefaults |

### [Jarvis and Teams · 8.10](assistants.md)

The Jarvis hub waits for controller attachment. Each JARVIS_ child maps to the matching suffix of JarvisSettingsPage and renders JarvisSettingsSectionPage. Retain literal Jarvis keys on tagged rows and existing approval rules.

| ID | Parent | Current body, conditions and state | Search anchors |
| --- | --- | --- | --- |
| JARVIS | H | JarvisSettingsScreen, enable, voice side and chats | turnOnJarvis, floatingButtonVoice, jarvisChatsInTheChatList |
| JARVIS_AGENT | JARVIS | Selected agent and model, disabled-agent warning | — |
| JARVIS_PERSONALITY | JARVIS | Persona and instructions | jarvisSpeaksAs, aboutYouAndExtraInstructions |
| JARVIS_SETUP | JARVIS | Enabled only, MCP, grant and skill steps | n1AddTheJarvisMcpServer, n2LetJarvisToolsRunWithout, optionalInstallTheJarvisSkill |
| JARVIS_WAKE | JARVIS | Voice side only, trigger and permission flow | trigger, handsFreeMode, headsetButton |
| JARVIS_LISTEN | JARVIS | Voice side only, recognition, phrases and shortcuts | sendAutomaticallyWhenIPause, speechRecognition, voiceShortcuts |
| JARVIS_VOICE | JARVIS | Voice side only, engine-dependent credentials and voice picker | quietMode, apiKey, speed, pitch |
| JARVIS_TASKS | JARVIS | Task, polling, usage and summary rules | commandCenter, collectNewsBeforeSendingIt, autopilotGivesUpAfter |
| JARVIS_APPROVALS | JARVIS | Policy and permission to change settings | letJarvisChangeAppSettings |
| JARVIS_SCREEN | JARVIS | Overlay, keep awake, avatar import | keepTheScreenOn, floatOverOtherApps, customAvatar |
| JARVIS_CHAT | JARVIS | Context, rotation and editable memory | sendLiveContextWithEveryMessage, startAFreshChatNow, jarvisMemoryJarvisCanEditThis |
| TEAMS | H | TeamsSettingsContent shared with Teams menu. Model, schedule, quiet hours and budget. Open Teams used to dismiss Settings | freshChats, notifications, myOwnQuietHours, dailyBudget, importFromAgentMemory |

### [Data, support and diagnostics · 8.11](system.md)

| ID | Parent | Current body, extra callers, conditions and state | Search anchors |
| --- | --- | --- | --- |
| FILE_PICKER | H | FilePickerSettingsCard, provider roots and hidden folders | showAntigemInTheFilePicker, showHiddenFolders, antigemHome, showUbuntusHome |
| BACKUPS | H | BackupsSubScreen, installed local tools outside remote mode. Environment, chats, project selection, URI, destination, stop server and restore confirmations | backUpEnvironment, backUpChats, restoreChats, manageProjects |
| DATA_PROTECTION | H | DataProtectionSubScreen and independent Manage Space activity. Device admin, protection and reset guards | accidentalUninstallProtection, appInfoClearDataShield |
| PROJECT_CHECKPOINTS | H | ProjectCheckpointsScreen, selected projects, limits and cleanup | checkpoints, deleteCheckpointsOlderThan, atMostPerChat, spacePerProject, skipFilesLargerThan |
| ABOUT | H | AboutSubScreen, version taps unlock developer options. Keep update and Easter egg dialogs | buildPackageInformation, softwareUpdates, agyIdeBridgeBinary, resourcesRepository |
| CHANGELOG | ABOUT | ChangelogScreen, selected release | — |
| UPDATES | H | UpdateSettingsScreen, channel and background checks | getBetaUpdates2, checkInTheBackground |
| TROUBLESHOOT | H | TroubleshootScreen, retry, share, Servers, AGY CLI and Agents links | logs, runAgain, share |
| DONATE | H | DonatePage, Donate.enabled only | heroTitle, tellFriend, reportBug, madeWithHelp |
| DEVELOPER | H | DeveloperOptionsScreen, after seven version taps. Disable returns home. Keep replay / reset / restart prompts | master, alwaysBeta, perfMeter, pseudo, replaySetup, resetNotices, restartApp |
| DEV_LOGS | DEVELOPER | DeveloperLogScreen, unlocked only, filters and export | — |
| DEV_RUNTIME | DEVELOPER | DeveloperRuntimeScreen, unlocked only | — |
| DIAGNOSTICS | DEVELOPER | DiagnosticsSubScreen, unlocked only, inspector dialog and HUD | networkInspectorLiveLogs, floatingNetworkBubble, floatingDiagnosticsHud, crashThisApp |

## Before changing presentation

- In `HistorySettingsTransition.kt` a cold gear tap starts immediately. An idle focused drawer without search, menu, sheet or list motion can premeasure the home page unplaced. Gear motion mirrors in RTL. Foreground travels a width over 320 ms in and 280 ms out with 250 / 200 ms fades. Background drifts one quarter width with up to 15% dim. Direct entry has its own AnimatedVisibility. The old host requests security and projects for every settled visit, including unrelated pages.
- `SettingsDialog.kt` animates section changes with horizontal slides and 220 / 180 ms fades. The title and actions are outside the transition. Home composes groups, including nine general rows in one item. Search opens over the page. Its return object lacks language and chroot IDs. The old ancestry checks stop after ten and eight hops. Row focus relies on a mounted target, 320 ms delay and four-second expiry. Keep fixes to offscreen focus and window isolation open for 8.0B–8.2.
- `leave` originally guarded Back, Done, Manage and selecting a search result. Incoming section effects could bypass the server guard. Four independent page values and a global DSH selection could conflict with the section. Direct links could open pages absent from home. Preserve the PC takeover and local chroot notice instead of entering an inapplicable form.
- **No device measurements.** For cold gear, prepared gear, nested push / pop, fast reversal, long lists, busy surroundings, glass, search and repeated use, all timing, frame deadline, memory and device fields in [Measure real work](acceptance.md#measure-real-work) are pending authorization. Capture the unchanged fade before 8.1. Phase 7 drawer and More traces do not cover Settings.
