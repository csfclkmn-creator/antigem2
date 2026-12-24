package ai.antigem.ui.navigation

import ai.antigem.AppViewMode
import ai.antigem.data.agent.HiddenChats
import ai.antigem.data.agent.PinnedChatsStore
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.TeamChat
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.MessageRole
import ai.antigem.ui.chat.promptPreviewText
import ai.antigem.ui.chat.promptRowPosition
import ai.antigem.ui.drawer.HistoryFilter
import ai.antigem.ui.drawer.HistoryFolders
import ai.antigem.ui.drawer.HistoryInput
import ai.antigem.ui.drawer.HistoryListState
import ai.antigem.ui.drawer.HistoryOptions
import ai.antigem.ui.drawer.HistorySnapshot
import ai.antigem.ui.drawer.HistorySource
import ai.antigem.ui.drawer.HistoryTeamLookup
import ai.antigem.ui.drawer.filterHistorySearchCandidates
import ai.antigem.ui.drawer.findFirstMessageMatch
import ai.antigem.ui.drawer.formatRelativeTime
import ai.antigem.ui.drawer.matchesHistorySearch
import androidx.compose.foundation.lazy.LazyListState
import org.junit.Assert.*
import org.junit.Test

class NavigationCoreTest {
    private val desktopModes = setOf(AppViewMode.CHAT, AppViewMode.IDE, AppViewMode.TERMINAL)
    private val desktopAgents = setOf(AgentKind.CODEX)
    private val desktopSettings = setOf("MAIN", "APPEARANCE", "CONNECTIONS", "CODEX")

    @Test fun routeCodecRejectsOrdinalsAndUnknownNamesAndPreservesStableNames() {
        for (mode in AppViewMode.entries) {
            assertEquals(mode, RouteCodec.parseViewMode(RouteCodec.serializeViewMode(mode)))
            assertNull("Numeric ordinal ${mode.ordinal} must never parse as a route",
                RouteCodec.parseViewMode(mode.ordinal.toString()))
        }
        assertNull(RouteCodec.parseViewMode(""))
        assertNull(RouteCodec.parseViewMode("MINI_APPS"))
        assertNull(RouteCodec.parseViewMode("chat")) // exact enum name only
        assertNull(RouteCodec.validateDesktopViewMode("BROWSER", AppViewMode.entries.toSet()))
        assertEquals(AppViewMode.CHAT, RouteCodec.validateDesktopViewMode("CHAT", desktopModes))
        assertNull(RouteCodec.validateDesktopSettingsSection("BROWSER", setOf("BROWSER", "MAIN")))
        assertNull(RouteCodec.validateDesktopSettingsSection("MINI_APPS", setOf("MINI_APPS", "MAIN")))
        assertNull(RouteCodec.validateDesktopSettingsSection("UBUNTU_CHROOT", setOf("UBUNTU_CHROOT", "MAIN")))
        assertEquals("APPEARANCE", RouteCodec.validateDesktopSettingsSection("appearance", desktopSettings))
    }

    @Test fun desktopDeepLinkPolicyRejectsBrowserAndMiniAppsAndAcceptsValidTargets() {
        val rejected = listOf(
            "antigem://page/browser" to DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED,
            "antigem://web?u=https://example.com" to DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED,
            "antigem://miniapps" to DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED,
            "antigem://page/miniapps" to DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED,
            "antigem://settings/browser" to DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED,
            "antigem://settings/mini_apps" to DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED,
            "antigem://voice" to DesktopDeepLinkDecision.Reason.ANDROID_ONLY,
            "antigem://float" to DesktopDeepLinkDecision.Reason.ANDROID_ONLY,
            "antigem://page/notes" to DesktopDeepLinkDecision.Reason.FEATURE_DISABLED,
            "antigem://chat/claude/c-1" to DesktopDeepLinkDecision.Reason.FEATURE_DISABLED,
            "antigem://page/999" to DesktopDeepLinkDecision.Reason.UNKNOWN_DESTINATION,
            "https://example.com" to DesktopDeepLinkDecision.Reason.INVALID_URI,
        )
        for ((uri, expectedReason) in rejected) {
            val decision = DesktopDeepLinkPolicy.evaluate(uri, desktopModes, desktopAgents, desktopSettings)
            assertEquals("Expected $expectedReason for $uri", DesktopDeepLinkDecision.Reject(expectedReason), decision)
        }

        val chat = DesktopDeepLinkPolicy.evaluate("antigem://chat/codex/thread-42", desktopModes, desktopAgents, desktopSettings)
        assertEquals(DesktopDeepLinkDecision.Accept(AppDeepLink.Chat(AgentKind.CODEX, "thread-42")), chat)

        val newChat = DesktopDeepLinkPolicy.evaluate("antigem://new/default", desktopModes, desktopAgents, desktopSettings)
        assertEquals(DesktopDeepLinkDecision.Accept(AppDeepLink.NewChat(null)), newChat)

        val settings = DesktopDeepLinkPolicy.evaluate("antigem://settings/appearance", desktopModes, desktopAgents, desktopSettings)
        assertEquals(DesktopDeepLinkDecision.Accept(AppDeepLink.Settings("APPEARANCE")), settings)
    }

    @Test fun navigationStackPreservesExactCallerNestedSettingsAndSanitizesRestoredRecords() {
        val stack = NavigationStack(AppViewMode.CHAT, supported = { it in desktopModes })
        stack.top.chat = ChatTarget("chat-1", AgentKind.CODEX)
        stack.top.drawerOpen = true
        val initialVisit = stack.top

        stack.settings("MAIN", fromDrawer = true)
        val settingsVisit = stack.top
        assertTrue(settingsVisit.isSettings)
        assertTrue(settingsVisit.fromDrawer)
        assertNull(stack.activeMode)

        assertTrue(stack.push(AppViewMode.IDE))
        val ideVisit = stack.top
        assertTrue(stack.push(AppViewMode.CHAT, chat = ChatTarget("chat-2", AgentKind.CODEX)))
        val secondChat = stack.top
        assertEquals("chat-2", stack.chatVisit?.chat?.id)

        // Stale pop for earlier visit is inert.
        assertFalse(stack.pop(ideVisit.id))
        assertTrue(stack.pop(secondChat.id))
        assertFalse(stack.pop(secondChat.id))
        assertSame(ideVisit, stack.top)

        assertTrue(stack.pop(ideVisit.id))
        assertSame(settingsVisit, stack.top)
        assertTrue(stack.pop(settingsVisit.id))
        assertSame(initialVisit, stack.top)
        assertTrue(stack.top.drawerOpen)
        assertEquals("chat-1", stack.top.chat?.id)

        // Disabling a mode rebases any active Settings visit safely without exposing the disabled mode.
        stack.push(AppViewMode.TERMINAL)
        stack.settings("CONNECTIONS")
        val settingsOverTerminal = stack.top.id
        stack.removeUnsupported { it == AppViewMode.CHAT }
        assertEquals(settingsOverTerminal, stack.top.id)
        assertTrue(stack.top.isSettings)
        assertTrue(stack.pop(settingsOverTerminal))
        assertEquals(AppViewMode.CHAT, stack.activeMode)

        // Restoring persisted records rejects BROWSER, MINI_APPS, ordinals and invalid settings sections.
        val corrupted = listOf(
            SavedVisitRecord(id = 1L, pane = "BROWSER"),
            SavedVisitRecord(id = 2L, pane = "3"),
            SavedVisitRecord(id = 3L, pane = "MINI_APPS"),
            SavedVisitRecord(id = 4L, pane = "CHAT", settingsSection = "MINI_APPS"),
            SavedVisitRecord(id = 5L, pane = "CHAT", settingsSection = "BROWSER"),
            SavedVisitRecord(id = 6L, pane = "CHAT", chatId = "c-ok", chatAgent = "CODEX", drawerOpen = true),
        )
        val restored = NavigationStack.restoreEntries(corrupted, desktopModes, desktopSettings, desktopAgents)
        assertTrue(restored.droppedUnsupported)
        assertEquals(1, restored.entries.size)
        assertEquals(AppViewMode.CHAT, restored.entries.single().pane)
        assertEquals(ChatTarget("c-ok", AgentKind.CODEX), restored.entries.single().chat)
        assertTrue(restored.entries.single().drawerOpen)

        val allInvalid = NavigationStack.restoreEntries(
            listOf(SavedVisitRecord(1L, "BROWSER"), SavedVisitRecord(2L, "0")),
            desktopModes, desktopSettings, desktopAgents,
        )
        assertTrue(allInvalid.droppedUnsupported)
        assertTrue(allInvalid.entries.isEmpty())
        val fallback = NavigationStack(AppViewMode.CHAT, supported = { it in desktopModes }, restored = allInvalid.entries)
        assertEquals(AppViewMode.CHAT, fallback.activeMode)
    }

    @Test fun historySnapshotPreservesHiddenCloudUnreadAccountPinsAnchorSearchAndPromptNav() {
        val local = Conversation(id = "c1", title = "Local build", agent = AgentKind.CODEX, workspaceUri = "/repo/a", updatedAt = 2000L)
        val cloud = Conversation(id = "c2", title = "Cloud run", agent = AgentKind.AGY, cloudProjectId = "cloud-1", updatedAt = 3000L)
        val hiddenTeam = Conversation(id = "c3", title = "Hidden member", agent = AgentKind.CLAUDE, updatedAt = 4000L)
        val listedTeam = Conversation(id = "c4", title = "DM with Sam", agent = AgentKind.CLAUDE, updatedAt = 5000L)
        val teamGroup = TeamChat("tg1", ChatKind.GROUP, "Design", listOf("m1"), updatedAt = 6000L)

        HiddenChats.set(team = setOf("c3", "c4"), userDms = setOf("c4"), showAllInList = false)
        assertEquals(setOf("c3"), HiddenChats.hiddenFromList.value)

        val lookup = object : HistoryTeamLookup {
            override fun isMemberChat(chatId: String) = chatId == "c4"
            override fun memberName(memberId: String) = if (memberId == "m1") "Sam" else null
        }

        val allSnap = HistorySnapshot.build(
            HistoryInput(
                conversations = listOf(local, cloud, hiddenTeam, listedTeam),
                teams = listOf(teamGroup),
                options = HistoryOptions(teamsEnabled = true, accountScope = "acct-a"),
                hiddenIds = HiddenChats.hiddenFromList.value,
                unreadIds = setOf("c2", "tg1"),
                teamLookup = lookup,
            )
        )
        assertEquals(-1, allSnap.rows.index("c3")) // hidden team chat excluded
        assertTrue(allSnap.rows.index("c4") >= 0)

        val cloudSnap = HistorySnapshot.build(
            HistoryInput(
                conversations = listOf(local, cloud),
                options = HistoryOptions(filter = HistoryFilter(cloudOnly = true), accountScope = "acct-a"),
            ),
            allSnap,
        )
        assertEquals(1, cloudSnap.count)
        assertTrue(cloudSnap.rows.index("c2") >= 0)
        assertEquals(-1, cloudSnap.rows.index("c1"))

        val unreadSnap = HistorySnapshot.build(
            HistoryInput(
                conversations = listOf(local, cloud),
                teams = listOf(teamGroup),
                options = HistoryOptions(filter = HistoryFilter(unreadOnly = true), teamsEnabled = true, accountScope = "acct-a"),
                unreadIds = setOf("c2", "tg1"),
                teamLookup = lookup,
            ),
            allSnap,
        )
        assertEquals(2, unreadSnap.count)
        assertTrue(unreadSnap.rows.index("c2") >= 0)
        assertTrue(unreadSnap.rows.index("tc_tg1") >= 0)
        assertEquals(-1, unreadSnap.rows.index("c1"))

        // Switching accountScope invalidates catalog reuse cleanly.
        val otherAccount = HistorySnapshot.build(
            HistoryInput(
                conversations = listOf(local, cloud),
                options = HistoryOptions(accountScope = "acct-b"),
            ),
            allSnap,
        )
        assertNotSame(allSnap.catalog, otherAccount.catalog)

        // PinnedChatsStore persists changes cleanly and ignores blank IDs.
        var persisted: Set<String> = emptySet()
        val pins = PinnedChatsStore(setOf("c1")) { persisted = it }
        assertTrue(pins.isPinned("c1"))
        pins.setPinned("", true)
        pins.setPinned("c2", true)
        assertEquals(setOf("c1", "c2"), persisted)
        pins.setPinned("c1", false)
        assertEquals(setOf("c2"), persisted)

        // HistoryListAnchor captures and restores filter/query/expansion state in memory.
        val listState = HistoryListState(LazyListState()).apply {
            filter = HistoryFilter(HistorySource.Agent(AgentKind.CODEX))
            groups = setOf("/repo/a")
            parents = setOf("p1")
            archiveOverride = true
        }
        val searchState = listState.search().apply { query = "build" }
        val anchor = HistoryListAnchor(listState, searchState)
        listState.filter = HistoryFilter()
        listState.groups = emptySet()
        var restoredSearch: HistoryListState? = null
        anchor.restore(listState, null) { restoredSearch = it }
        assertEquals(HistorySource.Agent(AgentKind.CODEX), listState.filter.source)
        assertEquals(setOf("/repo/a"), listState.groups)
        assertEquals("build", restoredSearch?.query)

        // HistorySearchCore and PromptNavigatorCore
        val folders = HistoryFolders(listOf(local, cloud))
        val searchScope = filterHistorySearchCandidates(listOf(local, cloud), folders, days = 0, folder = folders.key(local))
        assertEquals(listOf(local), searchScope.candidates)
        assertTrue(matchesHistorySearch(cloud, "cloud-1", emptySet()))
        val msgHit = findFirstMessageMatch(
            listOf(ChatMessage(id = "m1", conversationId = "c1", role = MessageRole.ASSISTANT, content = "Found special token here")),
            "SPECIAL",
        )
        assertNotNull(msgHit)
        assertEquals("5m", formatRelativeTime(nowMillis = 600_000L, timestampMillis = 300_000L))

        val pos = promptRowPosition(intArrayOf(1, 5, 9), topIndex = 5, topOffset = 12)
        assertEquals(2, pos.current)
        assertEquals(3, pos.total)
        assertEquals(5, pos.previousRow)
        assertEquals(9, pos.nextRow)
        assertEquals("📎 Attachment", promptPreviewText("   ", hasAttachments = true, attachmentFallback = "Attachment"))
    }
}
