# antigem2

This repository is the AntiGem source imported as-is from
[antigem/antigem](https://github.com/antigem/antigem) at `main` (version 3.0.0-beta.6), plus this note and one branch.
Every upstream file, mode and both submodule pins (`termux-am`, `termux-terminal-emulator`) match upstream.

## What already shipped (no change needed)

Team chats appearing next to normal chats and opening inside the main chat, each member labelled, landed in
**2.0.9-beta.6 (2026-12-13)** and shipped in **2.0.9 (2026-12-24)**:

- `app/src/main/java/ai/antigem/ui/drawer/HistorySnapshot.kt` - group and team chats are in the main chat list.
- `app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt` - a team chat row opens through `TeamsNav.openChatInMain(chatId)`
  and the main chat screen renders `TeamChatMainScaffold`.
- `app/src/main/java/ai/antigem/ui/teams/TeamChatScreen.kt` - that scaffold is one transcript, one line per speaker.

## What this branch adds: a team in one of your own chats

Upstream still keeps a team's transcript in `teams.db` only, so the project's own agent and the team never share a
conversation. Branch `team-in-project-chat` adds that: bind a team to one of your chats and the chat's own agent answers
in the team transcript as one more speaker, under its own name, while the members answer as usual.

Design, in short (docs/teams/03-conversations.md § A team in a project chat):

- **Binding** - `TeamChat.nativeChatId` / `projectAgent` / `projectName` (`data/teams/TeamModels.kt`), stored by a
  `teams.db` v9 migration (`data/teams/store/TeamsDb.kt`). The chat's ⋮ menu gets **Add a team to this chat…**
  (`ui/teams/TeamChatMenu.kt`), and the team chat's menu gets the way back out.
- **The project chat stays the project agent's own chat** - `EngineRunner.attachPlain(agent, nativeId)` attaches a
  backend to the existing conversation with **no** member persona, **no** `team_mcp`, and its own model, folder and
  tools. Its turns run there, so its transcript, context and workspace are untouched.
- **One line per turn, never twice** - `data/teams/chats/ProjectLink.kt` copies the project agent's answer in as a
  `ChatLine` with `speaker = "project"`, remembering the project message id in `lines.nativeId`. A turn still coming in
  updates its one line (`updateLineText`) instead of adding more, and a re-read of the project chat skips every message
  whose id is already on a line.
- **Both directions** - a message typed in the team chat is posted to the project chat and answered there
  (`ProjectLink.onUserSpoke`, called from `ChatEngine.startRound`); a message typed in the project chat reaches the team
  too (`ProjectLink.observe`, fed by the chat screen's message flow in `ui/chat/ChatViewModel.kt`).
- **Joining** copies the project chat's newest 200 messages into the team chat once, so the transcript is whole from the
  first day (`EngineRunner.historyPages`).
- **Members read the project agent's lines as information only**, labelled with its name (`ChatTurns.format`), and the
  team chat shows who is in it (`TeamChatScreen`).

Known limits, on purpose:

- The project agent has no Teams tools, so it cannot hand work to a member itself.
- Only its words are copied, not its tool steps.
- Messages in the *project* chat reach the team through the chat screen's message flow, so a turn that runs while the
  app is not on that chat is copied in when it is next opened.
- No notification of its own for the project agent's line: it shows in the team chat's unread count.

## Building

See the upstream docs and `AGENTS.md`. Submodules must be fetched first:
`git submodule update --init --recursive`.

No Android SDK or Gradle toolchain was available where this branch was written: the change is code-reviewed and
grep-verified against every symbol it touches, not compiled. Build it before trusting it.

License: GPLv3, as upstream (`LICENSE`).
