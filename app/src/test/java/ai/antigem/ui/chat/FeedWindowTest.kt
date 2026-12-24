package ai.antigem.ui.chat

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import androidx.compose.foundation.lazy.LazyListState
import org.junit.Assert.*
import org.junit.Test

class FeedWindowTest {
    private fun history(count: Int) = List(count) {
        ChatMessage("m$it", "A", if (it % 4 == 0) MessageRole.USER else MessageRole.ASSISTANT, "text")
    }

    @Test fun selectionNeverPairsAnotherChatsRowsWithTheLoadingFlag() {
        val messages = history(2)
        val a = ScreenFeed("A", messages, false)
        assertSame(messages, a.messages)
        assertTrue(a.loadingFor("B"))
        val b = ScreenFeed("B", messages, true)
        assertTrue(b.messages.isEmpty())
        assertTrue(b.loadingFor("B"))
        assertFalse(ScreenFeed("B", emptyList(), false).loadingFor("B"))
    }

    @Test fun firstPromptFollowsItsDraftAcrossThreadCreation() {
        val draft = listOf(ChatMessage("local_prompt", "draft", MessageRole.USER, "First prompt"))
        val real = draft.forConversation("thread", otherId = "draft")
        assertEquals(draft.single().copy(conversationId = "thread"), real.single())
        assertEquals(draft, real.forConversation("draft", otherId = "thread"))
        assertTrue(history(2).forConversation("thread", otherId = "draft").isEmpty())
    }

    @Test fun coldWindowAndPrependStartAtPromptsThenShrinkOnlyAfterThreeWindows() {
        val history = history(202)
        val list = LazyListState()
        val window = FeedWindowState("A")
        assertEquals("m172", window.topFor(history))
        window.loadEarlier(history, list)
        assertEquals("m132", window.topFor(history))
        assertFalse(window.shrink(history))
        window.loadEarlier(history, list)
        assertEquals("m92", window.topFor(history))
        assertTrue(window.shrink(history))
        assertEquals("m172", window.topFor(history))
        assertFalse(window.shrink(history))
    }

    @Test fun aLongTurnIsNeverCutAndRewindReplacesAMissingBoundary() {
        val messages = history(200)
        val window = FeedWindowState("A")
        assertEquals("m168", window.topFor(messages))
        val oneTurn = messages.filterIndexed { i, m -> i == 0 || m.role != MessageRole.USER }
        assertNull(window.topFor(oneTurn))
        assertFalse(window.shrink(oneTurn))
        assertFalse(window.hasAbove)
    }

    @Test fun sessionWindowsAreIndependentAndKeptBoundariesOnlySeedAFreshSelection() {
        val messages = history(200)
        val window = FeedWindowState("A")
        window.startAt("m12")
        window.startAt("m16")
        assertEquals("m12", window.topFor(messages))
        assertEquals("m168", FeedWindowState("A").topFor(messages))
    }
}
