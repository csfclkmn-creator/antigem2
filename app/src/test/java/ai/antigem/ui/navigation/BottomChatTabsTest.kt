package ai.antigem.ui.navigation

import ai.antigem.data.preferences.BottomNavigation
import ai.antigem.data.preferences.NavigationChat
import ai.antigem.data.preferences.NavigationStyle
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import org.junit.Assert.*
import org.junit.Test

class BottomChatTabsTest {
    private val a = ChatTarget("regular", AgentKind.AGY)
    private val b = ChatTarget("review,1", AgentKind.CODEX)
    private val c = ChatTarget("ideas", AgentKind.CLAUDE)
    private fun ChatTarget.pin() = NavigationChat(id, id, agent)
    private val bar = BottomNavigation(style = NavigationStyle.BOTTOM).withChat(b.pin()).withChat(c.pin())
    private val tabs = BottomChatTabs().apply { config = bar }

    private fun leave(target: ChatTarget) = tabs.remember(target, { null }, false, emptyList())

    @Test fun switchingAmongPinsDoesNotReplaceTheMainConversation() {
        leave(a)
        leave(b)
        leave(c)
        assertEquals(a, tabs.regular()?.target)
        val next = ChatTarget("another", AgentKind.LOCAL)
        leave(next)
        leave(b)
        assertEquals(next, tabs.regular()?.target)
    }

    @Test fun draftAndConversationBackStackSurviveTheSwitch() {
        val draft = Conversation(id = a.id, agent = a.agent, sessionId = "draft")
        val callers = mutableListOf("parent")
        tabs.remember(a, { draft }, true, callers)
        callers.clear()
        tabs.remember(b, { error("A shortcut must not capture a draft") }, false, callers)
        val result = requireNotNull(tabs.regular())
        assertSame(draft, result.draft)
        assertTrue(result.shared)
        assertEquals(listOf("parent"), result.callers)
    }

    @Test fun noPreviousChatOrPinningThePreviousChatNeedsAFreshDraft() {
        leave(c)
        assertNull(tabs.regular())
        leave(a)
        tabs.config = bar.withChat(a.pin())
        assertNull(tabs.regular())
    }

    @Test fun onlyTheMatchingAgentAndConversationSelectTheShortcut() {
        assertTrue(tabs.pinned(b))
        assertFalse(tabs.pinned(b.copy(agent = AgentKind.CLAUDE)))
        assertFalse(tabs.pinned(b.copy(team = "team")))
        tabs.config = bar.withoutChat(b.id)
        assertFalse(tabs.pinned(b))
    }
}
