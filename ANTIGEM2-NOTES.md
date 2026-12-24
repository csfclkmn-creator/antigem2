# antigem2

This repository is the AntiGem source imported as-is from
[antigem/antigem](https://github.com/antigem/antigem) at `main` (version 3.0.0-beta.6), plus this note.
Every file, mode and both submodule pins (`termux-am`, `termux-terminal-emulator`) match upstream.

## The team-orchestration change that was asked for

The goal was: team members should all answer in one main chat, each reply under its own name, instead of the
team's work living in a separate team chat.

That is already how this code behaves. It landed in **2.0.9-beta.6 (2026-12-13)** and shipped in **2.0.9
(2026-12-24)** - one release after 2.0.8, which is the version this was compared against.

Where it lives in the code:

- `app/src/main/java/ai/antigem/ui/drawer/HistorySnapshot.kt` - group and team chats are included in the main chat
  list when the list source is All, not only under the Teams filter.
- `app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt` - a team chat row opens through
  `TeamsNav.openChatInMain(chatId)`, and the main chat screen then renders `TeamChatMainScaffold` in place of the
  normal chat frame.
- `app/src/main/java/ai/antigem/ui/teams/TeamChatScreen.kt` - that scaffold is the single transcript where every
  member's line is labelled with the member's own name.

So: install AntiGem 2.0.9 or newer, or build this repository. No patch to this code is needed for that behaviour.

What this code still does not do: merge a team into an existing project conversation, so the user's own project
agent and the team members share one transcript. That would be a new feature, not a small edit.

## Building

See the upstream docs and `AGENTS.md`. Submodules must be fetched first:
`git submodule update --init --recursive`.

License: GPLv3, as upstream (`LICENSE`).
