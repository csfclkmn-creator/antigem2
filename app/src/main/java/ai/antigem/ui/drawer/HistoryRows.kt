package ai.antigem.ui.drawer

import ai.antigem.data.remote.HostFileUri
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.TeamChat
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import java.util.Calendar

internal sealed interface HistorySource {
    data object All : HistorySource
    data class Agent(val kind: AgentKind) : HistorySource
    data object Jarvis : HistorySource
    data object Teams : HistorySource
}

internal data class HistoryFilter(
    val source: HistorySource = HistorySource.All,
    val folder: String? = null,
    val cloudOnly: Boolean = false,
    val unreadOnly: Boolean = false,
) {
    fun includesFolder(key: String) = folder == null || folder == key
}

internal const val PINNED_GROUP = "\u0000pinned"
internal const val NO_FOLDER = "\u0000general"
private const val PREVIEW = 5

/** Resolve folders before filtering. A child without a workspace belongs to its parent's folder.
 * A basename is only a label, never the identity of a project. */
internal class HistoryFolders(chats: List<Conversation>) {
    private val normalized = buildMap<String, String> {
        for (chat in chats) {
            val uri = chat.workspaceUri
            if (uri.isNotBlank()) getOrPut(uri) { HostFileUri.folderKey(uri) }
        }
    }
    private val folders = buildMap<String, String> {
        for ((uri, key) in normalized) getOrPut(key) { HostFileUri.toPath(uri) }
    }
    private val names = folders.mapValues { (_, path) -> HostFileUri.name(path).ifBlank { path } }
    private val counts = names.values.groupingBy { it }.eachCount()
    val labels = names.mapValues { (key, name) -> if (counts[name] == 1) name else folders.getValue(key) }
    val menu = labels.entries.sortedBy { it.value.lowercase() }

    // The folder index can outlive many title and activity updates. Retain paths and IDs only.
    private val keys = resolveKeys(chats)
    private fun resolveKeys(chats: List<Conversation>): Map<String, String> {
        val byId = chats.associateBy { it.id }
        return chats.associate { chat ->
            var current = chat
            var hops = 0
            while (current.workspaceUri.isBlank() && hops++ < 32) {
                current = current.parentConversationId?.let(byId::get) ?: break
            }
            chat.id to (normalized[current.workspaceUri] ?: NO_FOLDER)
        }
    }

    fun key(chat: Conversation) = keys[chat.id] ?: NO_FOLDER
    fun path(chat: Conversation) = folders[key(chat)]
    val hasGeneral = NO_FOLDER in keys.values
}

internal fun teamChatPinKey(chatId: String) = "teamchat_$chatId"

internal enum class DateSection { PINNED, TODAY, YESTERDAY, WEEK, MONTH, OLDER }

internal sealed class HistoryRow(val key: String) {
    data object Controls : HistoryRow("history_controls")
    class Date(val section: DateSection) : HistoryRow("sec_${section.name}")
    class Workspace(val folder: String, val count: Int, val expanded: Boolean) : HistoryRow("hdr_$folder") {
        val expandable get() = count > PREVIEW
    }
    class More(val group: Workspace) : HistoryRow("more_${group.folder}") {
        val remaining get() = group.count - PREVIEW
    }
    data object Teams : HistoryRow("hdr_teams_ws")
    data object SideChats : HistoryRow("sec_side_chats")
    class Team(val chat: TeamChat, grouped: Boolean) : HistoryRow(teamRowKey(chat, grouped))
    class Session(val chat: Conversation, val depth: Int, val children: Int, val expanded: Boolean) : HistoryRow(chat.id)
}

internal fun teamRowKey(chat: TeamChat, grouped: Boolean) = when {
    chat.kind == ChatKind.SIDE -> "tc_side_${chat.id}"
    grouped -> "tc_ws_${chat.id}"
    else -> "tc_${chat.id}"
}

/** Keep only the links needed for navigation after publishing the rows. */
internal class HistoryNavigation(
    private val parents: Map<String, String>,
    private val hidden: Map<String, String>
) {
    fun ancestors(id: String): List<String> {
        var parent = parents[id] ?: return emptyList()
        val result = linkedSetOf<String>()
        while (parent != id && result.add(parent)) parent = parents[parent] ?: break
        return result.toList()
    }

    fun hiddenGroup(rootId: String) = hidden[rootId]
    fun hasHidden(id: String?) = id != null && (id in parents || id in hidden)
}

/** A single order for rendering, jump-to-current, and restoring focus after removal. */
internal class HistoryTree(
    chats: List<Conversation>,
    private val teams: List<TeamChat>,
    private val sideChats: List<TeamChat>,
    private val pinned: Set<String>,
    folders: HistoryFolders,
    private val grouped: Boolean,
    private val days: HistoryDays = HistoryDays()
) {
    private val parents = buildMap<String, String> {
        if (chats.any { it.parentConversationId != null && it.parentConversationId != it.id }) {
            val ids = chats.mapTo(HashSet()) { it.id }
            for (chat in chats) {
                val parent = chat.parentConversationId ?: continue
                if (parent != chat.id && parent in ids) put(chat.id, parent)
            }
        }
    }
    private val children = if (parents.isEmpty()) emptyMap() else chats.groupBy { parents[it.id] }
    private val roots = if (parents.isEmpty()) chats else children[null].orEmpty()
    private val groups = if (!grouped) emptyMap() else roots.groupBy {
        if (it.id in pinned) PINNED_GROUP else folders.key(it)
    }
    private val hidden = buildMap<String, String> {
        for ((folder, members) in groups) {
            for (i in PREVIEW until members.size) put(members[i].id, folder)
        }
    }

    val navigation = HistoryNavigation(parents, hidden)

    fun rows(
        expandedParents: Set<String>,
        expandedGroups: Set<String>,
        previous: HistoryRows? = null
    ): List<HistoryRow> = buildList {
        add(HistoryRow.Controls)
        fun addChat(chat: Conversation, depth: Int = 0) {
            val nested = children[chat.id].orEmpty()
            val expanded = chat.id in expandedParents
            val old = previous?.get(chat.id) as? HistoryRow.Session
            add(if (old != null && old.depth == depth && old.children == nested.size &&
                old.expanded == expanded && old.chat == chat) old
                else HistoryRow.Session(chat, depth, nested.size, expanded))
            if (expanded) nested.forEach { addChat(it, depth + 1) }
        }
        fun addTeam(chat: TeamChat) {
            val old = previous?.get(teamRowKey(chat, grouped)) as? HistoryRow.Team
            add(if (old != null && old.chat == chat) old else HistoryRow.Team(chat, grouped))
        }
        fun addSection(section: DateSection) {
            add(previous?.get("sec_${section.name}") as? HistoryRow.Date ?: HistoryRow.Date(section))
        }
        if (!grouped) {
            // Both sources arrive newest first. Merge once per pin lane, keeping
            // conversations ahead of Teams for equal timestamps as in the old stable sort.
            var section: DateSection? = null
            val sessions = roots.newestFirst { it.updatedAt }
            val groupsByTime = teams.newestFirst { it.updatedAt }
            fun merge(pinnedLane: Boolean) {
                var i = 0
                var j = 0
                while (true) {
                    while (i < sessions.size && (sessions[i].id in pinned) != pinnedLane) i++
                    while (j < groupsByTime.size && (teamChatPinKey(groupsByTime[j].id) in pinned) != pinnedLane) j++
                    val chat = sessions.getOrNull(i)
                    val team = groupsByTime.getOrNull(j)
                    if (chat == null && team == null) break
                    val useChat = chat != null && (team == null || chat.updatedAt >= team.updatedAt)
                    val date = if (pinnedLane) DateSection.PINNED
                        else days.section(if (useChat) sessions[i].updatedAt else groupsByTime[j].updatedAt)
                    if (section != date) {
                        addSection(date)
                        section = date
                    }
                    if (useChat) addChat(sessions[i++]) else addTeam(groupsByTime[j++])
                }
            }
            if (pinned.isNotEmpty()) merge(true)
            merge(false)
        } else {
            fun addGroup(key: String, members: List<Conversation>) {
                val old = previous?.get("hdr_$key") as? HistoryRow.Workspace
                val expanded = key in expandedGroups
                val group = if (old != null && old.count == members.size && old.expanded == expanded) old
                    else HistoryRow.Workspace(key, members.size, expanded)
                add(group)
                val limit = if (expanded) members.size else minOf(PREVIEW, members.size)
                for (i in 0 until limit) addChat(members[i])
                if (group.expandable) {
                    val more = previous?.get("more_$key") as? HistoryRow.More
                    add(if (more != null && more.group === group) more else HistoryRow.More(group))
                }
            }
            groups[PINNED_GROUP]?.let { addGroup(PINNED_GROUP, it) }
            if (teams.isNotEmpty()) {
                add(HistoryRow.Teams)
                val (pinnedTeams, others) = teams.partition { teamChatPinKey(it.id) in pinned }
                pinnedTeams.forEach(::addTeam)
                others.forEach(::addTeam)
            }
            groups.forEach { (key, members) -> if (key != PINNED_GROUP) addGroup(key, members) }
        }
        if (sideChats.isNotEmpty()) {
            add(HistoryRow.SideChats)
            sideChats.forEach(::addTeam)
        }
    }
}

/** A snapshot index for jump, removal and row reuse. Never mutate a list being
 * measured by Compose, including when a newer snapshot is cancelled. */
internal class HistoryRows(
    val items: List<HistoryRow>,
    private val positions: Map<String, Int> = HashMap<String, Int>(items.size).apply {
        items.forEachIndexed { index, row -> put(row.key, index) }
    }
) {
    fun index(key: String?) = if (key == null) -1 else positions[key] ?: -1
    operator fun get(key: String) = positions[key]?.let(items::get)

    fun replaceChats(changes: List<Conversation>): HistoryRows {
        var copy: MutableList<HistoryRow>? = null
        for (chat in changes) {
            val index = positions[chat.id] ?: continue
            val old = items[index] as? HistoryRow.Session ?: continue
            if (copy == null) copy = items.toMutableList()
            copy[index] = HistoryRow.Session(chat, old.depth, old.children, old.expanded)
        }
        return if (copy == null) this else HistoryRows(copy, positions)
    }
}

internal inline fun <T> List<T>.newestFirst(crossinline time: (T) -> Long): List<T> {
    for (index in 1 until size) {
        if (time(this[index - 1]) < time(this[index])) return sortedByDescending { time(it) }
    }
    return this
}

internal class HistoryDays(now: Calendar = Calendar.getInstance()) {
    val today: Long
    private val yesterday: Long
    private val week: Long
    private val month: Long
    init {
        val cal = now.clone() as Calendar
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        today = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, -1)
        yesterday = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, -6)
        week = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, -23)
        month = cal.timeInMillis
    }

    fun section(time: Long) = when {
        time >= today -> DateSection.TODAY
        time >= yesterday -> DateSection.YESTERDAY
        time >= week -> DateSection.WEEK
        time >= month -> DateSection.MONTH
        else -> DateSection.OLDER
    }
}
