# 8.10 · Jarvis and Teams

[Phase 8](../08-settings.md) · [Agents](agents.md) · [Next · Data, app and support](system.md)

## 8.10a · Jarvis

Start in [JarvisSettingsScreen.kt](../../../app/src/main/java/ai/antigem/ui/jarvis/JarvisSettingsScreen.kt), `JarvisSettingsPage`, `SettingsSection.jarvisPage`, `JarvisPreferences`, `JarvisMcp` and `JarvisAppGuide`. Preserve the ten existing page mappings and the voice-controlled setting keys. Localize remaining hardcoded field labels as they move. Keep audio, microphone, overlay, external permission and agent behavior under their current owners.

**Overview** (`JARVIS`). Start with an inert orb, no microphone access, and the current state in words. The master switch and floating voice button are distinct. Explain chat-only use when the floating button is off. Show Setup when applicable, with the next unfinished requirement. Move chat-list visibility to Jarvis chat. Group the destinations below. Give each child a direct link and a real search target even if it has just two settings.

| Group | Existing page | New order and interaction |
| --- | --- | --- |
| Start here | `JARVIS_AGENT` | **Agent & model** shows the selected backend, exact availability and default vs selected model. Offer a route to Manage agents if disabled. Preserve the current supported set. Explain that changing the selected agent can affect setup. |
| | `JARVIS_SETUP` | **Setup for this agent** shows required tool connection, tool authorization and applicable microphone permission, then the optional skill. Each step has current status, check/refresh and one relevant action. Preserve per-agent support and existing add, allow, install or reinstall behavior. Recheck on return. Never infer tool authorization from agent selection. |
| | `JARVIS_PERSONALITY` | **Personality & you** presents the current grammatical voice choice and a separate personal instructions editor. Show a short sample sentence and state when the text is shared. Avoid echoing personal text in global search. |
| Talk | `JARVIS_WAKE` | **Wake Jarvis** separates button/tile/headset from optional phrase mode. Keep phrase list, whole-phrase vs name matching, hands-free service, headset control, tile guidance and launcher shortcut. Explain when listening can be active before enabling it. |
| | `JARVIS_LISTEN` | **Listening & sending** is an index of small tasks. See below. Show a sample speech bubble, pause and send indicator. No live recording from scrolling. |
| | `JARVIS_VOICE` | **Voice output** opens with quiet mode and an explicit Test voice action. Split engine/account from delivery preferences. Show the existing fallback when an online voice is unavailable. |
| Work | `JARVIS_TASKS` | **Tasks & announcements** separates task results, spoken updates and command center behavior. Link to approvals without copying the full policy. |
| | `JARVIS_APPROVALS` | **Approvals** shows what each current level can do and when it asks. Keep the confirmation for the broadest policy, and a distinct switch for changing app settings. Changing spoken output must never change approval permissions. |
| Experience | `JARVIS_SCREEN` | **Screen & appearance** presents a small local preview of orb, status and transcript. Open Appearance, Overlay behavior and Custom avatar separately. |
| | `JARVIS_CHAT` | **Jarvis chat** covers visibility, context, session lifetime and memory. Distinguish Jarvis-specific memory from shared agent memory. |

### Break down the long pages

- **Listening → When to send** — automatic send, smart or fixed pause and duration, behavior after a question, send/cancel phrases. Show a miniature silence timeline using the actual value.
- **Listening → Follow-up** — after speaking, when to listen again, wait time, maximum message length, treatment of nearby conversations and tones.
- **Listening → Interruptions** — wait, interrupt or use phrases while busy. **Recognition** owns the supported engine, language and device fallback. **Voice shortcuts** edits commands for stopping, ending, repeating, speed, quiet mode, fresh session and interruptions. Use the same phrase editor everywhere with duplicate, short/common phrase and remove-all warnings.
- **Voice → Engine** — device language/voice, Google Cloud key and voice/language, or compatible endpoint, key, model and voice. Render fields only for the selected engine. Preserve secret handling and unsaved text. **Delivery** owns speed, pitch and spoken progress. Use the existing test phrase only on tap. Identify any external voice request.
- **Tasks → Task results** — who interprets completion or failure, approvals inside tasks and missing-progress threshold. **Announcements** — other chats finishing, exclude the visible chat, read a short excerpt and usage warnings. **Command center** — spoken replies in new chats, handling sleeping or polling, collecting news and autopilot limits. Explain precedence with per-chat choices.
- **Screen → During a conversation** — keep-awake behavior, floating card/full screen, orb visibility/size, listening vibration, progress and transcript. **Outside the app** holds the overlay switch, permission and return status. **Custom avatar** gives a state strip for idle, listening, thinking, speaking and attention, import/change folder, preview, size, missing-image fallback and removal.
- **Chat → Visibility** — Jarvis-only, user-opened or all in the main list. Show two synthetic list examples. **Context & memory** — live context disclosure and editable Jarvis memory. **Fresh chat** — idle/length thresholds, continuity, current conversation count and explicit Start fresh now. Preserve disabled thresholds and confirmation behavior.

**Exit.** A user can choose an agent, inspect setup, set a follow-up pause, change spoken output and locate task approvals independently. Opening a preview never starts a microphone or modifies access. Verify disabled Jarvis, missing agent, permission return and a search result with an eligible live Jarvis switch.

## 8.10b · Teams

Use [TeamsSettings.kt](../../../app/src/main/java/ai/antigem/ui/teams/TeamsSettings.kt). Keep `TEAMS` as the entry. Start with a small illustration of two members and one task, **Open Teams** and a note that team membership is managed there. Follow with the real settings as independent destinations.

| Destination | What belongs here |
| --- | --- |
| **Chats in history** | Show team chats, with a miniature sidebar showing the effect. Preserve current member, group and task distinctions. |
| **Fresh chats** | A list of model-specific cards with a readable summary, plus Add a model. State when a new chat is created. Keep reset behavior and remove a card without affecting others. |
| **Fresh chats → Model rule** | Model ID, smart/always continue/always fresh. For smart mode show the first matching idle/token rule, add/remove, minimum continuation and hard limits. Mark units and evaluation order. Scope covers user chats, group/team chats, member side chats and tasks. |
| **Model rule → Carry over** | Summary budget, recent lines, activity elsewhere, open tasks, matching notes, optional summarizing model and fresh-start indicator. Keep this in the same draft as the rule. |
| **Notifications** | Delivery level, Do Not Disturb, custom quiet hours with start/end, exception for work waiting on the user, morning summary and time. Give a short example of what would reach the user now. Link back to global chat alerts. |
| **Budget & permissions** | Daily member-work budget with used/remaining when known. Keep temporary relaxed-question choices separate. State the per-member ceiling and what existing rules always allow. Preserve applicable limits. |
| **What members know** | Empty state, notes, explicit import from agent memory with preview of scope, count, duplicate/no-op and failure feedback. Explain that importing copies information. |

**Exit.** Edit a model rule, return from a nested summary editor, inspect an overnight quiet period and open Teams. No accidental rule loss, duplicated permission controls or unexpected notifications. Verify long model IDs, zero/unlimited values and empty memory.
