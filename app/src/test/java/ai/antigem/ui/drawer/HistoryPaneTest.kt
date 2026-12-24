package ai.antigem.ui.drawer

import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.TeamChat
import ai.antigem.domain.model.Conversation
import org.junit.Assert.*
import org.junit.Test

class HistoryPaneTest {
    @Test fun foldersUseFullPathsAndChildrenInheritMissingWorkspaces() {
        val root = Conversation(id = "root", workspaceUri = "file:///c:/one/App%20UI")
        val child = Conversation(id = "child", parentConversationId = root.id)
        val alias = Conversation(id = "alias", workspaceUri = "C:\\one\\App UI\\")
        val other = Conversation(id = "other", workspaceUri = "/two/App UI")
        val none = Conversation(id = "general")
        val folders = HistoryFolders(listOf(root, child, alias, other, none))
        val filter = HistoryFilter(folder = folders.key(root))
        assertTrue(filter.includesFolder(folders.key(alias)))
        assertTrue(filter.includesFolder(folders.key(child)))
        assertFalse(filter.includesFolder(folders.key(other)))
        assertFalse(filter.includesFolder(folders.key(none)))
        assertEquals("c:/one/App UI", folders.labels[folders.key(root)])
        assertEquals("/two/App UI", folders.labels[folders.key(other)])
        assertEquals(NO_FOLDER, folders.key(none))
    }

    @Test fun pinnedTreeAndTeamHeadersAreIncludedInJumpOrder() {
        val parent = Conversation(id = "p", updatedAt = 1)
        val nested = Conversation(id = "c", parentConversationId = "p")
        val grandchild = Conversation(id = "g", parentConversationId = "c")
        val chats = listOf(parent, nested, grandchild, Conversation(id = "other", updatedAt = 3))
        val team = TeamChat("team", ChatKind.GROUP, "Group", emptyList(), updatedAt = 4)
        val tree = HistoryTree(chats, listOf(team), emptyList(), setOf("p"), HistoryFolders(chats), false)
        val parents = tree.navigation.ancestors("g")
        assertEquals(listOf("c", "p"), parents)
        val rows = tree.rows(parents.toSet(), emptySet())
        assertEquals(listOf("history_controls", "sec_PINNED", "p", "c", "g", "sec_OLDER", "tc_team", "other"),
            rows.map { it.key })
    }

    @Test fun hiddenWorkspaceChildIsRevealedAfterTheFifthRoot() {
        val roots = (1..7).map { Conversation(id = "p$it", workspaceUri = "/project") }
        val chats = roots + Conversation(id = "child", parentConversationId = "p6")
        val tree = HistoryTree(chats, emptyList(), emptyList(), emptySet(), HistoryFolders(chats), true)
        val collapsed = tree.rows(emptySet(), emptySet())
        assertTrue(collapsed.last() is HistoryRow.More)
        assertFalse(collapsed.any { it.key == "child" })
        val parents = tree.navigation.ancestors("child")
        val folder = requireNotNull(tree.navigation.hiddenGroup(parents.last()))
        val rows = tree.rows(parents.toSet(), setOf(folder))
        assertEquals(8, rows.indexOfFirst { it.key == "child" })
        assertEquals(rows.size, rows.distinctBy { it.key }.size)
    }

    @Test fun messageResultsKeepOnlyAShortPreviewAroundTheMatch() {
        val text = "a".repeat(300) + "Unique phrase" + "b".repeat(500)
        val preview = requireNotNull(messageMatch(text, "UNIQUE"))
        assertTrue(preview.contains("Unique phrase"))
        assertTrue(preview.length < 200)
        assertNull(messageMatch(text, "absent"))
        assertNull(messageMatch(text, " "))
    }
}
