# Settings migration ledger

[Phase 24](24.md) · [Scope](SCOPE.md) · [Rules](../eta_ui_guide/08-settings/design.md)

Snapshot of destination identifiers from the current page declarations. The owner below handles the feature. Phase 24 owns navigation and indexing for every row. Android host indicates a phone-specific destination or implementation. Preserve Android destinations outside the deliberate replacement of legacy connectivity. Redirect obsolete route IDs safely after DL29. Decide individual control availability from the actual service, including inside an otherwise shared page. Desktop must have no unreachable search results.

For each line record visible or deliberately absent, route restore and caller return, search in a second locale, the actual effect of a control, persisted state after restart and a link to evidence. Inspect any newly added entries at 38. Preserve page keys even if display labels change.

## New Device Link families

Proposed groups for [DL10](../device_link_guide/DL10.md) and later capability phases. Use the existing generator and resources when implementing. Do not index trusted device names, addresses, pairing codes, private folders or individual data records.

| Group | Static choices requiring search tags | Acceptance |
|---|---|---|
| Availability | Off, on demand, background, discovery, metered use, diagnostics | State and actual listeners agree |
| Trust | Pair, review grants, guest expiration, revoke, activity, stop sessions | Never grant through navigation or preview |
| Sharing | Inbox, auto-accept policy, conflict handling, bandwidth, clipboard history, expiry | Explicit recipient, safe defaults |
| Controls | Notification privacy, input, media, screen and assist, shortcuts | OS denial and local stop visible |
| Continuity | Offers, shared folders, rules, developer actions | One writer, no implicit agent authority |
| Network | Manual address, fallback, relay policy, service version | No credential leakage or silent relay |

## [SettingsSection](../../app/src/main/java/ai/antigem/ui/settings/SettingsSection.kt)

| ID | Feature owner | Android evidence | Desktop disposition and evidence |
|---|---|---|---|
| `MAIN` | [24](24.md) | Pending | Pending |
| `CHAT_NAVIGATION` | [24](24.md) | Pending | Pending |
| `MESSAGE_DETAILS` | [24](24.md) | Pending | Pending |
| `AGENT_STEPS` | [24](24.md) | Pending | Pending |
| `CHAT_LINKS` | [24](24.md) | Pending | Pending |
| `AGENT_PICKER` | [24](24.md) | Pending | Pending |
| `CHAT_HEADER` | [24](24.md) | Pending | Pending |
| `CHAT_SIDEBAR` | [24](24.md) | Pending | Pending |
| `CHAT_JUMP` | [24](24.md) | Pending | Pending |
| `PILL_HANDLE` | [24](24.md) | Pending | Pending |
| `PILL_PAGES` | [24](24.md) | Pending | Pending |
| `PILL_OVERVIEW` | [24](24.md) | Pending | Pending |
| `PILL_POSITION` | [24](24.md) | Pending | Pending |
| `LANGUAGE_STORE` | [24](24.md) | Pending | Pending |
| `LANGUAGE_CREATE` | [24](24.md) | Pending | Pending |
| `HOME_WIDGETS` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_LOOK` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_CHATS` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_MENU` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_SCRIPTS` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_TERMINAL` | Android host | Pending | Keep on phone, review any portable controls |
| `HOME_SECURITY` | Android host | Pending | Keep on phone, review any portable controls |
| `NOTIFICATIONS` | [37](37.md) | Pending | Pending |
| `CONNECTIONS` | [22](22.md) | Pending | Pending |
| `DEVICE_TOOLS` | [38](38.md) | Pending | Pending |
| `EXTENSIONS` | [25](25.md) | Pending | Pending |
| `DATA_RECOVERY` | [38](38.md) | Pending | Pending |
| `ABOUT_HELP` | [38](38.md) | Pending | Pending |
| `AGENT_SELECTION` | [23](23.md) | Pending | Pending |
| `GLASS_MOTION` | [24](24.md) | Pending | Pending |
| `THEMES` | [24](24.md) | Pending | Pending |
| `CUSTOM_FONTS` | [24](24.md) | Pending | Pending |
| `TEXT_SIZE` | [24](24.md) | Pending | Pending |
| `LANGUAGE` | [24](24.md) | Pending | Pending |
| `LANGUAGE_TEXTS` | [24](24.md) | Pending | Pending |
| `APPEARANCE` | [24](24.md) | Pending | Pending |
| `FLOATING_PILLS` | [24](24.md) | Pending | Pending |
| `PETS` | [36](36.md) | Pending | Pending |
| `MY_PETS` | [24](24.md) | Pending | Pending |
| `PET_ADD` | [36](36.md) | Pending | Pending |
| `PET_BEHAVIOR` | [36](36.md) | Pending | Pending |
| `PET_OUTSIDE` | Android host | Pending | Keep on phone, review any portable controls |
| `PET_POWER` | [36](36.md) | Pending | Pending |
| `PET_EDIT` | [36](36.md) | Pending | Pending |
| `PET_STORE` | [36](36.md) | Pending | Pending |
| `HOME_SCREEN` | Android host | Pending | Keep on phone, review any portable controls |
| `FILE_PICKER` | [27](27.md) | Pending | Pending |
| `STEM_BUNDLE` | Android host | Pending | Keep on phone, review any portable controls |
| `STEM_INSTRUCTIONS` | Android host | Pending | Keep on phone, review any portable controls |
| `STEM_RENDERING` | Android host | Pending | Keep on phone, review any portable controls |
| `SERVERS` | [22](22.md) | Pending | Pending |
| `SERVER_ADDRESSES` | [22](22.md) | Pending | Pending |
| `SERVER_SSH` | [DL29](../device_link_guide/DL29.md) | Retire transport | No new SSH pairing. Keep independent terminal settings |
| `SERVER_CONTROL` | [22](22.md) | Pending | Pending |
| `SERVER_FORWARDS` | [DL29](../device_link_guide/DL29.md) | Retire transport | Explain unsupported forwards, offer named services only |
| `SERVER_SECURITY` | [22](22.md) | Pending | Pending |
| `SERVER_PATHS` | [22](22.md) | Pending | Pending |
| `UBUNTU_SESSION` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_STORAGE` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_NETWORK` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_PACKAGES` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_BACKUP` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_MAINTENANCE` | Android host | Pending | Keep on phone, review any portable controls |
| `GITHUB_ACCOUNT` | [29](29.md) | Pending | Pending |
| `GITHUB_IDENTITY` | [29](29.md) | Pending | Pending |
| `GITHUB_REPOS` | [29](29.md) | Pending | Pending |
| `APP_RESET` | [38](38.md) | Pending | Pending |
| `CONNECT_PC` | [DL10](../device_link_guide/DL10.md) | Migrate | Redirect to trusted device setup, never inherit old trust |
| `AGENT_TOOLS` | [25](25.md) | Pending | Pending |
| `PLUGIN_REPOSITORIES` | [25](25.md) | Pending | Pending |
| `PLUGIN_AUTHORS` | [25](25.md) | Pending | Pending |
| `WEBVIEW_EXTENSIONS` | Android host | Pending | Keep on phone, review any portable controls |
| `SLASH_COMMANDS` | [25](25.md) | Pending | Pending |
| `MCP` | [25](25.md) | Pending | Pending |
| `AGY_MCP_CATALOG` | [25](25.md) | Pending | Pending |
| `SKILLS_PLUGINS` | [25](25.md) | Pending | Pending |
| `AGY_PLUGINS` | [25](25.md) | Pending | Pending |
| `TERMINAL` | [30](30.md) | Pending | Pending |
| `TERMINAL_CONNECTION` | [30](30.md) | Pending | Pending |
| `TERMINAL_TEXT` | [30](30.md) | Pending | Pending |
| `TERMINAL_SESSIONS` | [30](30.md) | Pending | Pending |
| `TERMINAL_KEYBOARD` | [30](30.md) | Pending | Pending |
| `TERMINAL_KEYS` | [30](30.md) | Pending | Pending |
| `TERMINAL_GESTURES` | [30](30.md) | Pending | Pending |
| `TERMINAL_LINUX` | Android host | Pending | Keep on phone, review any portable controls |
| `UBUNTU_CHROOT` | Android host | Pending | Keep on phone, review any portable controls |
| `TERMUX_ONLY` | Android host | Pending | Keep on phone, review any portable controls |
| `BACKUPS` | [38](38.md) | Pending | Pending |
| `DATA_PROTECTION` | [38](38.md) | Pending | Pending |
| `PROJECT_CHECKPOINTS` | [29](29.md) | Pending | Pending |
| `COMMANDS` | [24](24.md) | Pending | Pending |
| `ANTIGRAVITY` | [23](23.md) | Pending | Pending |
| `AGY_ACCOUNT` | [23](23.md) | Pending | Pending |
| `AGY_ACCOUNTS` | [23](23.md) | Pending | Pending |
| `AGY_PRIVACY` | [23](23.md) | Pending | Pending |
| `AGY_RULES` | [23](23.md) | Pending | Pending |
| `AGY_PROJECTS` | [23](23.md) | Pending | Pending |
| `AGY_APPROVAL` | [23](23.md) | Pending | Pending |
| `AGY_CLI` | [23](23.md) | Pending | Pending |
| `AGY_CLOUD` | [16](16.md) | Pending | Pending |
| `AGY_VOICE` | [34](34.md) | Pending | Pending |
| `CLAUDE` | [17](17.md) | Pending | Pending |
| `CLAUDE_PAGE` | [17](17.md) | Pending | Pending |
| `OPENCODE` | [18](18.md) | Pending | Pending |
| `OPENCODE_PAGE` | [18](18.md) | Pending | Pending |
| `CODEX` | [10](10.md) | Pending | Pending |
| `CODEX_PAGE` | [10](10.md) | Pending | Pending |
| `LOCAL_RUNTIME` | [20](20.md) | Pending | Pending |
| `LOCAL_MODELS` | [20](20.md) | Pending | Pending |
| `LOCAL_DEFAULTS` | [20](20.md) | Pending | Pending |
| `LOCAL` | [20](20.md) | Pending | Pending |
| `DSH` | [19](19.md) | Pending | Pending |
| `DSH_PAGE` | [19](19.md) | Pending | Pending |
| `AGENTS` | [23](23.md) | Pending | Pending |
| `GLOBAL_CONTEXT` | [32](32.md) | Pending | Pending |
| `MESSAGE_QUEUE` | [08](08.md) | Pending | Pending |
| `AGENT_MEMORY` | [32](32.md) | Pending | Pending |
| `AGENT_HISTORY` | [24](24.md) | Pending | Pending |
| `MEMORY_LIST` | [32](32.md) | Pending | Pending |
| `EGM_SETUP` | [25](25.md) | Pending | Pending |
| `EGM_REVIEW` | [25](25.md) | Pending | Pending |
| `EGM_REPORTS` | [25](25.md) | Pending | Pending |
| `EGM_INSTRUCTIONS` | [25](25.md) | Pending | Pending |
| `EGM` | [25](25.md) | Pending | Pending |
| `JARVIS_SEND` | [34](34.md) | Pending | Pending |
| `JARVIS_FOLLOW_UP` | [34](34.md) | Pending | Pending |
| `JARVIS_INTERRUPTIONS` | [34](34.md) | Pending | Pending |
| `JARVIS_RECOGNITION` | [34](34.md) | Pending | Pending |
| `JARVIS_SHORTCUTS` | [34](34.md) | Pending | Pending |
| `JARVIS_ENGINE` | [34](34.md) | Pending | Pending |
| `JARVIS_DELIVERY` | [34](34.md) | Pending | Pending |
| `JARVIS_RESULTS` | [34](34.md) | Pending | Pending |
| `JARVIS_ANNOUNCEMENTS` | [34](34.md) | Pending | Pending |
| `JARVIS_COMMAND_CENTER` | [34](34.md) | Pending | Pending |
| `JARVIS_CONVERSATION` | [34](34.md) | Pending | Pending |
| `JARVIS_OUTSIDE` | Android host | Pending | Keep on phone, review any portable controls |
| `JARVIS_AVATAR` | [34](34.md) | Pending | Pending |
| `JARVIS_VISIBILITY` | [34](34.md) | Pending | Pending |
| `JARVIS_CONTEXT` | [34](34.md) | Pending | Pending |
| `JARVIS_FRESH` | [34](34.md) | Pending | Pending |
| `TEAMS_HISTORY` | [33](33.md) | Pending | Pending |
| `TEAMS_FRESH` | [33](33.md) | Pending | Pending |
| `TEAMS_NOTIFICATIONS` | [33](33.md) | Pending | Pending |
| `TEAMS_BUDGET` | [33](33.md) | Pending | Pending |
| `TEAMS_KNOWLEDGE` | [33](33.md) | Pending | Pending |
| `TEAMS_RULE` | [33](33.md) | Pending | Pending |
| `TEAMS_CARRY` | [33](33.md) | Pending | Pending |
| `TEAMS` | [33](33.md) | Pending | Pending |
| `JARVIS` | [34](34.md) | Pending | Pending |
| `JARVIS_AGENT` | [34](34.md) | Pending | Pending |
| `JARVIS_PERSONALITY` | [34](34.md) | Pending | Pending |
| `JARVIS_SETUP` | [34](34.md) | Pending | Pending |
| `JARVIS_WAKE` | Android host | Pending | Keep on phone, review any portable controls |
| `JARVIS_LISTEN` | [34](34.md) | Pending | Pending |
| `JARVIS_VOICE` | [34](34.md) | Pending | Pending |
| `JARVIS_TASKS` | [34](34.md) | Pending | Pending |
| `JARVIS_APPROVALS` | [34](34.md) | Pending | Pending |
| `JARVIS_SCREEN` | Android host | Pending | Keep on phone, review any portable controls |
| `JARVIS_CHAT` | [34](34.md) | Pending | Pending |
| `DIAGNOSTICS` | [38](38.md) | Pending | Pending |
| `UTILITIES` | [38](38.md) | Pending | Pending |
| `GITHUB` | [29](29.md) | Pending | Pending |
| `ADB_CONNECT` | Android host | Pending | Keep on phone, review any portable controls |
| `ANDROID_AUTOMATION` | Android host | Pending | Keep on phone, review any portable controls |
| `NETWORK_INTERCEPTOR` | [38](38.md) | Pending | Pending |
| `REA` | Android host | Pending | Keep on phone, review any portable controls |
| `REA_GROUPS` | Android host | Pending | Keep on phone, review any portable controls |
| `ANDROID_DEV` | Android host | Pending | Keep on phone, review any portable controls |
| `TERMUX_SUPPORT` | Android host | Pending | Keep on phone, review any portable controls |
| `TERMUX_API` | Android host | Pending | Keep on phone, review any portable controls |
| `X11_DESKTOP` | Android host | Pending | Keep on phone, review any portable controls |
| `UPDATES` | [38](38.md) | Pending | Pending |
| `DEVELOPER` | [38](38.md) | Pending | Pending |
| `DEV_LOGS` | [38](38.md) | Pending | Pending |
| `DEV_RUNTIME` | [38](38.md) | Pending | Pending |
| `TROUBLESHOOT` | [38](38.md) | Pending | Pending |
| `DONATE` | [38](38.md) | Pending | Pending |
| `CHANGELOG` | [38](38.md) | Pending | Pending |
| `ABOUT` | [38](38.md) | Pending | Pending |

## [ClaudeSettingsScreen](../../app/src/main/java/ai/antigem/ui/claude/ClaudeSettingsScreen.kt)

| ID | Feature owner | Android evidence | Desktop disposition and evidence |
|---|---|---|---|
| `ACCOUNT` | [17](17.md) | Pending | Pending |
| `DEFAULTS` | [17](17.md) | Pending | Pending |
| `PROVIDERS` | [17](17.md) | Pending | Pending |
| `PERMISSIONS` | [17](17.md) | Pending | Pending |
| `MCP` | [17](17.md) | Pending | Pending |
| `PLUGINS` | [17](17.md) | Pending | Pending |
| `SKILLS` | [17](17.md) | Pending | Pending |
| `MEMORY` | [17](17.md) | Pending | Pending |
| `ADVANCED` | [17](17.md) | Pending | Pending |

## [OpenCodeSettingsScreen](../../app/src/main/java/ai/antigem/ui/opencode/OpenCodeSettingsScreen.kt)

| ID | Feature owner | Android evidence | Desktop disposition and evidence |
|---|---|---|---|
| `SERVER` | [18](18.md) | Pending | Pending |
| `DEFAULTS` | [18](18.md) | Pending | Pending |
| `PROVIDERS` | [18](18.md) | Pending | Pending |
| `MCP` | [18](18.md) | Pending | Pending |
| `SKILLS` | [18](18.md) | Pending | Pending |

## [CodexSettingsScreen](../../app/src/main/java/ai/antigem/ui/codex/CodexSettingsScreen.kt)

| ID | Feature owner | Android evidence | Desktop disposition and evidence |
|---|---|---|---|
| `ACCOUNT` | [10](10.md) | Pending | Pending |
| `USAGE` | [10](10.md) | Pending | Pending |
| `PROVIDERS` | [10](10.md) | Pending | Pending |
| `PERMISSIONS` | [10](10.md) | Pending | Pending |
| `MCP` | [10](10.md) | Pending | Pending |
| `PLUGINS` | [10](10.md) | Pending | Pending |
| `SKILLS` | [10](10.md) | Pending | Pending |

## [DshSettingsScreen](../../app/src/main/java/ai/antigem/ui/dsh/DshSettingsScreen.kt)

| ID | Feature owner | Android evidence | Desktop disposition and evidence |
|---|---|---|---|
| `SERVER` | [19](19.md) | Pending | Pending |
| `PROVIDERS` | [19](19.md) | Pending | Pending |
| `MCP` | [19](19.md) | Pending | Pending |
| `PLUGINS` | [19](19.md) | Pending | Pending |
| `SKILLS` | [19](19.md) | Pending | Pending |
| `BROWSER` | [19](19.md) | Pending | Pending |
| `PERMISSIONS` | [19](19.md) | Pending | Pending |

