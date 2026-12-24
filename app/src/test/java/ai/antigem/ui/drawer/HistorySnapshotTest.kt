package ai.antigem.ui.drawer

import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.TeamChat
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.ui.chat.mergeAgentConversations
import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test

class HistorySnapshotTest {
    private fun chat(i: Int) = Conversation(
        id = "c$i", sessionId = "s$i", title = "Chat $i", updatedAt = 100_000L - i,
        workspaceUri = "/workspace/${i % 4}"
    )

    @Test fun sixAgentsMergeInStableOrderWithDuplicateAndUnsortedEntries() {
        val lists = List(6) { agent ->
            List(200) { i -> chat(6 * i + agent).copy(updatedAt = 500L - i) }
        }.toMutableList()
        lists[1] = lists[1].reversed() + chat(0).copy(title = "Newer", updatedAt = 800)
        lists[3] = lists[3] + chat(2).copy(title = "Tied", updatedAt = 500)
        val merged = mergeAgentConversations(lists)
        assertEquals(lists.flatten().sortedByDescending { it.updatedAt }.distinctBy { it.id }, merged)
        assertEquals("Newer", merged.first().title)
        assertSame(lists[2].first(), merged.first { it.id == "c2" })
        assertTrue(mergeAgentConversations(emptyList()).isEmpty())
    }

    @Test fun oneRenameInTenThousandOnlyReplacesOneSession() {
        val chats = List(10_000, ::chat)
        val old = HistorySnapshot.build(HistoryInput(chats))
        val changed = chats.toMutableList()
        changed[9000] = chats[9000].copy(title = "Renamed", isRunning = true)
        val next = HistorySnapshot.build(HistoryInput(changed), old)
        assertSame(old.catalog, next.catalog)
        assertSame(old.navigation, next.navigation)
        assertEquals(1, old.rows.items.indices.count { old.rows.items[it] !== next.rows.items[it] })
        assertEquals("Renamed", (next.rows["c9000"] as HistoryRow.Session).chat.title)
        assertEquals("Chat 9000", (old.rows["c9000"] as HistoryRow.Session).chat.title)
        assertSame(next.rows, HistorySnapshot.build(HistoryInput(changed.toList()), next).rows)
    }

    @Test fun activityPinAndRemovalKeepOtherRowsAndTheRightJumpPositions() {
        val chats = List(1_000, ::chat)
        val initial = HistorySnapshot.build(HistoryInput(chats))
        val active = chats.last().copy(updatedAt = 200_000, isRunning = true)
        val reordered = listOf(active) + chats.dropLast(1)
        val moved = HistorySnapshot.build(HistoryInput(reordered), initial)
        assertSame(initial.catalog.folders, moved.catalog.folders)
        assertEquals(2, moved.rows.index(active.id))
        val pinned = HistorySnapshot.build(HistoryInput(reordered, pinned = setOf("c574")), moved)
        assertEquals(2, pinned.rows.index("c574"))
        assertEquals(4, pinned.rows.index(active.id))
        assertSame(initial.rows["c574"], pinned.rows["c574"])
        val removed = HistorySnapshot.build(HistoryInput(reordered.filterNot { it.id == "c574" }), pinned)
        assertEquals(-1, removed.rows.index("c574"))
        assertEquals(-1, removed.rows.index("sec_PINNED"))
        assertEquals(999, removed.count)
        for (result in listOf(moved, pinned, removed)) {
            assertSame(initial.rows["c900"], result.rows["c900"])
            result.rows.items.forEachIndexed { index, row -> assertEquals(index, result.rows.index(row.key)) }
        }
    }

    @Test fun groupedParentChangesPropagateToDescendantsAndArchive() {
        val parent = chat(1)
        val child = chat(2).copy(parentConversationId = parent.id, workspaceUri = "")
        val options = HistoryOptions(grouped = true, parents = setOf(parent.id))
        val before = HistorySnapshot.build(HistoryInput(listOf(parent, child), options = options))
        assertEquals(3, before.rows.index(child.id))
        val changed = listOf(parent.copy(workspaceUri = "/changed", archived = true), child)
        val hidden = HistorySnapshot.build(HistoryInput(changed, options = options), before)
        assertEquals(0, hidden.count)
        assertEquals("/changed", hidden.catalog.folders.key(child))
        val archive = HistorySnapshot.build(HistoryInput(changed, options = options.copy(archived = true)), hidden)
        assertEquals(listOf(parent.id), archive.navigation.ancestors(child.id))
        assertEquals(3, archive.rows.index(child.id))
        val orphan = HistorySnapshot.build(HistoryInput(listOf(child), options = options), archive)
        assertTrue(orphan.navigation.ancestors(child.id).isEmpty())
        assertEquals(0, (orphan.rows[child.id] as HistoryRow.Session).depth)
    }

    @Test fun searchAndFiltersDoNotOverwriteTheOriginalView() {
        val chats = List(1_000) { chat(it).copy(agent = if (it % 3 == 0) AgentKind.CODEX else AgentKind.CLAUDE) }
        val jarvis = listOf(chat(1001))
        val input = HistoryInput(chats, jarvis)
        val all = HistorySnapshot.build(input)
        val filter = HistoryFilter(HistorySource.Agent(AgentKind.CODEX), "/workspace/0")
        val search = HistorySnapshot.build(HistoryInput(chats, jarvis,
            options = HistoryOptions(filter, query = "chat 12")), all)
        assertEquals(listOf("c12", "c120"), search.rows.items.filterIsInstance<HistoryRow.Session>().map { it.key })
        assertTrue(search.candidates.size > search.count)
        val other = HistorySnapshot.build(HistoryInput(chats, jarvis,
            options = HistoryOptions(HistoryFilter(HistorySource.Jarvis))), search)
        assertEquals(1, other.count)
        assertEquals(2, other.rows.index("c1001"))
        assertEquals(1000, all.count)
        assertEquals(-1, all.rows.index("c1001"))
    }

    @Test fun teamsInterleaveWithChatsByDateAndPins() {
        val teams = listOf(TeamChat("group", ChatKind.GROUP, "Group", emptyList(), updatedAt = 150_000),
            TeamChat("side", ChatKind.SIDE, "Side", emptyList(), updatedAt = 160_000))
        val options = HistoryOptions(teamsEnabled = true)
        val input = HistoryInput(listOf(chat(0), chat(1)), teams = teams, options = options)
        val all = HistorySnapshot.build(input)
        assertEquals(2, all.rows.index("tc_group"))
        assertEquals(-1, all.rows.index("tc_side_side"))
        val pinned = HistorySnapshot.build(HistoryInput(input.conversations, teams = teams,
            pinned = setOf("c1", teamChatPinKey("group")), options = options), all)
        assertEquals(listOf("history_controls", "sec_PINNED", "tc_group", "c1", "sec_OLDER", "c0"),
            pinned.rows.items.map { it.key })
        val side = HistorySnapshot.build(HistoryInput(emptyList(), teams = teams,
            options = options.copy(filter = HistoryFilter(HistorySource.Teams))), pinned)
        assertEquals(4, side.rows.index("tc_side_side"))
    }

    @Test fun midnightMovesTodayToYesterdayEvenWithUnchangedData() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 7, 12, 0, 0) }
        val chats = listOf(chat(0).copy(updatedAt = now.timeInMillis))
        val today = HistorySnapshot.build(HistoryInput(chats, days = HistoryDays(now)))
        now.add(Calendar.DAY_OF_YEAR, 1)
        val tomorrow = HistorySnapshot.build(HistoryInput(chats, days = HistoryDays(now)), today)
        assertEquals(1, today.rows.index("sec_TODAY"))
        assertEquals(1, tomorrow.rows.index("sec_YESTERDAY"))
        assertSame(today.rows["c0"], tomorrow.rows["c0"])
    }
}
