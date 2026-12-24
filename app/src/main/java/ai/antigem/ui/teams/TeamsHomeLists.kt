package ai.antigem.ui.teams

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import ai.antigem.theme.ChatType
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamChat
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.TeamSession
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.i18n.L

/** People: each team as a section (tap its name → the team page), then members in no team. */
@Composable
internal fun PeopleByTeam(
    vm: ChatViewModel, members: List<Member>, version: Long, onMember: (String) -> Unit,
    onNewMember: () -> Unit, onTeam: (String) -> Unit, bars: PaddingValues, notices: @Composable () -> Unit
) {
    val teams by TeamCore.teams.collectAsState()
    val inTeams = teams.flatMap { it.members }.toSet()
    TeamsList(bars, notices) {
        if (members.isEmpty()) {
            item("empty") {
                TeamsEmpty(L.teams.homeLists.noMembersYet) {
                    Text(L.teams.homeLists.membersAreAiColleaguesEachHas, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onNewMember) { Text(L.teams.homeLists.createYourFirstMember) }
                }
            }
            return@TeamsList
        }
        teams.forEach { team ->
            val people = members.filter { it.id in team.members }
            item(key = "team:${team.id}") {
                val chat = remember(team.id, version) {
                    TeamCore.chats().firstOrNull { it.kind == ChatKind.TEAM && it.teamId == team.id }
                }
                val unread = remember(chat, version) { chat?.let { TeamCore.unread(it) } ?: 0 }
                TeamsRow(last = people.isEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { onTeam(team.id) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(team.name, style = ChatType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (team.purpose.isNotBlank()) Text(team.purpose, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(L.teams.homeLists.teamChat, style = ChatType.section, color = MaterialTheme.colorScheme.primary)
                        if (unread > 0) UnreadDot()
                    }
                }
            }
            itemsIndexed(people, key = { _, m -> "member:${team.id}:${m.id}" }) { index, member ->
                TeamsRow(first = false, last = index == people.lastIndex) {
                    PersonRow(vm, member, version, L.teams.homeLists.lead.takeIf { member.id == team.lead }) {
                        onMember(member.id)
                    }
                }
            }
        }
        val rest = members.filter { it.id !in inTeams }
        if (rest.isNotEmpty() && teams.isNotEmpty()) item("rest") { SectionLabel(L.teams.homeLists.notInATeam) }
        itemsIndexed(rest, key = { _, m -> "rest:${m.id}" }) { index, member ->
            TeamsRow(first = index == 0, last = index == rest.lastIndex) {
                PersonRow(vm, member, version, null) { onMember(member.id) }
            }
        }
    }
}

@Composable
private fun SectionLabel(label: String) {
    Text(label, style = ChatType.section, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp))
}

@Composable
internal fun PersonRow(vm: ChatViewModel, m: Member, version: Long, badge: String?, onClick: () -> Unit) {
    val h = remember(m, version) { MemberHealth.check(vm, m) }
    val working = remember(m.id, version) { TeamCore.isWorking(m.id) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        MemberFace(m, 42.dp, faceStateOf(m.id, m.paused, working, h.ok))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.name + (badge?.let { " · $it" } ?: ""), style = ChatType.history, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // saved a lesson or a note about someone since the user last opened its Growth tab (docs/teams/05-growth.md)
                if (remember(m.id, version) { ai.antigem.data.teams.growth.Growth.grew(m.id) }) Text(L.teams.homeLists.newLesson,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
            }
            Text(
                when {
                    m.paused -> L.teams.homeLists.paused
                    working -> TeamCore.stateLine(m.id).replaceFirstChar { it.uppercase() }
                    !h.ok -> L.teams.homeLists.cantWorkReason(h.reason)
                    else -> listOf(m.role, MemberHealth.agentName(m.agentKind)).filter { it.isNotBlank() }.joinToString(" · ")
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UnreadDot() {
    Box(Modifier.padding(start = 6.dp).size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
}

/** Chats: team chats and groups (dot = something for you), DM topics, then members' side chats (muted, read-only). */
@Composable
internal fun ChatsAll(
    members: List<Member>, version: Long, onOpenChat: (TeamSession) -> Unit, onChat: (String) -> Unit,
    bars: PaddingValues, notices: @Composable () -> Unit
) {
    val chats = remember(version) { TeamCore.chats() }
    val topics = remember(members, version) {
        members.flatMap { m -> TeamCore.dmTopics(m.id).map { m to it } }.sortedByDescending { maxOf(it.second.lastTurnAt, it.second.createdAt) }
    }
    val talk = chats.filter { it.kind != ChatKind.SIDE }
    val side = chats.filter { it.kind == ChatKind.SIDE }
    TeamsList(bars, notices) {
        if (talk.isEmpty() && topics.isEmpty() && side.isEmpty()) {
            item("empty") { TeamsEmpty(L.teams.homeLists.noChatsYetTapNewTo) }
        }
        itemsIndexed(talk, key = { _, chat -> "chat:${chat.id}" }) { i, chat ->
            TeamsRow(i == 0, i == talk.lastIndex) {
                ChatRow(chat, version, muted = false) { onChat(chat.id) }
            }
        }
        itemsIndexed(topics, key = { _, topic -> "dm:${topic.second.id}" }) { i, (member, session) ->
            TeamsRow(i == 0, i == topics.lastIndex) {
                TopicRow(member, session, showName = true) { onOpenChat(session) }
            }
        }
        if (side.isNotEmpty()) item("side") { SectionLabel(L.teams.homeLists.membersSideChatsYouCanRead) }
        itemsIndexed(side, key = { _, chat -> "side:${chat.id}" }) { i, chat ->
            TeamsRow(i == 0, i == side.lastIndex) {
                ChatRow(chat, version, muted = true) { onChat(chat.id) }
            }
        }
    }
}

@Composable
private fun ChatRow(ch: TeamChat, version: Long, muted: Boolean, onClick: () -> Unit) {
    val last = remember(ch.id, version) { TeamCore.lines(ch.id, 1).lastOrNull() }
    val unread = remember(ch, version) { if (muted) 0 else TeamCore.unread(ch) }
    val faces = ch.memberIds.mapNotNull { TeamCore.member(it) }.take(3)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        StackedMemberFaces(faces, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.title + when (ch.kind) { ChatKind.TEAM -> L.teams.homeLists.teamChat2; ChatKind.SIDE -> ""; else -> " · " + L.teams.drawer.groupLabel },
                style = ChatType.history, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val who = last?.let { l -> when (l.speaker) { "user" -> "You"; "core" -> "AntiGem"; else -> TeamCore.member(l.speaker)?.name ?: "" } }
            Text(last?.let { "$who: ${it.text}" } ?: L.teams.homeLists.noMessagesYet, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (unread > 0) UnreadDot()
    }
}


/** Activity: everything members did, side chats included (level 0: nothing here ever notifies). */
@Composable
internal fun ActivityFeed(version: Long, bars: PaddingValues, notices: @Composable () -> Unit) {
    val rows = remember(version) { TeamCore.activity(200) }
    val fmt = remember { java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.getDefault()) }
    TeamsList(bars, notices) {
        if (rows.isEmpty()) item("empty") { TeamsEmpty(L.teams.homeLists.nothingYetWhatMembersDoShows) }
        items(rows.size) { i ->
            val (at, text) = rows[i]
            TeamsRow(i == 0, i == rows.lastIndex) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(fmt.format(java.util.Date(at)), style = ChatType.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
