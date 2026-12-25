package ai.antigem.ui.teams

import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.antigem.data.teams.Team
import ai.antigem.data.teams.TeamCore
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import ai.antigem.i18n.L

/** A chat handed to a member or to a team from the chat's ⋮ menu (docs/teams/03-conversations.md § DMs, § A team in a project chat). */
object TeamChatMenu {
    data class Action(val adopt: Boolean, val conv: Conversation, val task: Boolean = false, val team: Boolean = false)
    val action = MutableStateFlow<Action?>(null)
}

/**
 * The Teams items of a chat's ⋮ menu: "Add a team to this chat…" (or, once one works there, the way to it and back out),
 * "Continue with a member…" and "Make this chat a member's…".
 */
@Composable
fun TeamChatMenuItems(conv: Conversation, onClose: () -> Unit) {
    val members by TeamCore.members.collectAsState()
    val teams by TeamCore.teams.collectAsState()
    if (!TeamCore.attached || members.isEmpty() || conv.readOnly) return
    val bound = TeamCore.chatOfNative(conv.id)
    if (bound != null) {
        ChatMenuDivider()
        ChatMenuRow(L.teams.teamChatMenu.openTheTeamsChat(bound.title), Icons.Outlined.Groups) {
            onClose()
            TeamsNav.openChatInMain(bound.id)
        }
        ChatMenuRow(L.teams.teamChatMenu.removeTheTeamFromThisChat, Icons.Outlined.Close) {
            onClose()
            TeamCore.unbindProject(bound.id)
        }
        return
    }
    if (teams.isNotEmpty() && conv.agent != AgentKind.LOCAL) {
        ChatMenuDivider()
        ChatMenuRow(L.teams.teamChatMenu.addATeamToThisChat, Icons.Outlined.Groups) {
            onClose()
            TeamChatMenu.action.value = TeamChatMenu.Action(adopt = false, conv = conv, team = true)
        }
    }
    ChatMenuDivider()
    if (TeamCore.memberOfChat(conv.id) != null) {
        // A member's chat continues in a fresh chat with a summary.
        ChatMenuRow(L.teams.teamChatMenu.startFreshNow, Icons.Outlined.Groups) {
            onClose()
            if (TeamCore.startFreshNext(conv.id)) ai.antigem.ui.components.AppToastHelper.showToast(
                L.teams.teamChatMenu.yourNextMessageContinuesInA, ai.antigem.ui.components.ChatToastType.INFO)
        }
        return
    }
    ChatMenuRow(L.teams.teamChatMenu.continueWithAMember, Icons.Outlined.Groups) {
        onClose()
        TeamChatMenu.action.value = TeamChatMenu.Action(adopt = false, conv = conv)
    }
    ChatMenuRow(L.teams.teamChatMenu.giveAsTask, Icons.Outlined.Groups) {
        onClose()
        TeamChatMenu.action.value = TeamChatMenu.Action(adopt = false, conv = conv, task = true)
    }
    if (members.any { it.agentKind == conv.agent }) {
        ChatMenuRow(L.teams.teamChatMenu.makeThisChatAMembers, Icons.Outlined.PersonAdd) {
            onClose()
            TeamChatMenu.action.value = TeamChatMenu.Action(adopt = true, conv = conv)
        }
    }
}

/** The member or team picker those items open (lives on the chat screen: the menu itself closes first). */
@Composable
fun TeamChatMenuDialogs(vm: ChatViewModel) {
    val action by TeamChatMenu.action.collectAsState()
    val a = action ?: return
    if (a.task) {
        val msgs = if (vm.currentConversation.value?.id == a.conv.id) vm.messages.value else emptyList()
        val tail = remember(a) { ai.antigem.data.teams.run.FreshChats.transcriptOf(msgs, maxChars = 6_000) }
        NewTaskDialog(presetBrief = L.teams.teamChatMenu.takeOverTheWorkOfMy(a.conv.title.take(60), tail),
            onDismiss = { TeamChatMenu.action.value = null }, onCreated = { TeamsNav.openTask(it) })
        return
    }
    if (a.team) {
        val teams by TeamCore.teams.collectAsState()
        TeamPickDialog(teams, onDismiss = { TeamChatMenu.action.value = null }) { t ->
            TeamChatMenu.action.value = null
            TeamCore.bindTeamToChat(a.conv, t.id)
                .onSuccess { chat ->
                    ai.antigem.ui.components.AppToastHelper.showToast(L.teams.teamChatMenu.theTeamIsInThisChat(chat.title),
                        ai.antigem.ui.components.ChatToastType.INFO)
                    // the team's chat is where everyone answers, with the project agent among them
                    TeamsNav.openChatInMain(chat.id)
                }
                .onFailure { ai.antigem.ui.components.AppToastHelper.showToast(it.message ?: L.teams.teamChatMenu.couldNotAddTheTeam,
                    ai.antigem.ui.components.ChatToastType.ERROR) }
        }
        return
    }
    val members by TeamCore.members.collectAsState()
    val choices = if (a.adopt) members.filter { it.agentKind == a.conv.agent } else members
    MemberPickDialog(choices, onDismiss = { TeamChatMenu.action.value = null }) { m ->
        TeamChatMenu.action.value = null
        if (a.adopt) {
            TeamCore.adoptChat(a.conv.id, m.id)
                .onSuccess { ai.antigem.ui.components.AppToastHelper.showToast(L.teams.teamChatMenu.thisChatIsNowNameS(m.name), ai.antigem.ui.components.ChatToastType.INFO) }
                .onFailure { ai.antigem.ui.components.AppToastHelper.showToast(it.message ?: L.teams.teamChatMenu.couldNotHandOverTheChat, ai.antigem.ui.components.ChatToastType.ERROR) }
        } else if (a.conv.agent == ai.antigem.domain.model.AgentKind.LOCAL) {
            TeamsNav.showUnsupportedAgent()
        } else {
            val msgs = if (vm.currentConversation.value?.id == a.conv.id) vm.messages.value else emptyList()
            TeamCore.continueWith(m.id, a.conv, msgs)
        }
    }
}

/** Pick one of the user's teams: its chat works in this chat from now on. */
@Composable
private fun TeamPickDialog(teams: List<Team>, onDismiss: () -> Unit, onPick: (Team) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.teamChat.cancel) } },
        title = { Text(L.teams.teamChatMenu.pickATeam) },
        text = {
            if (teams.isEmpty()) Text(L.teams.teamChatMenu.noTeamsYet)
            else LazyColumn {
                items(teams, key = { it.id }) { t ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = listOfNotNull(
                                    t.purpose.takeIf { it.isNotBlank() },
                                    L.teams.teamChat.membersCount(t.members.size)
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
        }
    )
}
