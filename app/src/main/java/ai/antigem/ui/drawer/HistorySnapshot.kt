package ai.antigem.ui.drawer

import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.TeamChat
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Optional Teams lookup injected by the platform host only when Teams is enabled.
 * Keeps [HistorySnapshot] portable and avoids touching Teams storage when the sidebar is visible.
 */
internal interface HistoryTeamLookup {
    fun isMemberChat(chatId: String): Boolean
    fun memberName(memberId: String): String?

    object None : HistoryTeamLookup {
        override fun isMemberChat(chatId: String): Boolean = false
        override fun memberName(memberId: String): String? = null
    }
}

/** Lists from the agent flows are immutable snapshots. Never compare thousands
 * of entries on the UI thread just to decide whether to launch work. */
internal class HistoryRef(private val value: Any) {
    override fun equals(other: Any?) = other is HistoryRef && value === other.value
    override fun hashCode() = System.identityHashCode(value)
}

internal data class HistoryOptions(
    val filter: HistoryFilter = HistoryFilter(),
    val query: String = "",
    val grouped: Boolean = false,
    val archived: Boolean = false,
    val parents: Set<String> = emptySet(),
    val groups: Set<String> = emptySet(),
    val teamsEnabled: Boolean = false,
    val teamVersion: Long = 0,
    val accountScope: String? = null,
)

internal class HistoryInput(
    val conversations: List<Conversation>,
    val jarvis: List<Conversation> = emptyList(),
    val teams: List<TeamChat> = emptyList(),
    val pinned: Set<String> = emptySet(),
    val options: HistoryOptions = HistoryOptions(),
    val days: HistoryDays = HistoryDays(),
    val hiddenIds: Set<String> = emptySet(),
    val unreadIds: Set<String> = emptySet(),
    val teamLookup: HistoryTeamLookup = HistoryTeamLookup.None,
) {
    fun sameAs(other: HistoryInput) =
        conversations === other.conversations && jarvis === other.jarvis && teams === other.teams &&
            pinned === other.pinned && hiddenIds === other.hiddenIds && unreadIds === other.unreadIds &&
            teamLookup === other.teamLookup && options == other.options && days.today == other.days.today
}

/** Folder inheritance and archive membership depend on the parent chain, not
 * on titles, timestamps, token updates or the current display order. */
internal class HistoryCatalog private constructor(
    private val byId: Map<String, Conversation>,
    val folders: HistoryFolders,
    val archivedIds: Set<String>,
    val jarvisIds: Set<String>,
    val agents: Set<AgentKind>
) {
    companion object {
        fun build(input: HistoryInput, previous: HistorySnapshot?): HistoryCatalog {
            if (previous != null &&
                input.options.accountScope == previous.input.options.accountScope &&
                input.conversations === previous.input.conversations &&
                input.jarvis === previous.input.jarvis
            ) return previous.catalog
            // The regular and Jarvis lists can overlap. Only reuse the index
            // when the same chats still belong to each source.
            if (previous != null &&
                input.options.accountScope == previous.input.options.accountScope &&
                input.jarvis === previous.input.jarvis &&
                input.conversations.size == previous.input.conversations.size &&
                input.conversations.all { chat ->
                    val before = previous.catalog.byId[chat.id]
                    before != null && before.parentConversationId == chat.parentConversationId &&
                        before.workspaceUri == chat.workspaceUri && before.archived == chat.archived &&
                        before.agent == chat.agent && chat.id !in previous.catalog.jarvisIds
                }
            ) {
                return previous.catalog
            }
            val all = if (input.jarvis.isEmpty()) input.conversations else input.conversations + input.jarvis
            val byId = all.associateBy { it.id }
            val folders = HistoryFolders(all)
            val archived = buildSet {
                for (chat in byId.values) {
                    var current = chat
                    // Bound malformed or cyclic parent links in imported histories.
                    for (hop in 0 until 32) {
                        if (current.archived) {
                            add(chat.id)
                            break
                        }
                        val parent = current.parentConversationId ?: break
                        if (parent == current.id) break
                        current = byId[parent] ?: break
                    }
                }
            }
            return HistoryCatalog(byId, folders, archived, input.jarvis.mapTo(HashSet()) { it.id },
                input.conversations.mapTo(HashSet()) { it.agent })
        }
    }
}

/** Publish rows, count, folder labels and navigation together. Nothing in an
 * already displayed snapshot is edited by the worker. */
internal class HistorySnapshot private constructor(
    val input: HistoryInput,
    val catalog: HistoryCatalog,
    val candidates: List<Conversation>,
    val count: Int,
    val navigation: HistoryNavigation,
    val rows: HistoryRows
) {
    companion object {
        val empty = build(HistoryInput(emptyList()))

        fun build(input: HistoryInput, previous: HistorySnapshot? = null): HistorySnapshot {
            val catalog = HistoryCatalog.build(input, previous)
            val options = input.options
            val filter = options.filter
            val source = filter.source
            val chats = if (source == HistorySource.Jarvis) input.jarvis else input.conversations
            val candidates = if (previous != null &&
                previous.input.options.accountScope == options.accountScope &&
                previous.input.conversations === input.conversations &&
                previous.input.jarvis === input.jarvis &&
                previous.input.hiddenIds === input.hiddenIds &&
                previous.input.unreadIds === input.unreadIds &&
                previous.input.teamLookup === input.teamLookup &&
                previous.input.options.filter == filter &&
                previous.input.options.archived == options.archived &&
                previous.input.options.teamVersion == options.teamVersion
            ) {
                previous.candidates
            } else if (source !is HistorySource.Agent && source != HistorySource.Teams &&
                filter.folder == null && !filter.cloudOnly && !filter.unreadOnly &&
                input.hiddenIds.isEmpty() && !options.archived && catalog.archivedIds.isEmpty()
            ) {
                chats
            } else {
                chats.filter { chat ->
                    chat.id !in input.hiddenIds &&
                        (chat.id in catalog.archivedIds) == options.archived &&
                        filter.includesFolder(catalog.folders.key(chat)) &&
                        (!filter.cloudOnly || chat.isCloud) &&
                        (!filter.unreadOnly || chat.id in input.unreadIds) &&
                        when (source) {
                            is HistorySource.Agent -> chat.agent == source.kind
                            HistorySource.Teams -> input.teamLookup.isMemberChat(chat.id)
                            else -> true
                        }
                }
            }
            val query = options.query
            // A title or status change needs only the affected session slots.
            // Changes to order, membership, grouping or search use the keyed merge below.
            if (previous != null && query.isBlank() && previous.input.options == options &&
                previous.input.days.today == input.days.today && previous.input.pinned == input.pinned &&
                previous.input.hiddenIds == input.hiddenIds && previous.input.unreadIds == input.unreadIds &&
                previous.input.teamLookup === input.teamLookup &&
                previous.input.teams == input.teams && previous.catalog.folders === catalog.folders &&
                previous.candidates.size == candidates.size
            ) {
                val changed = ArrayList<Conversation>()
                val sameOrder = candidates.indices.all { index ->
                    val old = previous.candidates[index]
                    val chat = candidates[index]
                    if (old == chat) true
                    else if (old.id != chat.id) false
                    else if (old.updatedAt != chat.updatedAt && !options.grouped &&
                        (input.teams.isNotEmpty() || input.days.section(old.updatedAt) != input.days.section(chat.updatedAt))) false
                    else {
                        changed.add(chat)
                        true
                    }
                }
                if (sameOrder) return HistorySnapshot(input, catalog, candidates, previous.count,
                    previous.navigation, previous.rows.replaceChats(changed))
            }

            val filtered = if (query.isBlank()) candidates else candidates.filter {
                it.title.contains(query, true) || it.subagentRole?.contains(query, true) == true
            }
            val includeTeams = options.teamsEnabled && !options.archived && !filter.cloudOnly &&
                filter.includesFolder(NO_FOLDER) &&
                (source == HistorySource.All || source == HistorySource.Teams)
            val teams = if (!includeTeams) emptyList() else input.teams.filter { chat ->
                chat.kind != ChatKind.SIDE &&
                    (!filter.unreadOnly || chat.id in input.unreadIds) &&
                    (query.isBlank() || chat.title.contains(query, true) ||
                        chat.memberIds.any { input.teamLookup.memberName(it)?.contains(query, true) == true })
            }.newestFirst { it.updatedAt }
            val side = if (!includeTeams || source != HistorySource.Teams) emptyList() else input.teams.filter {
                it.kind == ChatKind.SIDE &&
                    (!filter.unreadOnly || it.id in input.unreadIds) &&
                    (query.isBlank() || it.title.contains(query, true))
            }.newestFirst { it.updatedAt }
            val tree = HistoryTree(filtered, teams, side, input.pinned, catalog.folders, options.grouped, input.days)
            val rows = tree.rows(options.parents, options.groups, previous?.rows)
            return HistorySnapshot(input, catalog, candidates, filtered.size + teams.size + side.size,
                tree.navigation, HistoryRows(rows))
        }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
internal fun rememberHistorySnapshot(
    state: HistoryListState,
    conversations: List<Conversation>,
    jarvis: List<Conversation>,
    teams: List<TeamChat>,
    pinned: Set<String>,
    options: HistoryOptions,
    isOpen: Boolean,
    hiddenIds: Set<String> = emptySet(),
    unreadIds: Set<String> = emptySet(),
    teamLookup: HistoryTeamLookup = HistoryTeamLookup.None,
): HistorySnapshot {
    // A burst of search input or streaming refreshes must not occupy the entire
    // Default pool. Queued builds cancelled before dispatch do no work.
    val worker = remember { Dispatchers.Default.limitedParallelism(1) }
    val days = remember(isOpen) { HistoryDays() }
    val input = remember(
        HistoryRef(conversations), HistoryRef(jarvis), HistoryRef(teams),
        HistoryRef(pinned), HistoryRef(hiddenIds), HistoryRef(unreadIds),
        HistoryRef(teamLookup), options, days.today
    ) {
        HistoryInput(conversations, jarvis, teams, pinned, options, days, hiddenIds, unreadIds, teamLookup)
    }
    // Stay subscribed while closed. A normal open, a selection or a status
    // indicator update does not start another build. A newer request cancels
    // publication of the previous result, including across search sessions.
    LaunchedEffect(state, input) {
        val previous = state.snapshot
        if (previous != null && previous.input.sameAs(input)) return@LaunchedEffect
        val result = withContext(worker) { HistorySnapshot.build(input, previous) }
        val old = previous?.input?.options
        if (old != null && (old.query != options.query || old.filter != options.filter ||
                old.grouped != options.grouped || old.archived != options.archived ||
                old.accountScope != options.accountScope)) {
            // Reset together with the new rows, never scroll the old results first.
            state.list.requestScrollToItem(0)
        }
        state.snapshot = result
    }
    return state.snapshot ?: HistorySnapshot.empty
}
